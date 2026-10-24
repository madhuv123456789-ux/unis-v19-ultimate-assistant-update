# UNIS Build & Test Commands

## Build Commands

### Build Debug APK Offline

```powershell
.\build-apk.ps1
```

The helper runs `.\gradlew.bat --offline clean :app:assembleDebug`; dependencies
must already exist in the local Gradle cache. It stops with an error if Gradle
fails or the APK is missing. The APK includes a default HTTPS backend URL, which
can also be configured at runtime. No backend token or Gemini API key is
embedded in the APK; backend authentication is supplied at runtime.

Release signing is configured separately through `UNIS_RELEASE_KEYSTORE`,
`UNIS_RELEASE_STORE_PASSWORD`, `UNIS_RELEASE_KEY_ALIAS`, and
`UNIS_RELEASE_KEY_PASSWORD`.

Build duration and Gradle task counts vary by machine and cache state. On success, the helper prints the APK path.

### Install APK to Device

```powershell
adb devices -l
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

Confirm a device is listed before installing. A successful install prints `Success`.

### Run Android Unit Tests

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

Gradle reports the test result and any failing test names. The offline build helper does not run tests.

---

## Test Commands

### 1. **Microphone Ownership Verification** (CRITICAL)

Clear the device log, exercise one microphone scenario, then inspect the
captured logs. The final command reads the existing log buffer and exits; it
does not wait indefinitely:

```powershell
adb logcat -c
# Perform the scenario on the device, then:
adb logcat -d -v time | Select-String -Pattern 'UNIS/MIC|UNIS/VOICE'
```

Look for sequential microphone modes and generation IDs in `MicrophoneManager`
logs. A `COMMAND_LISTENING STARTED generation=...` entry is emitted when that
mode starts. Do not treat legacy `BackgroundListenService` start messages as
evidence of audio capture: that compatibility service intentionally captures
no audio.

---

### 2. **Test Scenario: Home Screen - Wake Disabled**

**Setup:**

```powershell
# 1. Uninstall previous version
adb uninstall com.unis.assistant

# 2. Install fresh APK
adb install -r .\app\build\outputs\apk\debug\app-debug.apk

# 3. Open Settings, disable "Always On Listening"

# 4. Go to home screen (overlay not shown)
```

**Verification:**

```powershell
adb logcat -c
# Wait 30 seconds and exercise the idle scenario, then:
adb logcat -d -v time | Select-String -Pattern 'UNIS/MIC|UNIS/VOICE'
```

Check that no wake-listening start is recorded while the setting is disabled.
Startup, permission, or service lifecycle logs may still appear; do not require
the entire log to be empty.

---

### 3. **Test Scenario: Wake Word Detection**

**Setup:**

```powershell
# 1. Open UNIS app
# 2. Go to Settings, enable "Always On Listening"
# 3. Go to home screen
```

**Verification:**

```powershell
adb logcat -c

# Say "Hey UNIS" near the microphone, wait for command listening, then:
adb logcat -d -v time | Select-String -Pattern 'UNIS/MIC|UNIS/VOICE' |
    Set-Content .\wake_test.log
Get-Content .\wake_test.log
```

**Critical Checks:**
- [ ] Wake detection transitions to command listening.
- [ ] The mode transition does not leave two active microphone sessions.
- [ ] The overlay becomes available for the recognized command.

---

### 4. **Test Scenario: Incoming Call During Wake Listening**

**Setup:**

```powershell
# 1. UNIS app in background with always-on listening enabled
# 2. Incoming call arrives
```

**Verification:**

```powershell
adb logcat -c

# Trigger an incoming call while the app is listening, then:
adb logcat -d -v time | Select-String -Pattern 'UNIS/MIC|UNIS/VOICE|incoming|call'
```

**Critical Checks:**
- [ ] Wake/command listening is released or paused as required during the call.
- [ ] The call flow enters and exits its listening state without stale callbacks.
- [ ] No overlapping microphone sessions are reported.

---

### 5. **Test Scenario: Command Recognition (MainActivity)**

**Setup:**

```powershell
# 1. Overlay is shown and ready
# 2. User says command (e.g., "open YouTube")
```

**Verification:**

```powershell
adb logcat -c

# Trigger a command through the overlay UI, then:
adb logcat -d -v time | Select-String -Pattern 'UNIS/MIC|UNIS/VOICE'
```

**Critical Checks:**
- [ ] MainActivity delegates command listening to `MicrophoneManager`.
- [ ] `COMMAND_LISTENING STARTED generation=...` appears for a successful start.
- [ ] Recognition result/error handling completes without stale callbacks.

---

### 6. **Test Scenario: System Recognition Service**

**Setup:**

```powershell
# 1. Device has VoiceInteractionService enabled
# 2. Trigger system voice recognition (e.g., "OK Google")
```

**Verification:**

```powershell
adb logcat -c

# Trigger the system recognition service, then:
adb logcat -d -v time | Select-String -Pattern 'UNIS/MIC|UNIS/VOICE'
```

**Critical Checks:**
- [ ] `UnisRecognitionService` delegates listening to `MicrophoneManager`.
- [ ] Recognition events and terminal result/error are forwarded to the callback.
- [ ] The managed microphone session is stopped after a result, error, or cancel.

---

### 7. **Full Session Test (All Flows)**

**Manual device scenario with bounded log inspection:**

```powershell
adb logcat -c

# Perform the following manually:
# 1. Wait for the assistant's idle/listening state to settle
# 2. Say "Hey UNIS" (wake detection)
# 3. Wait for overlay (UI ready)
# 4. Say "open YouTube" (command recognition)
# 5. Wait 5s (command execution)
# 6. Trigger incoming call (call handling)
# 7. Say "answer" (call decision)
# 8. Wait 5s (call active)
# 9. End call (cleanup)

# Inspect only the log buffer captured so far; this command exits:
$logFile = ".\full_session_$(Get-Date -Format yyyyMMdd_HHmmss).log"
adb logcat -d -v time | Select-String -Pattern 'UNIS/MIC|UNIS/VOICE' |
    Set-Content $logFile
Get-Content $logFile
```

Generation values are runtime counters and log volume varies by device and
scenario. Verify that mode changes and session cleanup are sequential; do not
expect fixed generation numbers or a fixed log-entry count.

---

### 8. **Error Case Testing**

#### 8a. **Reject Command When Call Active**

```powershell
adb logcat -c
# During active call, try to trigger command listening
adb logcat -d -v time | Select-String -Pattern 'command start rejected|CALL_LISTENING'
```

The manager logs `UNIS/MIC: command start rejected - CALL_LISTENING active` when it rejects the request.

#### 8b. **Permission Denied**

```powershell
adb shell pm revoke com.unis.assistant android.permission.RECORD_AUDIO
adb logcat -c
# Try to start listening
adb logcat -d -v time | Select-String -Pattern 'RECORD_AUDIO denied|start failed'

# Restore permission
adb shell pm grant com.unis.assistant android.permission.RECORD_AUDIO
```

The microphone manager logs a start failure when the permission is missing.
Restore permission after the test, or re-enable it in Android Settings if the
device does not allow shell grant for this app.

---

## Performance Metrics

### Measure Build Performance

```powershell
$start = Get-Date
.\gradlew.bat clean assembleDebug
if ($LASTEXITCODE -ne 0) { throw "Gradle build failed with exit code $LASTEXITCODE." }
$elapsed = (Get-Date) - $start
Write-Host "Build took: $($elapsed.TotalSeconds) seconds"
```

Build time depends on the machine, Gradle cache, and dependency availability.

### APK Size

```powershell
Get-Item app/build/outputs/apk/debug/app-debug.apk | Select-Object @{
    Name="Size (MB)"; 
    Expression={[math]::Round($_.Length/1MB, 2)}
}
```

APK size depends on the current build and included assets; use the command output as the measurement.

---

## Validation Checklist

### Code-Level Checks
- [ ] `MicrophoneManager` owns active speech-recognition sessions and tracks their generation.
- [ ] `MainActivity` routes command listening through `MicrophoneManager`.
- [ ] `UnisRecognitionService` delegates to `MicrophoneManager` and forwards recognition callbacks.
- [ ] `BackgroundListenService` remains a compatibility service and captures no audio.
- [ ] Relevant microphone state transitions and failures are available under `UNIS/MIC` / `UNIS/VOICE` tags.

### Functional Tests
- [ ] Wake detection works when listening enabled
- [ ] Wake listener stops when incoming call arrives
- [ ] Command recognition works through overlay
- [ ] System recognition service delegates properly
- [ ] Incoming call announcements work without audio conflicts
- [ ] No dual microphone errors in logs
- [ ] APK installs and runs without crashes
- [ ] Logcat shows clean state transitions

### Log-Based Verification

```powershell
# Count matching entries in the current log buffer; this command exits.
adb logcat -d | Select-String -Pattern 'UNIS/MIC' | Measure-Object |
    Select-Object -ExpandProperty Count

# Should be > 0 when app is active
```

---

## Troubleshooting

### Issue: "Cannot find symbol: recognizer" at Build Time
**Solution:** Check the compiler error location and distinguish active session
ownership from references used for platform model downloads.

```powershell
Select-String -Path .\app\src\main\java\com\unis\assistant\MainActivity.java `
    -Pattern 'recognizer|recognizerGeneration'
```

### Issue: "MicrophoneManager not initialized" at Runtime
**Solution:** Check the app/service startup logs;
`UnisForegroundService` initializes `MicrophoneManager`.

```powershell
adb logcat -d -v time | Select-String -Pattern 'UNIS/MIC: initialized'
```

### Issue: Microphone Still Active on Incoming Call
**Solution:** Inspect the active overlay/microphone state transitions during an
incoming call.

```powershell
adb logcat -d -v time | Select-String -Pattern 'UNIS/MIC|UNIS/VOICE|incoming|call'
```

`BackgroundListenService` is not the active wake listener; inspect the current
`OverlayService` and `MicrophoneManager` call/wake state handling instead.

### Issue: No UNIS/MIC Logs Appearing
**Solution:** Verify logging is enabled and the filter is correct.

```powershell
# Inspect the existing device log buffer
adb logcat -d -v time | Select-String -Pattern 'UNIS'

# If still nothing, check app is running
adb shell dumpsys package com.unis.assistant | Select-String -Pattern 'userId'
```

---

## Summary

`MicrophoneManager` is the centralized owner for active speech-recognition
sessions. Build/test results, APK size, and microphone log patterns depend on
the current source, device, and runtime scenario. Measure them using the
commands above rather than relying on fixed expected numbers or sample
timestamps.

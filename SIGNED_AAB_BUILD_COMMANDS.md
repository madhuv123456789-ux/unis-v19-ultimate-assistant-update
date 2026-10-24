# Signed AAB build and Play Console upload flow

Use PowerShell on Windows and set all release values in the current shell before running the build.

## 1) Set release environment variables

```powershell
$env:BACKEND_TOKEN = "REPLACE_WITH_REAL_BACKEND_TOKEN"
$env:UNIS_APP_CLIENT_TOKEN = "REPLACE_WITH_REAL_APP_CLIENT_TOKEN"
$env:UNIS_RELEASE_KEYSTORE = "C:/secure/path/to/unis-release.jks"
$env:UNIS_RELEASE_STORE_PASSWORD = "REPLACE_WITH_STORE_PASSWORD"
$env:UNIS_RELEASE_KEY_ALIAS = "unis-release"
$env:UNIS_RELEASE_KEY_PASSWORD = "REPLACE_WITH_KEY_PASSWORD"
```

If you prefer to let Gradle derive the app token from the backend token instead of passing `UNIS_APP_CLIENT_TOKEN`, you may use:

```powershell
$env:BACKEND_TOKEN = "REPLACE_WITH_REAL_BACKEND_TOKEN"
```

The app build script will derive the HMAC-based app client credential automatically when `UNIS_APP_CLIENT_TOKEN` is not set.

## 2) Clean and build signed release AAB

```powershell
Set-Location "C:/Users/veera/Downloads/UNIS_V19_0_4_ULTIMATE_ASSISTANT_UPDATE"
.\gradlew.bat clean
.\gradlew.bat bundleRelease
```

## 3) Output location

The generated Android App Bundle will be in:

```text
app/build/outputs/bundle/release/app-release.aab
```

## 4) Upload to Play Console

1. Open Google Play Console
2. Create or select the app
3. Go to Production > Create new release
4. Upload the AAB file from `app/build/outputs/bundle/release/app-release.aab`
5. Review the policy warnings and permissions
6. Publish only after the privacy policy and data safety form are finalized

## 5) Required release checks before upload

- signed keystore exists and is backed up securely
- `UNIS_APP_CLIENT_TOKEN` is real and not placeholder/example data
- `PUBLIC_BASE_URL` uses HTTPS and is the production host
- `CORS_ORIGINS` are production HTTPS origins only
- release permissions are minimized and justified
- privacy policy URL is live and accurate
- app listing screenshots and metadata are ready

## 6) Recommended final command order

```powershell
Set-Location "C:/Users/veera/Downloads/UNIS_V19_0_4_ULTIMATE_ASSISTANT_UPDATE"
$env:BACKEND_TOKEN = "REPLACE_WITH_REAL_BACKEND_TOKEN"
$env:UNIS_APP_CLIENT_TOKEN = "REPLACE_WITH_REAL_APP_CLIENT_TOKEN"
$env:UNIS_RELEASE_KEYSTORE = "C:/secure/path/to/unis-release.jks"
$env:UNIS_RELEASE_STORE_PASSWORD = "REPLACE_WITH_STORE_PASSWORD"
$env:UNIS_RELEASE_KEY_ALIAS = "unis-release"
$env:UNIS_RELEASE_KEY_PASSWORD = "REPLACE_WITH_KEY_PASSWORD"
.\gradlew.bat clean bundleRelease
```

This is the final build flow for Play Console upload.

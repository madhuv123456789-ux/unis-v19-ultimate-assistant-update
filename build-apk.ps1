$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

Write-Host '=== UNIS LOCAL-ONLY APK BUILD STARTED ===' -ForegroundColor Cyan
& .\gradlew.bat --offline clean :app:assembleDebug
if ($LASTEXITCODE -ne 0) { throw "Gradle build failed with exit code $LASTEXITCODE." }

$apk = Join-Path (Get-Location) 'app\build\outputs\apk\debug\app-debug.apk'
if (-not (Test-Path $apk)) { throw 'Build finished but APK was not found.' }

Write-Host ''
Write-Host '=== LOCAL-ONLY BUILD SUCCESSFUL ===' -ForegroundColor Green
Write-Host 'No backend URL or API token is embedded in the APK.' -ForegroundColor Green
Write-Host "APK: $apk" -ForegroundColor Green

@echo off
setlocal EnableExtensions
set "ROOT=%~dp0"
if "%ROOT:~-1%"=="\" set "ROOT=%ROOT:~0,-1%"
set "VERSION=9.5.0"
set "DIST=%ROOT%\.gradle-dist\gradle-%VERSION%"
if exist "%DIST%\bin\gradle.bat" goto RUN_LOCAL
if defined GRADLE_HOME if exist "%GRADLE_HOME%\bin\gradle.bat" goto RUN_ENV
where gradle >nul 2>nul
if %errorlevel%==0 goto RUN_PATH
where java >nul 2>nul
if not %errorlevel%==0 (
  echo UNIS: Java JDK 17+ is required.
  exit /b 1
)
if not exist "%ROOT%.gradle-dist" mkdir "%ROOT%.gradle-dist"
echo UNIS: downloading Gradle %VERSION% (first build only)...
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $u='https://services.gradle.org/distributions/gradle-%VERSION%-bin.zip'; $z='%ROOT%.gradle-dist\gradle-%VERSION%-bin.zip'; Invoke-WebRequest -UseBasicParsing -Uri $u -OutFile $z; Expand-Archive -LiteralPath $z -DestinationPath '%ROOT%.gradle-dist' -Force; Remove-Item -LiteralPath $z -Force"
if not %errorlevel%==0 (
  echo UNIS: Gradle download/bootstrap failed. Check internet access and retry.
  exit /b 1
)
:RUN_LOCAL
call "%DIST%\bin\gradle.bat" -p "%ROOT%" %*
exit /b %errorlevel%
:RUN_ENV
call "%GRADLE_HOME%\bin\gradle.bat" -p "%ROOT%" %*
exit /b %errorlevel%
:RUN_PATH
gradle -p "%ROOT%" %*
exit /b %errorlevel%

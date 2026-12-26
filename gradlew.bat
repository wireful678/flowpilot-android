@echo off
setlocal
set "GRADLE_VERSION=8.7"
set "GRADLE_HOME=%USERPROFILE%\.gradle\wrapper\dists\gradle-%GRADLE_VERSION%-bin\automation-bootstrap"
set "GRADLE_EXE=%GRADLE_HOME%\gradle-%GRADLE_VERSION%\bin\gradle.bat"
if not exist "%GRADLE_EXE%" (
  set "ZIP=%TEMP%\gradle-%GRADLE_VERSION%-bin.zip"
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $p='%USERPROFILE%\.gradle\wrapper\dists\gradle-%GRADLE_VERSION%-bin\automation-bootstrap'; New-Item -ItemType Directory -Force -Path $p | Out-Null; Invoke-WebRequest 'https://services.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip' -OutFile '%TEMP%\gradle-%GRADLE_VERSION%-bin.zip'; Expand-Archive -Force '%TEMP%\gradle-%GRADLE_VERSION%-bin.zip' -DestinationPath $p"
  if errorlevel 1 exit /b 1
)
call "%GRADLE_EXE%" %*

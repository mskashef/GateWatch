@echo off
setlocal

if exist "%LOCALAPPDATA%\ytdl-toolchain\jdk-17\bin\java.exe" (
    set "JAVA_HOME=%LOCALAPPDATA%\ytdl-toolchain\jdk-17"
)
if exist "%LOCALAPPDATA%\Android\Sdk" (
    set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
    set "ANDROID_SDK_ROOT=%ANDROID_HOME%"
)
if defined JAVA_HOME (
    set "PATH=%JAVA_HOME%\bin;%PATH%"
)

cd /d "%~dp0"
call gradlew.bat assembleRelease %*
if errorlevel 1 (
    echo.
    echo Build failed!
    exit /b 1
)

echo.
echo APK built successfully:
echo %~dp0app\build\outputs\apk\release\app-release.apk
endlocal

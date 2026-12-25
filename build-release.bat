@echo off
setlocal

REM Configure JAVA_HOME / ANDROID_HOME via environment variables (or local.properties)
if defined JAVA_HOME set "PATH=%JAVA_HOME%\bin;%PATH%"

cd /d "%~dp0"
echo ============================================================
echo   QuarkBox Android Native (Compose + Media3) Release Build
echo ============================================================

if exist "gradlew.bat" (
    call gradlew.bat assembleRelease --no-daemon
) else (
    where gradle >nul 2>&1
    if errorlevel 1 (
        echo [ERROR] Neither gradlew.bat nor gradle in PATH was found.
        echo         Please install Gradle 8.10+ or open android-native in Android Studio.
        exit /b 1
    )
    call gradle assembleRelease --no-daemon
)

if errorlevel 1 (
    echo [ERROR] Build failed!
    exit /b 1
)

if not exist "..\release" mkdir "..\release"
if exist "app\build\outputs\apk\release\app-release.apk" (
    copy /y "app\build\outputs\apk\release\app-release.apk" "..\release\Qplayer-v1.0.0-74.apk" >nul
    echo.
    echo Built signed APK: ..\release\Qplayer-v1.0.0-74.apk
) else if exist "app\build\outputs\apk\release\app-release-unsigned.apk" (
    copy /y "app\build\outputs\apk\release\app-release-unsigned.apk" "..\release\Qplayer-v1.0.0-74-unsigned.apk" >nul
    echo.
    echo Built unsigned APK: ..\release\Qplayer-v1.0.0-74-unsigned.apk
    echo Tip: Copy keystore.properties.example to keystore.properties to produce a signed release APK.
)
endlocal

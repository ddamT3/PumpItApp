@echo off
setlocal EnableExtensions
pushd "%~dp0" || exit /b 1

set "VARIANT=release"
set "PACKAGE=com.example.tandemapp.st"
if not "%~1"=="" if /I not "%~1"=="-release" goto :usage

set "VERSION="
for /f "tokens=4" %%V in ('findstr /C:"val release_versionName" "app\build.gradle.kts"') do set "VERSION=%%~V"
if not defined VERSION goto :error
set "APK=app\build\outputs\apk\%VARIANT%\PumpItApp-v%VERSION%.apk"
if not exist "%APK%" (
    echo ERROR: APK non trovato: %APK%
    goto :error
)

if not defined ANDROID_HOME set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
if not exist "%ADB%" (
    echo ERROR: ADB non trovato.
    goto :error
)

"%ADB%" devices
if errorlevel 1 goto :error
"%ADB%" get-state
if errorlevel 1 (
    echo ERROR: collegare un solo dispositivo Android autorizzato.
    goto :error
)

echo Installazione %VARIANT% %VERSION%: %APK%
"%ADB%" install -r "%APK%"
if errorlevel 1 goto :error

echo Versione installata:
"%ADB%" shell dumpsys package %PACKAGE% | findstr /C:"versionName=" /C:"versionCode="
if errorlevel 1 goto :error
"%ADB%" shell am start -n %PACKAGE%/.MainActivity
if errorlevel 1 goto :error
echo INSTALL SUCCESSFUL
popd
exit /b 0

:usage
echo Uso: installAPK.bat
:error
echo INSTALL FAILED
popd
exit /b 1

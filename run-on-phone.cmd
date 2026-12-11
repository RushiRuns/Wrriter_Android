@echo off
rem Double-click this file to build Wrriter and open it on your phone.
setlocal
cd /d "%~dp0"

set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if exist "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
rem Avoids Gradle's "Unable to establish loopback connection" error.
set "JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=C:/Users/Public"

"%ADB%" start-server >nul 2>&1
"%ADB%" get-state >nul 2>&1
if errorlevel 1 (
    echo Could not find your phone.
    echo Connect it with a USB cable, unlock it, and allow USB debugging if it asks.
    echo Only one phone or emulator can be connected at a time.
    goto end
)

echo Building and installing. This can take a minute...
call ".\gradlew.bat" installDebug --console=plain -q
if errorlevel 1 (
    echo.
    echo That did not work. Copy the error above and send it to Claude.
    goto end
)

"%ADB%" shell am start -n com.rushi.wrriter/.MainActivity >nul
echo Done. Wrriter is open on your phone.

:end
echo.
if /i not "%~1"=="nopause" pause

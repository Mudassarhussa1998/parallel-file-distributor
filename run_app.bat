@echo off
cd /d "%~dp0"

REM Starts the COMBINED app: one window with both a Receive tab and a Send tab.
REM Run this on every PC. Open the Receive tab and click Start Listening, then
REM use the Send tab to send files to other PCs.

where java >nul 2>&1
if errorlevel 1 (
    echo Java not found. Install a JDK and add java to PATH.
    exit /b 1
)

if not exist out (
    echo App is not built yet. Building first...
    call build.bat
    if errorlevel 1 exit /b 1
)

java -cp out com.pdc.filedist.app.MainUI

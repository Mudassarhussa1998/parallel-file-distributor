@echo off
cd /d "%~dp0"

REM Compiles every .java file under src\ into the out\ folder.
where javac >nul 2>&1
if errorlevel 1 (
    echo JDK not found. Install a JDK and add javac to PATH.
    exit /b 1
)

if not exist out mkdir out
type nul > sources.txt
for /f "delims=" %%F in ('dir /s /b src\*.java') do >>sources.txt echo "%%~fF"
javac -d out @sources.txt
if errorlevel 1 (
    echo.
    echo BUILD FAILED - see the errors above.
    del sources.txt
    exit /b 1
) else (
    echo.
    echo Build complete. Now run: run_app.bat
)
del sources.txt
exit /b 0

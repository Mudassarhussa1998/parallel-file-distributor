@echo off
REM Compiles every .java file under src\ into the out\ folder.
if not exist out mkdir out
dir /s /b src\*.java > sources.txt
javac -d out @sources.txt
if errorlevel 1 (
    echo.
    echo BUILD FAILED - see the errors above.
) else (
    echo.
    echo Build complete. Now run:  run_receiver.bat  and  run_sender.bat
)
del sources.txt

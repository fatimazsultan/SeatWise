@echo off
setlocal
title SeatWise web UI
cd /d "%~dp0"

if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Java\jdk-21"
set "MVN=mvn"
where mvn >nul 2>nul || set "MVN=%USERPROFILE%\tools\apache-maven-3.9.9\bin\mvn.cmd"

if not exist "target\seatwise.jar" (
    echo Jar not found, building the project first ^(takes a minute^)...
    call "%MVN%" -B -ntp -q clean package -DskipTests
    if errorlevel 1 (
        echo.
        echo BUILD FAILED. See the messages above.
        pause
        exit /b 1
    )
)

echo Starting SeatWise web UI on http://localhost:8080 ^(your browser opens by itself; press Ctrl+C here to stop^)
"%JAVA_HOME%\bin\java.exe" -jar "target\seatwise.jar" --web --port 8080
echo.
pause

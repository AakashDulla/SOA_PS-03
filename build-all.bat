@echo off
title CinePass - Build All Services
echo =========================================================================
echo   Building all CinePass microservices (requires JDK 21 + Maven on PATH)
echo =========================================================================
where mvn >nul 2>nul
if errorlevel 1 (
    echo ERROR: Maven ^(mvn^) was not found on PATH. Install Maven 3.9+ and JDK 21, then retry.
    pause
    exit /b 1
)
cd /d "%~dp0"
call mvn clean package
if errorlevel 1 (
    echo.
    echo BUILD FAILED - see the messages above.
    pause
    exit /b 1
)
echo.
echo BUILD SUCCESS - JARs are in each module's target folder. Now run run-all-services.bat
pause

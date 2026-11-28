@echo off
title CinePass Replica Launcher (Load Balancing Demo)
echo =========================================================================
echo   Starting SECOND replicas of User, Movie, Show and Booking services
echo   Run AFTER run-all-services.bat (Eureka and the gateway must be up).
echo =========================================================================
echo.
echo Each replica registers in Eureka under the same service name, so the
echo API gateway (:8080) round-robins requests between the two instances.
echo Look for the X-Served-By response header to see which replica answered.
echo.

echo [R1] User Service replica (:8091)...
start "CinePass Replica - User Service (:8091)" java -jar "%~dp0cinepass-user-service\target\cinepass-user-service-1.0.0.jar" --server.port=8091
timeout /t 5 /nobreak >nul

echo [R2] Movie Service replica (:8092)...
start "CinePass Replica - Movie Service (:8092)" java -jar "%~dp0cinepass-movie-service\target\cinepass-movie-service-1.0.0.jar" --server.port=8092
timeout /t 5 /nobreak >nul

echo [R3] Show Service replica (:8093)...
start "CinePass Replica - Show Service (:8093)" java -jar "%~dp0cinepass-show-service\target\cinepass-show-service-1.0.0.jar" --server.port=8093
timeout /t 5 /nobreak >nul

echo [R4] Booking Service replica (:8094)...
start "CinePass Replica - Booking Service (:8094)" java -jar "%~dp0cinepass-booking-service\target\cinepass-booking-service-1.0.0.jar" --server.port=8094
timeout /t 12 /nobreak >nul

echo.
echo Replicas started. Check the Eureka dashboard (http://localhost:8761):
echo each service should now show 2 instances (UP).
echo.
pause

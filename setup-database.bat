@echo off
rem Creates the 4 CinePass databases (tables are created automatically by the services on first start).
set PGPASSWORD=postgresql
set PSQL=psql
where psql >nul 2>nul
if errorlevel 1 set PSQL="C:\Program Files\PostgreSQL\17\bin\psql.exe"
%PSQL% -U postgres -c "CREATE DATABASE cinepass_user_db;"
%PSQL% -U postgres -c "CREATE DATABASE cinepass_movie_db;"
%PSQL% -U postgres -c "CREATE DATABASE cinepass_show_db;"
%PSQL% -U postgres -c "CREATE DATABASE cinepass_booking_db;"
echo.
echo Done. ("already exists" messages are harmless.)
pause

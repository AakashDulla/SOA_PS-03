# CinePass Replica Launcher (Load Balancing Demo)
# Starts SECOND instances of User, Movie, Show and Booking services.
# Run AFTER run-all-services.ps1 (Eureka and the gateway must be up).

$rootPath = $PSScriptRoot

Write-Host "=========================================================================" -ForegroundColor Cyan
Write-Host "  Starting SECOND replicas of User, Movie, Show and Booking services" -ForegroundColor Cyan
Write-Host "=========================================================================" -ForegroundColor Cyan
Write-Host "Each replica registers in Eureka under the same service name, so the"
Write-Host "API gateway (:8080) round-robins requests between the two instances."
Write-Host "Look for the X-Served-By response header to see which replica answered."
Write-Host ""

$replicas = @(
    @{ Name = "User Service";    Module = "cinepass-user-service";    Port = 8091 },
    @{ Name = "Movie Service";   Module = "cinepass-movie-service";   Port = 8092 },
    @{ Name = "Show Service";    Module = "cinepass-show-service";    Port = 8093 },
    @{ Name = "Booking Service"; Module = "cinepass-booking-service"; Port = 8094 }
)

foreach ($r in $replicas) {
    $jar = "$rootPath\$($r.Module)\target\$($r.Module)-1.0.0.jar"
    if (-not (Test-Path $jar)) {
        Write-Host "Missing $jar - run build-all.bat first." -ForegroundColor Red
        exit 1
    }
    Write-Host "[Replica] $($r.Name) (Port $($r.Port))..." -ForegroundColor Green
    Start-Process java -ArgumentList "-jar `"$jar`" --server.port=$($r.Port)" -WindowStyle Normal
    Start-Sleep -Seconds 5
}

Start-Sleep -Seconds 12

Write-Host ""
Write-Host "Replicas started. Each service should now show 2 instances (UP) at http://localhost:8761" -ForegroundColor Yellow

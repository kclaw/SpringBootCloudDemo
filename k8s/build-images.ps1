$ErrorActionPreference = "Stop"

$services = [ordered]@{
    "eureka-server"      = 8761
    "api-gateway"        = 8080
    "user-service"       = 8081
    "order-service"      = 8083
    "notification-service" = 8084
    "delivery-service"     = 8085
}

$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot
try {
    foreach ($service in $services.Keys) {
        $port = $services[$service]
        Write-Host "Building springbootcloud/${service}:latest ..." -ForegroundColor Cyan
        docker build `
            -f k8s/Dockerfile `
            --build-arg "MODULE=$service" `
            --build-arg "PORT=$port" `
            -t "springbootcloud/${service}:latest" `
            .
        if ($LASTEXITCODE -ne 0) {
            throw "Docker build failed for $service"
        }
    }

    Write-Host "Building springbootcloud/frontend:latest ..." -ForegroundColor Cyan
    docker build -f frontend/Dockerfile -t "springbootcloud/frontend:latest" .
    if ($LASTEXITCODE -ne 0) {
        throw "Docker build failed for frontend"
    }

    Write-Host "All images built." -ForegroundColor Green
}
finally {
    Pop-Location
}

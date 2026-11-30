# 本地开发：同时启动 Spring Boot（8080）与 Vite（5173）
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
Push-Location $root
try {
    if (-not (Test-Path "backend/config/application-local.yml")) {
        Write-Warning "缺少 backend/config/application-local.yml；请参考 application-local.yml.example 填入数据库密码。"
    }
    $backend = Start-Process -FilePath "mvn" -ArgumentList "-f", "backend/pom.xml", "spring-boot:run" -PassThru -NoNewWindow
    $frontend = Start-Process -FilePath "npm" -ArgumentList "--prefix", "frontend", "run", "dev" -PassThru -NoNewWindow
    Write-Host "后端 http://127.0.0.1:8080  前端 http://localhost:5173  (Ctrl+C 结束)" -ForegroundColor Cyan
    Wait-Process -Id $backend.Id, $frontend.Id
}
finally {
    Pop-Location
}

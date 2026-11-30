# 启动构建好的单 JAR（生产 profile）
param(
    [string]$Jar = "backend/target/pixroom.jar",
    [int]$Port = 8080
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Push-Location $root
try {
    $full = if ([System.IO.Path]::IsPathRooted($Jar)) { $Jar } else { Join-Path $root $Jar }
    if (-not (Test-Path $full)) {
        throw "找不到 $full，请先运行 ./build.ps1"
    }
    if (-not $env:JWT_SECRET) {
        Write-Warning "未设置 JWT_SECRET；prod profile 会拒绝启动。请先设置至少 32 字节的 JWT_SECRET。"
    }
    Write-Host "启动 PixRoom：http://127.0.0.1:$Port" -ForegroundColor Cyan
    java -jar $full --server.port=$Port --spring.profiles.active=prod
}
finally {
    Pop-Location
}

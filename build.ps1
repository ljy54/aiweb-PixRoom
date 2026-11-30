# PixRoom 一键构建：前端检查/测试/打包 -> 后端打包 -> 校验 JAR 内资源
# 任何一步失败立即停止，不生成半成品 JAR。
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path

function Invoke-BuildStep {
    param([string]$Program, [string[]]$Arguments)
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$Program 执行失败（退出码 $LASTEXITCODE）"
    }
}

Push-Location $root
try {
    Write-Host "[1/6] 安装前端依赖 (npm ci)" -ForegroundColor Cyan
    Invoke-BuildStep npm.cmd @('--prefix', 'frontend', 'ci')

    Write-Host "[2/6] 前端类型检查 (vue-tsc)" -ForegroundColor Cyan
    Invoke-BuildStep npm.cmd @('--prefix', 'frontend', 'run', 'check')

    Write-Host "[3/6] 前端单元测试 (vitest)" -ForegroundColor Cyan
    Invoke-BuildStep npm.cmd @('--prefix', 'frontend', 'run', 'test:unit', '--', '--run')

    Write-Host "[4/6] 前端生产构建 (vite build)" -ForegroundColor Cyan
    Invoke-BuildStep npm.cmd @('--prefix', 'frontend', 'run', 'build')

    Write-Host "[5/6] 后端测试与打包 (mvn clean verify)" -ForegroundColor Cyan
    Invoke-BuildStep mvn.cmd @('-f', 'backend/pom.xml', 'clean', 'verify')

    Write-Host "[6/6] 校验 JAR 内 SPA 资源" -ForegroundColor Cyan
    Invoke-BuildStep python @('scripts/verify_artifacts.py')

    $jar = Get-Item "backend/target/pixroom.jar"
    Write-Host ("构建完成：{0}（{1:N1} MB）" -f $jar.FullName, ($jar.Length / 1MB)) -ForegroundColor Green
}
finally {
    Pop-Location
}

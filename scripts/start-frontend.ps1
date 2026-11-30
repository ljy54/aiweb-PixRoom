# 独立后台启动开发前端，避免临时终端结束后页面断连。
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
if (Get-NetTCPConnection -LocalPort 5173 -State Listen -ErrorAction SilentlyContinue) {
    Write-Host '5173 已有服务运行：http://127.0.0.1:5173'
    exit 0
}
$nodeExe = (Get-Command node.exe).Source
New-Item -ItemType Directory -Force -Path (Join-Path $root 'data') | Out-Null
Start-Process -FilePath $nodeExe -ArgumentList 'node_modules/vite/bin/vite.js','--host','127.0.0.1','--port','5173','--strictPort' -WorkingDirectory (Join-Path $root 'frontend') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $root 'data/frontend-dev.log') -RedirectStandardError (Join-Path $root 'data/frontend-dev-error.log')
Write-Host '前端已后台启动：http://127.0.0.1:5173'

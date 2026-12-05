$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location "$Root\frontend"
npm.cmd install
npm.cmd run build
$Destination = "$Root\backend\src\main\resources\public"
if (Test-Path $Destination) { Remove-Item "$Destination\*" -Recurse -Force }
Copy-Item ".\dist\*" $Destination -Recurse -Force
Write-Host "Integrated UI rebuilt successfully." -ForegroundColor Green

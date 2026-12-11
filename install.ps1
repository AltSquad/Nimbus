$ErrorActionPreference = "Stop"

$Repo = "AltSquad/Nimbus"
$Asset = "nimbus-windows-x86_64.exe"
$InstallDir = if ($env:NIMBUS_INSTALL_DIR) { $env:NIMBUS_INSTALL_DIR } else { Join-Path $env:LOCALAPPDATA "Nimbus" }
$Target = Join-Path $InstallDir "nimbus.exe"
$Url = "https://github.com/$Repo/releases/latest/download/$Asset"

New-Item -ItemType Directory -Force -Path $InstallDir | Out-Null
Write-Host "Downloading $Asset from $Repo..." -ForegroundColor Cyan
Invoke-WebRequest -Uri $Url -OutFile $Target -UseBasicParsing

$UserPath = [Environment]::GetEnvironmentVariable("Path", "User")
if (-not $UserPath) { $UserPath = "" }
$Parts = $UserPath -split ";" | Where-Object { $_ -ne "" }
if ($Parts -notcontains $InstallDir) {
    $NewPath = ($Parts + $InstallDir) -join ";"
    [Environment]::SetEnvironmentVariable("Path", $NewPath, "User")
    $env:Path = "$InstallDir;$env:Path"
    Write-Host "Added $InstallDir to User PATH" -ForegroundColor Green
}

& $Target init | Out-Null
Write-Host "Installed Nimbus to $Target" -ForegroundColor Green
Write-Host "Next steps:" -ForegroundColor Cyan
Write-Host "  nimbus login gemini YOUR_API_KEY --default"
Write-Host "  nimbus"

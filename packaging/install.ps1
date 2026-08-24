<#
    Installs PrivaMesh for the current user.

    Per-user on purpose: it needs no administrator, touches nothing outside the
    user's own profile, and can be undone by the same user who installed it. A
    messenger has no business asking for machine-wide rights.

    What it does:
      - copies the app to %LOCALAPPDATA%\Programs\PrivaMesh
      - makes Start menu and Desktop shortcuts, with the app icon
      - registers an entry in Settings > Apps so it can be uninstalled normally
#>

[CmdletBinding()]
param(
    [switch]$NoDesktopShortcut,
    [switch]$Quiet
)

$ErrorActionPreference = 'Stop'

$appName    = 'PrivaMesh'
$version    = '@@VERSION@@'
$source     = $PSScriptRoot
$target     = Join-Path $env:LOCALAPPDATA "Programs\$appName"
$startMenu  = Join-Path $env:APPDATA 'Microsoft\Windows\Start Menu\Programs'
$registry   = "HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\$appName"

function Say([string]$text) { if (-not $Quiet) { Write-Host $text } }

if ($source -eq $target) { throw "Run this from the unpacked folder, not from inside the install." }

# An upgrade over a running copy silently leaves the old one running and the new
# one half-written.
$running = Get-Process -Name $appName -ErrorAction SilentlyContinue
if ($running) {
    throw "PrivaMesh is running. Close it and run this again."
}

Say "Installing $appName $version for $env:USERNAME"

if (Test-Path $target) {
    Say "Removing the previous version"
    # The account lives in %APPDATA%\PrivaMesh, NOT here, so replacing the program
    # folder never touches anyone's messages or keys.
    Remove-Item -Path $target -Recurse -Force
}

New-Item -ItemType Directory -Path $target -Force | Out-Null

Say "Copying files"
Get-ChildItem -Path $source -Exclude 'Install.cmd', 'install.ps1' | Copy-Item -Destination $target -Recurse -Force

$exe = Join-Path $target "$appName.exe"
if (-not (Test-Path $exe)) {
    # A build made without launch4j ships .bat launchers instead.
    $exe = Join-Path $target "$appName.bat"
}
$icon = Join-Path $target "$appName.ico"

function New-Shortcut([string]$path) {
    $shell = New-Object -ComObject WScript.Shell
    $link = $shell.CreateShortcut($path)
    $link.TargetPath = $exe
    $link.WorkingDirectory = $target
    $link.IconLocation = "$icon,0"
    $link.Description = 'Private messenger. No servers, no phone number.'
    $link.Save()
}

Say "Creating shortcuts"
New-Shortcut (Join-Path $startMenu "$appName.lnk")
if (-not $NoDesktopShortcut) {
    New-Shortcut (Join-Path ([Environment]::GetFolderPath('Desktop')) "$appName.lnk")
}

Say "Registering for uninstall"
$size = [math]::Round(((Get-ChildItem $target -Recurse | Measure-Object Length -Sum).Sum / 1KB))
New-Item -Path $registry -Force | Out-Null
Set-ItemProperty -Path $registry -Name DisplayName     -Value $appName
Set-ItemProperty -Path $registry -Name DisplayVersion  -Value $version
Set-ItemProperty -Path $registry -Name Publisher       -Value 'PrivaMesh'
Set-ItemProperty -Path $registry -Name DisplayIcon     -Value $icon
Set-ItemProperty -Path $registry -Name InstallLocation -Value $target
Set-ItemProperty -Path $registry -Name EstimatedSize   -Value $size -Type DWord
Set-ItemProperty -Path $registry -Name NoModify        -Value 1 -Type DWord
Set-ItemProperty -Path $registry -Name NoRepair        -Value 1 -Type DWord
Set-ItemProperty -Path $registry -Name UninstallString `
    -Value "powershell -ExecutionPolicy Bypass -File `"$target\uninstall.ps1`""

Say ""
Say "Installed to $target"
Say "Checking this machine can run it..."

$check = Join-Path $target "$appName-self-check.exe"
if (Test-Path $check) {
    & $check
    if ($LASTEXITCODE -ne 0) {
        Write-Warning "The self-check reported a problem. The app is installed, but read the lines above before creating an account."
    }
}

Say ""
Say "Done. PrivaMesh is in your Start menu."

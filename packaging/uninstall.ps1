<#
    Removes PrivaMesh for the current user.

    Deliberately does NOT touch %APPDATA%\PrivaMesh, which holds the account: the
    keys, the conversations, and the passcode. Reinstalling then finds everything
    where it was. Removing that folder destroys the account, and only the person
    who owns it should ever make that decision - see the note printed at the end.
#>

[CmdletBinding()]
param([switch]$Quiet)

$ErrorActionPreference = 'Stop'

$appName   = 'PrivaMesh'
$target    = Join-Path $env:LOCALAPPDATA "Programs\$appName"
$startMenu = Join-Path $env:APPDATA "Microsoft\Windows\Start Menu\Programs\$appName.lnk"
$desktop   = Join-Path ([Environment]::GetFolderPath('Desktop')) "$appName.lnk"
$registry  = "HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\$appName"
$data      = Join-Path $env:APPDATA $appName

function Say([string]$text) { if (-not $Quiet) { Write-Host $text } }

$running = Get-Process -Name $appName -ErrorAction SilentlyContinue
if ($running) { throw "PrivaMesh is running. Close it and run this again." }

Say "Removing $appName"

foreach ($shortcut in @($startMenu, $desktop)) {
    if (Test-Path $shortcut) { Remove-Item $shortcut -Force }
}
if (Test-Path $registry) { Remove-Item $registry -Recurse -Force }

if (Test-Path $target) {
    # The uninstaller is inside the folder it is deleting, so the last step is
    # handed to a detached process that outlives this one.
    Start-Process -WindowStyle Hidden powershell -ArgumentList @(
        '-NoProfile', '-Command',
        "Start-Sleep -Seconds 2; Remove-Item -LiteralPath '$target' -Recurse -Force -ErrorAction SilentlyContinue"
    )
}

Say ""
Say "PrivaMesh has been removed."
Say ""
Say "Your account is still on this machine, at:"
Say "  $data"
Say ""
Say "That folder holds your keys and your conversations, sealed to this Windows"
Say "account. Reinstalling picks up where you left off. Delete it only if you mean"
Say "to destroy the account: your recovery phrase is the only way back."

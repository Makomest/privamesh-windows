<#
    Installs PrivaMesh for the current user.

    Per-user on purpose: it needs no administrator, touches nothing outside the
    user's own profile, and can be undone by the same user who installed it. A
    messenger has no business asking for machine-wide rights.

    Run it by double-clicking Install.cmd. Everything below can also be driven
    from a command line, which is what a managed rollout would do:

        powershell -ExecutionPolicy Bypass -File install.ps1 `
            -InstallDir "D:\Apps\PrivaMesh" -NoDesktopShortcut -Quiet
#>

[CmdletBinding()]
param(
    # Where to install. Prompted for when not given and not running -Quiet.
    [string]$InstallDir,

    [switch]$NoDesktopShortcut,
    [switch]$NoStartMenuShortcut,
    [switch]$Quiet
)

$ErrorActionPreference = 'Stop'

$appName  = 'PrivaMesh'
$version  = '@@VERSION@@'
$source   = $PSScriptRoot
$registry = "HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\$appName"
$defaultDir = Join-Path $env:LOCALAPPDATA "Programs\$appName"

function Say([string]$text) { if (-not $Quiet) { Write-Host $text } }

function Ask-Yes([string]$question, [bool]$default = $true) {
    if ($Quiet) { return $default }
    $suffix = if ($default) { '[Y/n]' } else { '[y/N]' }
    $answer = Read-Host "$question $suffix"
    if ([string]::IsNullOrWhiteSpace($answer)) { return $default }
    return $answer.Trim().ToLower().StartsWith('y')
}

<#
    Ask for a folder with the ordinary Windows picker.

    Falls back to typing a path if the dialog cannot be shown, which happens on
    Server Core and in some remote sessions. Never fails the install over it.
#>
function Choose-Folder([string]$startAt) {
    try {
        Add-Type -AssemblyName System.Windows.Forms -ErrorAction Stop
        $dialog = New-Object System.Windows.Forms.FolderBrowserDialog
        $dialog.Description = "Choose where to install $appName"
        $dialog.SelectedPath = $startAt
        $dialog.ShowNewFolderButton = $true
        if ($dialog.ShowDialog() -eq [System.Windows.Forms.DialogResult]::OK) {
            return $dialog.SelectedPath
        }
        return $null
    } catch {
        $typed = Read-Host "Install folder (Enter for $startAt)"
        if ([string]::IsNullOrWhiteSpace($typed)) { return $startAt }
        return $typed
    }
}

if (-not $InstallDir) {
    if ($Quiet) {
        $InstallDir = $defaultDir
    } else {
        Say ""
        Say "PrivaMesh $version"
        Say "Default location: $defaultDir"
        if (Ask-Yes "Install there?") {
            $InstallDir = $defaultDir
        } else {
            $picked = Choose-Folder $defaultDir
            # A picked folder is usually a parent like D:\Apps, so the app still
            # gets its own directory rather than scattering a runtime into it.
            if (-not $picked) {
                $InstallDir = $defaultDir
            } elseif ((Split-Path $picked -Leaf) -eq $appName) {
                $InstallDir = $picked
            } else {
                $InstallDir = Join-Path $picked $appName
            }
        }
    }
}

$target = $InstallDir

if ($source -eq $target) { throw "Run this from the unpacked folder, not from inside the install." }

# An upgrade over a running copy silently leaves the old one running and the new
# one half-written.
if (Get-Process -Name $appName -ErrorAction SilentlyContinue) {
    throw "PrivaMesh is running. Close it and run this again."
}

Say ""
Say "Installing $appName $version for $env:USERNAME"
Say "  to $target"

if (Test-Path $target) {
    Say "Removing the previous version"
    # The account lives in %APPDATA%\PrivaMesh, NOT here, so replacing the program
    # folder never touches anyone's messages or keys.
    Remove-Item -Path $target -Recurse -Force
}

New-Item -ItemType Directory -Path $target -Force | Out-Null

Say "Copying files"
Get-ChildItem -Path $source -Exclude 'Install.cmd', 'install.ps1' | Copy-Item -Destination $target -Recurse -Force

<#
    Strip the "downloaded from the internet" mark.

    Windows tags every file that came out of a downloaded zip, and then warns
    about each one as it runs. The files are already on the machine and the user
    has already chosen to install them; leaving the tag on means a security
    prompt for a decision that was made two steps ago, which is how people learn
    to click through security prompts.
#>
Get-ChildItem -Path $target -Recurse -File | ForEach-Object {
    try { Unblock-File -Path $_.FullName -ErrorAction Stop } catch { }
}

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
    return (Test-Path $path)
}

$startMenuDir = Join-Path $env:APPDATA 'Microsoft\Windows\Start Menu\Programs'
$desktopDir = [Environment]::GetFolderPath('Desktop')

$wantsStartMenu = -not $NoStartMenuShortcut
$wantsDesktop = -not $NoDesktopShortcut
if (-not $Quiet -and -not $NoDesktopShortcut) {
    $wantsDesktop = Ask-Yes "Put a shortcut on the Desktop?"
}

if ($wantsStartMenu) {
    $path = Join-Path $startMenuDir "$appName.lnk"
    if (New-Shortcut $path) { Say "Start menu shortcut created" }
    else { Write-Warning "Could not create the Start menu shortcut" }
}
if ($wantsDesktop) {
    $path = Join-Path $desktopDir "$appName.lnk"
    if (New-Shortcut $path) { Say "Desktop shortcut created: $path" }
    else { Write-Warning "Could not create the Desktop shortcut at $path" }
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

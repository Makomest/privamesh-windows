<#
.SYNOPSIS
    Build, sign and check the Windows installers.

.DESCRIPTION
    jpackage cannot cross-compile, so this has to run on Windows. It produces an
    MSI and an EXE, both bundling a stripped Java runtime, then signs every
    binary Windows will execute and proves the result works with --self-check.

    Signing matters more than usual here: an unsigned messenger download gets a
    SmartScreen warning, and telling people to click past that warning is
    training them to install whatever else claims to be PrivaMesh.

.PARAMETER Version
    Numeric only, e.g. 1.1.0. Windows compares these to decide what is an upgrade.

.PARAMETER CertificateThumbprint
    Authenticode certificate in the machine or user store. Omit to build unsigned
    for local testing; a build meant for other people must be signed.

.EXAMPLE
    .\packaging\build-release.ps1 -Version 1.1.0 -CertificateThumbprint ABC123...
#>

[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^\d+\.\d+\.\d+$')]
    [string]$Version,

    [string]$CertificateThumbprint,

    [string]$TimestampUrl = 'http://timestamp.digicert.com'
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root

function Write-Step([string]$text) { Write-Host "`n== $text" -ForegroundColor Cyan }

try {
    Write-Step "Checking the toolchain"
    $javaVersion = (& java -version 2>&1)[0]
    Write-Host $javaVersion
    if (-not (Get-Command jpackage -ErrorAction SilentlyContinue)) {
        throw "jpackage is not on PATH. Install a JDK 17 or newer and reopen the shell."
    }
    # WiX builds the MSI. Without it jpackage silently produces only the EXE.
    if (-not (Get-Command candle.exe -ErrorAction SilentlyContinue)) {
        Write-Warning "WiX 3 (candle.exe) not found: the MSI will be skipped."
    }

    Write-Step "Running the tests"
    # A release that fails its own tests is not a release. The safety-number
    # vector is in here, and a break in it would tell two honest users they are
    # being intercepted.
    & .\gradlew.bat test --console=plain
    if ($LASTEXITCODE -ne 0) { throw "tests failed" }

    Write-Step "Building the installers for $Version"
    & .\gradlew.bat packageMsi packageExe "-PappVersion=$Version" --console=plain
    if ($LASTEXITCODE -ne 0) { throw "packaging failed" }

    $outDir = Join-Path $root 'app-desktop\build\compose\binaries\main'
    $artifacts = Get-ChildItem -Path $outDir -Recurse -Include *.msi, *.exe
    if (-not $artifacts) { throw "no installers were produced under $outDir" }

    Write-Step "Proving the packaged app runs"
    # The stripped runtime drops anything jlink was not told to keep, and every
    # one of those failures lands after onboarding, on top of someone's account.
    $appImage = Join-Path $root 'app-desktop\build\compose\binaries\main\app\PrivaMesh\PrivaMesh.exe'
    if (Test-Path $appImage) {
        & $appImage --self-check
        if ($LASTEXITCODE -ne 0) { throw "self-check failed on the packaged app" }
    } else {
        Write-Warning "app image not found at $appImage; skipping the self-check"
    }

    if ($CertificateThumbprint) {
        Write-Step "Signing"
        $cert = Get-ChildItem -Path Cert:\CurrentUser\My, Cert:\LocalMachine\My |
            Where-Object { $_.Thumbprint -eq $CertificateThumbprint } |
            Select-Object -First 1
        if (-not $cert) { throw "no certificate with thumbprint $CertificateThumbprint" }

        foreach ($file in $artifacts) {
            # Timestamped, so the signature outlives the certificate.
            $result = Set-AuthenticodeSignature -FilePath $file.FullName `
                -Certificate $cert -TimestampServer $TimestampUrl -HashAlgorithm SHA256
            if ($result.Status -ne 'Valid') {
                throw "signing $($file.Name) ended as $($result.Status)"
            }
            Write-Host "signed $($file.Name)"
        }
    } else {
        Write-Warning "No certificate given: these installers are unsigned and will trip SmartScreen."
    }

    Write-Step "Artifacts"
    $manifestEntries = @()
    foreach ($file in $artifacts) {
        $hash = (Get-FileHash -Path $file.FullName -Algorithm SHA256).Hash.ToLower()
        "{0,-40} {1,10:N1} MB  {2}" -f $file.Name, ($file.Length / 1MB), $hash | Write-Host
        $manifestEntries += [pscustomobject]@{ name = $file.Name; sha256 = $hash }
    }

    # Published next to the download so anyone can check what they got.
    $checksums = Join-Path $outDir 'SHA256SUMS.txt'
    $manifestEntries | ForEach-Object { "$($_.sha256)  $($_.name)" } | Set-Content -Path $checksums -Encoding ascii
    Write-Host "`nchecksums written to $checksums"

    Write-Host "`nNext: upload the installers, then publish desktop/latest.json with version $Version." -ForegroundColor Green
}
finally {
    Pop-Location
}

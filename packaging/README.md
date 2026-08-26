# Packaging the Windows build

jpackage cannot cross-compile: an MSI or EXE has to be produced on Windows, by a
JDK 17 or newer, with WiX 3 installed for the MSI. Everything else in this repo
builds and tests on any platform.

## One release

```powershell
.\packaging\build-release.ps1 -Version 1.1.0 -CertificateThumbprint <thumbprint>
```

That runs the tests, builds both installers, proves the packaged app starts, signs
each binary, and writes `SHA256SUMS.txt` next to them.

## What ships

| File | Who it is for | Built by |
|---|---|---|
| `PrivaMesh-Setup-<version>.exe` | Everyone. One file, double-click, per-user install, no admin prompt. | `windowsInstaller`, anywhere |
| `PrivaMesh-<version>-windows-x64-portable.zip` | Anyone who would rather unpack it themselves. | `portableWindowsZip`, anywhere |
| `PrivaMesh-<version>.msi` | Managed machines and anyone deploying by policy. | `packageMsi`, on Windows only |

### The self-extracting installer

```
./gradlew :app-desktop:windowsInstaller \
    -PwinJdk=/path/to/windows-jdk-21 \
    -Plaunch4j=/path/to/launch4j \
    -Psevenzip=/path/to/7zz
```

7-Zip's SFX stub (`packaging/sfx/7z.sfx`, committed and checksummed) is
prepended to a solid LZMA2 archive plus a small config. Running it unpacks to a
temporary folder and starts `Install.cmd` - the same per-user script the zip
carries, so there is one installation path rather than two.

The config uses a path relative to the unpacked folder and does NOT hide the
console. Both are deliberate: the temp path contains the user's name and often a
space, and the installer asks questions and prints the self-check, which nobody
can answer or read behind a hidden window.

Both bundle a stripped Java runtime, so there is no "install Java first". The
module list lives in `app-desktop/build.gradle.kts`; adding a dependency that
reaches a new JDK module means adding it there, or the app fails at the moment
that code first runs - which is after onboarding, on top of a real account.

## Signing, and the SmartScreen warning

An unsigned download gets "Windows protected your PC". That warning is about the
publisher being unknown, not about anything found in the file - but telling
people to click past it teaches them to install anything that claims to be
PrivaMesh, which is the exact habit an attacker needs.

What removes it:

| | Cost | Effect |
|---|---|---|
| Nothing (today) | 0 | Warning on every download, forever |
| OV certificate | ~$200-400/yr | Warning until the signature builds reputation across enough installs |
| EV certificate | ~$300-600/yr, hardware token, registered company | Warning gone from the first download |

Until then the installer does the two things that are actually in our hands: it
strips the mark-of-the-web from the unpacked files, so Windows does not re-warn
about each one, and the download is published with a SHA-256 so anyone can check
the bytes they received.

Sign with `build-release.ps1 -CertificateThumbprint <thumbprint>`, and always
timestamp so the signature outlives the certificate. The certificate is not in
this repository and must not be: keep it on a token or in the machine store and
pass only its thumbprint.

## After the build

1. Upload both installers and `SHA256SUMS.txt`.
2. Publish `desktop/latest.json` on privamesh.org, in the shape of
   `latest.json.example` here.

The running app reads that file once per launch and, if the version is higher,
shows a link. It never downloads or installs anything by itself, and the download
URL is refused unless it is `https://privamesh.org/...` - a manifest that could
point anywhere would make this an ideal way to hand someone a different binary.

## Checking an install by hand

```
"C:\Program Files\PrivaMesh\PrivaMesh.exe" --self-check
```

Checks the stripped runtime, SQLite, TLS, and that DPAPI can seal and unseal on
this machine and this Windows account. Nothing here touches a real account.

## The icon

`PrivaMesh.ico` is generated from the iOS app mark:

```
python3 packaging/make-icon.py
```

The small sizes are thickened before downscaling; a mesh of hairlines scaled
straight to 16 px turns into a smudge.

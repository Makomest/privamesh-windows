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

| File | Who it is for |
|---|---|
| `PrivaMesh-<version>.exe` | Everyone. Double-click, per-user install, no admin prompt. |
| `PrivaMesh-<version>.msi` | Managed machines and anyone deploying by policy. |

Both bundle a stripped Java runtime, so there is no "install Java first". The
module list lives in `app-desktop/build.gradle.kts`; adding a dependency that
reaches a new JDK module means adding it there, or the app fails at the moment
that code first runs - which is after onboarding, on top of a real account.

## Signing

An unsigned messenger download gets a SmartScreen warning, and telling people to
click past that warning teaches them to install anything that claims to be
PrivaMesh. Sign every release with an Authenticode certificate (OV needs
reputation to build; EV clears SmartScreen immediately), and always timestamp so
the signature outlives the certificate.

The certificate is not in this repository and must not be. Keep it on a token or
in the machine store and pass only its thumbprint.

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

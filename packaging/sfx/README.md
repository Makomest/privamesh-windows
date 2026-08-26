# The SFX module

`7z.sfx` is the self-extracting stub from the official 7-Zip 25.01 release for
Windows, taken out of `7z2501-x64.exe`:

```
7zz e 7z2501-x64.exe 7z.sfx
```

SHA-256 of the file in this directory:

```
3cff8cf19d11ceb0ac51439b1eb8ff4520c7cd8173f17416280eb2b8879ac868
```

It is committed rather than downloaded during a build so that what ships is a
byte we chose once and can check, instead of whatever a URL serves on the day.
7-Zip is public domain / LGPL; see https://www.7-zip.org/license.txt.

## What it does

The stub is prepended to a 7z archive, followed by a small config that tells it
what to run after extracting. The result is one ordinary `.exe`: a person
double-clicks it, the files land in a temporary folder, and the installer
script starts.

It is not a substitute for signing. An unsigned installer still gets
"Windows protected your PC" - see the note in packaging/README.md.

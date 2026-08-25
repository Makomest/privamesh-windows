@echo off
rem Double-click entry point.
rem
rem PowerShell scripts do not run by double-click on a default Windows setup, so
rem this launches the installer with the policy set for this one process only.
rem Nothing about the machine is changed.
setlocal

rem Clear the "downloaded from the internet" mark on the installer itself first,
rem or PowerShell refuses to run it in some configurations.
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "Get-ChildItem -LiteralPath '%~dp0' -Recurse -File | ForEach-Object { try { Unblock-File -LiteralPath $_.FullName } catch { } }"

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install.ps1"
if errorlevel 1 (
  echo.
  echo Installation did not finish. Read the message above.
)
echo.
pause

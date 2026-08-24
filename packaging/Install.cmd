@echo off
rem Double-click entry point. PowerShell scripts do not run by double-click on a
rem default Windows setup, so this launches the installer with the policy set for
rem this one process only - nothing about the machine is changed.
setlocal
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install.ps1"
if errorlevel 1 (
  echo.
  echo Installation did not finish. Read the message above.
)
echo.
pause

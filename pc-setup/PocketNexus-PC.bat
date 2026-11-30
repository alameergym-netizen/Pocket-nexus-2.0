@echo off
rem Normal launch opens the dashboard; legacy diagnostic arguments use PowerShell.
if "%~1"=="" if exist "%~dp0PocketNexus.exe" (
    start "" "%~dp0PocketNexus.exe"
    exit /b 0
)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0PocketNexus-PC.ps1" %*
set "NEXUS_EXIT=%ERRORLEVEL%"
if not "%NEXUS_EXIT%"=="0" (
    echo Pocket Nexus exited with code %NEXUS_EXIT%.
    echo Log: %LOCALAPPDATA%\ArtemisPocket\pocket-nexus-pc.log
    pause
)
exit /b %NEXUS_EXIT%

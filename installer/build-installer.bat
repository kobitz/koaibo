@echo off
:: Builds dist\koaibo-Setup-<version>.exe. Usage: installer\build-installer.bat [version] [test]   ("test" = throwaway TEST installer, see below)
:: See TECHNICAL.md (Building) for release support inputs and upgrade testing.
:: Prerequisites: run stage-binaries.ps1 after a tested Ant build; install Inno Setup 6.3+.
setlocal
set "EXTRA="
if /i "%~2"=="test" set "EXTRA=-Test"
set "VERSION=%~1"
if "%VERSION%"=="" set "VERSION=2.1.1"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-installer.ps1" -Version "%VERSION%" %EXTRA%
if errorlevel 1 ( echo. & echo *** INSTALLER BUILD FAILED *** & pause & exit /b 1 )
pause

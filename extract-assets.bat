@echo off
rem Takes the CS2 models, sounds and pictures for CSHUD out of your own copy of CS2.
title CSHUD - CS2 assets
if not exist "%~dp0tools\extract.ps1" (
	echo The folder "tools" is missing next to this file.
	echo Extract the whole .zip first, then start extract-assets.bat from there.
	pause
	exit /b 1
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\extract.ps1" %*
set RESULT=%ERRORLEVEL%
echo.
if not defined CSHUD_NO_PAUSE pause
exit /b %RESULT%

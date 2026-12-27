@echo off
rem CSHUD, a mod for Hypixel SkyBlock: takes the CS2 models, sounds and pictures out of your own copy of CS2.
rem Put this file into the "mods" folder of your Minecraft profile and double-click it. It asks once before it starts.
rem When all is done it deletes its temporary files and itself. If something fails, it stays and can be started again.
rem
rem Nothing in here is hidden: below are the scripts it runs, as plain text. The next line only writes them into a temporary folder.
title CSHUD - CS2 assets
setlocal
set "CSHUD_FILE=%~f0"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $f=$env:CSHUD_FILE; $free={ param($p) (New-Object IO.DriveInfo ([IO.Path]::GetPathRoot($p))).AvailableFreeSpace }; $w=[IO.Path]::GetTempPath()+'cshud-extractor-temp'; $n=[IO.Path]::GetDirectoryName($f).TrimEnd('\')+'\cshud-extractor-temp'; if ((& $free $w) -lt 5GB -and (& $free $n) -ge 5GB) { $w=$n }; [void][IO.Directory]::CreateDirectory($w+'\tools'); $parts=[IO.File]::ReadAllText($f) -split '(?m)^::::file (\S+)\r?\n'; for ($i=1; $i -lt $parts.Count; $i+=2) { [IO.File]::WriteAllText($w+'\tools\'+$parts[$i], $parts[$i+1]) }; & ($w+'\tools\extract.ps1') -Single $f; exit $LASTEXITCODE"
set RESULT=%ERRORLEVEL%
echo.
if not defined CSHUD_NO_PAUSE pause
if "%RESULT%"=="0" (goto) 2>nul & del "%~f0"
exit /b %RESULT%

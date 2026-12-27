# Takes what CSHUD shows and plays out of your own copy of CS2. CS2 is only read.
# Started by extract-assets.bat, or by cshud-assets.bat (-Single), which is all of this in one file in the "mods" folder.
# Everything can also be given: extract-assets.bat -Cs2 "D:\..." -Blender "D:\..." -Game "C:\...\.minecraft" -Yes
param([string] $Cs2, [string] $Blender, [string] $Game, [switch] $Yes, [string] $Single)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'find.ps1')

$Root = Split-Path $PSScriptRoot
$Local = Join-Path $Root 'assets-local'
$Ready = Join-Path $Local 'ready'
$Programs = Join-Path $Local 'programs'
$Logs = Join-Path $Local 'logs'
$Downloads = @{
	Viewer = @{ Url = 'https://github.com/ValveResourceFormat/ValveResourceFormat/releases/download/21.2/cli-windows-x64.zip'; Hash = 'baf2c34a5d6a7b8424a9f67444823871bdf585f3a3be8d1bd1c2e92974da41ba' }
	Blender = @{ Url = 'https://download.blender.org/release/Blender5.0/blender-5.0.1-windows-x64.zip'; Hash = '921d77f6c505a35b2c2f6e67d4ad1c10b72418338ba0e0d3ea7f582a5e5fe46e' }
}

function Stop-With([string] $text) { throw (New-Object InvalidOperationException $text) }

function Ask-Yes([string] $question) {
	if ($Yes -or $script:agreed) { return $true }
	(Read-Host "$question [Y/n]") -notmatch '^\s*n'
}

function Get-Download([string] $name, [string] $folder) {
	$wanted = $Downloads[$name]
	$zip = "$folder.zip"
	New-Item -ItemType Directory -Force $Programs | Out-Null
	if (!((Test-Path -LiteralPath $zip) -and (Get-FileHash -LiteralPath $zip).Hash -eq $wanted.Hash)) {
		& "$env:WINDIR\System32\curl.exe" --fail --location --retry 3 --progress-bar --output $zip $wanted.Url
		if ($LASTEXITCODE) { Stop-With "The download failed: $($wanted.Url)" }
		if ((Get-FileHash -LiteralPath $zip).Hash -ne $wanted.Hash) {
			Remove-Item -LiteralPath $zip
			Stop-With "The downloaded file is not the expected one, so it was deleted: $($wanted.Url)"
		}
	}
	Write-Host '  Unpacking...'
	if (Test-Path -LiteralPath $folder) { Remove-Item -LiteralPath $folder -Recurse -Force }
	Add-Type -AssemblyName System.IO.Compression.FileSystem
	[IO.Compression.ZipFile]::ExtractToDirectory($zip, "$folder.part")
	Move-Item -LiteralPath "$folder.part" $folder
	Remove-Item -LiteralPath $zip
}

function Find-Cs2 {
	if ($Cs2) {
		$given = Resolve-Cs2 $Cs2
		if (!$given) { Stop-With "There is no CS2 in $Cs2" }
		return $given
	}
	$found = @(Get-Cs2 (Get-SteamFolders))
	if (!$found) {
		Write-Host '  Steam does not list it. Looking through all drives, this can take a minute...'
		$found = @(Search-Cs2 (Get-Drives) | Select-Object -Unique)
	}
	$whole = @($found | Where-Object { !(Test-Cs2 $_) })
	if ($whole) { $found = $whole }
	if ($found.Count -eq 1 -or ($found -and $Yes)) { return $found[0] }
	if ($found) {
		Write-Host '  There is more than one:'
		return Choose $found
	}
	if ($Yes) { Stop-With 'CS2 was not found. Give its folder with -Cs2' }
	Write-Host '  CS2 was not found.'
	Write-Host '  In Steam: right-click Counter-Strike 2 > Manage > Browse local files.'
	while ($true) {
		$given = Read-Host '  Drag that folder into this window and press Enter (empty: stop)'
		if (!$given.Trim()) { Stop-With 'CS2 was not found.' }
		$folder = Resolve-Cs2 $given
		if ($folder) { return $folder }
		Write-Host '  There is no CS2 in that folder.' -ForegroundColor Yellow
	}
}

function Choose([string[]] $choices) {
	for ($i = 0; $i -lt $choices.Count; $i++) { Write-Host "    $($i + 1)  $($choices[$i])" }
	while ($true) {
		$number = (Read-Host "  Number (1-$($choices.Count))") -as [int]
		if ($number -ge 1 -and $number -le $choices.Count) { return $choices[$number - 1] }
	}
}

$script:step = 0
$script:agreed = $false
function Invoke-Step([string] $title, [string] $name, [string] $program, [string[]] $arguments) {
	$script:step++
	Write-Host ("[{0}/9] {1}..." -f $script:step, $title) -NoNewline
	$log = Join-Path $Logs "$name.log"
	$clock = [Diagnostics.Stopwatch]::StartNew()
	$ErrorActionPreference = 'Continue'  # what a program writes as an error does not mean that it failed
	& $program @arguments *> $log
	$code = $LASTEXITCODE
	if ($code) {
		Write-Host ' failed' -ForegroundColor Red
		Get-Content -LiteralPath $log -Tail 8 | ForEach-Object { Write-Host "    $_" }
		Stop-With "This step failed. All it said is in $log"
	}
	Write-Host (' {0:0} s' -f $clock.Elapsed.TotalSeconds)
}

# The game folder that the single file has been put into, or nothing
function Get-FolderOf([string] $file) {
	$folder = [IO.Path]::GetDirectoryName($file).TrimEnd('\')
	if ([IO.Path]::GetFileName($folder) -eq 'mods') { return [IO.Path]::GetDirectoryName($folder) }
	if ([IO.Directory]::Exists("$folder\mods")) { return $folder }
	$null
}

function Copy-Into([string] $folder) {
	$target = Join-Path $folder 'csmodels'
	# files of the same name are replaced, any others in there stay
	& "$env:WINDIR\System32\robocopy.exe" $Ready $target /E /NFL /NDL /NJH /NJS /NP /R:2 /W:1 | Out-Null
	if ($LASTEXITCODE -ge 8) { Stop-With "Copying to $target failed. Close Minecraft, check the free space and try again." }
	Write-Host "Copied to $target" -ForegroundColor Green
	Write-Host 'Restart Minecraft if it is running.'
}

try {
	Write-Host 'CSHUD: the Hypixel SkyBlock dungeon HUD - CS2 assets' -ForegroundColor Cyan
	Write-Host 'CS2 is only read. The result is for yourself: it belongs to Valve, so please do not share it.'
	Write-Host ''
	if (![Environment]::Is64BitOperatingSystem) { Stop-With 'This needs a 64-bit Windows.' }

	Write-Host 'Looking for CS2...'
	$cs2Folder = Find-Cs2
	Write-Host "  $cs2Folder" -ForegroundColor Green
	$wrong = Test-Cs2 $cs2Folder
	if ($wrong) { Stop-With "This CS2 is not complete: $wrong. In Steam: right-click Counter-Strike 2 > Properties > Installed Files > Verify integrity." }

	Write-Host 'Looking for Blender 5.0...'
	$own = Join-Path $Programs 'blender'
	if ($Blender) {
		$blenderFolder = Resolve-Blender $Blender
		if (!$blenderFolder) { Stop-With "There is no Blender 5.0 in $Blender" }
	} else {
		$blenderFolder = Get-Blender (Get-SteamLibraries (Get-SteamFolders))
		if (!$blenderFolder -and (Test-Path -LiteralPath $own)) { Get-ChildItem -LiteralPath $own -Directory | ForEach-Object { if (!$blenderFolder) { $blenderFolder = Resolve-Blender $_.FullName } } }
	}
	$viewer = Join-Path $Programs 'viewer\Source2Viewer-CLI.exe'

	$need = 3GB
	if (!$blenderFolder) {
		$need += 2GB
		if ($Root.Length -gt 95) { Stop-With "Blender 5.0 cannot be unpacked in $Root, because the path is too long for Windows. Install it from https://www.blender.org/download/releases/5-0/ and start again." }
	}
	$space = (New-Object IO.DriveInfo ([IO.Path]::GetPathRoot($Root))).AvailableFreeSpace
	if ($space -lt $need) { Stop-With ("The drive of this folder has {0:0.0} GB free, {1:0} GB are needed. Move this folder to another drive and start again." -f ($space / 1GB), ($need / 1GB)) }

	if ($Single) {
		if (!$Game) { $Game = Get-FolderOf $Single }
		$loads = @()
		if (!$blenderFolder) { $loads += 'Blender 5.0.1 from blender.org (383 MB)' }
		if (!(Test-Path -LiteralPath $viewer)) { $loads += 'Source 2 Viewer 21.2 from GitHub (65 MB)' }
		Write-Host ''
		Write-Host 'This will:'
		foreach ($load in $loads) { Write-Host "  - download $load, only for now" }
		Write-Host '  - read the models, sounds and pictures from your CS2'
		if ($Game) { Write-Host "  - put them into $Game\csmodels" } else { Write-Host '  - ask for your Minecraft folder and put them there' }
		Write-Host '  - delete the temporary files and this .bat when all is done'
		if (!(Ask-Yes 'Start?')) {
			if ((Split-Path $Root -Leaf) -eq 'cshud-extractor-temp' -and !(Test-Path -LiteralPath $Programs)) { Remove-Item -LiteralPath $Root -Recurse -Force }
			Stop-With 'Nothing was changed.'
		}
		$script:agreed = $true
	}

	if ($blenderFolder) { Write-Host "  $blenderFolder" -ForegroundColor Green }
	else {
		Write-Host '  Not found. It can be downloaded from blender.org into this folder; nothing gets installed.'
		if (!(Ask-Yes '  Download Blender 5.0.1 (383 MB)?')) { Stop-With 'Blender 5.0 is needed. Install it from https://www.blender.org/download/releases/5-0/ and start again.' }
		Get-Download 'Blender' $own
		Get-ChildItem -LiteralPath $own -Directory | ForEach-Object { if (!$blenderFolder) { $blenderFolder = Resolve-Blender $_.FullName } }
		if (!$blenderFolder) { Stop-With 'The downloaded Blender is not as expected.' }
	}
	if (!(Test-Path -LiteralPath $viewer)) {
		Write-Host "Source 2 Viewer reads CS2's files. It is a free program, not made by Valve or CSHUD."
		if (!(Ask-Yes '  Download Source 2 Viewer 21.2 from GitHub (65 MB)?')) { Stop-With 'Source 2 Viewer is needed.' }
		Get-Download 'Viewer' (Split-Path $viewer)
	}

	New-Item -ItemType Directory -Force $Logs | Out-Null
	$blenderExe = Join-Path $blenderFolder 'blender.exe'
	$python = Join-Path $blenderFolder '5.0\python\bin\python.exe'
	$csgo = Join-Path $cs2Folder 'game\csgo'
	$vpk = Join-Path $csgo 'pak01_dir.vpk'
	$inBlender = '-b', '--factory-startup', '--python-exit-code', '1', '-P'
	$env:PYTHONUTF8 = '1'
	$env:PYTHONNOUSERSITE = '1'
	$env:PYTHONDONTWRITEBYTECODE = '1'
	$env:PYTHONPATH = $env:PYTHONHOME = $null

	Write-Host ''
	Write-Host 'This takes three to ten minutes.'
	function Script-Of([string] $name) { Join-Path $PSScriptRoot "prepare_$name.py" }
	# the first one empties the folder, and skins needs what surfaces has made
	Invoke-Step 'Models, sounds and pictures' 'assets' $python @((Script-Of 'assets'), $viewer, $vpk)
	Invoke-Step 'Music and effects' 'victory' $blenderExe ($inBlender + @((Script-Of 'victory'), '--', $viewer, $csgo))
	Invoke-Step 'Surfaces' 'surfaces' $blenderExe ($inBlender + @((Script-Of 'surfaces')))
	Invoke-Step 'Knife finishes (the longest)' 'skins' $blenderExe ($inBlender + @((Script-Of 'skins'), '--', $viewer, $vpk))
	Invoke-Step 'Settings screen' 'settings' $python @((Script-Of 'settings'), $viewer, $vpk)
	Invoke-Step 'Alert sounds' 'alerts' $python @((Script-Of 'alerts'), $viewer, $vpk)
	Invoke-Step 'AWP scope' 'scope' $python @((Script-Of 'scope'), $viewer, $vpk)
	Invoke-Step 'Mask icons' 'masks' $python @((Script-Of 'masks'))
	Invoke-Step 'Kill feed icon' 'mimic' $blenderExe ($inBlender + @((Script-Of 'mimic'), '--', $viewer, $vpk))

	$missing = @(Get-Content -LiteralPath (Join-Path $PSScriptRoot 'expected-files.txt') | Where-Object { $_ -and !([IO.File]::Exists((Join-Path $Ready $_)) -and (New-Object IO.FileInfo (Join-Path $Ready $_)).Length) })
	if ($missing) {
		$missing | Select-Object -First 10 | ForEach-Object { Write-Host "    missing: $_" }
		Stop-With "$($missing.Count) files are missing. An update of CS2 may have changed something; look for a newer version: https://discord.gg/brD8xNNY8r"
	}
	Write-Host 'All files are there.' -ForegroundColor Green
	Write-Host ''

	if ($Game) { $target = $Game.Trim().Trim('"').TrimEnd('\') }
	else {
		$folders = @(Get-GameFolders $env:APPDATA $env:USERPROFILE)
		$target = $null
		if ($folders -and !$Yes) {
			Write-Host 'Minecraft folders with CSHUD in "mods":'
			$other = 'another folder'
			$chosen = Choose ($folders + $other)
			if ($chosen -ne $other) { $target = $chosen }
		}
		while (!$target -and !$Yes) {
			Write-Host 'Which Minecraft folder is CSHUD used in? It is the one that holds "mods".'
			$given = (Read-Host '  Drag it into this window and press Enter (empty: do not copy)').Trim().Trim('"').TrimEnd('\')
			if (!$given) { break }
			if ($given -match '^(.+)\\mods$') { $given = $Matches[1] }
			if ([IO.Directory]::Exists("$given\mods")) { $target = $given } else { Write-Host '  There is no "mods" folder in it.' -ForegroundColor Yellow }
		}
	}
	if ($target) {
		if (![IO.Directory]::Exists("$target\mods")) { Stop-With "There is no `"mods`" folder in $target. The files are in $Ready" }
		Copy-Into $target
		if ($Single -and (Split-Path $Root -Leaf) -eq 'cshud-extractor-temp') {
			try { Remove-Item -LiteralPath $Root -Recurse -Force; Write-Host 'The temporary files are deleted. This .bat is deleted when the window closes.' }
			catch { Write-Host "Some temporary files could not be deleted: $Root" -ForegroundColor Yellow }
		}
	} elseif ($Single) { Stop-With "Not copied. The files are in $Ready" } else { Write-Host "Not copied. The files are in $Ready - copy what is in it into a folder `"csmodels`" next to `"mods`"." }
	exit 0
} catch {
	Write-Host ''
	Write-Host $_.Exception.Message -ForegroundColor Red
	if ($_.Exception -isnot [InvalidOperationException]) { Write-Host $_.InvocationInfo.PositionMessage }
	exit 1
}

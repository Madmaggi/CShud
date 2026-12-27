# Takes what CSHUD shows and plays out of your own copy of CS2. CS2 is only read.
# Started by extract-assets.bat, or by cshud-assets.bat (-Single), which is all of this in one file in the "mods" folder.
# Everything can also be given: extract-assets.bat -Cs2 "D:\..." -Game "C:\...\.minecraft" -Yes
param([string] $Cs2, [string] $Game, [switch] $Yes, [string] $Single)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'find.ps1')

$Root = Split-Path $PSScriptRoot
$Local = Join-Path $Root 'assets-local'
$Ready = Join-Path $Local 'ready'
$Programs = Join-Path $Local 'programs'
$Logs = Join-Path $Local 'logs'
$Downloads = @{
	Viewer = @{ Url = 'https://github.com/ValveResourceFormat/ValveResourceFormat/releases/download/21.2/cli-windows-x64.zip'; Hash = 'baf2c34a5d6a7b8424a9f67444823871bdf585f3a3be8d1bd1c2e92974da41ba' }
	Python = @{ Url = 'https://www.python.org/ftp/python/3.12.10/python-3.12.10-embed-amd64.zip'; Hash = '4acbed6dd1c744b0376e3b1cf57ce906f9dc9e95e68824584c8099a63025a3c3' }
	NumPy = @{ Url = 'https://files.pythonhosted.org/packages/36/fa/8c9210162ca1b88529ab76b41ba02d433fd54fecaf6feb70ef9f124683f1/numpy-2.2.6-cp312-cp312-win_amd64.whl'; Hash = 'c1f9540be57940698ed329904db803cf7a402f3fc200bfe599334c9bd84a40b2' }
	PyAV = @{ Url = 'https://files.pythonhosted.org/packages/6b/d0/e684dc38aa450adc3734d3fd757d331728a90cb3e14812199ab874b7ed5d/av-19.1.0-cp312-abi3-win_amd64.whl'; Hash = '08f65c244f6101d295d0562d7fccec842322c6835559054408d5a07a47b85bd7' }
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

	$viewer = Join-Path $Programs 'viewer\Source2Viewer-CLI.exe'

	$parts = @('Python', 'NumPy', 'PyAV' | Where-Object { !(Test-Path -LiteralPath (Join-Path $Programs $_)) })
	if ($Root.Length -gt 120) { Stop-With "The path of this folder is too long for Windows: $Root. Move it to a shorter one and start again." }

	$need = 3GB
	$space = (New-Object IO.DriveInfo ([IO.Path]::GetPathRoot($Root))).AvailableFreeSpace
	if ($space -lt $need) { Stop-With ("The drive of this folder has {0:0.0} GB free, {1:0} GB are needed. Move this folder to another drive and start again." -f ($space / 1GB), ($need / 1GB)) }

	if ($Single) {
		if (!$Game) { $Game = Get-FolderOf $Single }
		$loads = @()
		if ($parts) { $loads += 'Python from python.org with NumPy and PyAV from pypi.org (54 MB)' }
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

	if ($parts) {
		Write-Host 'Python with NumPy and PyAV prepares the files. It stays in a folder of its own; nothing gets installed.'
		if (!(Ask-Yes '  Download it from python.org and pypi.org (54 MB)?')) { Stop-With 'Python is needed.' }
		foreach ($part in $parts) { Get-Download $part (Join-Path $Programs $part) }
	}
	# where this Python looks for what it runs, and nowhere else: no other Python on this computer is used or changed
	[IO.File]::WriteAllText((Join-Path $Programs 'Python\python312._pth'), "python312.zip`r`n.`r`n..\NumPy`r`n..\PyAV`r`n..\..\..\tools`r`n")
	if (!(Test-Path -LiteralPath $viewer)) {
		Write-Host "Source 2 Viewer reads CS2's files. It is a free program, not made by Valve or CSHUD."
		if (!(Ask-Yes '  Download Source 2 Viewer 21.2 from GitHub (65 MB)?')) { Stop-With 'Source 2 Viewer is needed.' }
		Get-Download 'Viewer' (Split-Path $viewer)
	}

	New-Item -ItemType Directory -Force $Logs | Out-Null
	$python = Join-Path $Programs 'Python\python.exe'
	$csgo = Join-Path $cs2Folder 'game\csgo'
	$vpk = Join-Path $csgo 'pak01_dir.vpk'

	Write-Host ''
	Write-Host 'This takes three to ten minutes.'
	function Invoke-Python([string] $title, [string] $name) { Invoke-Step $title $name $python (@('-B', '-X', 'utf8', (Join-Path $PSScriptRoot "prepare_$name.py")) + $args) }
	# the first one empties the folder, and skins needs what surfaces has made
	Invoke-Python 'Models, sounds and pictures' 'assets' $viewer $vpk
	Invoke-Python 'Music and effects' 'victory' $viewer $csgo
	Invoke-Python 'Surfaces' 'surfaces'
	Invoke-Python 'Knife finishes (the longest)' 'skins' $viewer $vpk
	Invoke-Python 'Settings screen' 'settings' $viewer $vpk
	Invoke-Python 'Alert sounds' 'alerts' $viewer $vpk
	Invoke-Python 'AWP scope' 'scope' $viewer $vpk
	Invoke-Python 'Mask icons' 'masks'
	Invoke-Python 'Kill feed icon' 'mimic' $viewer $vpk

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

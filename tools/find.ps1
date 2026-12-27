# Finds CS2, Blender and the game folders that have CSHUD, on whatever drive they are. Only reads.

$Cs2Folder = 'Counter-Strike Global Offensive'

function Get-RegistryValue($key, $name) {
	try { (Get-ItemProperty -LiteralPath $key -ErrorAction Stop).$name } catch { $null }
}

# The folder of CS2 for anything near it: CS2 itself, a folder inside it, a Steam library, or the .vpk
function Resolve-Cs2([string] $path) {
	$path = $path.Trim().Trim('"').Trim().Replace('/', '\')
	if (!$path) { return $null }
	if ($path -match '^[A-Za-z]:$') { $path += '\' }
	$at = $path
	for ($i = 0; $i -lt 5 -and $at; $i++) {
		foreach ($below in '', $Cs2Folder, "common\$Cs2Folder", "steamapps\common\$Cs2Folder", "SteamLibrary\steamapps\common\$Cs2Folder") {
			try {
				$folder = if ($below) { [IO.Path]::Combine($at, $below) } else { $at }
				if ([IO.File]::Exists([IO.Path]::Combine($folder, 'game\csgo\pak01_dir.vpk'))) { return $folder.TrimEnd('\') }
			} catch { }
		}
		try { $at = [IO.Path]::GetDirectoryName($at) } catch { $at = $null }
	}
	$null
}

# Every folder that Steam keeps games in; Steam itself lists those on other drives
function Get-SteamLibraries([string[]] $steam) {
	$found = @()
	foreach ($folder in $steam) {
		if (!$folder) { continue }
		$folder = $folder.Replace('/', '\').TrimEnd('\')
		$found += $folder
		foreach ($list in "$folder\steamapps\libraryfolders.vdf", "$folder\config\libraryfolders.vdf") {
			if (![IO.File]::Exists($list)) { continue }
			$text = [IO.File]::ReadAllText($list, [Text.Encoding]::UTF8)
			# "path" "E:\\SteamLibrary", and in old versions "1" "E:\\SteamLibrary"
			foreach ($match in [regex]::Matches($text, '"(?:path|\d+)"\s+"([A-Za-z]:[^"]*)"')) { $found += $match.Groups[1].Value.Replace('\\', '\').TrimEnd('\') }
		}
	}
	$found | Select-Object -Unique
}

function Get-SteamFolders {
	Get-RegistryValue 'HKCU:\Software\Valve\Steam' 'SteamPath'
	Get-RegistryValue 'HKLM:\SOFTWARE\WOW6432Node\Valve\Steam' 'InstallPath'
	Get-RegistryValue 'HKLM:\SOFTWARE\Valve\Steam' 'InstallPath'
	"${env:ProgramFiles(x86)}\Steam"
	"$env:ProgramFiles\Steam"
}

function Get-Drives {
	[IO.DriveInfo]::GetDrives() | Where-Object { $_.IsReady -and $_.DriveType -in 'Fixed', 'Removable', 'Network' } | ForEach-Object { $_.RootDirectory.FullName }
}

# Looks through the folders of the drives, a few levels deep, for one that holds CS2
function Search-Cs2([string[]] $roots, [int] $depth = 4) {
	$skip = 'Windows', '$Recycle.Bin', 'System Volume Information', 'ProgramData', 'Recovery', 'WindowsApps', 'AppData', 'node_modules', '.git'
	foreach ($root in $roots) {
		$level = @($root)
		for ($i = 0; $i -le $depth -and $level; $i++) {
			$next = New-Object Collections.Generic.List[string]
			foreach ($folder in $level) {
				if ([IO.File]::Exists([IO.Path]::Combine($folder, 'game\csgo\pak01_dir.vpk'))) { $folder.TrimEnd('\'); continue }
				$library = [IO.Path]::Combine($folder, "steamapps\common\$Cs2Folder")
				if ([IO.File]::Exists("$library\game\csgo\pak01_dir.vpk")) { $library; continue }
				try {
					foreach ($child in (New-Object IO.DirectoryInfo $folder).GetDirectories()) {
						if ($skip -notcontains $child.Name -and !($child.Attributes -band [IO.FileAttributes]::ReparsePoint)) { $next.Add($child.FullName) }
					}
				} catch { }  # not allowed to look into it
			}
			$level = $next
		}
	}
}

# Every CS2 that Steam knows of
function Get-Cs2([string[]] $steam) {
	$found = @()
	foreach ($library in Get-SteamLibraries $steam) {
		$name = $Cs2Folder
		$manifest = "$library\steamapps\appmanifest_730.acf"
		if ([IO.File]::Exists($manifest) -and [IO.File]::ReadAllText($manifest) -match '"installdir"\s+"([^"]+)"') { $name = $Matches[1] }
		$folder = "$library\steamapps\common\$name"
		if ([IO.File]::Exists("$folder\game\csgo\pak01_dir.vpk")) { $found += $folder }
	}
	$found | Select-Object -Unique
}

# What is wrong with this CS2, or nothing: its files are cut into numbered parts, and Steam may be in the middle of an update
function Test-Cs2([string] $folder) {
	$parts = @([IO.Directory]::GetFiles("$folder\game\csgo", 'pak01_*.vpk') | ForEach-Object { if ($_ -match 'pak01_(\d+)\.vpk$') { [int] $Matches[1] } } | Sort-Object)
	if (!$parts) { return 'the parts of pak01 are missing' }
	if ($parts[-1] -ne $parts.Count - 1) { return "some parts of pak01 are missing ($($parts.Count) of $($parts[-1] + 1))" }
	$manifest = Join-Path $folder '..\..\appmanifest_730.acf'
	if ([IO.File]::Exists($manifest) -and [IO.File]::ReadAllText($manifest) -match '"StateFlags"\s+"(\d+)"' -and !([int] $Matches[1] -band 4)) { return 'Steam has not finished installing or updating it' }
	$null
}

function Resolve-Blender([string] $path) {
	$path = $path.Trim().Trim('"').Trim().TrimEnd('\')
	if (!$path) { return $null }
	if ($path -like '*.exe') { $path = Split-Path $path }
	# only the version that this was made with; its own Python is used as well
	if ([IO.File]::Exists("$path\blender.exe") -and [IO.File]::Exists("$path\5.0\python\bin\python.exe")) { $path } else { $null }
}

function Get-Blender([string[]] $libraries) {
	$places = @()
	foreach ($key in 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\*', 'HKCU:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\*') {
		$places += Get-ItemProperty $key -ErrorAction SilentlyContinue | Where-Object { $_.PSObject.Properties['DisplayName'] -and $_.DisplayName -like '*Blender*' -and $_.PSObject.Properties['InstallLocation'] } | ForEach-Object { $_.InstallLocation }
	}
	foreach ($drive in Get-Drives) { $places += "${drive}Program Files\Blender Foundation\Blender 5.0" }
	$places += "$env:ProgramFiles\Blender Foundation\Blender 5.0"
	foreach ($library in $libraries) { $places += "$library\steamapps\common\Blender" }
	$command = Get-Command blender.exe -ErrorAction SilentlyContinue
	if ($command) { $places += Split-Path $command.Source }
	foreach ($place in $places) {
		if ($place) { $good = Resolve-Blender $place; if ($good) { return $good } }
	}
	$null
}

# The game folders of the usual launchers that have CSHUD among their mods
function Get-GameFolders([string] $appData, [string] $userFolder) {
	$places = "$appData\.minecraft", "$appData\ModrinthApp\profiles\*", "$appData\com.modrinth.theseus\profiles\*", "$appData\PrismLauncher\instances\*\minecraft",
		"$appData\PrismLauncher\instances\*\.minecraft", "$userFolder\curseforge\minecraft\Instances\*"
	Get-Item $places -Force -ErrorAction SilentlyContinue | Where-Object { Get-ChildItem -LiteralPath (Join-Path $_.FullName 'mods') -Filter 'cshud*.jar' -ErrorAction SilentlyContinue } | ForEach-Object { $_.FullName }
}

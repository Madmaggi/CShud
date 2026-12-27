# CSHUD

**English** | [日本語](README.ja.md)

A client-side Fabric mod for the dungeons of Hypixel SkyBlock. It puts the dungeon HUD in one place, in the style of Counter-Strike 2. CS2 looks and sounds come on top, if you own CS2.

In development. Not affiliated with or endorsed by Valve, Hypixel or Mojang.

## What it does

- **HUD**: health, mana, hotbar, map, run timer, team, score, puzzles, run splits, chat and boss health. Every part can be hidden, moved and resized.
- **Alerts**: 300 score, mobs of the blood room, invulnerability from masks and the Phoenix pet.
- **Floor 7**: boss timers, terminals, leaps and dragons.
- **CS Items**: items of your choice look like CS2 weapons in your hands.
- **Avatars and sounds**: CS2 agents, footsteps, weapon sounds and round effects.

It works inside dungeons. CS Items can also be shown in all of SkyBlock.

## Before you use it on Hypixel

CSHUD only changes what is on your own screen. It sends nothing to the server and does not play for you.

Some parts are still a **grey area** of Hypixel's rules for modifications, because they show things that the mod works out itself: the score, the timers and the counters. Some of them are on from the start. Read [Hypixel's rules](https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications) and turn off what you do not want. You use it at your own risk.

## Install

1. Install Minecraft 26.2 with [Fabric Loader](https://fabricmc.net/use/) 0.20.1 or newer.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) and the CSHUD jar into the `mods` folder.
3. Turn off the same HUD parts in your other mods, or they show twice.

| Command | |
|---|---|
| `/cshud` | Settings |
| `/csitem` | CS Items |
| `/cshud gui` | Move and resize the HUD |
| `/cshud on`, `/cshud off` | The whole mod |

A key for the settings can be set in Minecraft's controls.

## CS2 models and sounds

**They are not included**, because they belong to Valve. The mod runs without them, but the avatars, CS Items and CS2's sounds and pictures are missing.

If you have CS2, you can take them out of your own copy. CS2 is only read. Please do not share the result.

You need Windows, [Python 3](https://www.python.org/), [Blender](https://www.blender.org/) 5.0 and the command line version of [Source 2 Viewer](https://github.com/ValveResourceFormat/ValveResourceFormat/releases) (made with 21.2).

Run these in the folder of this repository, in this order, with your own paths in the first four lines:

```powershell
$cli = "C:\path\to\Source2Viewer-CLI.exe"
$blender = "C:\Program Files\Blender Foundation\Blender 5.0\blender.exe"
$game = "C:\path\to\Counter-Strike Global Offensive\game\csgo"
$minecraft = "C:\path\to\your\game\folder"

py tools/prepare_assets.py $cli "$game\pak01_dir.vpk"
& $blender -b --factory-startup -P tools/prepare_victory.py -- $cli $game
& $blender -b --factory-startup -P tools/prepare_surfaces.py
& $blender -b --factory-startup -P tools/prepare_skins.py -- $cli "$game\pak01_dir.vpk"
py tools/prepare_settings.py $cli "$game\pak01_dir.vpk"
py tools/prepare_alerts.py $cli "$game\pak01_dir.vpk"
py tools/prepare_scope.py $cli "$game\pak01_dir.vpk"
py tools/prepare_masks.py

Copy-Item assets-local\ready "$minecraft\csmodels" -Recurse
```

It takes a few minutes and about 900 MB. The game folder is the one that holds `mods`. Restart the game afterwards.

The notice for the mimic has no picture this way, and the cards for keys and blessings use CS2's own signs. For your own pictures, see `tools/prepare_mimic.py` and `tools/prepare_icons.py`.

## Build

With JDK 25 as `JAVA_HOME`:

```powershell
.\gradlew.bat build
```

The jar is in `build/libs`.

## Thanks

[Odin](https://github.com/odtheking/Odin), [NoammAddons](https://github.com/Noamm9/NoammAddons), [Skyblocker](https://github.com/SkyblockerMod/Skyblocker), NoFrills and [Skytils](https://github.com/Skytils/SkytilsMod) showed how things in dungeons can be recognised. No code of theirs is included.

## License

The code is under the [MIT license](LICENSE). The font Barlow is under the [SIL Open Font License](src/main/resources/assets/cshud/font/barlow_license.txt). Neither covers anything taken out of CS2.

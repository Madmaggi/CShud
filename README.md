# CSHUD - Hypixel SkyBlock Dungeons HUD

**CSHUD is a Fabric mod made only for Hypixel SkyBlock.** It puts everything you need in SkyBlock dungeons, The Catacombs from F1 to M7, into one HUD in the style of Counter-Strike 2.

- **Hypixel SkyBlock only.** It does nothing in singleplayer, on other servers or in other Hypixel games.
- **Minecraft 26.2, Fabric, client-side.** Nobody else has to install it.
- **CS2 looks and sounds on top**, if you own CS2.

**Downloads, help and bug reports: [Discord](https://discord.gg/brD8xNNY8r)**

In development. Not affiliated with or endorsed by Hypixel, Valve or Mojang.

## Features for SkyBlock dungeons

| | |
|---|---|
| **HUD** | Health, mana, hotbar, dungeon map, run timer, team and classes, dungeon score, puzzles, secrets, crypts, run splits, chat and boss health. Hide, move and resize every part. |
| **Alerts** | 300 score, blood room mobs, invulnerability from the Spirit Mask, Bonzo's Mask and the Phoenix pet |
| **Floor 7 and Master Mode 7** | Boss timers for Maxor, Storm, Goldor and Necron, terminals, leaps and dragons |
| **CS Items** | SkyBlock items of your choice look like CS2 weapons in your hands, in dungeons or in all of SkyBlock |
| **Avatars and sounds** | CS2 agents, footsteps, weapon sounds, and round effects when a run starts and ends |

## Hypixel's rules

CSHUD only changes what is on your own screen. It sends nothing to the server and does not play for you.

Some parts are still a **grey area** of Hypixel's rules, because they show things that the mod works out itself: the score, the timers and the counters. Some of them are on from the start. Read [Hypixel's rules for modifications](https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications) and turn off what you do not want. You use it at your own risk.

## Install

1. Install Minecraft 26.2 with [Fabric Loader](https://fabricmc.net/use/) 0.20.1 or newer.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) and the CSHUD jar from the [Discord server](https://discord.gg/brD8xNNY8r) into the `mods` folder.
3. Join Hypixel, enter a dungeon and type `/cshud` for the settings.
4. Turn off the same HUD parts in your other SkyBlock mods, or they show twice.

| Command | |
|---|---|
| `/cshud` | Settings |
| `/csitem` | CS Items |
| `/cshud gui` | Move and resize the HUD |
| `/cshud on`, `/cshud off` | The whole mod |

## CS2 models and sounds (optional)

They belong to Valve, so **they are not included**. The HUD works without them, but the avatars, CS Items and CS2's sounds and pictures are missing.

If CS2 is installed on your computer, `cshud-assets.bat` takes them out of your own copy:

1. Get `cshud-assets.bat` from the [Discord server](https://discord.gg/brD8xNNY8r) and put it into the `mods` folder of your Minecraft profile.
2. Double-click it and press Enter to agree.
3. Wait until it is done, then restart Minecraft.

It puts the assets into `csmodels` next to `mods`, then deletes its temporary files and itself. If something fails, it stays and can be started again.

It takes three to ten minutes and needs 64-bit Windows and 3 GB of free space, or 5 GB without Blender. CS2 is only read. Please do not share the result.

**CS2 on another drive is found by itself.** The tool asks Steam for all of its library folders and then looks through every drive. If that is not enough, it asks you: in Steam, right-click Counter-Strike 2 > Manage > Browse local files, and drag that folder into the window.

It uses [Blender](https://www.blender.org/) 5.0 and [Source 2 Viewer](https://github.com/ValveResourceFormat/ValveResourceFormat). If they are missing, it downloads them from their official pages after you agree, and deletes them at the end. Nothing gets installed.

The file is plain text: open it in Notepad to see all that it does.

<details>
<summary>Problems and options</summary>

- **CS2 is not complete**: let Steam finish its update, or verify the files in Steam.
- **A step failed**: the window names a log file that tells why. You can simply start the tool again.
- **Files are missing at the end**: an update of CS2 may have moved them. Look for a newer version on [Discord](https://discord.gg/brD8xNNY8r).
- With a copy of this repository, `extract-assets.bat` does the same and keeps its files. Everything can be given beforehand, then nothing is asked:

```
extract-assets.bat -Cs2 "D:\SteamLibrary" -Game "C:\path\to\.minecraft" -Yes
```

- The notice for the mimic has no picture of it, and the cards for keys and blessings use CS2's own signs. For your own pictures, see `tools/prepare_mimic.py` and `tools/prepare_icons.py`.

</details>

## Build

With JDK 25 as `JAVA_HOME`:

```
gradlew.bat build
```

The mod is in `build/libs`, `cshud-assets.bat` in `build/distributions`.

## Thanks

These Hypixel SkyBlock mods showed how things in dungeons can be recognised: [Odin](https://github.com/odtheking/Odin), [NoammAddons](https://github.com/Noamm9/NoammAddons), [Skyblocker](https://github.com/SkyblockerMod/Skyblocker), NoFrills and [Skytils](https://github.com/Skytils/SkytilsMod). No code of theirs is included.

## License

The code is under the [MIT license](LICENSE). The font Barlow is under the [SIL Open Font License](src/main/resources/assets/cshud/font/barlow_license.txt). Neither covers anything taken out of CS2.

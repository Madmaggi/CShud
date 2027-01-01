# CSHUD - Hypixel SkyBlock Dungeons HUD

**CSHUD is a Fabric mod made only for Hypixel SkyBlock.** It puts everything you need in SkyBlock dungeons, The Catacombs from F1 to M7, into one HUD in the style of Counter-Strike 2.

- **Hypixel SkyBlock only.** It does nothing in singleplayer, on other servers or in other Hypixel games.
- **Minecraft 26.2 or 26.3, Fabric, client-side.** Nobody else has to install it.
- **CS2 looks and sounds on top**, if you own CS2.

**Download the mod and the CS2 asset tool: [Releases](../../releases/latest)** | **Help and bug reports: [Discord](https://discord.gg/zYmQ4Fxmeb)**

In development. Not affiliated with or endorsed by Hypixel, Valve or Mojang.

## Install

**Video guide: [How to install CSHUD](https://youtu.be/ujX8Unrpe3Y)**

### 1. The mod

1. Install Minecraft 26.2 or 26.3 with [Fabric Loader](https://fabricmc.net/use/) 0.20.1 or newer.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) and the CSHUD jar from [Releases](../../releases/latest) into the `mods` folder. There is one jar for each Minecraft version: `+26.2` or `+26.3` in the name says which. Remove the jar of an older CSHUD.
3. Join Hypixel, type `/cshud` and turn on **CS2 UI**. **The HUD is off until you do this**, and it only shows inside dungeons.
4. Turn off the same HUD parts in your other SkyBlock mods, or they show twice.

### 2. CS2 models and sounds with `cshud-assets.bat`

The HUD works without this step. The weapons, characters and sounds of CS2 belong to Valve and are not included: the tool takes them out of your own copy, so **CS2 has to be installed on your computer**. It needs 64-bit Windows and 3 GB of free space.

1. Close Minecraft. Download `cshud-assets.bat` from [Releases](../../releases/latest) and put it into the `mods` folder of your Minecraft profile, next to the CSHUD jar.
2. Double-click it and press Enter to agree. It finds CS2 by itself, also on another drive. If it asks for the folder: in Steam, right-click Counter-Strike 2 > Manage > Browse local files, and drag that folder into the window.
3. Wait three to ten minutes until it is done. The assets are then in `csmodels` next to `mods`, and the tool deletes itself when you close its window.
4. Start Minecraft. Type `/csitem` to choose which item looks like which CS2 weapon, and turn on **Your avatar** in `/cshud` under Cosmetic for the characters.

Nothing gets installed and CS2 is only read. The tool downloads about 120 MB of helper programs ([Source 2 Viewer](https://github.com/ValveResourceFormat/ValveResourceFormat), [Python](https://www.python.org/), [NumPy](https://pypi.org/project/numpy/) and [PyAV](https://pypi.org/project/av/)) into a temporary folder and deletes them at the end. It is plain text: open it in Notepad to see all that it does. Please do not share the `csmodels` folder.

If a step fails, the window names a log file that tells why, and you can simply start the tool again. Let Steam finish updating CS2 first. For help, ask on [Discord](https://discord.gg/zYmQ4Fxmeb).

### Commands

| Command | |
|---|---|
| `/cshud` | Settings |
| `/csitem` | CS Items |
| `/cshud gui` | Move and resize the HUD |
| `/cshud on`, `/cshud off` | The whole mod |

## Features for SkyBlock dungeons

| | |
|---|---|
| **HUD** | Health, mana, hotbar, dungeon map, run timer, team and classes, the ultimate of your class, dungeon score, puzzles, secrets, crypts, run splits, chat and boss health. Hide, move and resize every part. |
| **Alerts** | 300 score, blood room mobs, invulnerability from the Spirit Mask, Bonzo's Mask and the Phoenix pet |
| **Floor 7 and Master Mode 7** | Boss timers for Maxor, Storm, Goldor and Necron, terminals, leaps and dragons |
| **CS Items** | SkyBlock items of your choice look like CS2 weapons in your hands, in dungeons or in all of SkyBlock, with muzzle flashes and bullet tracers. Each weapon has its own volume and size. |
| **Avatars and sounds** | CS2 agents, footsteps, weapon sounds, and round effects when a run starts and ends |

## Hypixel's rules

CSHUD only changes what is on your own screen. It sends nothing to the server and does not play for you.

Some parts are still a **grey area** of Hypixel's rules, because they show things that the mod works out itself: the score, the timers and the counters. They belong to the CS2 UI, which is off until you turn it on; the score alert and the mask timers then come with it. Read [Hypixel's rules for modifications](https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications) and turn off what you do not want. You use it at your own risk.

## Build

With JDK 25 as `JAVA_HOME`:

```
gradlew.bat build
```

The mod is in `build/libs`.

## Thanks

These Hypixel SkyBlock mods showed how things in dungeons can be recognised: [Odin](https://github.com/odtheking/Odin), [NoammAddons 1.3.8](https://github.com/Noamm9/NoammAddons/releases/tag/1.3.8) (the version under CC0-1.0), [Skyblocker](https://github.com/SkyblockerMod/Skyblocker), NoFrills and [Skytils](https://github.com/Skytils/SkytilsMod). No code of theirs is included.

## License

The code is under the [MIT license](LICENSE). The font Barlow is under the [SIL Open Font License](src/main/resources/assets/cshud/font/barlow_license.txt). Neither covers anything taken out of CS2.

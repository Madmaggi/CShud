"""Music and moving pictures of CS2's VICTORY and DEFEAT banners, the music of a round that starts, and the sounds of the grenades and the bomb, for assets-local/ready; run after prepare_assets.py, which empties the folders.

python tools/prepare_victory.py <Source2Viewer-CLI.exe> <CS2>/game/csgo

Needs numpy and PyAV, which reads .mp3 and .webm. CS2 is only read.
"""
import pathlib, subprocess, sys, tempfile

import numpy as np
from prepare_media import read_frames, read_sound, write_picture, write_sound

cli, game = sys.argv[1:3]
ready = pathlib.Path(__file__).resolve().parent.parent / "assets-local" / "ready"
SOUNDS = {
    "victory": "sounds/music/valve_cs2_01/wonround", "defeat": "sounds/music/valve_cs2_01/lostround",
    # SmokeGrenade.Draw and .Throw, Flashbang.Throw, HEGrenade.Draw and .Throw
    "smoke_draw": "sounds/weapons/smokegrenade/smoke_grenade_draw_exp_01", "smoke_throw": "sounds/weapons/smokegrenade/smoke_grenade_throw_04",
    "flashbang_throw": "sounds/weapons/flashbang/flashbang_throw_03",
    "hegrenade_draw": "sounds/weapons/hegrenade/hegrenade_draw_06", "hegrenade_throw": "sounds/items/weapon_hegrenade_throw",
    "m4a4_draw": "sounds/weapons/m4a1/m4a1_draw",
    # what CS2's draw motions name first: Draw.Large.Teeth, KnifePush.Draw.Light, Draw.Small for two of them, Draw.Turn; and KnifePush.Swish.Light
    "bowie_draw": "sounds/weapons/knife/weapon_knife_draw_heavyteeth_03", "push_draw": "sounds/weapons/knife/weapon_knife_draw_small_clean_01",
    "skeleton_draw": "sounds/weapons/knife/weapon_knife_draw_small_clean_02", "talon_draw": "sounds/weapons/knife/weapon_knife_draw_small_clean_03",
    "kukri_draw": "sounds/weapons/knife/knife_inspect_turn_01", **{f"push_swing_{n}": f"sounds/weapons/knife_push/knife_push_swish_0{n}" for n in (1, 2, 3)},
    # C4.Draw and C4.KeyPressQuiet
    "c4_draw": "sounds/weapons/c4/c4_draw_04", **{f"c4_key_{n}": f"sounds/weapons/c4/key_press{n}" for n in range(1, 8)},
}
# Music.StartAction: CS2 ends it after ten seconds, over three
START_MUSIC = {f"start_{n}": f"sounds/music/valve_cs2_01/startaction_0{n}" for n in (1, 2)}
START_SECONDS, START_FADE = 10, 3
RATE = 44100
GLITCHES = 10  # of the 30 frames of its one second


def save(light, target):
    """White, as strong as the picture is bright: the mod gives it its colour."""
    write_picture(np.dstack([np.ones((*light.shape, 3)), light]), target)


with tempfile.TemporaryDirectory() as tmp:
    tmp = pathlib.Path(tmp)
    subprocess.run([cli, "-i", str(pathlib.Path(game, "pak01_dir.vpk")), "-o", str(tmp), "-d", "-q", "-f", ",".join(source + ".vsnd_c" for source in [*SOUNDS.values(), *START_MUSIC.values()])], check=True)
    for name, source in SOUNDS.items():
        write_sound(read_sound(tmp / (source + ".mp3"), RATE, 2 if name in ("victory", "defeat") else 1), RATE, ready / "sounds" / f"{name}.wav")
    for name, source in START_MUSIC.items():
        music = read_sound(tmp / (source + ".mp3"), RATE, 2)[:(START_SECONDS + START_FADE) * RATE]
        fade = np.clip((START_SECONDS + START_FADE - np.arange(len(music)) / RATE) / START_FADE, 0, 1)
        write_sound(music * fade[:, None], RATE, ready / "sounds" / f"{name}.wav")
    videos = pathlib.Path(game, "panorama", "videos")
    light = read_frames(videos / "linemap.webm")[-1].max(axis=2)
    middle, half = light.shape[0] // 2, round(light.shape[1] * 90 / 804 / 2)  # CS2 shows it 804 wide in a banner 90 high
    save(light[middle - half:middle + half], ready / "hud" / "lines.png")
    glitch = read_frames(videos / "digital_glitch.webm")
    for i in range(GLITCHES):
        light = glitch[len(glitch) * i // GLITCHES].max(axis=2)
        middle = (light.shape[0] + 1) // 2
        save(light[middle - 45:middle + 45], ready / "hud" / f"glitch_{i}.png")
print("victory ready", sorted(p.name for p in (ready / "hud").iterdir()))
import runpy
runpy.run_path(str(pathlib.Path(__file__).with_name("prepare_icons.py")))

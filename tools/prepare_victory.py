"""Music and moving pictures of CS2's VICTORY and DEFEAT banners, the music of a round that starts, and the sounds of the grenades and the bomb, for assets-local/ready; run after prepare_assets.py, which empties the folders.

blender -b --factory-startup -P tools/prepare_victory.py -- <Source2Viewer-CLI.exe> <CS2>/game/csgo

Blender is used because it reads .mp3 and .webm. CS2 is only read.
"""
import pathlib, subprocess, sys, tempfile

import aud, bpy
import numpy as np

cli, game = sys.argv[sys.argv.index("--") + 1:][:2]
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
GLITCHES = 10  # of the 30 frames of its one second


def frames(video, numbers, folder):
    """Frames of a video as arrays with the lowest row first."""
    scene = bpy.data.scenes.new(video.stem)
    movie = bpy.data.movieclips.load(str(video))
    width, height = movie.size
    scene.render.resolution_x, scene.render.resolution_y, scene.render.resolution_percentage = width, height, 100
    scene.view_settings.view_transform = "Standard"
    scene.render.image_settings.file_format = "PNG"
    editor = scene.sequence_editor_create()
    editor.strips.new_movie(name="video", filepath=str(video), channel=1, frame_start=1)
    for number in numbers(movie.frame_duration):
        scene.frame_start = scene.frame_end = number
        scene.render.filepath = str(folder / f"{video.stem}_")
        bpy.ops.render.render(animation=True, scene=scene.name)  # a still would always be the first frame
        image = bpy.data.images.load(scene.render.frame_path(frame=number))
        pixels = np.empty(width * height * 4, dtype=np.float32)
        image.pixels.foreach_get(pixels)
        yield pixels.reshape(height, width, 4)


def save(light, target):
    """White, as strong as the picture is bright: the mod gives it its colour."""
    height, width = light.shape
    image = bpy.data.images.new(target.stem, width, height, alpha=True)
    image.alpha_mode = "STRAIGHT"
    image.pixels.foreach_set(np.dstack([np.ones((height, width, 3)), light]).astype(np.float32).ravel())
    image.filepath_raw, image.file_format = str(target), "PNG"
    image.save()


with tempfile.TemporaryDirectory() as tmp:
    tmp = pathlib.Path(tmp)
    subprocess.run([cli, "-i", str(pathlib.Path(game, "pak01_dir.vpk")), "-o", str(tmp), "-d", "-q", "-f", ",".join(source + ".vsnd_c" for source in [*SOUNDS.values(), *START_MUSIC.values()])], check=True)
    for name, source in SOUNDS.items():
        aud.Sound(str(tmp / (source + ".mp3"))).write(str(ready / "sounds" / f"{name}.wav"), 44100, 2 if name in ("victory", "defeat") else 1, aud.FORMAT_S16, aud.CONTAINER_WAV, aud.CODEC_PCM)
    for name, source in START_MUSIC.items():
        music = aud.Sound(str(tmp / (source + ".mp3"))).limit(0, START_SECONDS + START_FADE).fadeout(START_SECONDS, START_FADE)
        music.write(str(ready / "sounds" / f"{name}.wav"), 44100, 2, aud.FORMAT_S16, aud.CONTAINER_WAV, aud.CODEC_PCM)
    videos = pathlib.Path(game, "panorama", "videos")
    for picture in frames(videos / "linemap.webm", lambda count: [count], tmp):
        light = picture[..., :3].max(axis=2)
        middle, half = light.shape[0] // 2, round(light.shape[1] * 90 / 804 / 2)  # CS2 shows it 804 wide in a banner 90 high
        save(light[middle - half:middle + half], ready / "hud" / "lines.png")
    for i, picture in enumerate(frames(videos / "digital_glitch.webm", lambda count: [1 + count * k // GLITCHES for k in range(GLITCHES)], tmp)):
        light = picture[..., :3].max(axis=2)
        middle = light.shape[0] // 2
        save(light[middle - 45:middle + 45], ready / "hud" / f"glitch_{i}.png")
print("victory ready", sorted(p.name for p in (ready / "hud").iterdir()))
import runpy
runpy.run_path(str(pathlib.Path(__file__).with_name("prepare_icons.py")))

"""One picture with the relief, the roughness and the crevices for every colour picture in assets-local/ready; run after prepare_assets.py.

blender -b --factory-startup -P tools/prepare_surfaces.py

Blender is used because it brings numpy and reads .png. <colour>_detail.png holds the normal's x and y, the roughness and the
ambient occlusion. The colour picture gets what the surface is into its alpha: 1 cloth, 0.75 anything else, 0.5 metal.
"""
import json, pathlib, shutil

import bpy
import numpy as np

local = pathlib.Path(__file__).resolve().parent.parent / "assets-local"
source = local / "surfaces"
LARGEST = 2048


def read(name):
    image = bpy.data.images.load(str(source / name))
    image.colorspace_settings.name = "Non-Color"
    image.alpha_mode = "CHANNEL_PACKED"
    width, height = image.size
    pixels = np.empty(width * height * 4, dtype=np.float32)
    image.pixels.foreach_get(pixels)
    bpy.data.images.remove(image)
    pixels = pixels.reshape(height, width, 4)
    while max(pixels.shape[:2]) > LARGEST:
        pixels = (pixels[::2, ::2] + pixels[1::2, ::2] + pixels[::2, 1::2] + pixels[1::2, 1::2]) / 4
    return pixels


def fit(pixels, height, width):
    """All sides are powers of two: larger ones are averaged, smaller ones repeated."""
    for axis, wanted in ((0, height), (1, width)):
        have = pixels.shape[axis]
        if have > wanted:
            shape = list(pixels.shape)
            shape[axis:axis + 1] = [wanted, have // wanted]
            pixels = pixels.reshape(shape).mean(axis + 1)
        elif have < wanted:
            pixels = np.repeat(pixels, wanted // have, axis)
    return pixels


def write(pixels, target):
    height, width = pixels.shape[:2]
    image = bpy.data.images.new("out", width, height, alpha=True)
    image.colorspace_settings.name = "Non-Color"
    image.alpha_mode = "CHANNEL_PACKED"
    image.pixels.foreach_set(pixels.astype(np.float32).ravel())
    image.filepath_raw, image.file_format = str(target), "PNG"
    image.save()
    bpy.data.images.remove(image)


done = {}
for surface in json.loads((source / "surfaces.json").read_text(encoding="utf-8")):
    folder, colour = local / "ready" / surface["model"], surface["colour"]
    detail = pathlib.Path(colour).stem + "_detail.png"
    same = tuple(surface[key] for key in ("normal", "occlusion", "metal", "character"))
    if colour in done:
        before, where = done[colour]
        if before != same:
            raise SystemExit(f"{colour} has two different surfaces")
        for name in {colour, detail}:
            if where != folder:
                shutil.copyfile(where / name, folder / name)
        continue
    normal, occlusion, metal, look = (read(surface[key]) for key in ("normal", "occlusion", "metal", "colour"))
    if surface["character"]:  # csgo_character: roughness with the normal, metal and cloth in the other one
        rough, metallic, cloth = normal[..., 3:4], metal[..., 1:2], metal[..., 2:3]
    else:  # csgo_weapon
        rough, metallic, cloth = metal[..., 0:1], metal[..., 1:2], np.zeros_like(metal[..., 0:1])
    height, width = (max(p.shape[axis] for p in (normal, occlusion, metal)) for axis in (0, 1))
    write(np.concatenate([fit(p, height, width) for p in (normal[..., :2], rough, occlusion[..., :1])], 2), folder / detail)
    kind = 0.75 + 0.25 * fit(cloth, *look.shape[:2]) * (1 - fit(metallic, *look.shape[:2])) - 0.25 * fit(metallic, *look.shape[:2])
    write(np.concatenate([look[..., :3], kind], 2), folder / colour)
    done[colour] = (same, folder)
    print("surface", folder.name, detail, width, height)

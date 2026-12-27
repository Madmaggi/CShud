"""The user's own pictures for the cards of keys and blessings, for assets-local/ready/hud. prepare_victory.py ends with this.

blender -b --factory-startup -P tools/prepare_icons.py

Reads witherkey, bloodkey and blessing (.png, whatever is really in them) from assets-local/icons; Blender is used because they are WebP.
"""
import pathlib

import bpy
import numpy as np

folder = pathlib.Path(__file__).resolve().parent.parent / "assets-local"
ICONS = {"witherkey": "card_wither", "bloodkey": "card_blood", "blessing": "card_blessing"}
SMALL, LARGE = 52, 156  # twice what they are on a screen 1080 high: on a card, and on the large one that turns


def read(path):
    """Rows from the top; colours times alpha."""
    image = bpy.data.images.load(str(path))
    width, height = image.size
    pixels = np.empty(width * height * 4, dtype=np.float32)
    image.pixels.foreach_get(pixels)
    pixels = pixels.reshape(height, width, 4)[::-1].copy()
    pixels[..., :3] *= pixels[..., 3:]
    return pixels


def square(pixels):
    """Only the drawn part, in the middle of a square. Single stray pixels at the edge do not count."""
    solid = pixels[..., 3] > 0.5
    rows, columns = np.flatnonzero(solid.sum(axis=1) > 3), np.flatnonzero(solid.sum(axis=0) > 3)
    part = pixels[rows[0]:rows[-1] + 1, columns[0]:columns[-1] + 1]
    size = max(part.shape[:2])
    out = np.zeros((size, size, 4), dtype=np.float32)
    y, x = (size - part.shape[0]) // 2, (size - part.shape[1]) // 2
    out[y:y + part.shape[0], x:x + part.shape[1]] = part
    return out


def resized(pixels, size):
    """Mean over the area of each new pixel."""
    def shares(old):
        edges = np.arange(size + 1) * old / size
        return np.clip(np.minimum(edges[1:, None], np.arange(1, old + 1)) - np.maximum(edges[:-1, None], np.arange(old)), 0, None) * size / old
    return np.einsum("yi,xj,ijc->yxc", shares(pixels.shape[0]), shares(pixels.shape[1]), pixels)


def blurred(light, radius):
    kernel = np.ones(2 * radius + 1) / (2 * radius + 1)
    for _ in range(3):
        for axis in (0, 1):
            light = np.apply_along_axis(lambda line: np.convolve(line, kernel, "same"), axis, light)
    return light


def save(pixels, name):
    height, width = pixels.shape[:2]
    out = pixels.copy()
    out[..., :3] /= np.maximum(out[..., 3:], 1e-6)
    image = bpy.data.images.new(name, width, height, alpha=True)
    image.alpha_mode = "STRAIGHT"
    image.pixels.foreach_set(np.clip(out[::-1], 0, 1).astype(np.float32).ravel())
    image.filepath_raw, image.file_format = str(folder / "ready" / "hud" / f"{name}.png"), "PNG"
    image.save()


def white(light):
    return np.dstack([light, light, light, light])


def glow(wide, tall, around, radius, name):
    light = np.zeros((tall + 2 * around, wide + 2 * around))
    light[around:-around, around:-around] = 1
    save(white(blurred(light, radius)), name)


for source, name in ICONS.items():
    path = folder / "icons" / f"{source}.png"
    if not path.exists():
        print(f"no {path}: the card keeps CS2's own sign")
        continue
    picture = square(read(path))
    save(resized(picture, SMALL), name)
    save(resized(picture, LARGE), name + "_large")
glow(68, 92, 28, 6, "card_glow")  # the card is 34 by 46, twice as large here
print("icons ready")

"""Paints the knives with CS2's own finishes, for assets-local/ready/<knife>/skins; run after prepare_surfaces.py.

blender -b --factory-startup -P tools/prepare_skins.py -- <Source2Viewer-CLI.exe> <pak01_dir.vpk> [knives, else all]

CS2 paints a weapon while it runs (csgo_customweapon.vfx) out of a pattern, four colours and pictures that tell where a
knife may be painted. This does the same once, for the styles that the finishes here have. What the shader does with its
numbers cannot be read, so the mixing is worked out from the pictures: the place of the fade on the blade is an estimate.
"""
import functools, math, pathlib, re, subprocess, sys, tempfile

import bpy
import numpy as np

KNIVES = {name: f"weapons/models/knife/knife_{name}/materials/composite_inputs/knife_{name}_composite_inputs" for name in
          ("karambit", "butterfly", "bowie", "push", "skeleton", "kukri", "talon")}
PAINTS = "materials/models/weapons/customization/paints/vmats/"
SKINS = {"fade": "aa_fade", "doppler": "am_doppler_phase2", "marble": "am_marble_fade", "tiger": "an_tiger_orange", "web": "hy_webs_knife"}
SIZE, DETAIL = 2048, 1024
SPRAYED, PRINTED = "5", "1"  # F_PAINT_STYLE: a fade over the length, and paint that is not metal; the others lie on the picture of the knife


def read(path):
    """Rows from the top."""
    image = bpy.data.images.load(str(path), check_existing=False)
    image.colorspace_settings.name = "Non-Color"
    image.alpha_mode = "CHANNEL_PACKED"
    width, height = image.size
    pixels = np.empty(width * height * 4, dtype=np.float32)
    image.pixels.foreach_get(pixels)
    bpy.data.images.remove(image)
    return pixels.reshape(height, width, 4)[::-1]


def write(pixels, target):
    height, width = pixels.shape[:2]
    image = bpy.data.images.new("out", width, height, alpha=True)
    image.colorspace_settings.name = "Non-Color"
    image.alpha_mode = "CHANNEL_PACKED"
    image.pixels.foreach_set(np.clip(pixels[::-1], 0, 1).astype(np.float32).ravel())
    image.filepath_raw, image.file_format = str(target), "PNG"
    image.save()
    bpy.data.images.remove(image)


def sample(picture, u, v, repeat):
    height, width = picture.shape[:2]
    x, y = u * width - 0.5, v * height - 0.5
    left, top = np.floor(x).astype(int), np.floor(y).astype(int)
    a, b = (x - left)[..., None].astype(np.float32), (y - top)[..., None].astype(np.float32)
    at = lambda i, j: picture[j % height, i % width] if repeat else picture[np.clip(j, 0, height - 1), np.clip(i, 0, width - 1)]
    return (at(left, top) * (1 - a) + at(left + 1, top) * a) * (1 - b) + (at(left, top + 1) * (1 - a) + at(left + 1, top + 1) * a) * b


def sized(picture, size):
    if picture.shape[0] == size:
        return picture
    if picture.shape[0] > size:
        n = picture.shape[0] // size
        return picture.reshape(size, n, size, n, -1).mean((1, 3))
    at = (np.arange(size) + 0.5) / size
    return sample(picture, *np.meshgrid(at, at), False)


class Material:
    def __init__(self, folder, name):
        self.folder, self.text = folder, (folder / (name + ".vmat")).read_text(encoding="utf-8")

    def value(self, name, default=None):
        found = re.search(rf'"{name}"\s+"([^"]*)"', self.text)
        return found[1] if found else default

    def numbers(self, name):
        return [float(n) for n in self.value(name).strip("[]").split()]

    @functools.lru_cache(None)
    def picture(self, name, size=0):
        picture = read(self.folder / self.value(name))
        return sized(picture, size) if size else picture


def turned(u, v, degrees):
    c, s = math.cos(math.radians(degrees)), math.sin(math.radians(degrees))
    u, v = u - 0.5, v - 0.5
    return u * c - v * s + 0.5, u * s + v * c + 0.5


def along(place, painted):
    """0 at the handle, 1 at the tip, a little aslant, as CS2 sprays a fade."""
    spread = [np.ptp(np.quantile(place[..., i][painted], (0.02, 0.98))) for i in range(3)]
    length = int(np.argmax(spread))
    across = 1 if length == 2 else 2
    way = place[..., length] + 0.35 * place[..., across]
    low, high = np.quantile(way[painted], (0.02, 0.98))
    return (way - low) / (high - low)


def paint(knife, paint):
    masks, colour = knife.picture("TextureMasks1", SIZE), knife.picture("TextureColor1", SIZE)
    if knife.value("F_SEPARATE_CHANNEL_INPUTS") == "1":
        cavity, bare = (knife.picture(name, SIZE)[..., :1] for name in ("TextureCavity1", "TextureNoPaint1"))
    else:
        packed = knife.picture("TextureAmbientOcclusion1", SIZE)
        cavity, bare = packed[..., :1], packed[..., 3:]
    cover = masks[..., :1] * (1 - 0.8 * bare)
    at = (np.arange(SIZE) + 0.5) / SIZE
    u, v = np.meshgrid(at, at)
    pattern, style = paint.picture("TexturePattern"), paint.value("F_PAINT_STYLE")
    if style == SPRAYED:
        place = np.clip(knife.picture("TexturePosition1", SIZE), 0, 1)
        t = along(place, masks[..., 0] > 0.5)
        look = sample(pattern, 0.06 + 0.92 * t, v, False)
    else:
        scale = float(paint.value("g_flPatternTexCoordScale"))
        if paint.value("g_bIgnoreWeaponSizeScale") != "1":
            scale *= float(knife.value("g_flUvScale1"))
        shift = paint.numbers("g_vPatternTexCoordOffset")
        u, v = turned(u, v, float(paint.value("g_flPatternTexCoordRotation")))
        look = sample(pattern, u * scale + shift[0], v * scale + shift[1], True)
    if "smoke" in paint.value("TexturePattern"):
        look = look / 0.72  # its brightest
    colours = [np.array(paint.numbers(f"g_vColor{i}")[:3], dtype=np.float32) for i in range(4)]
    if style == PRINTED:
        colours[1:] = [colour / 2 for colour in colours[1:]]  # or the lines are lost on the dark red in the light of Minecraft
    done = np.broadcast_to(colours[0], (*look.shape[:2], 3))
    for i in range(3):
        part = np.clip(look[..., i:i + 1], 0, 1)
        done = done * (1 - part) + colours[i + 1] * part
    if "smoke" in paint.value("TexturePattern"):  # dark between the wisps
        done = done * (0.12 + 0.88 * np.clip(look[..., :3].max(-1, keepdims=True) * 1.15, 0, 1))
    done = done * (0.55 + 0.9 * cavity)
    rough, metal = (knife.picture(name, SIZE)[..., :1] for name in ("TextureRoughness1", "TextureMetalness1"))
    rough = rough * (1 - cover) + float(paint.value("g_flPaintRoughness")) * cover
    metal = metal * (1 - cover) + (0 if style == PRINTED else 1) * cover
    return np.concatenate([colour[..., :3] * (1 - cover) + done * cover, 0.75 - 0.25 * metal], 2), rough


def main():
    cli, vpk, *only = sys.argv[sys.argv.index("--") + 1:]
    ready = pathlib.Path(__file__).resolve().parent.parent / "assets-local" / "ready"
    with tempfile.TemporaryDirectory() as tmp:
        tmp = pathlib.Path(tmp)
        files = ",".join(f + ".vmat_c" for f in [*KNIVES.values(), *(PAINTS + paint for paint in SKINS.values())])
        subprocess.run([cli, "-i", vpk, "-o", str(tmp), "-d", "-q", "-f", files], check=True, stdout=subprocess.DEVNULL)
        for name, inputs in KNIVES.items():
            if only and name not in only:
                continue
            knife = Material(tmp, inputs)
            detail = next((ready / name).glob("*_detail.png"))
            relief = sized(read(detail), DETAIL)
            out = ready / name / "skins"
            out.mkdir(parents=True, exist_ok=True)
            for skin, source in SKINS.items():
                look, rough = paint(knife, Material(tmp, PAINTS + source))
                write(look, out / f"{skin}.png")
                write(np.concatenate([relief[..., :2], sized(rough, DETAIL), relief[..., 3:]], 2), out / f"{skin}_detail.png")
            print("skins", name, flush=True)


if __name__ == "__main__":
    main()

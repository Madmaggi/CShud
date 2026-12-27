"""The two pictures of the notice when the mimic dies, for assets-local/ready/hud.

blender -b --factory-startup -P tools/prepare_mimic.py -- <Source2Viewer-CLI.exe> <...\\game\\csgo\\pak01_dir.vpk> [Mimic.webp]

headshot: the sign of CS2's kill feed. mimic: the head of a picture of your own, if one is given. After prepare_assets.py, which empties the folder.
"""
import pathlib
import subprocess
import sys
import tempfile

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import bpy
from prepare_assets import write_icon, write_png

SIGN = "panorama/images/hud/deathnotice/icon_headshot"
SIZE = 88  # pixels; the head is about 3 of them wide for each of its own in the display


def head(source, target):
    image = bpy.data.images.load(str(source))
    image.alpha_mode = "CHANNEL_PACKED"
    width, height = image.size
    pixels = list(image.pixels)
    side = min(width, height)  # the head is as high as the picture is wide

    def pixel(x, y):
        left, right, top, bottom = x * side // SIZE, max(x * side // SIZE + 1, (x + 1) * side // SIZE), y * side // SIZE, max(y * side // SIZE + 1, (y + 1) * side // SIZE)
        total = [0.0] * 4
        for j in range(top, bottom):
            for i in range(left, right):
                at = 4 * ((height - 1 - j) * width + i)
                alpha = pixels[at + 3] if j < 262 or side != 268 else 0.0
                for k in range(3):
                    total[k] += pixels[at + k] * alpha
                total[3] += alpha
        count = (right - left) * (bottom - top)
        return (*(round(255 * c / total[3]) if total[3] else 0 for c in total[:3]), round(255 * total[3] / count))
    write_png(target, SIZE, SIZE, pixel)


def main():
    cli, vpk, *picture = sys.argv[sys.argv.index("--") + 1:]
    out = pathlib.Path(__file__).resolve().parent.parent / "assets-local" / "ready" / "hud"
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run([cli, "-i", vpk, "-o", tmp, "-e", "vsvg_c", "-d", "-q", "-f", SIGN + ".vsvg_c"], check=True)
        write_icon(pathlib.Path(tmp, SIGN + ".svg").read_text(encoding="iso-8859-1"), 72, out / "headshot.png")
    if picture:
        head(pathlib.Path(picture[0]), out / "mimic.png")


main()

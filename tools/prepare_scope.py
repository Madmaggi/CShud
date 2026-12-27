"""What looking through the scope of the AWP needs from CS2, for assets-local/ready: three pictures and two sounds.

python tools/prepare_scope.py <Source2Viewer-CLI.exe> <...\\game\\csgo\\pak01_dir.vpk>

After prepare_assets.py, which empties the folders.
"""
import pathlib
import shutil
import subprocess
import sys
import tempfile

from prepare_assets import copy_sound

PICTURES = {"scope_circle": "scope_circle_png", "scope_lens": "scope_lens_tga", "scope_blur": "scope_line_blur_tga"}
SOUNDS = {"awp_zoom_in": "zoom", "awp_zoom_out": "awp_zoom_out"}  # Weapon_AWP.Zoom and .ZoomOut


def main():
    cli, vpk = sys.argv[1:3]
    ready = pathlib.Path(__file__).resolve().parent.parent / "assets-local" / "ready"
    pictures, sounds = "panorama/images/hud/scope", "sounds/weapons/awp"
    with tempfile.TemporaryDirectory() as tmp:
        files = [f"{pictures}/{source}.vtex_c" for source in PICTURES.values()] + [f"{sounds}/{source}.vsnd_c" for source in SOUNDS.values()]
        subprocess.run([cli, "-i", vpk, "-o", tmp, "-d", "-q", "-f", ",".join(files)], check=True)
        for name, source in PICTURES.items():
            shutil.copyfile(pathlib.Path(tmp, pictures, source + ".png"), ready / "hud" / (name + ".png"))
        for name, source in SOUNDS.items():
            copy_sound(pathlib.Path(tmp, sounds, source + ".wav"), ready / "sounds" / (name + ".wav"), 1)


if __name__ == "__main__":
    main()

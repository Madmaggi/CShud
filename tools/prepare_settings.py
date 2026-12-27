"""What the screen for the settings needs from CS2, for assets-local/ready: two pictures, five sounds and the Japanese font.

python tools/prepare_settings.py <Source2Viewer-CLI.exe> <...\\game\\csgo\\pak01_dir.vpk>

After prepare_assets.py, which empties the folders.
"""
import pathlib
import shutil
import subprocess
import sys
import tempfile

from prepare_assets import copy_sound, write_icon

PICTURES = {"reset": ("panorama/images/icons/ui/recent", 48), "expand": ("panorama/images/icons/ui/expand", 32)}
# UIPanorama.submenu_select, .submenu_dropdown_select, .submenu_dropdown_option_select and .loadout_sector_scroll
SOUNDS = {"menu_tab": "submenu_select_01", "menu_open": "submenu_dropdown_select_01", "menu_pick": "submenu_dropdown_option_select_01", "menu_hover": "itemtile_rollover_09",
          "menu_show": "sidemenu_slidein_01"}
FONTS = ("notosansjp-regular.ttf", "notosansjp-bold.ttf")


def main():
    cli, vpk = sys.argv[1:3]
    ready = pathlib.Path(__file__).resolve().parent.parent / "assets-local" / "ready"
    with tempfile.TemporaryDirectory() as tmp:
        files = [file + ".vsvg_c" for file, _ in PICTURES.values()] + [f"sounds/ui/panorama/{source}.vsnd_c" for source in SOUNDS.values()]
        subprocess.run([cli, "-i", vpk, "-o", tmp, "-d", "-q", "-f", ",".join(files)], check=True)
        for name, (file, height) in PICTURES.items():
            svg = pathlib.Path(tmp, file + ".svg").read_text(encoding="iso-8859-1")
            # the two halves of the arrow overlap where they meet; "evenodd" is about each of them alone
            write_icon(svg.replace("evenodd", "nonzero"), height, ready / "hud" / (name + ".png"))
        for name, source in SOUNDS.items():
            copy_sound(pathlib.Path(tmp, "sounds", "ui", "panorama", source + ".wav"), ready / "sounds" / (name + ".wav"), 1)
    (ready / "fonts").mkdir(exist_ok=True)
    for font in FONTS:
        shutil.copyfile(pathlib.Path(vpk).parent / "panorama" / "fonts" / font, ready / "fonts" / font)


if __name__ == "__main__":
    main()

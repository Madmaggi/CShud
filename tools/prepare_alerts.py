"""The sounds of the alerts, for assets-local/ready/sounds.

python tools/prepare_alerts.py <Source2Viewer-CLI.exe> <...\\game\\csgo\\pak01_dir.vpk>

After prepare_assets.py, which empties the folders.
"""
import pathlib
import subprocess
import sys
import tempfile

from prepare_assets import copy_sound

# by the name the mod uses: the file, and how much louder it is made, as some of them are quiet
SOUNDS = {"alert_score": ("ui/coin_pickup_01", 1), "alert_mobs": ("ui/lobby_notification_matchready", 1), "alert_enraged": ("buttons/bell1", 1),
          "alert_dragon": ("weapons/c4/c4_beep2", 3), "alert_dragon_now": ("weapons/c4/c4_disarmfinish", 1),
          "alert_leaped": ("ui/panorama/ping_alert_01", 2.8), "alert_all_leaped": ("ui/competitive_accept_beep", 1),
          "alert_complete": ("ui/panorama/claim_gift_01", 1), "alert_mimic": ("player/headshot_noarmor_01", 1),
          "alert_key": ("ui/panorama/inventory_new_item_accept_01", 1), "alert_saved": ("player/headshot_armor_e1", 1.9), "alert_ready": ("ui/panorama/radial_canselect_01", 1)}


def main():
    cli, vpk = sys.argv[1:3]
    ready = pathlib.Path(__file__).resolve().parent.parent / "assets-local" / "ready" / "sounds"
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run([cli, "-i", vpk, "-o", tmp, "-d", "-q", "-f", ",".join(f"sounds/{source}.vsnd_c" for source, _ in SOUNDS.values())], check=True)
        for name, (source, gain) in SOUNDS.items():
            copy_sound(pathlib.Path(tmp, "sounds", source + ".wav"), ready / (name + ".wav"), gain)


if __name__ == "__main__":
    main()

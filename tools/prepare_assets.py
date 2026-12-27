"""Exports what the mod needs from an installed CS2 into assets-local/ready (never committed, never in the jar).

py -I tools/prepare_assets.py <Source2Viewer-CLI.exe> <CS2>/game/csgo/pak01_dir.vpk

CS2 is only read. The result: one folder per model with its .glb and its colour textures,
a folder with the sounds, and one with the pictures for the HUD.
"""
import array, json, math, pathlib, re, shutil, struct, subprocess, sys, tempfile, wave, zlib

DIRS = ["n", "ne", "e", "se", "s", "sw", "w", "nw"]
CLIPS = []
for w in ("knife", "rifle", "pistol"):
    CLIPS += [f"idle_{w}", f"idle_crouch_{w}", f"inair_stand_{w}"]
    CLIPS += [f"{move}_{d}_{w}" for move in ("run", "walk", "crouch") for d in DIRS]
CLIPS += ["frontswing_knife", "frontswing_b_knife"]
# first person
CLIPS += ["draw_karambit", "idle1_karambit", "light_miss1_karambit", "light_miss2_karambit", "draw_ak", "idle_ak", "shoot1_ak"]
CLIPS += ["draw_awp", "idle_awp", "shoot1_awp"]
CLIPS += [f"{motion}_butterfly" for motion in ("draw", "idle1", "light_miss1", "light_miss2", "lookat01", "lookat02", "lookat03")]
CLIPS += [f"{motion}_{grenade}" for motion in ("draw", "idle", "throw_overhand") for grenade in ("smoke", "flashbang", "hegrenade")]
CLIPS += ["draw_glock", "idle_glock", "shoot1_glock", "draw_c4", "idle_c4", "plant_c4"]
CLIPS += [f"{motion}_{gun}" for motion in ("draw", "idle", "shoot1", "lookat01") for gun in ("deagle", "m4a4", "mp9", "taser")]
CLIPS += [f"{motion}_{knife}" for motion in ("draw", "idle1", "light_miss1", "light_miss2", "lookat01") for knife in ("bowie", "push", "skeleton", "kukri", "talon")]
CLIPS += ["lookat02_deagle", "lookat02_skeleton", "lookat02_talon"]
CLIPS += ["throw_overhand_grenade", "planting"]  # seen from outside
for w in ("knife", "rifle", "pistol"):
    CLIPS += [f"jump_{d}_{w}" for d in ("stand", "n", "e", "s", "w")]
    CLIPS += [f"turn_{side}_{turn}_{pose}{w}" for side in ("left", "right") for turn in ("45", "loop_90", "loop_180") for pose in ("", "crouch_")]
    CLIPS += [f"flinch_{hit}" + ("" if w == "rifle" else f"_{w}") for hit in ("head", "chest", "stomach", "chest_rear", "chest_left", "chest_right")]
# looking at the weapon, in first person
CLIPS += ["lookat01_karambit", "lookat01_ak", "lookat03_ak", "lookat01_awp", "lookat01_glock"]
CLIPS += [f"lookat0{n}_{what}" for n in (1, 2) for what in ("c4", "smoke", "flashbang", "hegrenade")]
# after a won match: those that stay where they begin
CLIPS += [f"celebrate_{name}" for name in ("goggles_idle01", "goggles_idle02", "goggles_idle03", "goggles_idle04", "goggles_idle05",
                                           "rouchard_idle03", "rouchard_idle04", "wet_sox_idle01", "wet_sox_idle03", "ricksaw_start")]
# the exporter leaves these out of the model (no motion graph names them), see add_deaths
DEATHS = ["death_chest_a", "death_chest_b", "death_gut_a", "death_gut_b"]
DEATH_FOLDER = "animation/anims/world/shared/"

MODELS = {
    "sas": ("agents/models/ctm_sas/ctm_sas.vmdl_c", CLIPS, "person_"),
    # only what they look like: they move with the skeleton and the motions of the first
    **{f"phoenix_{i}": (f"agents/models/tm_phoenix/tm_phoenix{variant}.vmdl_c", ["none"], "person_")
       for i, variant in enumerate(("", "_varianta", "_variantb", "_variantc", "_variantd"), 1)},
    "karambit": ("weapons/models/knife/knife_karambit/weapon_knife_karambit.vmdl_c", ["none"], ""),
    "ak47": ("weapons/models/ak47/weapon_rif_ak47.vmdl_c", ["none"], "body_legacy"),
    "awp": ("weapons/models/awp/weapon_snip_awp.vmdl_c", ["none"], "body_legacy"),
    "butterfly": ("weapons/models/knife/knife_butterfly/weapon_knife_butterfly.vmdl_c", ["none"], "body_legacy"),
    "glock18": ("weapons/models/glock18/weapon_pist_glock18.vmdl_c", ["none"], "body_legacy"),
    "deagle": ("weapons/models/deagle/weapon_pist_deagle.vmdl_c", ["none"], "body_legacy"),
    "m4a4": ("weapons/models/m4a4/weapon_rif_m4a4.vmdl_c", ["none"], "body_legacy"),
    "mp9": ("weapons/models/mp9/weapon_smg_mp9.vmdl_c", ["none"], "body_legacy"),
    "taser": ("weapons/models/taser/weapon_pist_taser.vmdl_c", ["none"], ""),
    **{knife: (f"weapons/models/knife/knife_{knife}/weapon_knife_{knife}.vmdl_c", ["none"], "") for knife in ("bowie", "push", "skeleton", "kukri", "talon")},
    "c4": ("weapons/models/c4/weapon_c4.vmdl_c", ["none"], ""),
    "smoke": ("weapons/models/grenade/smokegrenade/weapon_smokegrenade.vmdl_c", ["none"], ""),
    "flashbang": ("weapons/models/grenade/flashbang/weapon_flashbang.vmdl_c", ["none"], ""),
    "hegrenade": ("weapons/models/grenade/hegrenade/weapon_hegrenade.vmdl_c", ["none"], ""),
}


# what CS2 plays for Weapon_Knife.Deploy / .Slash and Weapon_AK47.Draw / .Single
SOUNDS = {
    "knife_draw": "knife/knife_deploy1",
    "knife_swing_1": "knife/knife_slash1", "knife_swing_2": "knife/knife_slash2",
    "gun_draw": "ak47/ak47_draw",
    "gun_shot_1": "ak47/ak47_01", "gun_shot_2": "ak47/ak47_02", "gun_shot_3": "ak47/ak47_04",
    "awp_draw": "awp/awp_draw", "awp_shot_1": "awp/awp_01", "awp_shot_2": "awp/awp_02", "awp_bolt_back": "awp/awp_boltback", "awp_bolt_forward": "awp/awp_boltforward",
    "glock_draw": "glock18/glock_draw", "glock_shot": "glock18/glock_02",
    "deagle_draw": "deagle/de_draw", "deagle_shot_1": "deagle/deagle_01", "deagle_shot_2": "deagle/deagle_02",
    **{f"m4a4_shot_{n}": f"m4a1/m4a1_0{n}" for n in range(1, 5)},
    "mp9_draw": "mp9/mp9_draw", **{f"mp9_shot_{n}": f"mp9/mp9_0{n}" for n in range(1, 5)},
    "taser_draw": "taser/taser_draw", "taser_shot": "taser/taser_shoot",
    "c4_initiate": "c4/c4_initiate", "c4_plant": "c4/c4_plant",
    "flashbang_draw": "flashbang/flashbang_draw",  # those of the other grenades are .mp3, see prepare_victory.py
    "butterfly_draw": "bknife/bknife_draw01",
    # a: taking it out of the hand's rest, b: back to it
    **{f"butterfly_spin_{n}{part}": f"bknife/bknife_look0{n}_{part}" for n in (1, 2, 3) for part in "ab"},
}
# what CS2 plays when something is bought, for the seconds before a match, and what the Phoenix say when a round starts
START_SOUNDS = {"buy": "ui/panorama/radial_menu_buy_03", "pick_up": "ui/panorama/pickup_dropped_weapon", "count": "ui/counter_beep",  # counter_beep_done is silent
                **{f"lets_go_{i}": f"vo/agents/phoenix/radio_letsgo0{i}" for i in range(1, 10)}}
# CS2's colours of the time to buy, for the terrorists: 32 steps each of red (fastest), green and blue
FREEZE = "lighting/postprocessing/correction/cc_freeze_t"
# and those of the first moment after dying; the second, death_cam_phase2, is plain black
DEATH = "lighting/postprocessing/effects/death_cam_phase1"
DEATH_SOUNDS = {f"death_{n}": f"vo/agents/phoenix/t_death0{n}" for n in range(1, 6)}
# being hit: with armour, without, and the flesh CS2 plays along with the latter (Player.DamageBodyArmor.Victim, .DamageBody.Victim, .VictimFlesh)
HURT_SOUNDS = {"hurt_armor": [f"player/kevlar_0{n}" for n in range(1, 9)], "hurt_body": [f"player/player_damagebody_0{n}" for n in range(4, 9)],
               "hurt_flesh": [f"physics/surfaces/mud_impact_bullet{n}" for n in range(1, 5)]}
HURT_LOUDNESS = {"hurt_armor": 0.4, "hurt_body": 0.4, "hurt_flesh": 0.2}  # at the default volume as loud as the game's own (0.2)
SWING_GAIN = 2.5  # far quieter than the others
LONGEST, FADE_OUT = 1.2, 0.5  # seconds: the echo of a shot is cut
LONGER = {"awp_shot_1": 1.8, "awp_shot_2": 1.8, **{f"butterfly_spin_{n}{part}": 2.0 for n in (1, 2, 3) for part in "ab"}}
# muzzle flash: CS2's own pictures (weapon_muzzle_flash_assaultrifle_vent_fp, _huntingrifle_glow and _smoke_small3 use them)
FLASH, GLOW, SMOKE = "materials/effects/muzzleflashx", "materials/particle/particle_glow_04", "materials/particle/smoke1/smoke1"
PISTOL_FLASH = "materials/effects/muzzleflash4"  # weapon_muzzle_flash_pistol_main2

# from what CS2 plays for CT_<material>.StepLeft, eight of each; the names are those of Footsteps.Ground
STEPS = {
    "concrete": ("concrete_ct", range(1, 9)), "tile": ("tile", range(1, 9)), "dirt": ("dirt", range(1, 9)),
    "grass": ("grass", range(1, 8)), "gravel": ("gravel", range(1, 9)), "sand": ("sand", range(1, 9)),
    "snow": ("snow", range(1, 9)), "wood": ("wood", range(1, 9)), "ladder": ("ladder_wood", range(1, 9)),
    "metal": ("metal_solid", range(35, 43)), "grate": ("metal_grate", range(1, 9)),
    "glass": ("glass", (1, 7, 8, 9, 10, 11, 12, 13)), "carpet": ("carpet", (1, 3, 4, 8, 9, 11, 14, 15)), "mud": ("mud", range(1, 9)),
}
# likewise for Land_<material>.StepLeft; for concrete CS2 plays land2 to land4, which are mp3, so another of its files is used
LANDINGS = {
    "concrete": ("land_concrete", (1,)), "tile": ("land_tile", range(1, 6)), "dirt": ("land_dirt", range(1, 6)),
    "grass": ("land_grass", range(1, 6)), "gravel": ("land_gravel", range(1, 6)), "sand": ("land_sand", range(1, 7)),
    "snow": ("land_snow", range(1, 7)), "wood": ("wood", range(9, 16)), "ladder": ("wood", range(9, 16)),
    "metal": ("land_metal_solid", range(1, 7)), "grate": ("land_metal_grate", range(1, 7)),
    "glass": ("land_glass", range(1, 6)), "carpet": ("land_carpet", range(1, 6)), "mud": ("land_mud", range(1, 6)),
}
LANDING_LOUDNESS = 0.2  # twice a step
STEP_LOUDNESS = 0.1  # of the loudest 50 ms, on average per material: CS2's differ up to seven times
STEP_LONGEST, STEP_FADE_OUT = 0.6, 0.25


def ground_sources(name, numbers):
    return [f"sounds/player/footsteps/{name}_{n:02}" for n in numbers]


def loudness(source):
    with wave.open(str(source)) as file:
        window = file.getframerate() // 20 * file.getnchannels()
        samples = array.array("h", file.readframes(file.getnframes()))
    return max(sum(s * s for s in samples[i:i + window]) / window for i in range(0, len(samples), window // 4)) ** 0.5 / 32768


def copy_sound(source, target, gain, longest=LONGEST, fade_out=FADE_OUT):
    with wave.open(str(source)) as file:
        channels, width, rate = file.getnchannels(), file.getsampwidth(), file.getframerate()
        samples = array.array("h", file.readframes(file.getnframes()))
    if width != 2:
        sys.exit(f"{source.name}: not 16 bit")
    samples = array.array("h", (max(-32768, min(32767, int(s * gain))) for s in samples))
    frames = int(longest * rate)
    if len(samples) > frames * channels:
        samples = samples[:frames * channels]
        fade = int(fade_out * rate)
        for i in range((frames - fade) * channels, len(samples)):
            samples[i] = int(samples[i] * (frames - i // channels) / fade)
    with wave.open(str(target), "wb") as file:
        file.setparams((channels, width, rate, 0, "NONE", ""))
        file.writeframes(samples.tobytes())


# CS2's pictures for the HUD, white, by the name the mod uses: file and height in pixels
ICONS = {"health": ("panorama/images/hud/health_cross", 44), "mana": ("panorama/images/icons/ui/pet_effect_lightning", 44),
         "gun": ("panorama/images/icons/equipment/ak47", 80), "knife": ("panorama/images/icons/equipment/knife_karambit", 80),
         "secrets": ("panorama/images/icons/ui/search", 40), "dead": ("panorama/images/icons/ui/kill", 80),
         "key": ("panorama/images/icons/ui/key", 40),
         "awp": ("panorama/images/icons/equipment/awp", 80), "butterfly": ("panorama/images/icons/equipment/knife_butterfly", 80),
         "glock": ("panorama/images/icons/equipment/glock", 80), "c4": ("panorama/images/icons/equipment/c4", 80),
         **{name: (f"panorama/images/icons/equipment/{file}", 80) for name, file in {"deagle": "deagle", "m4a4": "m4a1", "mp9": "mp9", "taser": "taser", "bowie": "knife_bowie",
            "push": "knife_push", "skeleton": "knife_skeleton", "kukri": "knife_kukri", "talon": "knife_widowmaker"}.items()},
         "warning": ("panorama/images/icons/ui/warning", 52), "buyzone": ("panorama/images/icons/ui/buyzone", 96),
         "arrows": ("panorama/images/hud/double_arrows", 32),
         "blessing": ("panorama/images/icons/ui/pet_effect_sparks", 40),
         "solved": ("panorama/images/icons/ui/check", 48), "failed": ("panorama/images/icons/ui/cancel", 48),
         "map_dot": ("panorama/images/icons/ui/map_onmap", 48), "map_arrow": ("panorama/images/icons/ui/map_direction_indicator", 96)}
# CS2's kill cards: the shape, the number of each of the first five, and the pattern on them. In these pictures the card is at 10, 8.4 and 28 by 38 large.
CARD = "panorama/images/hud/kill_"
CARD_PATTERN = "panorama/images/backgrounds/bluedots_large_png"
CARD_PLACE, CARD_SIZE = (10, 8.4), (28, 38)
CARD_PIXELS = (68, 92)  # twice what it is on a screen 1080 high
EMBLEM = "panorama/images/icons/ui/t_logo_1c"
EMBLEM_SIZE, EMBLEM_LOGO, EMBLEM_RING = 128, 96, 6  # twice CS2's 64 pixel circle with a 48 pixel logo and a 3 pixel ring
T_GOLD = (234, 190, 84)  # t-color of CS2's csgostyles.css


def svg_edges(svg, scale, shift):
    """Outlines of the shapes in an .svg as straight edges; only the commands CS2's logo uses."""
    if re.search(r"<(polyline|ellipse|line)\b", svg):
        raise ValueError("a shape this does not know in the .svg")
    edges = []
    shapes = [[float(n) for n in re.findall(r"-?(?:\d+\.?\d*|\.\d+)", points)] for points in re.findall(r'<polygon[^>]*\spoints="([^"]+)"', svg)]
    shapes = [list(zip(n[::2], n[1::2])) for n in shapes]
    for tag, names in (("rect", ("x", "y", "width", "height")), ("circle", ("cx", "cy", "r"))):
        for element in re.findall(rf"<{tag}\b[^>]*>", svg):
            n = [float(re.search(rf'\s{name}="([^"]+)"', element)[1]) for name in names]
            points = ([(n[0], n[1]), (n[0] + n[2], n[1]), (n[0] + n[2], n[1] + n[3]), (n[0], n[1] + n[3])] if tag == "rect"
                          else [(n[0] + n[2] * math.cos(math.tau * i / 24), n[1] + n[2] * math.sin(math.tau * i / 24)) for i in range(24)])
            turned = re.search(r'\stransform="matrix\(([^)]+)\)"', element)
            if turned:
                m = [float(number) for number in re.split(r"[\s,]+", turned[1].strip())]
                points = [(m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]) for x, y in points]
            shapes.append(points)
    for points in shapes:
        edges.extend(zip(points, points[1:] + points[:1]))
    for path in re.findall(r'\sd="([^"]+)"', svg):
        tokens = re.findall(r"[A-Za-z]|-?(?:\d+\.?\d*|\.\d+)", path)
        i, x, y, points, control = 0, 0.0, 0.0, [], None
        command = ""

        def close():
            edges.extend(zip(points, points[1:] + points[:1]))

        while i < len(tokens):
            if tokens[i].isalpha():
                command = tokens[i]
                i += 1
                if command in "zZ":
                    close()
                    x, y = points[0]
                    points, control = [], None
                    continue
            count = {"m": 2, "l": 2, "h": 1, "v": 1, "c": 6, "s": 4}[command.lower()]
            n = [float(t) for t in tokens[i:i + count]]
            i += count
            ox, oy = (x, y) if command.islower() else (0.0, 0.0)
            kind = command.lower()
            if kind in "cs":
                if kind == "s":
                    n = [2 * x - control[0] - ox, 2 * y - control[1] - oy, *n] if control else [x - ox, y - oy, *n]
                p = [(x, y)] + [(n[k] + ox, n[k + 1] + oy) for k in (0, 2, 4)]
                for step in range(1, 9):
                    t, u = step / 8, 1 - step / 8
                    points.append(tuple(u ** 3 * p[0][a] + 3 * u * u * t * p[1][a] + 3 * u * t * t * p[2][a] + t ** 3 * p[3][a] for a in (0, 1)))
                control, (x, y) = p[2], p[3]
            else:
                if kind == "m" and points:
                    close()
                    points = []
                x = n[0] + ox if kind != "v" else x
                y = n[-1] + oy if kind != "h" else y
                points.append((x, y))
                control = None
                command = {"m": "l", "M": "L"}.get(command, command)
        if points:
            close()
    return [((a * scale + shift, b * scale + shift), (c * scale + shift, d * scale + shift)) for (a, b), (c, d) in edges]


def covered(edges, width, height, holes=False):
    """How much of each pixel lies inside the outlines, 0 to 1. @param holes whether what lies in two of them is outside again"""
    fine = 4
    out = [[0.0] * width for _ in range(height)]
    for row in range(height * fine):
        y = (row + 0.5) / fine
        crossings = sorted((a[0] + (y - a[1]) * (b[0] - a[0]) / (b[1] - a[1]), 1 if a[1] <= y else -1) for a, b in edges if (a[1] <= y) != (b[1] <= y))
        spans, around, start = [], 0, 0.0
        for x, turn in crossings:
            if around == 0:
                start = x
            around = 1 - around if holes else around + turn
            if around == 0:
                spans.append((start, x))
        for start, end in spans:
            for column in range(max(0, math.ceil(start * fine - 0.5)), min(width * fine, math.ceil(end * fine - 0.5))):
                out[row // fine][column // fine] += 1 / fine ** 2
    return out


def holes(svg):
    """An .svg says so when shapes that overlap leave a hole; else the overlap is filled as well."""
    return "evenodd" in svg


def write_png(target, width, height, pixel):
    rows = bytearray()
    for y in range(height):
        rows.append(0)
        for x in range(width):
            rows += bytes(pixel(x, y))
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    target.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
                       + chunk(b"IDAT", zlib.compress(bytes(rows), 9)) + chunk(b"IEND", b""))


def read_png(source):
    """Width, height and rows of (r, g, b, a) for the 8 bit RGBA files the exporter writes."""
    data, at, packed = source.read_bytes(), 8, b""
    width, height, depth, kind = struct.unpack(">IIBB", data[16:26])
    if (depth, kind) != (8, 6):
        sys.exit(f"{source.name}: not 8 bit RGBA")
    while at < len(data):
        size, name = struct.unpack(">I4s", data[at:at + 8])
        if name == b"IDAT":
            packed += data[at + 8:at + 8 + size]
        at += 12 + size
    raw, stride, before, rows = zlib.decompress(packed), width * 4, bytearray(width * 4), []
    for y in range(height):
        method, line = raw[y * (stride + 1)], bytearray(raw[y * (stride + 1) + 1:(y + 1) * (stride + 1)])
        for i in range(stride):
            left, up, corner = line[i - 4] if i >= 4 else 0, before[i], before[i - 4] if i >= 4 else 0
            nearest = min((left, up, corner), key=lambda v: abs(left + up - corner - v))
            line[i] = line[i] + (0, left, up, (left + up) // 2, nearest)[method] & 255
        rows.append([tuple(line[i:i + 4]) for i in range(0, stride, 4)])
        before = line
    return width, height, rows


def write_light(source, target, smaller, value):
    """A picture that is added to what is behind it; its alpha only tells where there is any light."""
    width, height, rows = read_png(source)
    def pixel(x, y):
        r, g, b, a = rows[y * smaller][x * smaller]
        colour = (r, g, b) if value == "colour" else (a, a, a)
        return (*colour, max(colour))
    write_png(target, width // smaller, height // smaller, pixel)


def write_icon(svg, height, target):
    box = [float(n) for n in re.search(r'viewBox="([^"]+)"', svg)[1].split()]
    scale = height / box[3]
    width = math.ceil(box[2] * scale)
    # a hole is only one in its own shape: the picture of the Shadow Daggers has everything twice
    shapes = [part for part in re.split(r"(?=<(?:path|polygon|rect|circle)\b)", svg)[1:]] if holes(svg) else [svg]
    layers = [covered(svg_edges(part, scale, 0), width, height, holes(svg)) for part in shapes]
    shape = [[max(layer[y][x] for layer in layers) for x in range(width)] for y in range(height)]
    write_png(target, width, height, lambda x, y: (255, 255, 255, round(min(1, shape[y][x]) * 255)))


def write_cards(folder, pattern, out):
    width, height = CARD_PIXELS
    scale = height / CARD_SIZE[1]

    def shape(svg, inside=0):
        """How much of each pixel it covers; with a border of so many units taken off."""
        points = lambda point: tuple(((point[i] - CARD_PLACE[i] - CARD_SIZE[i] / 2) * (1 - 2 * inside / CARD_SIZE[i]) + CARD_SIZE[i] / 2) * scale for i in (0, 1))
        return covered([(points(a), points(b)) for a, b in svg_edges(svg, 1, 0)], width, height, holes(svg))

    def save(name, alpha):
        write_png(out / f"card_{name}.png", width, height, lambda x, y: (255, 255, 255, round(min(1, max(0, alpha(x, y))) * 255)))

    text = re.search(r"<mask\b.*?</mask>", (folder / (CARD + "mask.svg")).read_text(encoding="iso-8859-1"), re.S)[0]  # the same shape follows again
    full, inner = shape(text), shape(text, 1)
    save("shape", lambda x, y: full[y][x])
    save("border", lambda x, y: full[y][x] - inner[y][x])
    wide, tall, rows = read_png(pattern)
    step = wide / 360 * 0.5  # 360 pixels on the screen, and two of ours for each of those
    def dots(x, y):
        u, v = (x + 0.5) * step, (y + 0.5) * step
        i, j = int(u), int(v)
        a, b = u - i, v - j
        light = lambda p: p[0] * p[3] / 255 ** 2
        return (light(rows[j][i]) * (1 - a) + light(rows[j][i + 1]) * a) * (1 - b) + (light(rows[j + 1][i]) * (1 - a) + light(rows[j + 1][i + 1]) * a) * b
    save("pattern", lambda x, y: dots(x, y) * full[y][x])
    for number in range(1, 6):
        text = (folder / f"{CARD}{number}.svg").read_text(encoding="iso-8859-1")
        text = re.sub(r"<mask\b.*?</mask>|<path\b[^>]*\sstroke=[^>]*>", "", text, flags=re.S)
        digit = shape(text)
        save(str(number), lambda x, y: digit[y][x])


def write_emblem(svg, target):
    size = EMBLEM_SIZE
    drawn = float(re.search(r'viewBox="0 0 ([\d.]+)', svg)[1])
    logo = covered(svg_edges(svg, EMBLEM_LOGO / drawn, (size - EMBLEM_LOGO) / 2), size, size, holes(svg))

    def pixel(x, y):
        away = math.hypot(x + 0.5 - size / 2, y + 0.5 - size / 2)
        inside = min(1, max(0, size / 2 - away))
        ring = inside * min(1, max(0, away - (size / 2 - EMBLEM_RING)))
        gold = max(ring, inside * logo[y][x])
        alpha = gold + (1 - gold) * inside * 0.63
        return (*(round(c * gold / alpha) if alpha else 0 for c in T_GOLD), round(alpha * 255))

    write_png(target, size, size, pixel)


def read_glb(glb):
    """The description, and the data it is about."""
    data = glb.read_bytes()
    length = struct.unpack_from("<I", data, 12)[0]
    return json.loads(data[20:20 + length]), data[28 + length:]


def read_dmx(path):
    """The elements of a binary DMX file (version 9), as dictionaries that refer to each other."""
    data = path.read_bytes()
    at = data.index(b"\n") + 2

    def take(form):
        nonlocal at
        values = struct.unpack_from("<" + form, data, at)
        at += struct.calcsize("<" + form)
        return values if len(values) > 1 else values[0]

    def text():
        nonlocal at
        end = data.index(b"\0", at)
        found, at = data[at:end].decode("utf-8"), end + 1
        return found

    if not data.startswith(b"<!-- dmx encoding binary 9 ") or take("i") != 0:
        sys.exit(f"{path.name}: another kind of DMX")
    strings = [text() for _ in range(take("i"))]
    elements = []
    for _ in range(take("i")):
        kind, name = take("ii")
        at += 16
        elements.append({"_type": strings[kind], "_name": strings[name]})
    forms = {2: "i", 3: "f", 4: "?", 7: "i", 8: "4B", 9: "2f", 10: "3f", 11: "4f", 12: "3f", 13: "4f", 14: "16f", 15: "Q", 16: "B"}

    def value(kind, listed):
        nonlocal at
        if kind == 1:
            index = take("i")
            return elements[index] if index >= 0 else None
        if kind == 5:
            return text() if listed else strings[take("i")]
        if kind == 6:
            at += take("i")
            return None
        found = take(forms[kind])
        return found / 10000 if kind == 7 else found

    for element in elements:
        for _ in range(take("i")):
            name, kind = strings[take("i")], take("B")
            element[name] = [value(kind - 32, True) for _ in range(take("i"))] if kind > 32 else value(kind, False)
    if at != len(data):
        sys.exit(f"{path.name}: not understood")
    return elements


def times(a, b):
    """The rotation b, then a."""
    (x, y, z, w), (i, j, k, r) = a, b
    return (w * i + x * r + y * k - z * j, w * j - x * k + y * r + z * i, w * k + x * j - y * i + z * r, w * r - x * i - y * j - z * k)


def turned(rotation, point):
    x, y, z, w = rotation
    return times(times(rotation, (*point, 0)), (-x, -y, -z, w))[:3]


INCH = 0.0254


def add_deaths(glb, folder):
    """Adds motions to a model as the exporter does it with the others: in metres, and the hips turned as the root is in CS2."""
    doc, data = read_glb(glb)
    data = bytearray(data[:doc["buffers"][0]["byteLength"]])
    like = next(a for a in doc["animations"] if a["name"].endswith("/world/knife/_default_knife/jump_stand_knife"))
    nodes = {(doc["nodes"][c["target"]["node"]]["name"], c["target"]["path"]): c["target"]["node"] for c in like["channels"]}

    def add(values, kind):
        while len(data) % 4:
            data.append(0)
        flat = [n for v in values for n in v]
        doc["bufferViews"].append({"buffer": 0, "byteOffset": len(data), "byteLength": 4 * len(flat)})
        data.extend(struct.pack(f"<{len(flat)}f", *flat))
        doc["accessors"].append({"bufferView": len(doc["bufferViews"]) - 1, "componentType": 5126, "count": len(values), "type": kind,
                                 **({"min": [min(flat)], "max": [max(flat)]} if kind == "SCALAR" else {})})
        return len(doc["accessors"]) - 1

    for name in DEATHS:
        logs = {}
        for element in read_dmx(next(folder.rglob(name + ".dmx"))):
            if element["_type"] == "DmeChannel":
                layer = element["log"]["layers"][0]
                logs[element["_name"]] = [(t, v) for t, v in zip(layer["times"], layer["values"]) if t >= 0]

        def root(index):
            places, turns = logs["root_motion_p"], logs["root_motion_o"]
            return places[min(index, len(places) - 1)][1], turns[min(index, len(turns) - 1)][1]

        animation = {"name": DEATH_FOLDER + name, "channels": [], "samplers": []}
        stamps = {}
        for channel, log in logs.items():
            bone, path = channel[:-2], "translation" if channel.endswith("_p") else "rotation"
            if (bone, path) not in nodes or bone in ("root_motion", "wpnPivot"):  # the root stands still, the weapon is not shown
                continue
            values = [v for _, v in log]
            if bone == "pelvis":
                values = [turned(root(i)[1], v) if path == "translation" else times(root(i)[1], v) for i, v in enumerate(values)]
                if path == "translation":
                    values = [tuple(a + b for a, b in zip(v, root(i)[0])) for i, v in enumerate(values)]
            if path == "translation":
                values = [tuple(n * INCH for n in v) for v in values]
            stamp = tuple(t for t, _ in log)
            if all(max(abs(a - b) for a, b in zip(v, values[0])) < 1e-5 for v in values):
                stamp, values = (0.0,), values[:1]
            if stamp not in stamps:
                stamps[stamp] = add([(t,) for t in stamp], "SCALAR")
            animation["samplers"].append({"input": stamps[stamp], "output": add(values, "VEC3" if path == "translation" else "VEC4"), "interpolation": "LINEAR"})
            animation["channels"].append({"sampler": len(animation["samplers"]) - 1, "target": {"node": nodes[bone, path], "path": path}})
        doc["animations"].append(animation)
    while len(data) % 4:
        data.append(0)
    doc["buffers"][0]["byteLength"] = len(data)
    text = json.dumps(doc, separators=(",", ":")).encode("utf-8")
    text += b" " * (-len(text) % 4)
    glb.write_bytes(struct.pack("<4sII", b"glTF", 2, 28 + len(text) + len(data)) + struct.pack("<I4s", len(text), b"JSON") + text
                    + struct.pack("<I4s", len(data), b"BIN\0") + data)


def colour_images(glb, meshes):
    doc, _ = read_glb(glb)
    used = {p["material"] for m in doc["meshes"] if meshes in m.get("name", "") for p in m["primitives"]}
    for material in (doc["materials"][i] for i in used):
        texture = material.get("pbrMetallicRoughness", {}).get("baseColorTexture")
        if texture:
            yield doc["images"][doc["textures"][texture["index"]]["source"]]["uri"]


def surface_images(glb, meshes):
    """For every colour picture the other ones of its material: what CS2 computes the light on the surface from."""
    doc, _ = read_glb(glb)
    used = {p["material"] for m in doc["meshes"] if meshes in m.get("name", "") for p in m["primitives"]}
    file = lambda reference: doc["images"][doc["textures"][reference["index"]]["source"]]["uri"]
    for material in (doc["materials"][i] for i in sorted(used)):
        pbr = material.get("pbrMetallicRoughness", {})
        if "baseColorTexture" in pbr and "normalTexture" in material and "occlusionTexture" in material and "metallicRoughnessTexture" in pbr:
            shader = material.get("extras", {}).get("vmat", {}).get("ShaderName", "")
            yield {"colour": file(pbr["baseColorTexture"]), "normal": file(material["normalTexture"]), "occlusion": file(material["occlusionTexture"]),
                   "metal": file(pbr["metallicRoughnessTexture"]), "character": shader == "csgo_character.vfx"}


def main():
    cli, vpk = sys.argv[1:3]
    ready = pathlib.Path(__file__).resolve().parent.parent / "assets-local" / "ready"
    surfaces, wanted_surfaces = ready.parent / "surfaces", []
    shutil.rmtree(surfaces, ignore_errors=True)
    surfaces.mkdir(parents=True)
    with tempfile.TemporaryDirectory() as tmp:
        jobs = {name: subprocess.Popen(
            [cli, "-i", vpk, "-o", str(pathlib.Path(tmp, name)), "-f", source, "-e", "vmdl_c", "-q", "--gltf_export_format", "glb",
             "--gltf_export_materials", "--gltf_animation_list", ",".join(clips)]) for name, (source, clips, _) in MODELS.items()}
        jobs["sounds"] = subprocess.Popen([cli, "-i", vpk, "-o", str(pathlib.Path(tmp, "sounds")), "-e", "vsnd_c", "-d", "-q",
                                           "-f", ",".join([f"sounds/weapons/{source}.vsnd_c" for source in SOUNDS.values()] + [f"sounds/{source}.vsnd_c" for source in [*START_SOUNDS.values(), *DEATH_SOUNDS.values(), *sum(HURT_SOUNDS.values(), [])]]
                                                          + [source + ".vsnd_c" for ground in [*STEPS.values(), *LANDINGS.values()] for source in ground_sources(*ground)])])
        jobs["hud"] = subprocess.Popen([cli, "-i", vpk, "-o", str(pathlib.Path(tmp, "hud")), "-e", "vsvg_c", "-d", "-q", "-f", ",".join(f + ".vsvg_c" for f in [EMBLEM, CARD + "mask", *(CARD + str(number) for number in range(1, 6)), *(file for file, _ in ICONS.values())])])
        jobs["pattern"] = subprocess.Popen([cli, "-i", vpk, "-o", str(pathlib.Path(tmp, "pattern")), "-d", "-q", "-f", CARD_PATTERN + ".vtex_c"])
        jobs["effects"] = subprocess.Popen([cli, "-i", vpk, "-o", str(pathlib.Path(tmp, "effects")), "-d", "-q", "-f", ",".join(f + ".vtex_c" for f in (FLASH, PISTOL_FLASH, GLOW, SMOKE))])
        jobs["colours"] = subprocess.Popen([cli, "-i", vpk, "-o", str(pathlib.Path(tmp, "colours")), "-d", "-q", "-f", f"{FREEZE}.vpost_c,{DEATH}.vpost_c"])
        jobs["deaths"] = subprocess.Popen([cli, "-i", vpk, "-o", str(pathlib.Path(tmp, "deaths")), "-e", "vnmclip_c", "-d", "-q", "-f", ",".join(f"{DEATH_FOLDER}{name}.vnmclip_c" for name in DEATHS)])
        for name, job in jobs.items():
            if job.wait() != 0:
                sys.exit(f"{name}: export failed")
        for name, (source, _, meshes) in MODELS.items():
            glb = pathlib.Path(tmp, name, source).with_suffix(".glb")
            out = ready / name
            shutil.rmtree(out, ignore_errors=True)
            out.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(glb, out / f"{name}.glb")
            if name == "sas":
                add_deaths(out / f"{name}.glb", pathlib.Path(tmp, "deaths"))
            for image in set(colour_images(glb, meshes)):
                shutil.copyfile(glb.parent / image, out / pathlib.Path(image).name)
            for surface in surface_images(glb, meshes) if name != "sas" else ():  # nobody looks like that one
                for picture in ("colour", "normal", "occlusion", "metal"):
                    surface[picture] = pathlib.Path(surface[picture]).name
                    shutil.copyfile(glb.parent / surface[picture], surfaces / surface[picture])
                wanted_surfaces.append({"model": name, **surface})
            print(name, sorted(p.name for p in out.iterdir()))
        (surfaces / "surfaces.json").write_text(json.dumps(wanted_surfaces, indent=1), encoding="utf-8")  # for prepare_surfaces.py
        out = ready / "sounds"
        shutil.rmtree(out, ignore_errors=True)
        out.mkdir(parents=True)
        for name, source in SOUNDS.items():
            copy_sound(pathlib.Path(tmp, "sounds", "sounds", "weapons", source + ".wav"), out / f"{name}.wav", SWING_GAIN if name.startswith("knife_swing") else 1, LONGER.get(name, LONGEST))
        for name, source in {**START_SOUNDS, **DEATH_SOUNDS}.items():
            copy_sound(pathlib.Path(tmp, "sounds", "sounds", source + ".wav"), out / f"{name}.wav", 1, 2)
        for name, sources in HURT_SOUNDS.items():
            files = [pathlib.Path(tmp, "sounds", "sounds", source + ".wav") for source in sources]
            gain = HURT_LOUDNESS[name] * len(files) / sum(map(loudness, files))
            for i, file in enumerate(files, 1):
                copy_sound(file, out / f"{name}_{i}.wav", gain, STEP_LONGEST, STEP_FADE_OUT)
        for what, grounds, wanted in (("step", STEPS, STEP_LOUDNESS), ("land", LANDINGS, LANDING_LOUDNESS)):
            for ground, (name, numbers) in grounds.items():
                files = [pathlib.Path(tmp, "sounds", source + ".wav") for source in ground_sources(name, numbers)]
                gain = wanted * len(files) / sum(map(loudness, files))
                for i, file in enumerate(files, 1):
                    copy_sound(file, out / f"{what}_{ground}_{i}.wav", gain, STEP_LONGEST, STEP_FADE_OUT)
        print("sounds", sorted(p.name for p in out.iterdir()))
        out = ready / "effects"
        shutil.rmtree(out, ignore_errors=True)
        out.mkdir(parents=True)
        write_light(pathlib.Path(tmp, "effects", FLASH + ".png"), out / "flash.png", 1, "colour")
        write_light(pathlib.Path(tmp, "effects", PISTOL_FLASH + ".png"), out / "flash_pistol.png", 2, "colour")
        write_light(pathlib.Path(tmp, "effects", GLOW + ".png"), out / "glow.png", 8, "alpha")
        for n in range(4):
            shutil.copyfile(pathlib.Path(tmp, "effects", f"{SMOKE}_seq{n}.png"), out / f"smoke_{n}.png")
        for name, source in (("freeze", FREEZE), ("death", DEATH)):
            table = pathlib.Path(tmp, "colours", source + ".raw").read_bytes()
            if len(table) != 32 ** 3 * 3:
                sys.exit("another size of colour table")
            write_png(out / f"{name}.png", 1024, 32, lambda x, y: (*table[(x // 32 * 1024 + y * 32 + x % 32) * 3:][:3], 255))
        print("effects", sorted(p.name for p in out.iterdir()))
        out = ready / "hud"
        shutil.rmtree(out, ignore_errors=True)
        out.mkdir(parents=True)
        write_emblem(pathlib.Path(tmp, "hud", EMBLEM + ".svg").read_text(encoding="iso-8859-1"), out / "emblem.png")
        for name, (file, height) in ICONS.items():
            write_icon(pathlib.Path(tmp, "hud", file + ".svg").read_text(encoding="iso-8859-1"), height, out / (name + ".png"))
        write_cards(pathlib.Path(tmp, "hud"), pathlib.Path(tmp, "pattern", CARD_PATTERN + ".png"), out)
        print("next: tools/prepare_victory.py")
        print("hud", sorted(p.name for p in out.iterdir()))


if __name__ == "__main__":
    main()

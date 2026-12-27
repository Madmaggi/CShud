"""The signs for what saves the player from dying (Spirit Mask, Bonzo's Mask, Phoenix pet), for assets-local/ready/hud.

python tools/prepare_masks.py

Drawn here in the way of CS2's own signs: one flat white shape with parts cut out. Nothing of Valve's or Hypixel's is in them.
"""
import pathlib

from prepare_assets import covered, svg_edges, write_png

SIZE, BOX = 72, 64  # pixels, and the size the shapes are drawn in


def ellipse(x, y, rx, ry):
    a, b = rx * 0.5523, ry * 0.5523
    return (f"M{x - rx},{y}C{x - rx},{y - b} {x - a},{y - ry} {x},{y - ry}C{x + a},{y - ry} {x + rx},{y - b} {x + rx},{y}"
            f"C{x + rx},{y + b} {x + a},{y + ry} {x},{y + ry}C{x - a},{y + ry} {x - rx},{y + b} {x - rx},{y}Z")


# in the order they are laid on each other: what is added (+) or cut out (-), and whether on both sides
SIGNS = {
    # a clown: tufts of hair, a long face, narrow eyes, the round nose and the grin
    "mask_bonzo": [
        ("+", ellipse(12, 22, 11, 12), True), ("+", ellipse(9, 37, 8, 9), True), ("+", ellipse(23, 12, 11, 10), True), ("+", "M20,4L44,4L44,20L20,20Z", False),
        ("-", ellipse(32, 38, 21, 25.5), False), ("+", ellipse(32, 38.5, 17.5, 22.5), False),
        ("-", "M23.5,22L27.5,31L23.5,40L19.5,31Z", True), ("-", ellipse(32, 40, 6, 6), False), ("+", ellipse(32, 40, 3.6, 3.6), False),
        ("-", "M18,43C22,59 42,59 46,43C40,50 24,50 18,43Z", False)],
    # a pale hood that hangs down in strands around a dark face with bright eyes
    "mask_spirit": [
        ("+", "M32,2C49,2 58,14 58,30L58,50L52,62L47,51L41,60L32,63L23,60L17,51L12,62L6,50L6,30C6,14 15,2 32,2Z", False),
        ("-", "M32,27L41,18L51,23L50,41L42,52L32,57L22,52L14,41L13,23L23,18Z", False),
        ("+", "M17,28L29,36L27,43L19,39Z", True)],
    # the bird rising: raised wings with three feathers each, and a tail like flames
    "mask_phoenix": [
        ("+", "M30,34C22,31 11,20 4,4C0,20 3,32 10,38L5,38C9,46 16,50 23,49L20,53C25,55 29,52 31,48Z", True),
        ("-", "M30,33C27,33 26,30 27,26L23,24L28,9L36,9L41,24L37,26C38,30 37,33 34,33Z", False),
        ("+", "M32,22L25,17L29,16C28,9 32,6 37,8L43,12L36,15C36,19 37,24 38,30C39,40 36,46 32,50C28,46 25,40 26,30C27,26 29,24 32,22Z", False),
        ("+", "M32,63L27,56L22,62L24,53L32,48L40,53L42,62L37,56Z", False)],
}


def layer(path, mirrored):
    edges = svg_edges(f'<path d="{path}"/>', SIZE / BOX, 0)
    shapes = [covered(edges, SIZE, SIZE)]
    if mirrored:
        shapes.append([row[::-1] for row in shapes[0]])
    return [[max(values) for values in zip(*rows)] for rows in zip(*shapes)]


def main():
    out = pathlib.Path(__file__).resolve().parent.parent / "assets-local" / "ready" / "hud"
    for name, layers in SIGNS.items():
        sign = [[0.0] * SIZE for _ in range(SIZE)]
        for kind, path, mirrored in layers:
            shape = layer(path, mirrored)
            for y in range(SIZE):
                for x in range(SIZE):
                    sign[y][x] = max(sign[y][x], shape[y][x]) if kind == "+" else min(sign[y][x], 1 - shape[y][x])
        write_png(out / f"{name}.png", SIZE, SIZE, lambda x, y: (255, 255, 255, round(min(1, sign[y][x]) * 255)))
        print(name)


if __name__ == "__main__":
    main()

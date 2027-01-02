"""Measure the app-only 984 x 501 Quick fixture in a Windows CI artifact.

Python 3.10+ and Pillow. Only reads the extracted evidence and project art.
Luma transfer, not physical opacity. Compare like-for-like panel geometry.
"""
import argparse
import colorsys
import csv
import hashlib
import math
import statistics
import sys
from functools import lru_cache
from pathlib import Path

from PIL import Image, ImageChops, ImageFilter, ImageOps, ImageStat

ROOT = Path(__file__).resolve().parents[2]
POSE = (984, 501, 1, 120, 30, 384, 460, 22)
PANEL = (120, 30, 504, 490)
BLUE = colorsys.rgb_to_hsv(20, 109, 230)[0]  # Invoke-ShellFrame
COFFEE = "cc02f8ca188b167c775a7101b5d767d1e71792cf762c33d6fa15a4599b5a8de7"


def face(x, y):
    """Skip the rim, footer and nested lenses, including their lit edges."""
    def distance(left, top, w, h, radius):
        u = abs(x - left - w / 2) - w / 2 + radius
        v = abs(y - top - h / 2) - h / 2 + radius
        return math.hypot(max(u, 0), max(v, 0)) + min(max(u, v), 0) - radius

    for j in range(2):
        if any(distance(16 + 180*i, 16 + 70*j, 172, 62, 17) <= 1.2 for i in range(2)):
            return False
        if any(distance(16 + 90*i, 256 + 74*j, 82, 66, 15) <= 1.2 for i in range(4)):
            return False
        if distance(16, 160 + 48*j, 352, 38, 19) <= 1.2:
            return False
    return distance(0, 0, 384, 460, 28) < -18 and y < 416


@lru_cache
def sample_points():
    return [(x, y) for y in range(18, 416) for x in range(18, 366) if face(x + .5, y + .5)]


def luma(image):
    pixels = image.load()
    return [sum(c * k for c, k in zip(pixels[p], (.2126, .7152, .0722))) for p in sample_points()]


def ranks(values):
    ordered = sorted(range(len(values)), key=values.__getitem__)
    result = [0.] * len(values)
    start = 0
    while start < len(values):
        end = start + 1
        while end < len(values) and values[ordered[start]] == values[ordered[end]]:
            end += 1
        for index in ordered[start:end]:
            result[index] = (start + end - 1) / 2
        start = end
    return result


def blue_error(panel, theme):
    # Rectangles avoid the labels, symbols and edge reflections. Only Night
    # light is selected in both themes. The theme tile is active in Dark.
    tiles = [(106, 330)]
    if theme == "dark":
        tiles.append((196, 256))
    boxes = [(x + dx, y + 9, x + dx + 18, y + 42) for x, y in tiles for dx in (8, 56)]
    levels = [(56, 167, 252, 191), (56, 215, 199, 239)]
    pixels = panel.load()
    icons = [(cx + x, cy + y) for cx, cy in [(45, 47), (225, 47), (45, 117)]
             for y in range(-15, 16) for x in range(-15, 16)
             if 11 < math.hypot(x + .5, y + .5) < 15]

    def p95(points):
        shifts = []
        for point in points:
            hue, saturation, _ = colorsys.rgb_to_hsv(*pixels[point])
            shifts.append(360 * abs((hue - BLUE + .5) % 1 - .5) if saturation >= .1 else 180.)
        return sorted(shifts)[math.ceil(.95 * len(shifts)) - 1]

    def area(regions):
        return p95((x, y) for l, t, r, b in regions for y in range(t, b) for x in range(l, r))

    return area(boxes), area(levels), p95(icons)


def regions(theme):
    """Physical coordinates in the fixed English fixture, excluding the rim."""
    for i, name in enumerate(("Wi-Fi", "Bluetooth", "Sound", "Power")):
        x, y = 16 + 180 * (i % 2), 16 + 70 * (i // 2)
        yield name, "text", (x+57, y+13, x+139, y+31)
        yield name + " detail", "dim", (x+57, y+32, x+139, y+48)
        yield name + " icon", "text" if i == 3 else "accent", (x+18, y+20, x+40, y+42)
        yield name + " arrow", "dim", (x+142, y+21, x+158, y+41)
    names = ("Do not disturb", "Focus", "Theme", "Screenshot", "Colour picker", "Night light", "Cast", "Accessibility")
    for i, name in enumerate(names):
        x, y = 16 + 90 * (i % 4), 256 + 74 * (i // 4)
        active = i == 5 or (i == 2 and theme == "dark")
        yield name, "accent" if active else "dim", (x+2, y+41, x+80, y+57)
        yield name + " icon", "accent" if active else "text", (x+29, y+9, x+53, y+33)
    yield "Brightness", "accent", (24, 168, 46, 190)
    yield "Volume", "accent", (24, 216, 46, 238)
    yield "Mixer", "dim", (336, 215, 360, 239)
    yield "Battery icon", "text", (16, 414, 40, 438)
    yield "Remaining", "dim", (46, 414, 150, 438)
    for i, name in enumerate(("Lock", "Settings", "Power menu")):
        x = 278 + 36 * i
        yield name, "dim", (x-12, 414, x+12, 438)


def relative(rgb):
    def linear(v):
        c = v / 255.
        return c / 12.92 if c <= .04045 else ((c + .055) / 1.055) ** 2.4

    return sum(weight * linear(c) for c, weight in zip(rgb, (.2126, .7152, .0722)))


def contrast(a, b):
    lo, hi = sorted((relative(a), relative(b)))
    return (hi + .05) / (lo + .05)


def strokes(before, after, ink, bounds):
    """Contrast at glyph coordinates. Keep antialiasing separate from the palette."""
    red, green, blue, alpha = ink
    left, top, right, bottom = bounds
    ratios = []
    peak = 1.
    for y in range(top, bottom):
        for x in range(left, right):
            base, drawn = before[x, y], after[x, y]
            if max(abs(a-b) for a, b in zip(base, drawn)) < 8:
                continue
            # Full glyph coverage over the measured glass. The palette's
            # own partial transparency is part of the foreground color.
            target = [round(a + alpha * (255*b-a)) for a, b in zip(base, (red, green, blue))]
            ratios.append(contrast(target, base))
            peak = max(peak, contrast(drawn, base))
    return len(ratios), min(ratios, default=1.), peak


def readability(group, scene, theme, panel, writer):
    with (group / "quick-ink.csv").open(newline="") as f:
        inks = {r["name"]: tuple(float(r[k]) for k in "rgba") for r in csv.DictReader(f)}
    with Image.open(group / "quick-underlay.png") as image:
        if image.size != POSE[:2]:
            raise ValueError(f"Underlay size changed in {group.name}")
        bare = image.convert("RGB").crop(PANEL)
    # Reject a different scene or an unexpected change in material.
    delta = ImageChops.difference(panel, bare).load()
    if max(max(delta[p]) for p in sample_points()) > 3:
        raise ValueError(f"Underlay differs outside the controls in {group.name}")
    good = True
    for name, role, box in regions(theme):
        count, minimum, peak = strokes(bare.load(), panel.load(), inks[role], box)
        writer.writerow([scene, theme, name, role, count, round(minimum, 4), round(peak, 4)])
        # Require a drawn stroke as well as sufficient full-coverage contrast.
        # Thin system glyphs need not contain fully covered pixels.
        good &= count >= 4 and minimum >= 4.5 and peak >= 2.
    return good


def measure(root, scene, theme, wallpaper, ink_writer=None):
    group = root / f"quick-{scene}-{theme}-984"
    first = (group / "quick-proof.txt").read_text().splitlines()[0]
    fields = dict(pair.split("=") for pair in first.split())
    keys = "width height scale left top panel_width panel_height targets".split()
    if tuple(float(fields[key]) for key in keys) != POSE:
        raise ValueError(f"Unexpected geometry in {group.name}. Check the sample regions.")
    with Image.open(group / "quick-rest.png") as image, Image.open(root / f"shell-{group.name}.png") as other:
        if image.size != POSE[:2] or other.size != image.size:
            raise ValueError(f"Unexpected render size in {group.name}")
        panel = image.convert("RGB").crop(PANEL)
        difference = ImageChops.difference(panel, other.convert("RGB").crop(PANEL))
    error = statistics.mean(ImageStat.Stat(difference).mean)
    shift = blue_error(panel, theme)
    ok = error < 2 and max(shift) < 11
    if ink_writer is not None:
        ok &= readability(group, scene, theme, panel, ink_writer)
    values = luma(panel)
    slope = rho = ""
    if wallpaper:
        slope = statistics.linear_regression(wallpaper, values).slope
        rho = statistics.correlation(ranks(wallpaper), ranks(values)) if max(values) != min(values) else 0.
        ok &= slope >= (.4 if scene == "night" and theme == "dark" else .18) and rho >= .70
    return ok, [scene, theme, len(values), slope, rho, *shift, error]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("evidence", type=Path)
    parser.add_argument("--coffee", type=Path, help="CC0 coffee.png used by check.ps1")
    parser.add_argument("--check", action="store_true", help="Fail on flat glass, hue drift or mismatched renders")
    parser.add_argument("--ink", action="store_true", help="Require paired underlays and print per-label contrast")
    args = parser.parse_args()
    sources = {
        "night": ROOT / "gallery/art/rune_pearl_dark.png",
        "lagoon": ROOT / "library/glass/assets/lagoon.jpg",
        "pearl": ROOT / "gallery/art/rune_pearl_light.png",
    }
    if args.coffee and hashlib.sha256(args.coffee.read_bytes()).hexdigest() != COFFEE:
        parser.error("coffee.png must match the hosted fixture")
    if args.coffee or any(args.evidence.glob("quick-coffee-*")):
        sources["coffee"] = args.coffee
    writer = csv.writer(sys.stdout, lineterminator="\n")
    if args.ink:
        writer.writerow("scene theme region role changed_pixels min_full_contrast peak_rendered_contrast".split())
    else:
        writer.writerow("scene theme pixels slope spearman tile_p95_deg level_p95_deg icon_p95_deg d2d_mae".split())
    failures = []
    for scene, path in sources.items():
        wallpaper = None
        if path:
            with Image.open(path) as image:
                ref = ImageOps.fit(image.convert("RGB"), POSE[:2], method=Image.Resampling.BILINEAR)
                wallpaper = luma(ref.filter(ImageFilter.GaussianBlur(12)).crop(PANEL))
        for theme in ("dark", "light"):
            ok, row = measure(args.evidence, scene, theme, wallpaper, writer if args.ink else None)
            if not args.ink:
                writer.writerow([round(v, 4) if isinstance(v, float) else v for v in row])
            if not ok:
                failures.append(f"{scene} {theme}")
    if args.check and failures:
        raise SystemExit("Review Quick settings on " + ", ".join(failures))


if __name__ == "__main__":
    main()

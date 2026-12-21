#!/usr/bin/env python3
"""Probe contrast on live Rune captures, including controls below glass overlays."""
from argparse import ArgumentParser
from pathlib import Path
from PIL import Image, ImageChops
from statistics import mean, median, pstdev

def values(image, box):
    patch=image.crop(box)
    return [patch.getpixel((x,y)) for y in range(patch.height) for x in range(patch.width)]

def check_contact(path):
    """Measure the moving highlight independently of the static refraction."""
    with Image.open(path) as source:
        tiles = source.convert("L")
    # Rune's strip writer puts a four-pixel gutter between tiles.
    assert tiles.size == (4*390 + 3*4, 6*186 + 5*4), "Expected 24 frames from the contact scenario"
    def sample(frame, x):
        left = (frame % 4) * 394 + x
        top = (frame // 4) * 190 + 82
        return mean(values(tiles, (left - 16, top - 16, left + 16, top + 16)))
    def change(frame, x):
        return sample(frame, x) - sample(0, x)
    left, right = change(6, 96), change(13, 292)
    assert min(left, right) > 4, f"Contact missing at one end ({left:.2f}, {right:.2f})"
    assert abs(change(6, 292)) < 1 and abs(change(13, 96)) < 1, "Light bled to the opposite end"
    assert abs(change(23, 292)) < 1, "Contact highlight remained after release"
    print(f"Moving light passed, luma change {left:.1f} and {right:.1f}, settled to baseline")

def check_controls(path):
    """A held thumb must reveal the rail below it, then return to solid white."""
    with Image.open(path) as source:
        frames = source.convert("RGB")
    assert frames.size == (3 * 390 + 8, 4 * 276 + 12), "Expected 12 controls frames"

    def sample(frame, x, y):
        left = (frame % 3) * 394 + x
        top = (frame // 3) * 280 + y
        patch = frames.crop((left - 2, top - 2, left + 3, top + 3))
        return tuple(mean(values(channel, (0, 0, 5, 5))) for channel in patch.split())

    assert min(sample(0, 312, 241)) > 246, "Switch thumb should start solid"
    assert 178 < min(sample(2, 312, 241)) < 226, "Held switch lost its gray rail"
    assert min(sample(5, 332, 241)) > 246, "Released switch stayed translucent"
    r, g, _ = sample(5, 298, 241)
    assert g - r > 100, "Switch failed to toggle after release"
    assert min(sample(0, 211, 141)) > 246, "Slider thumb should start solid"
    for frame, x in ((6, 267), (7, 277), (8, 119)):
        r, _, b = sample(frame, x, 141)
        assert b - r > 90, f"Moving slider hid the active rail on frame {frame}"
    assert min(sample(11, 119, 141)) > 246, "Slider did not settle after release"
    print("Held switch and slider revealed their rails and settled to solid thumbs")


def check_large_panes(path):
    """At 3×, a 24 pt stripe starts 30 pt from each lens's left edge."""
    with Image.open(path) as source:
        rgb = source.convert("RGB")
    im = rgb.convert("L")
    assert im.size == (1170, 2532), "Render large-panes at 3×"

    # Far from the stripe and the rim, pure black is transmitted through
    # a neutral veil. Check each channel so a color cast cannot hide in luma.
    for y, expected in [(360, 32), (960, 32), (1560, 140), (2160, 140)]:
        for low, high in rgb.crop((480, y-24, 900, y+24)).getextrema():
            assert expected-2 <= low <= high <= expected+2, (
                f"Unexpected transmitted color at y={y} ({low}..{high})")

    def band(y, start, stop):
        return mean(values(im, (105 + start, y - 8, 105 + stop, y + 8)))

    # Both styles must preserve the center stripe. Only Clear Large can
    # sample it again within the first three points inside the edge.
    for y in (360, 960):
        assert band(y, 110, 140) > 235, "Main stripe disappeared under glass"
        assert band(y, 20, 60) < 50, "Stripe spread across the entire bevel"
    assert band(360, 2, 8) < 50, "Ordinary Clear acquired the deep lens"
    assert band(960, 2, 8) > 230, "Missing Clear Large reflection"
    assert band(960, 12, 16) < 70, "Clear Large reflection is too thick"
    extent = [d for d in range(1, 60) if band(960, d, d+1) > 128]
    assert 8 <= len(extent) <= 10 and extent == list(range(1, len(extent)+1)), (
        f"Expected one thin, continuous return at the lip, got {extent}")

    # The upper-right corners have 46 and 48 pt radii. Crossing the
    # half-height threshold must not switch the lens to circular corners.
    for top, expected in [(1344, (91, 69, 9)), (1944, (96, 74, 11))]:
        for x, depth in zip((1055, 1046, 974), expected):
            first = next((i for i in range(150) if im.getpixel((x, top+i)) > 60), None)
            assert first is not None and abs(first-depth) <= 1, (
                f"Continuous outline changed at ({x}, {top}), expected {depth}, got {first}")
    print("Large panes passed, neutral fill, thin reflection and continuous corners")

def check(directory):
    check_large_panes(directory / "large-panes.png")
    for theme in ("light","dark"):
        with Image.open(directory/f"{theme}.png") as source:
            im=source.convert("L")
        if im.size!=(390,844):
            raise ValueError(f"Use the 390 x 844 gallery at scale 1, got {im.size}")
        # Sample the glyphs themselves, excluding pill outlines and dividers.
        for name,x in [("Pearl",61),("Glacier",131),("Coast",201),("Photo",271)]:
            patch=values(im,(x-25,641,x+25,659))
            ink=sum(v < 62 if theme=="light" else v>193 for v in patch)
            assert ink>35, f"{theme} {name} is obscured ({ink} pixels of clear ink)"
        for name,box in [("Regular Large",(42,127,190,151)),("Clear",(42,295,101,319))]:
            p=sorted(values(im,box))
            delta=p[-30]-p[29]
            assert delta>70,f"{theme} {name} lacks label contrast ({delta})"
        print(f"{theme} passed label visibility checks")
    with Image.open(directory/"controls.png") as source:
        im=source.convert("L")
    assert mean(values(im,(190,495,215,507)))>235, "Missing idle slider thumb"
    print("controls passed the idle thumb check")

    grid, frost, solid = (Image.open(directory/f"{name}.png").convert("L")
                          for name in ("grid", "grid-frost", "grid-solid"))
    def trough(image, x0, x1):
        return min(range(x0,x1), key=lambda x: image.getpixel((x,182)))
    # At x=35 the 18-point Clear lens starts. The circular arc folds the
    # first interior line twice. Check both images of that line so a flat
    # surface, a translation, or a single blurred line cannot pass.
    source_line=trough(frost,41,57)
    edge_line=trough(grid,37,44)
    inner_line=trough(grid,46,53)
    displacement=source_line-edge_line
    assert 9 <= displacement <= 11, f"Expected the outside ray at x=39±1, measured {edge_line}"
    assert abs(inner_line-source_line) <= 2, f"Lost the inner ray at x={source_line}"
    peak=grid.getpixel((44,182))
    assert peak - max(grid.getpixel((x,182)) for x in (edge_line,inner_line)) > 12, "Clear rays merged"
    assert frost.getpixel((edge_line,182)) > grid.getpixel((edge_line,182)) + 42, "Missing optical return"
    assert abs(trough(grid,154,168)-trough(frost,154,168)) <= 1, "The center should stay stable"
    sigma=lambda image,y: pstdev(values(image,(80,y,310,y+6)))
    assert sigma(grid,182)>3*sigma(grid,398), "Regular should obscure more detail than clear"
    assert sigma(solid,182)<1, "Reduced transparency leaked source pixels"
    print(f"Grid passed, edge displacement {displacement}px relative to blur alone")

    def pitch(y):
        edges = [x for x in range(137, 253)
                 if grid.getpixel((x, y)) < 117 <= grid.getpixel((x - 1, y))]
        assert len(edges) >= 3, f"Missing grid lines at y={y}"
        return median(right - left for left, right in zip(edges, edges[1:]))

    source, lens = pitch(799), pitch(739)
    assert source == 16 and abs(lens / source - 2) <= 0.05, "Incorrect loupe zoom"
    assert grid.getpixel((195,746)) > 241, "Lens failed to sample the offset white bar"
    print(f"Magnifier passed, source pitch {source}px, lens pitch {lens}px")

    merged, split = (Image.open(directory / f"{name}.png").convert("RGB")
                     for name in ("merging", "separated"))
    diff = ImageChops.difference(merged, split).convert("L")
    for x in (166, 224):
        neck = mean(values(diff, (x-1, 273, x+1, 282)))
        outside = mean(values(diff, (x-1, 250, x+1, 257)))
        assert neck > 8 and outside < 2, f"Unexpected glass join at x={x}"
    assert mean(values(diff, (188, 263, 205, 292))) < 2, "Center action moved during split"
    print("Toolbar passed, both bridges split without displacing the center button")

if __name__=="__main__":
    args=ArgumentParser(description=__doc__)
    args.add_argument("directory",type=Path)
    args.add_argument("--contact", type=Path, help="Optional 4 × 6 contact scenario strip")
    args.add_argument("--controls", type=Path, help="Optional 3 × 4 controls scenario strip")
    options = args.parse_args()
    check(options.directory)
    if options.contact:
        check_contact(options.contact)
    if options.controls:
        check_controls(options.controls)

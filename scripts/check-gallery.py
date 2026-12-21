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

def check(directory):
    for theme in ("light","dark"):
        with Image.open(directory/f"{theme}.png") as source:
            im=source.convert("L")
        if im.size!=(390,844):
            raise ValueError(f"Use the 390 x 844 gallery at scale 1, got {im.size}")
        # Sample the glyphs themselves, excluding pill outlines and dividers.
        for name,x in [("Pearl",61),("Glacier",131),("Coast",201),("Photo",271)]:
            patch=values(im,(x-25,659,x+25,677))
            ink=sum(v < 62 if theme=="light" else v>193 for v in patch)
            assert ink>35, f"{theme} {name} is obscured ({ink} pixels of clear ink)"
        for name,box in [("Regular",(146,164,244,187)),("Clear",(153,378,237,401))]:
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
    # Identical source and blur. The optical edge displaces a vertical bar.
    displacement=trough(frost,41,57)-trough(grid,41,57)
    assert 2 <= displacement <= 10, f"Expected a bent rim, measured {displacement}px"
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
    options = args.parse_args()
    check(options.directory)
    if options.contact:
        check_contact(options.contact)

#!/usr/bin/env python3
"""Probe contrast on live Rune captures, including controls below glass overlays."""
from argparse import ArgumentParser
from pathlib import Path
from PIL import Image
from statistics import mean, pstdev

def values(image, box):
    patch=image.crop(box)
    return [patch.getpixel((x,y)) for y in range(patch.height) for x in range(patch.width)]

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

if __name__=="__main__":
    args=ArgumentParser(description=__doc__)
    args.add_argument("directory",type=Path)
    check(args.parse_args().directory)

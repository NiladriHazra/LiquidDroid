#!/usr/bin/env python3
"""Probe contrast on live Rune captures, including controls below glass overlays."""
from argparse import ArgumentParser
from pathlib import Path
from PIL import Image
from statistics import mean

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
        for name,x in [("Pearl",73),("Glacier",165),("Coast",257)]:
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

if __name__=="__main__":
    args=ArgumentParser(description=__doc__)
    args.add_argument("directory",type=Path)
    check(args.parse_args().directory)

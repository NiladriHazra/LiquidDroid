#!/usr/bin/env python3
"""Measure two 354 × 144 pt panels in unscaled 3× phone captures."""
import argparse
from io import BytesIO
import json
from math import ceil, sqrt
from pathlib import Path
from statistics import mean

from PIL import Image, ImageChops, ImageCms, ImageDraw, ImageStat


def read(path):
    with Image.open(path) as im:
        if im.size != (1170, 2532):
            raise ValueError(f"Expected 1170 × 2532, got {im.size} for {path}")
        rgb = im.convert("RGB")
        if im.info.get("icc_profile"):
            profile = ImageCms.getOpenProfile(BytesIO(im.info["icc_profile"]))
            return ImageCms.profileToProfile(rgb, profile, ImageCms.createProfile("sRGB"),
                                             outputMode="RGB")
        return rgb


def inset_mask(depth):
    """Pixel centers inside a rounded rectangle, excluding the text box."""
    im = Image.new("L", (1062, 432))
    draw = ImageDraw.Draw(im)
    radius = 90 - depth
    for y in range(depth, im.height - depth):
        dy = max(0, abs(y + 0.5 - 216) - 126)
        left = ceil(90 - sqrt(radius * radius - dy * dy) - 0.5)
        draw.line((left, y, im.width - left - 1, y), fill=255)
    draw.rectangle((359, 152, 702, 279), fill=0)
    return im


def compare(reference, bare, candidate):
    # A launch transition can dim a whole screenshot. Reject it before
    # measuring the material. The lower part of this scene is unobstructed.
    strip = (120, 1600, 1050, 2260)
    change = ImageChops.difference(reference.crop(strip), bare.crop(strip))
    if change.getbbox():
        raise ValueError("The uncovered reference background changed. Recapture settled frames.")
    inner, core = inset_mask(6), inset_mask(84)
    masks = {"core": core, "bevel": ImageChops.subtract(inner, core), "interior": inner}
    rows = {}
    for name, top in (("regular", 449), ("clear", 923)):
        crop = (54, top, 1116, top + 432)
        a, b = reference.crop(crop), candidate.crop(crop)
        difference = ImageChops.difference(a, b)
        rows[name] = {}
        for region, mask in masks.items():
            errors = ImageStat.Stat(difference, mask)
            before = ImageStat.Stat(a, mask).mean
            after = ImageStat.Stat(b, mask).mean
            rows[name][region] = {
                "pixels": errors.count[0],
                "mae": round(mean(errors.mean), 3),
                "rgb_bias": [round(y-x, 3) for x, y in zip(before, after)],
            }
    return rows


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reference", type=Path, help="Reference scene with Regular above Clear")
    parser.add_argument("bare", type=Path, help="Same reference with panes and labels removed")
    parser.add_argument("candidate", type=Path, help="Android scene on the same background")
    args = parser.parse_args()
    try:
        print(json.dumps(compare(read(args.reference), read(args.bare), read(args.candidate)), indent=2))
    except (OSError, ValueError) as error:
        parser.error(str(error))

#!/usr/bin/env python3
"""Compare original Android screenshots without registering, resampling or recoloring them."""
import argparse
from pathlib import Path

from PIL import Image, ImageChops, ImageStat

# Bounds in pixels on a 384 x 832 dp portrait display at 300 dpi. Include
# labels and edges. The app-specific tabs and system status bar are outside
# these boxes. Always report the complete frame separately.
SCREENS = {
    "top": {
        "content": (0, 154, 720, 1398),
        "title": (30, 172, 690, 249),
        "small": (30, 484, 690, 762),
        "medium": (30, 800, 690, 1078),
        "large": (30, 1116, 690, 1394),
    },
    "bottom": {
        "content": (0, 360, 720, 1363),
        "clear": (30, 386, 690, 664),
        "regular button": (30, 701, 690, 795),
        "prominent button": (30, 818, 690, 912),
        "switches": (30, 949, 690, 1146),
        "toolbar": (30, 1176, 407, 1259),
        "popover trigger": (30, 1297, 192, 1361),
    },
    "adaptive": {"content": (0, 166, 720, 1384), "pane": (191, 651, 529, 899)},
    "menu": {"open menu": (22, 927, 468, 1266)},
}


def measure(label, difference):
    r, g, b = difference.split()
    histogram = ImageChops.lighter(ImageChops.lighter(r, g), b).histogram()
    pixels = sum(histogram)
    mean = sum(ImageStat.Stat(difference).mean) / 3
    maximum = max(i for i, n in enumerate(histogram) if n)
    outliers = sum(histogram[4:]) / pixels
    print(f"{label:20} exact {histogram[0]:7}/{pixels:<7} mean {mean:8.5f} "
          f"max {maximum:3}  over 3 levels {outliers:7.3%}")
    return mean <= 0.35 and outliers <= 0.005


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("screen", choices=SCREENS)
    parser.add_argument("reference", type=Path)
    parser.add_argument("actual", type=Path)
    args = parser.parse_args()
    with Image.open(args.reference) as first, Image.open(args.actual) as second:
        if first.size != second.size or first.size != (720, 1560):
            parser.error("Use two 720 x 1560 screenshots captured at 300 dpi and default font scale.")
        difference = ImageChops.difference(first.convert("RGB"), second.convert("RGB"))
    measure("frame (diagnostic)", difference)
    failures = [key for key, box in SCREENS[args.screen].items() if not measure(key, difference.crop(box))]
    if failures:
        raise SystemExit("Check alignment, input state and the rendered regions " + ", ".join(failures))


if __name__ == "__main__":
    main()

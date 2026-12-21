#!/usr/bin/env python3
"""Compare two opaque screenshots on their original pixel grid.

Scores use stored 8-bit RGB values without alignment, scaling, EXIF rotation or
color-profile conversion. MAE averages all three channel differences. Max, p95
and p99 use the largest absolute channel difference at each pixel (0 to 255).
The optional grayscale PNG shows this per-pixel error multiplied by the gain.
Only the heatmap is amplified. Black is exact and white is saturated.

Print JSON even when the MAE limit is exceeded. Exit 0 on success, 1 above
the limit and 2 for invalid input.
"""
import argparse
import json
from pathlib import Path

from PIL import Image, ImageChops


def parse_box(value):
    try:
        box = tuple(int(x) for x in value.split(","))
    except ValueError:
        box = ()
    if len(box) != 4:
        raise argparse.ArgumentTypeError("use four integers x0,y0,x1,y1")
    return box


def rgb(image, path, box):
    if getattr(image, "is_animated", False):
        raise ValueError(f"{path} contains multiple frames")
    if image.mode not in ("RGB", "RGBA", "P", "L", "LA"):
        raise ValueError(f"{path} has unsupported mode {image.mode}")
    if image.format == "PNG":
        # Pillow can silently truncate 16-bit truecolor PNGs when decoding.
        with path.open("rb") as stream:
            if stream.read(25)[24] > 8:  # PNG IHDR bit depth
                raise ValueError(f"{path} exceeds 8 bits per channel")
    if "A" in image.getbands() or "transparency" in image.info:
        # Check the entire frame, including transparency encoded in a palette.
        if "A" not in image.getbands():
            image = image.convert("RGBA")
        if image.getchannel("A").getextrema()[0] != 255:
            raise ValueError(f"{path} contains transparent pixels. Use opaque captures.")
    return image.crop(box).convert("RGB")


def compare(reference, candidate, box=None):
    with Image.open(reference) as left, Image.open(candidate) as right:
        if left.size != right.size:
            raise ValueError(f"dimensions differ, {left.size} vs {right.size}")
        width, height = left.size
        x0, y0, x1, y1 = box = box or (0, 0, width, height)
        if not (0 <= x0 < x1 <= width and 0 <= y0 < y1 <= height):
            raise ValueError(f"box must be nonempty and inside {width} × {height}")
        delta = ImageChops.difference(rgb(left, reference, box), rgb(right, candidate, box))
        profiles_match = left.info.get("icc_profile") == right.info.get("icc_profile")

    # Pillow computes differences, maxima and histograms in native code.
    # The only Python loops traverse a fixed number of histogram bins.
    total = sum((i % 256) * count for i, count in enumerate(delta.histogram()))
    r, g, b = delta.split()
    peak = ImageChops.lighter(ImageChops.lighter(r, g), b)
    histogram = peak.histogram()
    pixels = sum(histogram)

    def percentile(p):
        rank = (pixels * p + 99) // 100
        for value, count in enumerate(histogram):
            rank -= count
            if rank <= 0:
                return value

    return {
        "reference": str(reference),
        "candidate": str(candidate),
        "width": width,
        "height": height,
        "box": list(box),
        "pixels": pixels,
        "exact": histogram[0],
        "different": pixels - histogram[0],
        "mae": total / (3 * pixels),
        "max": percentile(100),
        "p95": percentile(95),
        "p99": percentile(99),
        "metric": "8-bit RGB MAE. Max and nearest-rank percentiles use max(|ΔR|, |ΔG|, |ΔB|).",
        "icc_profiles_equal": profiles_match,
    }, peak


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("reference", type=Path)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("--box", type=parse_box, metavar="x0,y0,x1,y1",
                        help="include the top-left pixel, exclude the right and bottom edges")
    parser.add_argument("--heatmap", type=Path, metavar="DELTA.png", help="write the compared region at 1:1 scale")
    parser.add_argument("--gain", type=int, default=8, help="integer heatmap multiplier from 1 to 255 (default 8)")
    parser.add_argument("--json", type=Path, metavar="REPORT.json", help="also write the JSON report to a file")
    parser.add_argument("--max-mae", type=float, help="fail if mean absolute RGB error exceeds this limit")
    args = parser.parse_args()
    if not 1 <= args.gain <= 255:
        parser.error("--gain must be between 1 and 255")
    if args.max_mae is not None and not 0 <= args.max_mae <= 255:
        parser.error("--max-mae must be between 0 and 255")
    try:
        # Protect the evidence even if an output path aliases an input.
        taken = [args.reference, args.candidate]
        for path in (args.heatmap, args.json):
            if path is not None:
                if any(path.resolve() == p.resolve() or
                       (path.exists() and p.exists() and path.samefile(p)) for p in taken):
                    raise ValueError(f"{path} would overwrite another input or output")
                taken.append(path)
        report, peak = compare(args.reference, args.candidate, args.box)
        if args.heatmap:
            peak.point([min(255, i * args.gain) for i in range(256)]).save(args.heatmap, format="PNG")
            report["heatmap"] = {
                "path": str(args.heatmap),
                "gain": args.gain,
                "grayscale": "min(255, gain × max(|ΔR|, |ΔG|, |ΔB|))",
            }
        if args.max_mae is not None:
            report.update(max_mae=args.max_mae, passed=report["mae"] <= args.max_mae)
        output = json.dumps(report, indent=2, ensure_ascii=False)
        if args.json:
            args.json.write_text(output + "\n", encoding="utf-8")
        print(output)
        return 0 if report.get("passed", True) else 1
    except (ValueError, OSError, Image.DecompressionBombError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    raise SystemExit(main())

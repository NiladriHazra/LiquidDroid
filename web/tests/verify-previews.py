"""Decode every Web film and compare its selected frame with the matching WebP.

Run from web/ after building the site. Pass --captures to verify fresh
build/previews and build/app-previews before copying them into site/.
Requires Pillow, FFmpeg, FFprobe and Node.
"""

import argparse
from fractions import Fraction
import json
from pathlib import Path
from runpy import run_path
import subprocess

from PIL import Image, ImageChops, ImageStat

from tour_gestures import POSTER


def run(*args):
    return subprocess.check_output(args)


def verify(folder, prefix, key, poster_index, size, frames, rate):
    film = folder / (prefix + "clips") / (key + ".mp4")
    poster = folder / (prefix + "posters") / (key + ".webp")
    info = json.loads(run("ffprobe", "-v", "error", "-of", "json", "-show_streams", film))
    video, = info["streams"]  # silent, one video track
    # FFprobe reports full-range 4:2:0 from the JPEG pipe as yuvj420p.
    assert video["codec_name"] == "h264" and video["pix_fmt"] in ("yuv420p", "yuvj420p"), film
    assert (video["width"], video["height"]) == size, film
    assert Fraction(video["avg_frame_rate"]) == rate, film
    content = film.read_bytes()
    assert 0 < content.find(b"moov") < content.find(b"mdat"), film

    # Decode the whole file. A valid header alone can hide a truncated take.
    sample = (size[0] // 4, size[1] // 4)
    pixels = run("ffmpeg", "-nostdin", "-loglevel", "error", "-xerror", "-threads", "1",
                 "-i", film, "-vf", "scale=%d:%d:flags=area" % sample, "-threads", "1",
                 "-pix_fmt", "rgb24", "-f", "rawvideo", "-")
    stride = sample[0] * sample[1] * 3
    assert len(pixels) == frames * stride, (film, len(pixels) / stride)

    def frame(i):
        return pixels[i * stride:(i + 1) * stride]

    # Avoid counting only H.264 shimmer as interaction. Small controls
    # can change as little as one digit without moving the background.
    start = Image.frombytes("RGB", sample, frame(0))

    def changed_pixels(i):
        current = Image.frombytes("RGB", sample, frame(i))
        delta = ImageChops.difference(current, start)
        return sum(delta.convert("L").histogram()[16:])

    changed = sum(changed_pixels(i) >= 8 for i in range(1, frames))
    assert changed >= 2, (film, changed)
    with Image.open(poster) as still:
        assert still.format == "WEBP" and still.size == size, poster
        expected = still.convert("RGB").resize(sample, Image.Resampling.BOX)
    decoded = Image.frombytes("RGB", sample, frame(poster_index))
    error = ImageStat.Stat(ImageChops.difference(decoded, expected)).mean
    # The poster is encoded from the lossless capture. Allow conversion
    # and 4:2:0 rounding but catch swapped screens and missing overlays.
    assert max(error) < 5, (poster, error)
    return changed, max(error)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--captures", action="store_true")
    parser.add_argument("--section", choices=("tour", "controls"))
    args = parser.parse_args()
    spec = run_path("tests/capture-previews.py")
    rate, frames = spec["FPS"], spec["FRAMES"]
    size = tuple(round(spec["VIEW"][axis] * 1.6) for axis in ("width", "height"))
    groups = json.loads(run("node", "--input-type=module", "-e", """
        import {recordings} from './build/site/recordings.js'
        import {screens} from './build/site/tour-list.js'
        console.log(JSON.stringify({controls:recordings.map(c=>c.id),tour:screens.map(c=>c.id)}))
    """))
    for section, keys in groups.items():
        if args.section and section != args.section:
            continue
        tour = section == "tour"
        assert len(keys) == len(set(keys)) == (32 if tour else 64)
        folder = Path("build/app-previews" if tour else "build/previews") if args.captures else Path("site")
        prefix = "tour-" if tour and not args.captures else ""
        for kind, suffix in (("posters", ".webp"), ("clips", ".mp4")):
            paths = (folder / (prefix + kind)).glob("*" + suffix)
            actual = {path.stem for path in paths}
            assert actual == set(keys), (section, kind, actual ^ set(keys))
        for key in keys:
            tick = POSTER.get(key, 0) if tour else 35 if key in spec["MODALS"] else 0
            changed, error = verify(folder, prefix, key, tick * rate // 30, size, frames, rate)
            print(section, key, "different from start", changed, "poster error", round(error, 2), flush=True)


if __name__ == "__main__":
    main()

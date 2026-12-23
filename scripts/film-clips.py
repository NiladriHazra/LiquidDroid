#!/usr/bin/env python3
"""Stage selected, manually reviewed LiquidDroid screen recordings for private QA.

    python3 -B scripts/film-clips.py --source /private/take --output /private/review actions search

Accept only the portrait MP4 layout produced by ComponentFilmTest. Inspect staged
clips before sharing. The crop removes the system strip and edge handle, but
cannot detect a notification or other personal content inside the app area.
"""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

FPS = 30
FRAMES = 4 * FPS
# Keep the entire bottom sheet, including Cancel. Exclude rows 0–151 and
# both 8-pixel gutters before any resizing, frame sampling or encoding.
WIDTH, HEIGHT = 704, 1408
SOURCE_FILTER = f"crop={WIDTH}:{HEIGHT}:8:152,setpts=PTS-STARTPTS,fps=30:start_time=0:round=near"
MAX_CLIP_BYTES = 1_950_000
NAME = re.compile(r"[a-z][a-z0-9]*(?:-[a-z0-9]+)*")


def command(*args) -> bytes:
    # Avoid echoing source metadata, paths or decoder diagnostics into logs.
    try:
        return subprocess.run(args, capture_output=True, check=True).stdout
    except subprocess.CalledProcessError as error:
        raise ValueError(f"{args[0]} failed with exit code {error.returncode}") from None


def probe(path: Path) -> list[dict]:
    data = command(
        "ffprobe", "-v", "error", "-protocol_whitelist", "file", "-f", "mov",
        "-show_entries", "stream=codec_type,codec_name,pix_fmt,width,height,nb_frames,"
        "duration,avg_frame_rate:stream_side_data=rotation", "-of", "json", path,
    )
    return json.loads(data)["streams"]


def decoder(path: Path) -> list:
    return [
        "ffmpeg", "-hide_banner", "-nostdin", "-v", "error", "-xerror",
        "-threads", "1", "-filter_threads", "1", "-protocol_whitelist", "file",
        "-noautorotate", "-f", "mov", "-i", path, "-map", "0:v:0",
        "-map_metadata", "-1", "-map_metadata:s:v", "-1", "-map_chapters", "-1",
        "-an", "-sn", "-dn",
    ]


def timing(path: Path) -> tuple[int, int]:
    # Android screenrecord may emit one frame and then wait until a touch.
    # Resample timestamps, never frame indices. Inspect only tiny, already
    # cropped luminance frames to locate quiet ends without moving a gesture.
    sample = command(
        *decoder(path), "-vf", SOURCE_FILTER + ",scale=48:96:flags=area,format=gray",
        "-frames:v", str(FRAMES + FPS + 1), "-f", "rawvideo", "-",
    )
    size = 48 * 96
    count = len(sample) // size
    if not 1 <= count <= FRAMES + FPS:
        raise ValueError("Expected a short test recording of at most five seconds")

    def still(frames):
        first = next(frames)
        for index, frame in enumerate(frames, 1):
            # Ignore small encoder differences. Four changed blocks are enough
            # to keep a moving handle or indicator in the continuous interval.
            if sum(abs(x - y) > 8 for x, y in zip(frame, first)) >= 4:
                return index
        return count

    frames = [sample[i:i + size] for i in range(0, len(sample), size)]
    head, tail = still(iter(frames)), still(reversed(frames))
    # Retain a quarter second before motion and a third second at rest when
    # possible. Never speed up an interaction to make room for a pause.
    excess = count - FRAMES
    offset = max(excess - tail + 10, 0)
    offset = min(offset, head - 1)
    if excess - offset >= tail:
        raise ValueError("Motion spans more than four seconds. Record a shorter gesture")
    if offset == 0:
        offset = -min(max(8 - head, 0), max(tail - excess - 10, 0))
    return max(offset, 0), max(-offset, 0)


def encode(path: Path, dest: Path):
    videos = [s for s in probe(path) if s["codec_type"] == "video"]
    if len(videos) != 1 or (videos[0]["width"], videos[0]["height"]) != (720, 1560):
        raise ValueError("Expected one 720 × 1560 video stream")
    if any(s.get("rotation", 0) for s in videos[0].get("side_data_list", [])):
        raise ValueError("Rotated input needs a separate crop review")

    skip, lead = timing(path)
    filters = (
        f"{SOURCE_FILTER},trim=start_frame={skip},setpts=PTS-STARTPTS,"
        f"tpad=start_mode=clone:start={lead}:stop_mode=clone:stop={FRAMES},"
        f"trim=end_frame={FRAMES},setsar=1"
    )
    # Retain the reviewed crop at its native resolution. For detailed scenes,
    # adjust compression alone so every frame still fits the static site.
    for quality in (15, 17, 19, 21):
        command(
            *decoder(path), "-vf", filters, "-c:v", "libx264", "-threads", "2",
            "-pix_fmt", "yuv420p", "-preset", "medium", "-crf", str(quality),
            "-movflags", "+faststart", "-n", dest,
        )
        if dest.stat().st_size < MAX_CLIP_BYTES:
            break
        dest.unlink()
    else:
        raise ValueError("Clip exceeds the static site size budget")
    streams = probe(dest)
    expected = dict(codec_type="video", codec_name="h264", pix_fmt="yuv420p",
                    width=WIDTH, height=HEIGHT, avg_frame_rate=f"{FPS}/1", nb_frames=str(FRAMES))
    if (len(streams) != 1 or not expected.items() <= streams[0].items()
            or abs(float(streams[0]["duration"]) - FRAMES / FPS) > .001):
        raise ValueError("Encoded stream failed format, silence or timing checks")
    data = dest.read_bytes()
    if not 0 < data.find(b"moov") < data.find(b"mdat"):
        raise ValueError("MP4 is missing the front-loaded movie index")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--source", type=Path, required=True, help="Private folder of reviewed Android recordings")
    parser.add_argument("--output", type=Path, required=True, help="Separate private staging folder")
    parser.add_argument("ids", nargs="+", help="Explicit component IDs without extensions. No wildcards")
    args = parser.parse_args()
    source, target = args.source.resolve(), args.output.resolve()
    if not source.is_dir() or source == target or source in target.parents:
        parser.error("Choose an existing source and a separate output folder outside it")
    if len(args.ids) != len(set(args.ids)) or not all(NAME.fullmatch(name) for name in args.ids):
        parser.error("Supply unique lowercase component IDs, such as page-control")
    for name in args.ids:
        original = source / (name + ".mp4")
        destination = target / original.name
        if original.is_symlink() or not original.is_file():
            parser.error(f"{name} needs a regular source MP4")
        if destination.exists() or destination.is_symlink():
            parser.error(f"{name} already exists. Use a fresh output folder")

    target.mkdir(mode=0o700, parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target) as scratch:
        for name in args.ids:
            candidate = Path(scratch) / (name + ".mp4")
            try:
                encode(source / candidate.name, candidate)
            except (KeyError, ValueError, OSError) as error:
                parser.error(f"{name} failed. {error}")
        # Stage only after every clip passes. Creating a link is atomic and
        # refuses to replace any file that appeared during encoding.
        for name in args.ids:
            candidate = Path(scratch) / (name + ".mp4")
            os.link(candidate, target / candidate.name)
            print(f"{name}  {WIDTH} × {HEIGHT}  {FPS} fps  {FRAMES / FPS:.1f} s  {candidate.stat().st_size:,} bytes")


if __name__ == "__main__":
    main()

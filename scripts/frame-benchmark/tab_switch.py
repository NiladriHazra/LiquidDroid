#!/usr/bin/env python3
"""Compare dock taps using Android gfxinfo framestats. Examples from the repository root:

python3 scripts/frame-benchmark/tab_switch.py --hz 120 --group before 'a/*-01-*.raw' --group after 'b/*-01-*.raw'
python3 scripts/frame-benchmark/tab_switch.py --hz 120 --serial "$SERIAL" --tap "$X1" "$Y" --tap "$X2" "$Y"

For device runs, open the gallery on the owner profile and let it settle first.
Supply actual dock coordinates in pixels. Capture one tap per reset with recording off.
Keep fresh launches and repeated switches in separate groups. Taps in each glob
are ordered by filename. The report omits filenames, package names and serials.

Use unflagged activity frames with IntendedVsync in the first 400 ms starting at
the first nonzero InputEventId (including negative IDs). If absent, label the
first frame as a fallback. Vsync to presentation measures the app frame, excluding
any touch delay before that vsync. Subsequent gaps use DisplayPresentTime only.
Over-budget counts are intervals over 1.5 requested periods, not dropped-frame
counts. slower_target_frames counts FrameInterval values over 110% of that
period. Stage timings are timestamp differences, not GPU execution durations.
"""
import argparse
import csv
import glob
import json
import re
import statistics
import subprocess
import time
from pathlib import Path

GALLERY = "dev.runedroid.gallery"
MS = 1_000_000
WINDOW_MS = 400


def activity_frames(text):
    # Exclude the FPS popup. Some devices also keep an empty old activity window.
    candidates = []
    for window in re.split(r"(?m)^Window: ", text)[1:]:
        if not re.match(r"[\w.]+/[\w.$]+(?:\s|$)", window):
            continue
        parts = window.split("---PROFILEDATA---")
        if len(parts) < 3:
            continue
        rows = csv.DictReader(parts[1].strip().splitlines())
        frames = [row for row in rows if row.get("Flags") == "0"]
        if frames:
            candidates.append(frames)
    if len(candidates) != 1:
        raise ValueError("expected one populated activity frame history")
    return candidates[0]


def first_frame_stages(frame):
    def elapsed(begin, end):
        if begin in frame and end in frame:
            left, right = int(frame[begin]), int(frame[end])
            if int(frame["IntendedVsync"]) <= left <= right <= int(frame["DisplayPresentTime"]):
                return round((right - left) / MS, 3)
        return None

    return {
        "vsync_to_draw_ms": elapsed("IntendedVsync", "DrawStart"),
        "draw_to_sync_queued_ms": elapsed("DrawStart", "SyncQueued"),
        "sync_queued_to_issue_ms": elapsed("SyncQueued", "IssueDrawCommandsStart"),
        "issue_to_swap_ms": elapsed("IssueDrawCommandsStart", "SwapBuffers"),
        "swap_to_present_ms": elapsed("SwapBuffers", "DisplayPresentTime"),
    }


def summarize(text, hz):
    frames = activity_frames(text)
    event = next((i for i, row in enumerate(frames) if int(row.get("InputEventId", 0))), None)
    start = event if event is not None else 0
    anchor = int(frames[start]["IntendedVsync"])
    presents, main = [], []
    previous = slower = 0
    for frame in frames[start:]:
        vsync = int(frame["IntendedVsync"])
        if vsync >= anchor + WINDOW_MS * MS:
            break
        present = int(frame["DisplayPresentTime"])
        # Pending, stale, missing or reversed timestamps would create fake stalls.
        if not (previous < vsync <= present < anchor + 1000 * MS and present < (1 << 63) - 1):
            raise ValueError("invalid frame timestamp")
        if presents and present <= presents[-1]:
            raise ValueError("repeated or decreasing presentation time")
        previous = vsync
        presents.append(present)
        if "FrameInterval" in frame:
            slower += int(frame["FrameInterval"]) * hz > 1_100_000_000
        if "HandleInputStart" in frame and "SyncQueued" in frame:
            begin, end = int(frame["HandleInputStart"]), int(frame["SyncQueued"])
            if vsync <= begin <= end <= present:
                main.append(end - begin)
    if len(presents) < 2:
        raise ValueError("too few presented frames")
    gaps = [b - a for a, b in zip(presents, presents[1:])]
    return {
        "anchor": "input_event" if event is not None else "first_frame",
        "pre_input_frames": event,
        "first_present_ms": round((presents[0] - anchor) / MS, 3),
        "first_frame_stages": first_frame_stages(frames[start]),
        "max_gap_ms": round(max(gaps) / MS, 3),
        "over_budget_intervals": sum(gap * hz > 1_500_000_000 for gap in gaps),
        "slower_target_frames": slower if "FrameInterval" in frames[start] else None,
        "main_thread_max_ms": round(max(main) / MS, 3) if len(main) == len(presents) else None,
        "intervals_ms": [round(gap / MS, 3) for gap in gaps],
    }


def report(taps):
    event_latencies = [tap["first_present_ms"] for tap in taps if tap["anchor"] == "input_event"]
    return {
        "event_anchors": len(event_latencies),
        "median_event_frame_ms": round(statistics.median(event_latencies), 3) if event_latencies else None,
        "median_max_gap_ms": round(statistics.median(t["max_gap_ms"] for t in taps), 3),
        "max_gap_ms": max(t["max_gap_ms"] for t in taps),
        "over_budget_intervals": sum(t["over_budget_intervals"] for t in taps),
        "interval_count": sum(len(t["intervals_ms"]) for t in taps),
        "taps": taps,
    }


def capture(serial, taps, hz):
    def shell(command):
        return subprocess.check_output(["adb", "-s", serial, "shell", command],
                                       text=True, timeout=15, stderr=subprocess.PIPE).strip()

    def guard():
        if shell("am get-current-user") != "0":
            raise ValueError("owner profile required")
        focus = shell("dumpsys window | grep mCurrentFocus")
        if not re.search(r"\bu0 " + re.escape(GALLERY + "/") + r"(?:" + re.escape(GALLERY) +
                         r")?\.GalleryActivity[\s}]", focus):
            raise ValueError("gallery activity lost focus")

    results = []
    for x, y in taps:
        guard()
        output = shell(f"dumpsys gfxinfo {GALLERY} reset >/dev/null && input tap {x} {y} && "
                       f"sleep .85 && dumpsys gfxinfo {GALLERY} framestats")
        guard()
        results.append(summarize(output, hz))
        time.sleep(.25)
    return results


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--hz", type=int, required=True, help="target refresh rate")
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--group", nargs=2, action="append", metavar=("LABEL", "GLOB"))
    mode.add_argument("--serial", help="explicit adb serial for gallery taps")
    parser.add_argument("--tap", nargs=2, action="append", type=int, metavar=("X", "Y"))
    args = parser.parse_args()
    if args.hz <= 0:
        parser.error("target refresh rate must be positive")
    if args.group and args.tap or not args.group and (not args.serial or not args.tap):
        parser.error("device mode requires --serial and at least one nonnegative --tap X Y")
    if any(min(tap) < 0 for tap in args.tap or []):
        parser.error("tap coordinates cannot be negative")
    groups = {}
    try:
        if args.group:
            for label, pattern in args.group:
                paths = sorted(glob.glob(pattern))
                if not paths or not re.fullmatch(r"[A-Za-z0-9_-]+", label) or label in groups:
                    parser.error("each group needs a unique plain label and a matching glob")
                groups[label] = report([summarize(Path(p).read_text(), args.hz) for p in paths])
        else:
            groups["gallery"] = report(capture(args.serial, args.tap, args.hz))
    except (KeyError, TypeError, ValueError, csv.Error, OSError, subprocess.SubprocessError) as exc:
        parser.error(str(exc) if isinstance(exc, ValueError) else "check frame history and device connection")
    print(json.dumps({"target_hz": args.hz, "window_ms": WINDOW_MS, "groups": groups}, indent=2))


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Measure presented frames during real gestures on the installed LiquidDroid gallery."""
import argparse
import io
import json
import math
import re
import shlex
import statistics
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image, ImageChops, ImageStat

PACKAGE = "dev.runedroid.gallery"
ACTIVITY = PACKAGE + "/.GalleryActivity"
SWIPE_MS = 1100
START_MS, END_MS = 160, 760
MS = 1_000_000
PENDING = (1 << 63) - 1


def require(ok, reason):
    if not ok:
        raise RuntimeError(reason)


def latency(text):
    """Read the second column, actualPresentTime, in the layer's clock domain."""
    rows = text.strip().splitlines()
    if not rows or not rows[0].isdigit():
        return None
    period = int(rows[0])
    times = []
    for line in rows[1:]:
        if re.fullmatch(r"\s*\d+\s+\d+\s+\d+\s*", line):
            actual = int(line.split()[1])
            if 0 < actual < PENDING and (not times or actual != times[-1]):
                times.append(actual)
    return (period, times) if 1_000_000 < period < 100_000_000 and times else None


def layer_names(text, renderer):
    for name in text.splitlines():
        wrapped = re.fullmatch(r"RequestedLayerState\{(.+?#\d+)(?:\s[^}]*)?\}", name)
        if wrapped:
            name = wrapped.group(1)
        if PACKAGE + "/" not in name or "GalleryActivity" not in name:
            continue
        if re.search(r"InputSink|Background|ActivityRecord|Screenshot|Splash|Snapshot|Bounds for", name):
            continue
        if renderer == "rune":
            if not name.startswith(("SurfaceView[", "SurfaceView - ")):
                continue
        elif not name.startswith((PACKAGE + "/", "VRI-" + PACKAGE + "/")):
            continue
        yield from dict.fromkeys((name, re.sub(r"#\d+$", "", name)))


def trace(before, after):
    period, old = before
    current, new = after
    require(period == current, "Refresh mode changed during swipe")
    require(old[-1] in new, "Layer replaced or presentation ring truncated")
    times = new[new.index(old[-1]) + 1:]
    require(all(b > a for a, b in zip([old[-1]] + times, times)), "Non-monotonic presentation timestamps")
    require(len(times) >= 8 and times[-1] - times[0] >= END_MS * MS,
            "Insufficient active presentation span. Check the selected layer and motion.")
    # Keep entire intervals that cross either boundary, including a long stall.
    # Never include the interval from a resting frame to the first response.
    start = times[0] + START_MS * MS
    end = times[0] + END_MS * MS
    deltas = [b - a for a, b in zip(times, times[1:]) if a < end and b > start]
    require(len(deltas) >= 4, "Too few active intervals to characterize motion")
    return times, deltas


def metrics(deltas, period):
    ordered = sorted(deltas)

    def percentile(q):
        return round(ordered[math.ceil(q * len(ordered)) - 1] / MS, 3)

    missed = sum(max(0, (n + period // 2) // period - 1) for n in ordered)
    return {
        "intervals": len(ordered),
        "p50_ms": round(statistics.median(ordered) / MS, 3),
        "p95_ms": percentile(.95),
        "p99_ms": percentile(.99),
        "max_ms": percentile(1),
        "late_intervals": sum(n * 2 >= 3 * period for n in ordered),
        "estimated_missed_slots": missed,
        "estimated_miss_percent": round(100 * missed / (missed + len(ordered)), 3),
    }


def list_swipes(low, high):
    """Keep both strokes above the dock across normal and tall status insets."""
    require(500 < low - high < 750 and 380 < high < low < 1360, "Unexpected Materials layout")
    # The original large-pane center is 1227. Move both endpoints by the
    # same inset delta, preserving travel and the 84 px touch-slop allowance.
    shift = max(0, low - 1227)
    low, high = low - shift, high - shift
    return [(360, low, 360, high), (360, high, 360, low + 84)]


def pane_swipes(bounds):
    x, y, r, b = bounds
    require(r - x > 500 and 200 < y < b < 1200, "Unexpected Rune pane bounds")
    # The accessibility tree can retain the press-scale bounds after a drag.
    # Use a fixed travel distance about the invariant center on this test display.
    cx, cy = (x + r) // 2, (y + b) // 2
    left, right = cx - 163, cx + 164
    require(0 <= x < left < right < r <= 720, "Pane is off the test display")
    return [(left, cy, right, cy), (right, cy, left, cy)]


class Gallery:
    def __init__(self, serial):
        self.adb = ["adb", "-s", serial]

    def shell(self, command):
        return subprocess.check_output(self.adb + ["shell", command], text=True, timeout=90).strip()

    def check_device(self):
        sdk = self.shell("getprop ro.build.version.sdk")
        require(sdk in ("31", "35"), "Use an Android API 31 or 35 test device")
        for key, expected in (("size", "720x1560"), ("density", "300")):
            actual = self.shell("wm " + key).splitlines()[-1].split()[-1]
            require(actual == expected, f"Expected {key} {expected}, got {actual}")
        require(self.shell("settings get system font_scale") in ("1", "1.0", "null"), "Use default font scale")
        apk = self.shell("pm path " + PACKAGE).removeprefix("package:")
        require(apk.startswith("/") and "\n" not in apk, "Install the standalone gallery demo APK first")
        require(not re.search(r"\bDEBUGGABLE\b", self.shell("dumpsys package " + PACKAGE)),
                "Use the minified demo APK, not a debuggable build")
        return {"api": int(sdk), "model": self.shell("getprop ro.product.model"),
                "apk_sha256": self.shell("sha256sum " + shlex.quote(apk)).split()[0]}

    def guard(self):
        focus = self.shell("dumpsys window | grep mCurrentFocus")
        require(PACKAGE + "/" in focus and "GalleryActivity" in focus, "GalleryActivity lost focus")
        require(self.shell("pidof " + PACKAGE) == self.pid, "Gallery process changed")

    def launch(self, renderer):
        extras = "--es page Glass" if renderer == "compose" else "--ez rune true"
        result = self.shell(f"am start -W -S -n {ACTIVITY} {extras}")
        require("Status: ok" in result, "Gallery launch failed")
        self.pid = self.shell("pidof " + PACKAGE)
        require(self.pid.isdigit(), "Missing gallery process")
        self.guard()

    def gestures(self, renderer):
        for _ in range(5):
            self.guard()
            data = subprocess.check_output(self.adb + ["exec-out", "uiautomator", "dump", "/dev/tty"],
                                           timeout=30).decode()
            xml, end, _ = data.partition("</hierarchy>")
            if not end:
                continue
            centers = {}
            for node in ET.fromstring(xml + end).iter("node"):
                if node.get("package") == PACKAGE:
                    label = node.get("text") or node.get("content-desc")
                    x, y, r, b = map(int, re.findall(r"-?\d+", node.get("bounds", "")))
                    if x < r and y < b:
                        centers[label] = (x, y, r, b)
            if renderer == "compose" and {"Regular Small", "Regular Large"} <= centers.keys():
                low, high = [sum(centers[k][1::2]) // 2 for k in ("Regular Large", "Regular Small")]
                return list_swipes(low, high)
            clear = centers.get("Clear Large glass, change wallpaper")
            if renderer == "rune" and clear:
                return pane_swipes(clear)
        raise RuntimeError(f"Expected {renderer} Materials screen in English")

    def snapshot(self, name):
        return latency(self.shell("dumpsys SurfaceFlinger --latency " + shlex.quote(name)))

    def layer(self, renderer):
        names = layer_names(self.shell("dumpsys SurfaceFlinger --list"), renderer)
        choices = {}
        for name in names:
            sample = self.snapshot(name)
            if sample:
                choices[name] = sample[1][-1]
        require(choices, "No presentation timestamps for the requested gallery layer")
        return max(choices, key=choices.get)

    def quiet(self, layer):
        previous = None
        for _ in range(22):
            current = self.snapshot(layer)
            require(current, "Lost the selected layer or its presentation ring")
            if previous and previous[0] == current[0] and previous[1][-1] == current[1][-1]:
                return current
            previous = current
            time.sleep(.18)
        raise RuntimeError("Layer did not settle before the next gesture")

    def pixels(self, region):
        self.guard()
        raw = subprocess.check_output(self.adb + ["exec-out", "screencap", "-p"], timeout=30)
        with Image.open(io.BytesIO(raw)) as screen:
            require(screen.size == (720, 1560), "Expected portrait 720 × 1560")
            # No screenshots leave memory. Avoid the system bars and navigation.
            return screen.crop(region).convert("RGB").resize((58, (region[3] - region[1]) // 10))

    def swipe(self, gesture):
        self.guard()
        self.shell("input swipe " + " ".join(map(str, gesture)) + f" {SWIPE_MS}")


def write(path, data):
    with path.open("x") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def measure(app, renderer, pairs, output):
    print("Warming up", renderer, flush=True)
    app.launch(renderer)
    gestures = app.gestures(renderer)
    for gesture in gestures:
        app.swipe(gesture)
        time.sleep(.85)
    layer = app.layer(renderer)
    period = app.quiet(layer)[0]
    # Sample the view that actually moves. On Rune the surrounding controls
    # can change optical quality independently of the wallpaper behind the pane.
    center = gestures[0][1]
    region = (70, center - 100, 650, center + 100) if renderer == "rune" else (70, 245, 650, 1075)
    initial = image = app.pixels(region)
    all_deltas = []
    returns = []
    print(f"  {layer} at {1e9 / period:.2f} Hz", flush=True)
    for index, gesture in enumerate(gestures * pairs):
        before = app.quiet(layer)
        app.swipe(gesture)
        time.sleep(.12)
        after = app.snapshot(layer)
        require(after and before[0] == period, "Refresh period or layer changed between swipes")
        times, deltas = trace(before, after)
        app.quiet(layer)
        current = app.pixels(region)
        difference = statistics.mean(ImageStat.Stat(ImageChops.difference(image, current)).mean)
        require(difference >= 2, "Gesture produced no meaningful change in the gallery")
        image = current
        if index % 2 == 1:
            drift = statistics.mean(ImageStat.Stat(ImageChops.difference(initial, image)).mean)
            require(drift < 2, f"Picture did not return after swipe {index + 1} (mean RGB drift {drift:.2f})")
            returns.append(drift)
        label = f"{renderer}-{index + 1:02d}"
        data = {"layer": layer, "refresh_ns": period, "gesture": gesture,
                "previous_present_ns": before[1][-1], "actual_present_ns": times,
                "active_intervals_ns": deltas, "screen_change": round(difference, 2),
                **metrics(deltas, period)}
        write(output / (label + ".json"), data)
        print(label, "p95", data["p95_ms"], "ms,", data["estimated_missed_slots"], "missed slots", flush=True)
        all_deltas.extend(deltas)
    end = app.gestures(renderer)
    require(end == gestures, f"Screen did not return to its initial layout: {gestures} -> {end}")
    return {"layer": layer, "refresh_ns": period, "gestures": gestures,
            "sample_region": region, "swipes": 2 * pairs,
            "settled_drift": round(max(returns), 3), **metrics(all_deltas, period)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="Dedicated test device serial")
    parser.add_argument("--output", type=Path, required=True, help="New or empty directory")
    parser.add_argument("--renderer", choices=("both", "compose", "rune"), default="both")
    parser.add_argument("--pairs", type=int, default=3, help="Measured out-and-back gestures per renderer")
    args = parser.parse_args()
    require(args.pairs > 0, "Choose at least one pair")
    args.output.mkdir(parents=True, exist_ok=True)
    require(not any(args.output.iterdir()), "Choose a new or empty output directory")
    app = Gallery(args.serial)
    header = {**app.check_device(), "swipe_ms": SWIPE_MS, "active_window_ms": [START_MS, END_MS]}
    write(args.output / "device.json", header)
    renderers = ("compose", "rune") if args.renderer == "both" else (args.renderer,)
    summary = {}
    for renderer in renderers:
        summary[renderer] = measure(app, renderer, args.pairs, args.output)
        write(args.output / (renderer + ".json"), summary[renderer])
        print(renderer, summary[renderer], flush=True)
    write(args.output / "summary.json", {**header, "results": summary})


if __name__ == "__main__":
    main()

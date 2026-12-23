#!/usr/bin/env python3
"""Measure steady presentation during motion on installed LiquidDroid Gallery, up to 120Hz."""
import argparse
import json
import re
import shlex
import statistics
import time
from pathlib import Path

from measure import Gallery, PACKAGE, ACTIVITY, require, latency, metrics, MS, write


# A 127-event SurfaceFlinger ring fits our 700 ms drag plus tails at up to 120 Hz.
DURATION = 700
SETTLED_PROTOCOL = "settled-v1"
SETTLE_MS, QUIET_MS, MAX_PROBES = 1100, 300, 5


def windowed(before, after):
    require(before and after, "Missing presentation history")
    old, new = before[1][-1], after[1]
    require(old in new, "Surface replaced or latency ring truncated")
    active = new[new.index(old) + 1:]
    require(len(active) >= 6 and all(x < y for x, y in zip(active, active[1:])),
            "Insufficient or non-monotonic presentations")
    require(active[-1] - active[0] > 520 * MS, "Motion ended early")
    lower, upper = active[0] + 100 * MS, active[0] + 520 * MS
    return [b - a for a, b in zip(active, active[1:]) if b > lower and a < upper]


def summarize(deltas, period):
    return dict(metrics(deltas, period), presented_per_s=round(1e9 / statistics.mean(deltas), 1))


def build_info(app):
    path = app.shell("pm path " + PACKAGE).removeprefix("package:")
    require(path.startswith("/") and "\n" not in path, "Install a standalone gallery APK first")
    package = app.shell("dumpsys package " + PACKAGE)
    require(not re.search(r"\bDEBUGGABLE\b", package), "Use a non-debuggable build")
    return {
        "api": int(app.shell("getprop ro.build.version.sdk")),
        "model": app.shell("getprop ro.product.model"),
        "apk_sha256": app.shell("sha256sum " + shlex.quote(path)).split()[0],
    }


def settled_capture(app, snap, motion):
    """Require an unchanged layer and refresh period immediately before injecting input."""
    # Keep both checks and the swipe in one device shell. No host round trip
    # between the final snapshot and injection. Never retry a completed gesture.
    command = (
        f'initial=$({snap}) || exit 1; sleep {QUIET_MS / 1000:.3f} || exit 1; '
        f'baseline=$({snap}) || exit 1; '
        'if [ -z "$baseline" ] || [ "$initial" != "$baseline" ]; then '
        'echo UNSTABLE; exit 0; fi; '
        f'{motion} & gesture=$!; '
        'printf "%s\\nMARK\\n" "$baseline"; sleep .34; '
        f'{snap}; echo MARK; wait "$gesture" || exit 1; {snap}'
    )
    for retry in range(MAX_PROBES):
        raw = app.shell(command)
        if raw != "UNSTABLE":
            return raw, retry
        app.guard()
    raise RuntimeError(f"Layer still changing after {MAX_PROBES} quiet checks. No swipe injected.")


def timing(app, page, pairs, output, target_hz, settled=False):
    period = round(1e9 / target_hz)
    result = app.shell(f"am start -W -S -n {ACTIVITY} --es page {page}")
    require("Status: ok" in result, "Could not start the gallery")
    app.pid = app.shell("pidof " + PACKAGE)
    time.sleep(1.5)
    app.guard()
    for attempt in range(4):
        try:
            layer = app.layer("compose")
            break
        except RuntimeError:
            if attempt == 3:
                raise
            app.guard()
            if attempt == 0 and page != "Adaptive":
                # Some vendor builds allocate presentation history on first motion.
                app.shell("input touchscreen swipe 265 394 265 553 220")
            time.sleep(.45)
    size = app.shell("wm size").splitlines()[-1]
    width, height = map(int, re.search(r"(\d+)x(\d+)", size).groups())
    require(1.95 < height / width < 2.35, "Use a portrait phone")
    if page == "Adaptive":
        gestures = [(.50, .49, .64, .742), (.64, .742, .50, .49)]
    else:
        gestures = [(.48, .741, .48, .356), (.48, .32, .48, .80)]
    gestures = [tuple(round(v * s) for v, s in zip(g, (width, height) * 2)) for g in gestures]
    samples = []
    for pair in range(pairs + 1):
        for i, gesture in enumerate(gestures):
            time.sleep(SETTLE_MS / 1000 if settled else .7)
            app.guard()
            # Some devices expose only 64 history slots. A midpoint sample prevents a
            # fast 120 Hz gesture from erasing its own first frames. All times come from
            # the same layer, with no global latency reset or host-clock alignment.
            snap = "dumpsys SurfaceFlinger --latency " + shlex.quote(layer)
            motion = "input touchscreen swipe %s %d" % (" ".join(map(str, gesture)), DURATION)
            if settled:
                raw, retries = settled_capture(app, snap, motion)
            else:
                raw = app.shell(f"{snap}; echo MARK; {motion} & gesture=$!; sleep .34; "
                                f"{snap}; echo MARK; wait $gesture; {snap}")
            before, middle, after = [latency(segment) for segment in raw.split("MARK")]
            require(before and middle and after, "Missing latency data")
            if before[1][-1] not in after[1]:
                require(before[1][-1] in middle[1] and middle[1][-1] in after[1],
                        "Surface replaced or latency history lost")
                after = after[0], middle[1] + after[1][after[1].index(middle[1][-1]) + 1:]
            app.guard()
            intervals = windowed(before, after)
            if pair:
                sample = dict(before_ns=before[0], after_ns=after[0], pair=pair, direction=i, intervals_ns=intervals)
                if settled:
                    # Retain the full post-baseline sequence for independent
                    # window reconstruction. Exclude the pre-gesture idle gap.
                    active = after[1][after[1].index(before[1][-1]) + 1:]
                    sample.update(quiet_retries=retries, active_offsets_ns=[t - active[0] for t in active])
                samples.append(sample)
                print(page, pair, i, summarize(intervals, period), flush=True)
    summary = summarize([x for s in samples for x in s["intervals_ns"]], period)
    detail = dict(page=page, target_period_ns=period, size=[width, height], gestures=gestures,
                  duration_ms=DURATION, results=summary, samples=samples)
    if settled:
        detail.update(protocol=SETTLED_PROTOCOL, settle_ms=SETTLE_MS, quiet_ms=QUIET_MS)
    (output / (page + ".json")).write_text(json.dumps(detail, indent=2) + "\n")
    print("Combined", page, summary, flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--target-hz", type=int, choices=[60, 90, 120], default=120)
    parser.add_argument("--pairs", type=int, default=3)
    parser.add_argument("--settled", action="store_true",
                        help="Wait 1.1 s and require 300 ms of layer stability before each swipe.")
    parser.add_argument("--pages", nargs="+", choices=["Glass", "Adaptive", "Catalog", "Controls"],
                        default=["Glass", "Adaptive", "Catalog"])
    args = parser.parse_args()
    require(args.pairs > 0, "Need at least one measured pair")
    app = Gallery(args.serial)
    args.output.mkdir(parents=True, exist_ok=True)
    require(not any(args.output.iterdir()), "Choose an empty output directory")
    device = build_info(app)
    write(args.output / "device.json", device)
    for page in args.pages:
        require(not (args.output / (page + ".json")).exists(), "Choose an empty output directory")
        timing(app, page, args.pairs, args.output, args.target_hz, settled=args.settled)
    require(build_info(app) == device, "Device or APK changed during the measurement")

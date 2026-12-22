#!/usr/bin/env python3
"""Measure frame deadlines and completed haptic effects on the Samsung test layout."""
import argparse
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from measure import Gallery, PACKAGE, require, write
from motion import build_info


def confirm_target(ui):
    xml, end, _ = ui.partition("</hierarchy>")
    require(end, "Could not read the Settings layout")
    nodes = [n for n in ET.fromstring(xml + end).iter("node") if n.get("package") == PACKAGE]
    labels = {n.get("text") or n.get("content-desc") for n in nodes}
    require({"Refraction", "HDR highlights", "Adaptive color"} <= labels,
            "Open the initial Settings page with all three effects visible")
    for node in nodes:
        if node.get("content-desc") != "Refraction" or node.get("enabled") != "true":
            continue
        bounds = [int(v) for v in re.findall(r"-?\d+", node.get("bounds", ""))]
        if len(bounds) == 4 and bounds[0] <= 906 < bounds[2] and bounds[1] <= 1080 < bounds[3]:
            return
    raise ValueError("The expected Refraction switch moved or is unavailable")


def signals(app):
    # Only keep the event type. Discard service logs, device IDs and wall-clock times.
    lines = app.shell(f'dumpsys vibrator_manager | grep {PACKAGE} | grep "played: Prebaked=" || true')
    return {s.split("|")[0].strip(): re.search(r"played: Prebaked=([A-Z_]+)", s)[1]
            for s in lines.splitlines() if "finished" in s}


def measure(app, output):
    info = build_info(app)
    require(info["model"] == "SM-S721B" and "1080x2340" in app.shell("wm size"),
            "Requires the tested SM-S721B portrait layout")
    require(not output.exists(), "Choose a new result file")
    app.pid = app.shell("pidof " + PACKAGE)
    app.guard()
    ui = subprocess.check_output(app.adb + ["exec-out", "uiautomator", "dump", "/dev/tty"],
                                 text=True, timeout=30)
    confirm_target(ui)
    info.update(taps=8, delay_after_tap_ms=105, runs=[])
    for trial in range(4):
        if trial:
            time.sleep(1)
        app.guard()
        before = signals(app)
        app.guard()
        app.shell(f"dumpsys gfxinfo {PACKAGE} reset >/dev/null")
        app.shell('for n in 1 2 3 4 5 6 7 8; do '
                  'dumpsys window | grep "mCurrentFocus=.* dev.runedroid.gallery/" >/dev/null || exit 3; '
                  'cmd input tap 906 1080; sleep .105; done; sleep .65')
        app.guard()
        data = app.shell("dumpsys gfxinfo " + PACKAGE)
        effects = [v for k, v in signals(app).items() if k not in before]
        keys = ("frames", "janky", "p50_ms", "p90_ms", "p95_ms", "p99_ms")
        labels = ("Total frames rendered: ", "Janky frames: ", "50th percentile: ",
                  "90th percentile: ", "95th percentile: ", "99th percentile: ")
        values = {key: int(re.search(label + r"(\d+)", data)[1]) for key, label in zip(keys, labels)}
        values["effects"] = effects
        print(trial + 1, values, flush=True)
        info["runs"].append(values)
    write(output, info)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--confirm-target", required=True, action="store_true",
                        help="I verified (906, 1080) is the gallery Refraction switch")
    args = parser.parse_args()
    measure(Gallery(args.serial), args.output)

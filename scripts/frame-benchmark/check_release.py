#!/usr/bin/env python3
"""Recompute published phone and emulator measurements for the Android preview."""
import argparse
import statistics
from pathlib import Path

from compare import ROOT, compare, read, require, sha256
from measure import metrics, trace


def emulator(folder, apk=None):
    device = read(folder / "device.json")
    require(device["api"] == 35 and device["active_window_ms"] == [160, 760] and
            device["swipe_ms"] == 1100, "Unexpected emulator run settings")
    if apk:
        require(device["apk_sha256"] == sha256(apk), "The supplied APK differs from the emulator run")
    results = {}
    for renderer in ("compose", "rune"):
        summary = read(folder / f"{renderer}.json")
        period = summary["refresh_ns"]
        require(abs(period - 1e9 / 60) < 5000, "Expected 60 Hz")
        intervals = []
        count = summary["swipes"]
        require(count >= 2 and count % 2 == 0, "Expected out-and-back pairs")
        require(len(summary["gestures"]) == 2, "Missing gesture")
        for index in range(count):
            name = f"{renderer}-{index + 1:02d}"
            item = read(folder / (name + ".json"))
            require(item["layer"] == summary["layer"] and item["refresh_ns"] == period,
                    f"{name} changed layer or refresh rate")
            require(item["gesture"] == summary["gestures"][index % 2] and item["screen_change"] >= 2,
                    f"{name} wrong gesture or no visible motion")
            previous = item["previous_present_ns"]
            _, current = trace((period, [previous]), (period, [previous, *item["actual_present_ns"]]))
            require(current == item["active_intervals_ns"], f"{name} changed active intervals")
            require(metrics(current, period).items() <= item.items(), f"{name} metrics differ")
            intervals.extend(current)
        require(0 <= summary["settled_drift"] < 2, "Round trip drift outside the accepted range")
        require(metrics(intervals, period).items() <= summary.items(), f"{renderer} totals differ")
        print(folder.name, renderer, len(intervals), "intervals", summary["p95_ms"], "ms p95",
              summary["estimated_missed_slots"], "missed slots")
        results[renderer] = summary
    require(read(folder / "summary.json") == dict(device, results=results), "Emulator summary differs")
    return device, results


def refraction(filename, capture):
    data = read(filename)
    require(read(capture / "device.json") == {k: data[k] for k in ("model", "api", "apk_sha256")},
            f"{filename.name} device or APK differs")
    rows = data["runs"]
    require(len(rows) == 4 and data["taps"] == 8 and data["delay_after_tap_ms"] == 105,
            "Unexpected refraction protocol")
    require(all(0 <= r["janky"] <= r["frames"] and r["p50_ms"] <= r["p90_ms"] <= r["p95_ms"]
                <= r["p99_ms"] for r in rows), "Invalid frame statistics")
    print(filename.name, sum(r["janky"] for r in rows), "janky of", sum(r["frames"] for r in rows),
          "frames,", sum(len(r["effects"]) for r in rows), "effects, median p95",
          statistics.median(r["p95_ms"] for r in rows), "ms")


def verify(root, apk=None):
    table = compare(root / "before", root / "after")
    require(table.strip() == (root / "comparison.md").read_text().strip(), "Phone comparison differs")
    refraction(root / "trial-refraction.json", root / "trial-1")
    refraction(root / "after-refraction.json", root / "after")
    before, old = emulator(root / "emulator/before")
    after, new = emulator(root / "emulator/after", apk)
    require(before["model"] == after["model"], "Emulator model changed")
    require(before["apk_sha256"] == read(root / "before/device.json")["apk_sha256"],
            "The emulator and phone baselines differ")
    for name in new:
        for field in ("gestures", "sample_region", "swipes", "refresh_ns"):
            require(old[name][field] == new[name][field], f"{name} {field} changed between runs")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--apk", type=Path, help="Signed current gallery APK for the emulator comparison")
    args = parser.parse_args()
    verify(args.root, args.apk)

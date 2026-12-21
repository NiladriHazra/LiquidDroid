#!/usr/bin/env python3
"""Recompute the published Android timing tables from the included CSV files."""

import argparse
import csv
import hashlib
import json
import runpy
import sys
from collections import defaultdict
from pathlib import Path
from statistics import median

SCRIPTS = Path(__file__).resolve().parent
summarize = runpy.run_path(str(SCRIPTS / "scene-benchmark/summarize.py"))["summarize"]
metrics = runpy.run_path(str(SCRIPTS / "frame-benchmark/measure.py"))["metrics"]


def check(value, message):
    if not value:
        raise ValueError(message)


def read_groups(path, *columns):
    groups = defaultdict(list)
    with path.open(encoding="utf-8", newline="") as stream:
        for row in csv.DictReader(stream, strict=True):
            groups[tuple(row[c] for c in columns)].append(row)
    return dict(groups)


def frames(root, data):
    groups = read_groups(root / "frame-intervals.csv", "api", "renderer")
    for api, device in data["devices"].items():
        trials = sorted((root / f"api-{api}").glob("trial-*.csv"))
        check(summarize(trials) == device["encoder"], f"API {api} encoder mismatch")
        for name, result in device["renders"].items():
            label = f"API {api} {name}"
            rows = groups.pop((api, name))
            period = result["refresh_ns"]
            swipes = defaultdict(list)
            durations = []
            for r in rows:
                duration = int(r["duration_ns"])
                check(int(r["refresh_ns"]) == period and duration > 0, label + " invalid time")
                swipes[int(r["swipe"])].append(int(r["interval"]))
                durations.append(duration)
            check(set(swipes) == set(range(1, result["swipes"] + 1)), label + " missing swipe")
            for indexes in swipes.values():
                check(indexes == list(range(1, len(indexes) + 1)), label + " interval sequence")
            for field, value in metrics(durations, period).items():
                check(result[field] == value, label + " mismatch in " + field)
            print(f"{label}  {len(rows)} intervals  p95 {result['p95_ms']} ms")
    check(not groups, "Unexpected frame groups")


def replay(root, data):
    groups = read_groups(root / "control-replay.csv", "control", "renderer")
    medians = {
        "cpu50": "main_p50_ms", "cpuMean": "main_ms", "processMean": "process_ms",
        "interval50": "interval_p50_ms", "interval95": "interval_p95_ms",
        "interval99": "interval_p99_ms", "callbackMedian": "callback_median_ms",
    }
    for control, variants in data["replay"].items():
        for name, result in variants.items():
            label = f"{control} {name}"
            rows = groups.pop((control, name))
            check(sorted(int(r["trial"]) for r in rows) == list(range(1, result["n"] + 1)),
                  label + " invalid trials")
            check(all(int(r["callbacks"]) == int(r["events"]) > 0 for r in rows),
                  label + " missing input callbacks")
            for field, column in medians.items():
                check(round(median(float(r[column]) for r in rows), 3) == result[field],
                      label + " mismatch in " + field)
            for field, column in [("total", "intervals"), ("events", "events"), ("above25", "over_25_ms")]:
                check(sum(int(r[column]) for r in rows) == result[field], label + " mismatch in " + field)
    check(not groups, "Unexpected control groups")


def touch(root, data):
    groups = read_groups(root / "touch.csv", "control", "renderer", "kind")
    columns = {"duration": "contact_ns", "first": "first_presentation_ns",
               "callback": "callback_after_up_ns", "frameAfter": "frame_after_callback_from_up_ns"}
    for result in data["touch"]:
        key = (result["control"], result["variant"], "hold" if result["held"] else "tap")
        rows = groups.pop(key)
        check(len(rows) == len({(r["turn"], r["index"]) for r in rows}) == result["n"],
              f"Missing or repeated touch in {key}")
        before = [int(r["first_presentation_ns"]) < int(r["contact_ns"]) for r in rows]
        check(sum(before) == result["before"] and
              all(str(v) == r["presented_before_release"] for r, v in zip(rows, before)),
              f"Presentation count mismatch in {key}")
        for field, column in columns.items():
            values = [int(r[column]) * 1.e-6 for r in rows if r[column]]
            check((round(median(values), 2) if values else None) == result[field],
                  f"{field} mismatch in {key}")
    check(not groups, "Unexpected touch groups")


def verify(root, apk=None):
    data = json.loads((root / "summary.json").read_text(encoding="utf-8"))
    if apk:
        with apk.open("rb") as stream:
            digest = hashlib.sha256()
            for block in iter(lambda: stream.read(1024 * 1024), b""):
                digest.update(block)
            check(digest.hexdigest() == data["apk_sha256"], "APK does not match the measured build")
    check(bool(data["devices"]) and set(data["devices"]) <= {"31", "35"}, "Unexpected device list")
    check(len(data["touch"]) == 8 and len(data["replay"]) == 3, "Missing control data")
    frames(root, data)
    replay(root, data)
    touch(root, data)
    print("Verified scene encoding, presentation intervals, control replay and touch timing")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("results", type=Path)
    parser.add_argument("--apk", type=Path)
    args = parser.parse_args()
    try:
        verify(args.results, args.apk)
    except (ValueError, KeyError, OSError, csv.Error, TypeError) as error:
        sys.exit(f"Invalid benchmark data: {error}")

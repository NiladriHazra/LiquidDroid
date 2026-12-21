#!/usr/bin/env python3
"""Summarize independent Android scene encoder trials as JSON."""

import argparse
import csv
import json
from pathlib import Path
from statistics import median


# Match SceneBench.kt. Each trial contains only the six measured blocks.
ORDER = ("baseline", "current", "current", "baseline") * 6
BATCH_SIZE = 257 * 8
COLUMNS = {"revision", "scenes", "thread_cpu_ns", "art_bytes"}


def read_trial(path):
    try:
        with path.open(encoding="utf-8-sig", newline="") as stream:
            reader = csv.DictReader(stream, strict=True)
            fields = reader.fieldnames or []
            if not COLUMNS.issubset(fields) or len(set(fields)) != len(fields) or "" in fields:
                raise ValueError("expected unique column names including revision, scenes, thread_cpu_ns, art_bytes")
            rows = list(reader)
    except (OSError, UnicodeError, csv.Error):
        raise ValueError("cannot read a valid UTF-8 CSV") from None

    if tuple(row["revision"] for row in rows) != ORDER:
        raise ValueError("expected six complete baseline/current/current/baseline blocks")
    extra = set(fields) - COLUMNS
    metadata = {key: rows[0][key] for key in extra}
    samples = {"baseline": [], "current": []}
    for index, row in enumerate(rows, 1):
        if None in row or not all(value and value.strip() for value in row.values()):
            raise ValueError(f"batch {index} has missing or extra fields")
        if any(row[key] != value for key, value in metadata.items()):
            raise ValueError(f"batch {index} has inconsistent metadata")
        if row["scenes"] != str(BATCH_SIZE):
            raise ValueError(f"expected {BATCH_SIZE} scenes in batch {index}")
        try:
            cpu, allocated = int(row["thread_cpu_ns"]), int(row["art_bytes"])
        except ValueError:
            raise ValueError(f"batch {index} requires integer counters") from None
        if not (0 < cpu < 2**63 and 0 <= allocated < 2**63):
            raise ValueError(f"batch {index} requires positive CPU time and nonnegative allocation")
        samples[row["revision"]].append((cpu, allocated))
    return metadata, samples


def summarize(paths):
    trials = {"baseline": [], "current": []}
    metadata = None
    seen = set()
    for index, path in enumerate(paths, 1):
        try:
            tags, samples = read_trial(path)
        except ValueError as error:
            raise ValueError(f"trial {index}: {error}") from None
        if metadata is not None and tags != metadata:
            raise ValueError(f"trial {index} has different metadata")
        metadata = tags
        signature = tuple(tuple(samples[label]) for label in trials)
        if signature in seen:
            raise ValueError(f"trial {index} repeats an earlier trial")
        seen.add(signature)
        for label in trials:
            trials[label].append([
                median(value / BATCH_SIZE for value in column)
                for column in zip(*samples[label])
            ])
    if not seen:
        raise ValueError("supply at least one complete trial")

    report = {}
    for label, runs in trials.items():
        cpu, allocated = map(median, zip(*runs))
        report[label] = {
            "trials": len(runs),
            "scenes": len(runs) * ORDER.count(label) * BATCH_SIZE,
            "cpu": round(cpu / 1000, 3),
            "bytes": round(allocated, 1),
            "runs": [[round(t / 1000, 3), round(b, 1)] for t, b in runs],
        }
    before, after = report["baseline"], report["current"]
    report["speedup"] = round(before["cpu"] / after["cpu"], 3) if after["cpu"] else None
    report["fewer"] = round(100 - 100 * after["bytes"] / before["bytes"], 1) if before["bytes"] else None
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("trials", nargs="+", type=Path, metavar="CSV")
    try:
        print(json.dumps(summarize(parser.parse_args().trials), indent=2))
    except ValueError as error:
        parser.error(str(error))

#!/usr/bin/env python3
"""Summarize matching bench logs, keeping only non-identifying timing fields."""
import csv
from pathlib import Path
from statistics import median
import argparse
import re

SCENES = ("scroll", "lift", "tint")
COLUMNS = ("frames", "hz", "total50", "total95", "gpu50", "gpu95", "draw50", "draw95", "late", "lost")


def read_run(path):
    data = path.read_text()
    if data.count("live=true") != 1 or "live=false" in data:
        raise ValueError(f"{path}: expected exactly one live pixel check")
    for scene in SCENES:
        lines = [s for s in data.splitlines() if f"{scene} frames=" in s]
        if len(lines) != 1:
            raise ValueError(f"{path}: missing or duplicate {scene}")
        values = dict(re.findall(r"(\w+)=(-?[\d.]+)", lines[0]))
        row = {key: float(values[key]) for key in COLUMNS}
        if row["frames"] <= 0 or row["total50"] <= 0 or row["lost"] != 0:
            raise ValueError(f"{path}: incomplete {scene} frame metrics")
        yield {"scene": scene, **row}


def summarize(rows):
    for variant in dict.fromkeys(r["variant"] for r in rows):
        for scene in SCENES:
            group = [r for r in rows if r["variant"] == variant and r["scene"] == scene]
            summary = []
            for field in COLUMNS:
                values = [float(r[field]) for r in group]
                value = int(sum(values)) if field in ("lost", "late", "frames") else round(median(values), 3)
                summary.append(f"{field}={value}")
            print(variant, scene, *summary)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("csv", type=Path)
    parser.add_argument("--logs", type=Path, help="Import bench-baseline1.log, bench-tint1.log, etc.")
    parser.add_argument("--variant", default="tint", choices=("tint", "move"))
    args = parser.parse_args()
    if args.logs:
        rows = []
        counts = []
        for variant in ("baseline", args.variant):
            paths = sorted(args.logs.glob(f"bench-{variant}[0-9]*.log"))
            counts.append(len(paths))
            for run, path in enumerate(paths, start=1):
                rows.extend(dict(variant=variant, run=run, **row) for row in read_run(path))
        if not counts[0] or len(set(counts)) != 1:
            raise ValueError("Expected an equal number of runs per build")
        with args.csv.open("w", newline="") as out:
            writer = csv.DictWriter(out, fieldnames=rows[0].keys(), lineterminator="\n")
            writer.writeheader()
            writer.writerows(rows)
    else:
        with args.csv.open(newline="") as source:
            rows = list(csv.DictReader(source))
    summarize(rows)


if __name__ == "__main__":
    main()

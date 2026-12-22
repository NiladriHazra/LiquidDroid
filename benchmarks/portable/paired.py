#!/usr/bin/env python3
"""Validate an alternating portable benchmark and print one summary per scene."""
import argparse
import math
import re
from pathlib import Path
from statistics import median

from summarize import COLUMNS

SCENES = ("scroll", "lift", "tint", "resize")
TRIALS = 4


def parse_run(raw):
    lines = [line.split("RuneBench: ")[-1].strip() for line in raw.splitlines()]
    if "interrupted" in lines or lines.count("complete") != 1:
        raise ValueError("Benchmark was interrupted or did not finish")
    for check in ("old=true live=true", "old=false live=true", "fallback=true resumed=true"):
        if lines.count(check) != 1:
            raise ValueError(f"Failed or missing check: {check}")
    checks = [line for line in lines if line.startswith("check=")]
    if len(checks) != 7:
        raise ValueError("Expected seven pixel checks")
    for index, check in enumerate(checks, 2):
        if not re.fullmatch(rf"check={index} pixels=[1-9]\d* mismatches=0 max=0", check):
            raise ValueError(f"Pixel comparison failed: {check}")

    reports = [line for line in lines if line.startswith("trial=")]
    if len(reports) != TRIALS * len(SCENES) * 2:
        raise ValueError("Incomplete or duplicated frame reports")
    rows = {}
    for position, line in enumerate(reports):
        trial, within = divmod(position, len(SCENES) * 2)
        scene, turn = divmod(within, 2)
        reference = (trial + scene + turn) % 2 == 0
        name = SCENES[scene]
        prefix = f"trial={trial} old={str(reference).lower()} {name} "
        if not line.startswith(prefix):
            raise ValueError(f"Out of order report: expected {prefix}")
        fields = dict(pair.split("=", 1) for pair in line[len(prefix):].split())
        if fields.keys() != set(COLUMNS):
            raise ValueError(f"Missing or unexpected metrics for {prefix}")
        metrics = {key: float(value) for key, value in fields.items()}
        if not all(math.isfinite(value) and value >= 0 for value in metrics.values()):
            raise ValueError(f"Invalid metrics for {prefix}")
        if (metrics["lost"] or metrics["frames"] < 90 or metrics["late"] > metrics["frames"]
                or not metrics["hz"] or not metrics["total50"] or metrics["total95"] < metrics["total50"]):
            raise ValueError(f"Incomplete frame measurements for {prefix}")
        rows.setdefault((name, reference), []).append(metrics)
    return rows


def report(rows):
    print("Scene    Build      Total p50  Total p95  Draw p95   GPU p95  Late / reports")
    for scene in SCENES:
        for reference in (True, False):
            group = rows[scene, reference]
            role = "reference" if reference else "candidate"
            stats = [median(row[key] for row in group) for key in ("total50", "total95", "draw95", "gpu95")]
            late = int(sum(row["late"] for row in group))
            count = int(sum(row["frames"] for row in group))
            print(f"{scene:8} {role:10}", *(f"{ms:9.3f}" for ms in stats), f"{late:5} / {count}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("log", type=Path)
    args = parser.parse_args()
    try:
        report(parse_run(args.log.read_text()))
    except ValueError as error:
        parser.error(str(error))

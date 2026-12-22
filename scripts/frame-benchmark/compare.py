#!/usr/bin/env python3
"""Verify two phone captures from motion.py and print a Markdown comparison."""
import argparse
import hashlib
import json
import math
import re
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / "docs/benchmarks/v0.2.0"
PAGES = ("Glass", "Catalog", "Adaptive")
MS = 1_000_000
TARGETS = {round(1e9 / hz): hz for hz in (60, 90, 120)}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def unique_keys(pairs):
    result = dict(pairs)
    require(len(result) == len(pairs), "duplicate JSON key")
    return result


def read(path):
    result = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_keys)
    require(isinstance(result, dict), "expected JSON object")
    return result


def device(directory):
    path = directory / "device.json"
    try:
        record = read(path)
    except ValueError as error:
        raise ValueError(f"{path}: {error}") from error
    model, api, digest = (record.get(key) for key in ("model", "api", "apk_sha256"))
    require(isinstance(model, str) and model.strip() and model.isprintable(), f"{path}: invalid model")
    require(type(api) is int and api >= 31, f"{path}: invalid API level")
    require(isinstance(digest, str) and re.fullmatch("[0-9a-f]{64}", digest), f"{path}: invalid APK SHA-256")
    return model, api, digest


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as file:
        for chunk in iter(lambda: file.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def summarize(intervals, period):
    """Independent check of motion.summarize, usable without Pillow, adb or a phone."""
    values = sorted(intervals)
    n = len(values)
    missed = sum(max(0, (x + period // 2) // period - 1) for x in values)
    return {
        "intervals": n,
        "p50_ms": round(statistics.median(values) / MS, 3),
        "p95_ms": round(values[math.ceil(.95 * n) - 1] / MS, 3),
        "p99_ms": round(values[math.ceil(.99 * n) - 1] / MS, 3),
        "max_ms": round(values[-1] / MS, 3),
        "late_intervals": sum(x * 2 >= 3 * period for x in values),
        "estimated_missed_slots": missed,
        "estimated_miss_percent": round(100 * missed / (missed + n), 3),
        "presented_per_s": round(1e9 / statistics.mean(values), 1),
    }


def gestures(page, size):
    paths = ([(.50, .49, .64, .742), (.64, .742, .50, .49)] if page == "Adaptive"
             else [(.48, .741, .48, .356), (.48, .32, .48, .80)])
    return [[round(v * length) for v, length in zip(path, size * 2)] for path in paths]


def validate(record, page):
    require(record.get("page") == page, "unexpected page")
    size = record.get("size")
    require(isinstance(size, list) and len(size) == 2 and all(type(x) is int and x > 0 for x in size)
            and 1.95 < size[1] / size[0] < 2.35, "invalid portrait size")
    period = record.get("target_period_ns")
    require(type(period) is int and period in TARGETS, "invalid target refresh period")
    require(record.get("gestures") == gestures(page, size)
            and all(type(v) is int for points in record["gestures"] for v in points)
            and type(record.get("duration_ms")) is int and record["duration_ms"] == 700,
            "gesture coordinates or duration differ from motion.py")
    samples = record.get("samples")
    require(isinstance(samples, list) and len(samples) >= 4 and len(samples) % 2 == 0,
            "need at least two complete measured pairs")
    intervals, periods = [], set()
    for i, sample in enumerate(samples):
        pair, direction = i // 2 + 1, i % 2
        name = f"pair {pair}, direction {direction}"
        require(isinstance(sample, dict) and type(sample.get("pair")) is int
                and type(sample.get("direction")) is int
                and (sample["pair"], sample["direction"]) == (pair, direction),
                f"{name}: missing, repeated or out of order")
        # A variable-rate panel can switch at rest. These snapshots are not the target budget.
        for key in ("before_ns", "after_ns"):
            value = sample.get(key)
            require(type(value) is int and MS < value < 100 * MS, f"{name}: invalid {key}")
            periods.add(value)
        values = sample.get("intervals_ns")
        require(isinstance(values, list) and len(values) >= 4
                and all(type(x) is int and 0 < x < 2**63 - 1 for x in values),
                f"{name}: need at least four positive integer presentation intervals")
        # Motion keeps complete intervals overlapping 100–520 ms. The first and
        # last can straddle either end, including a stall on the final interval.
        duration = sum(values)
        require(duration >= 420 * MS and duration - values[-1] < 520 * MS
                and duration - values[0] - values[-1] < 420 * MS,
                f"{name}: intervals cannot cover the 100–520 ms window")
        intervals.extend(values)
    expected = summarize(intervals, period)
    actual = record.get("results")
    require(isinstance(actual, dict) and actual.keys() == expected.keys(), "unexpected summary fields")
    for key, value in expected.items():
        require(type(actual[key]) is type(value) and actual[key] == value,
                f"results.{key} differs from raw intervals, expected {value}")
    return (size, period, len(samples)), expected, len(intervals) * 1e9 / sum(intervals), periods


def compare(before, after, apk=None):
    model, api, previous = device(before)
    other, version, current = device(after)
    require((model, api) == (other, version), "device model or Android API changed")
    require(before.resolve() != after.resolve(), "before and after point to the same capture")
    if apk is not None:
        require(sha256(apk) == current, "APK SHA-256 does not match after/device.json")
    setup, protocol, periods, rows = None, None, set(), []
    for page in PAGES:
        runs = []
        for directory in (before, after):
            path = directory / f"{page}.json"
            try:
                record = read(path)
                params, summary, rate, refresh = validate(record, page)
                capture = (record.get("protocol", "legacy"), record.get("settle_ms"), record.get("quiet_ms"))
                if protocol is None:
                    protocol = capture
                require(capture == protocol, "capture protocol or settle time changed")
                require(capture in (("legacy", None, None), ("settled-v1", 1100, 300)), "unknown capture protocol")
            except ValueError as error:
                raise ValueError(f"{path}: {error}") from error
            if setup is None:
                setup = params
            require(params == setup, f"{path}: size, target refresh or number of gestures changed")
            periods.update(refresh)
            runs.append((summary, rate))
        (a, old_rate), (b, new_rate) = runs

        def both(key, fmt):
            return f"{a[key]:{fmt}} → {b[key]:{fmt}}"

        fields = [page, both("intervals", "d"), both("presented_per_s", ".1f"),
                  f"{new_rate / old_rate:.2f}×", both("p50_ms", ".3f"), both("p95_ms", ".3f"),
                  both("p99_ms", ".3f"), both("estimated_miss_percent", ".2f")]
        rows.append("| " + " | ".join(fields) + " |")

    (width, height), period, count = setup
    refresh = ", ".join(f"{hz} Hz" for hz in sorted({round(1e9 / p) for p in periods}))
    return "\n".join([
        f"{model} · Android API {api} · {width}×{height} · {TARGETS[period]} Hz target"
        f" · {count} measured 700 ms gestures per page per build",
        "",
        f"Before APK `{previous}`",
        "",
        f"After APK `{current}`",
        "",
        "| Page | Intervals | Presented/s | Rate ratio | p50 ms | p95 ms | p99 ms | Est. missed slots % |",
        "| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |",
        *rows,
        "",
        f"Before → after. Display refresh snapshots included {refresh}.",
        "Rate ratios use unrounded pooled presentation rates over the 100–520 ms motion window.",
        "Percentiles describe presentation intervals. Lower is better.",
    ])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--before", type=Path, default=ROOT / "before")
    parser.add_argument("--after", type=Path, default=ROOT / "after")
    parser.add_argument("--apk", type=Path, help="Check the measured after-build APK against its recorded SHA-256.")
    args = parser.parse_args()
    try:
        print(compare(args.before, args.after, args.apk))
    except (ValueError, OSError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()

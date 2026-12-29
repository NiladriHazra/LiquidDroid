#!/usr/bin/env python3
"""Compare two compatible LiquidDroid scene encoders on Android, without installing an app."""

import argparse
import csv
import statistics
import subprocess
import uuid
from pathlib import Path


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
LIB = Path("library/liquid/src/main/kotlin/dev/liquiddroid/liquid")
BUILD = HERE / "build"
DEFAULT_BASE = "41bae3da343f20c67c8a7d63aaddd65bfd468441"


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True)


def prepare(base, host=False):
    commit = git("rev-parse", "--verify", "--end-of-options", base + "^{commit}").strip()
    # Historical baselines may predate the library move or the package rename.
    candidates = (
        LIB,
        Path("liquid/src/main/kotlin/dev/liquiddroid/liquid"),
        Path("liquid/src/main/kotlin/dev/runedroid/liquid"),
    )
    baseline = set(git("ls-tree", "-r", "--name-only", commit, "--", *map(str, candidates)).splitlines())
    baseline_lib = next((p for p in candidates if str(p / "LiquidScene.kt") in baseline), None)
    if baseline_lib is None:
        raise ValueError(f"No scene encoder in {commit}")
    for label in ("baseline", "current"):
        out = BUILD / "inputs" / label
        out.mkdir(parents=True, exist_ok=True)
        sources = {"Mixer.kt": (HERE / "Mixer.kt.in").read_text()}
        for name in ("LiquidScene.kt", "MenuEntry.kt", "ScenePacket.kt"):
            path = (baseline_lib if label == "baseline" else LIB) / name
            if label == "baseline" and str(path) in baseline:
                sources[name] = git("show", f"{commit}:{path}").replace(
                    "package dev.runedroid.liquid", "package dev.liquiddroid.liquid", 1
                )
            elif label == "current" and (ROOT / path).is_file():
                sources[name] = (ROOT / path).read_text()
            else:
                (out / name).unlink(missing_ok=True)
        for name, source in sources.items():
            (out / name).write_text(source.replace(
                "package dev.liquiddroid.liquid", f"package dev.liquiddroid.benchmark.{label}", 1
            ))
    task = [":scene-benchmark:testDebugUnitTest", "--rerun"] if host else [":scene-benchmark:assembleRelease"]
    subprocess.run(["./scripts/liquiddroid", "-I", str(HERE / "include.gradle"), *task], cwd=ROOT, check=True)
    if host:
        path = BUILD / "host.csv"
        report(commit, path.read_text(), host=True)
        print("Raw host samples", path)
    else:
        (BUILD / "baseline.txt").write_text(commit)


def benchmark(serial):
    def adb(*args):
        return subprocess.check_output(["adb", "-s", serial, *args], text=True, timeout=120)

    apk, = (BUILD / "outputs/apk/release").glob("*.apk")
    remote = f"/data/local/tmp/liquiddroid-scene-{uuid.uuid4().hex}.apk"
    adb("push", str(apk), remote)
    try:
        adb("shell", "chmod", "444", remote)
        data = adb("shell", f"CLASSPATH={remote}", "app_process", "/", "dev.liquiddroid.benchmark.SceneBenchKt")
    finally:
        adb("shell", "rm", "-f", remote)
    report((BUILD / "baseline.txt").read_text(), data)
    path = BUILD / "batches.csv"
    path.write_text(data)
    print("Raw samples", path)


def report(commit, data, host=False):
    rows = list(csv.DictReader(data.splitlines()))
    if len(rows) != 24:
        raise RuntimeError("The full 24 measured batches did not complete")
    metrics = {}
    byte_field, runtime = ("thread_bytes", "JVM thread") if host else ("art_bytes", "ART")
    print("Base", commit)
    for label in ("baseline", "current"):
        runs = [row for row in rows if row["revision"] == label]
        if len(runs) != 12:
            raise RuntimeError("Expected 12 batches for " + label)
        cpu, allocation = [
            statistics.median(int(row[key]) / int(row["scenes"]) for row in runs)
            for key in ("thread_cpu_ns", byte_field)
        ]
        metrics[label] = cpu, allocation
        print(f"{label:10} {cpu / 1000:.3f} µs thread CPU, {allocation:.1f} {runtime} bytes per update")
    for field, before, after in zip(("CPU", "Allocation"), metrics["baseline"], metrics["current"]):
        if before > 0:
            print(f"{field} change {(after / before - 1) * 100:+.2f}%")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default=DEFAULT_BASE, help="A compatible Git revision")
    parser.add_argument("--serial", help="Explicit Android target. Omit to only build the probe.")
    parser.add_argument("--host", action="store_true", help="Compare on the build JVM instead of Android")
    parser.add_argument("--skip-build", action="store_true", help="Use the last built probe")
    options = parser.parse_args()
    if options.host and (options.serial or options.skip_build):
        parser.error("--host requires a fresh build and cannot target a device")
    if not options.skip_build:
        prepare(options.base, options.host)
    if options.serial:
        benchmark(options.serial)

#!/usr/bin/env python3
"""Run on the workflow's empty emulator only. Never send input to another package."""
import os
from pathlib import Path
import re
from statistics import median
import sys
import time

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "launcher"))
from verify_device import Blocked, Device, MAIN, PACKAGE, RUNNER, check_result  # noqa: E402

AVD = "HomePerf35"
MOCK = "dev.liquiddroid.probe.first"
MODES = ("full", "plain", "mixed")


def require(ok, reason):
    if not ok:
        raise AssertionError(reason)


def launch_ms(result):
    pairs = dict(re.findall(r"^([a-zA-Z]+):\s*(\S+)", result, re.M))
    require(pairs.get("Status") == "ok" and pairs.get("LaunchState") == "COLD"
            and pairs.get("Activity") in (MAIN, PACKAGE + "/" + PACKAGE + ".HomeActivity")
            and pairs.get("TotalTime", "").isdigit(), "Expected a completed cold launch")
    return int(pairs["TotalTime"])


def faults(log):
    return sum(bool(re.search(r"\bam_(?:anr|crash)\b", line)) and
               bool(re.search(r"(?<![\w.])" + re.escape(PACKAGE) + r"(?=[,:\] ])", line))
               for line in log.splitlines())


def analyze(report):
    phases = {}
    mode_order, pictures, cache = [], [], []
    for row in report.splitlines():
        kind, name, *fields = row.split()
        values = tuple(map(int, fields))
        if kind == "pixels":
            changed, size = values
            require(size > 0 and 0 <= changed <= size, "Bad image sample")
            pictures.append((name, changed / size))
        elif kind == "cache":
            hits, requests = values
            require(0 < requests <= 32 and 0 <= hits <= requests, "Bad cache counts")
            require(name == "miss" or hits == requests, "Repeated icon request lost a cache entry")
            cache.append((name, hits, requests))
        else:
            require(kind == "sample" and name in (*MODES, "background", "switching", "miss", "hit"),
                    "Unknown measurement")
            elapsed, cpu, drawn, lost, missed, valid, p95 = values
            require(elapsed > 0 and cpu >= 0 and lost >= 0 and 0 <= missed <= valid <= drawn
                    and (p95 == -1 if drawn == 0 else p95 >= 0), "Bad frame statistics")
            if name in MODES or name == "background":
                mode_order.append(name)
                require(elapsed >= 6000 and lost == 0, "Incomplete idle sample")
            phases.setdefault(name, []).append(values)
    expected = [*MODES, *reversed(MODES)]
    require(mode_order == expected + ["background"] and [p[0] for p in pictures] == expected,
            "Missing comparison")
    require([c[0] for c in cache] == ["miss", "hit"] * 2, "Missing cache pass")
    require([len(phases.get(p, [])) for p in ("switching", "miss", "hit")] == [1, 2, 2],
            "Missing stress phase")
    require(phases["switching"][0][2] > 0, "Frame listener saw no transitions")
    for mode, samples in phases.items():
        for elapsed, cpu, frames, lost, missed, valid, tail in samples:
            duration = "n/a" if tail < 0 else f"{tail / 1e6:.2f}"
            print(f"{mode}: {elapsed} ms, process CPU {cpu} ms ({cpu * 1000 / elapsed:.1f} ms/s), "
                  f"{frames} frames, {lost} missed callbacks, {missed}/{valid} over deadline, p95 {duration} ms")
    print("Home pixels differing from first full draw:",
          " ".join(f"{name}={ratio:.2%}" for name, ratio in pictures))
    print("Same icon objects:", " ".join(f"{phase}={hits}/{count}" for phase, hits, count in cache))
    require(all(change > 0 for mode, change in pictures if mode == "plain"), "No plain/full visual change")
    # A clock boundary can draw a few frames. Sustained redrawing is a different failure.
    for mode in (*MODES, "background"):
        require(all(frames * 1000 < 10 * ms for ms, _, frames, *_ in phases[mode]),
                f"Continuous redraw in {mode}")


def guard():
    temp = os.environ.get("RUNNER_TEMP")
    if (os.environ.get("GITHUB_ACTIONS") != "true" or os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted"
            or not temp or os.environ.get("ANDROID_AVD_HOME") != str(Path(temp) / "home-perf-avd")):
        raise Blocked("Only the disposable hosted workflow may run this check.")
    return Path(temp)


def state(device):
    permissions = device.shell("dumpsys", "package", PACKAGE)
    granted = sorted(re.findall(r"^\s*([\w.]+): granted=true", permissions, re.M))
    listeners = device.shell("settings", "get", "secure", "enabled_notification_listeners")
    require(PACKAGE not in listeners, "Unexpected notification access")
    return granted, listeners


def locks(device):
    dump = device.shell("dumpsys", "power")
    require("Wake Locks:" in dump, "Power service did not report active locks")
    return sum(PACKAGE in row and "_WAKE_LOCK" in row for row in dump.splitlines())


def main():
    temp = guard()
    device = Device("emulator-5592", AVD)
    device.ready()
    require(device.shell("getprop", "ro.build.version.sdk") == "35", "Expected Android 15")
    before = device.stable_home()
    for pkg in (PACKAGE, PACKAGE + ".test", MOCK):
        require(not device.shell("pm", "list", "packages", pkg), "Fixture already installed")
    try:
        device.install()
        mock, = (ROOT / "launcher/probe/build/outputs/apk/first/debug").glob("*.apk")
        device.identify()
        require("Success" in device.run("install", "--no-streaming", mock, timeout=120), "Missing mock")
        initial = state(device)
        totals = []
        for number in range(5):
            device.identify()
            device.foreground()  # Reject system crash dialogs before attempting another start.
            device.shell("am", "force-stop", PACKAGE)
            result = device.shell("am", "start", "-W", "-n", MAIN, "-a", "android.intent.action.MAIN",
                                  "-c", "android.intent.category.LAUNCHER", timeout=60)
            (temp / f"start-{number}.txt").write_text(result)
            totals.append(launch_ms(result))
            deadline = time.monotonic() + 10
            while device.foreground().split("/")[0] != PACKAGE:
                require(time.monotonic() < deadline, "Launcher focus timeout after launch")
                time.sleep(.15)
            time.sleep(1)
            device.focus()
            print(f"Cold start {number+1}: {totals[-1]} ms, focus retained", flush=True)
        print(f"Cold TotalTime median {median(totals)} ms, max {max(totals)} ms")
        print("Package-named active wake locks before stress:", locks(device))
        device.identify()
        device.focus()
        output = device.shell("am", "instrument", "-w", "-e", "fixture", AVD, "-e", "class",
                              PACKAGE + ".HomeStressTest#stress", RUNNER, timeout=280)
        (temp / "instrumentation.txt").write_text(output)
        if "FAILURES" in output:
            # Keep full runner output, package inventory and captures off the public log.
            for line in output.splitlines():
                if "at dev.liquiddroid.launcher.HomeStressTest" in line:
                    print(line.strip()[:160])
        check_result(output)
        report = device.shell("run-as", PACKAGE, "cat", "cache/home-perf.txt")
        (temp / "measurements.txt").write_text(report)
        analyze(report)
        print("Package-named active wake locks after stress:", locks(device))
        require(initial == state(device), "Permission or notification access changed")
        print("Runtime grants and notification access unchanged")
    finally:
        device.identify()
        require(device.home_identity() == before, "Stock Home identity changed")
        events = device.run("logcat", "-b", "events", "-d", "-v", "brief", "am_anr:I", "am_crash:I", "*:S")
        (temp / "events.txt").write_text(events)
        require(not faults(events), "Android logged a launcher ANR or crash")
        print("Stock Home unchanged. No launcher am_anr or am_crash in retained events.")


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Run after the UI suite on a fresh disposable test AVD. No production write endpoint."""
import argparse
from pathlib import Path

from verify_device import Blocked, Device, PACKAGE, RUNNER, check_result

PREFIX = "dev.liquiddroid.probe."
KINDS = ("first", "second", "plain", "hidden")
ROOT = Path(__file__).resolve().parent / "probe/build/outputs/apk"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--avd", required=True)
    args = parser.parse_args()
    device = Device(args.serial, args.avd)
    device.ready()
    before = device.home_identity()
    installed = set()

    def install(kind):
        device.identify()
        package = PREFIX + kind
        if device.shell("pm", "list", "packages", package):
            raise Blocked("A test fixture already exists. Use a fresh AVD.")
        apk, = (ROOT / kind / "debug").glob("*.apk")
        if "Success" not in device.run("install", "--no-streaming", apk, timeout=120):
            raise AssertionError("Fixture installation failed")
        installed.add(kind)

    def remove(kind):
        device.identify()
        if "Success" not in device.run("uninstall", PREFIX + kind, timeout=120):
            raise AssertionError("Fixture uninstall failed")
        installed.remove(kind)

    def configure(mode):
        device.identify()
        result = device.shell("am", "instrument", "-w", "-e", "scope", mode, "-e", "class",
                              PACKAGE + ".AppearanceSetup#configure", RUNNER, timeout=120)
        print(mode, result, flush=True)
        check_result(result)

    def probe(kind, expected):
        device.identify()
        component = PREFIX + kind + "/dev.liquiddroid.probe.Probe"
        result = device.shell("am", "instrument", "-w", component, timeout=90)
        if "INSTRUMENTATION_RESULT: appearance=" + expected not in result.splitlines():
            raise AssertionError(f"{kind} expected {expected}. {result}")
        print("PASS", kind, expected, flush=True)

    try:
        for kind in KINDS:
            install(kind)
        device.start()
        device.test("installedPack")
        configure("full")
        try:
            probe("first", "true")
            probe("second", "true")
            probe("plain", "unavailable")
            probe("hidden", "unavailable")
            configure("selected")
            probe("first", "true")
            probe("second", "false")
            remove("first")
            install("first")
            probe("first", "false")
        finally:
            configure("restore")
        probe("first", "true")
    finally:
        for kind in sorted(installed):
            remove(kind)
        device.identify()
        if before != device.home_identity():
            raise AssertionError("The original Home identity changed.")
        print("Home unchanged", before)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Run only against a named, already started disposable AVD. No role or settings changes."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import time

PACKAGE = "dev.liquiddroid.launcher"
MAIN = PACKAGE + "/.HomeActivity"
RUNNER = PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner"
APK = Path(__file__).resolve().parent / "build" / "outputs" / "apk"


class Blocked(RuntimeError):
    """A platform prerequisite failed before the next action could safely run."""


def focused_component(dump):
    line = next((row for row in dump.splitlines() if "mCurrentFocus=" in row), "")
    for phrase, issue in (("Application Not Responding:", "ANR"), ("Application Error:", "crash")):
        if phrase in line:
            owner = line.partition(phrase)[2].strip().rstrip("}")
            source = "Liquid Home" if owner == PACKAGE else "another process"
            raise Blocked(f"Android reports {issue} in {source}. No input sent.")
    match = re.search(r"mCurrentFocus=Window\{\S+\s+u0\s+([.\w]+/[.$\w]+)[ }]", line)
    return match.group(1) if match else ""


def launcher_failures(events, trace):
    # Only emit aggregate counts, exception type and locations in the launcher.
    # Keep raw logcat, other processes and message text off the CI log.
    owned = re.compile(r"am_(anr|crash)\b[^\n]*?\[\d+,\d+," + re.escape(PACKAGE) + r"(?:,|:)")
    matches = owned.findall(events)
    counts = f"Liquid Home ANRs={matches.count('anr')} crashes={matches.count('crash')}"
    frames = []
    inside = False
    for line in trace.splitlines():
        if line.startswith("Process: "):
            inside = line.startswith(f"Process: {PACKAGE},")
        if not inside:
            continue
        location = re.match(r"\s*at dev\.liquiddroid\.launcher\.[\w.$]+\(\w+\.kt:\d+\)", line)
        cause = re.match(r"(?:Caused by: )?(?:\w+\.)*\w+(?:Error|Exception)\b", line)
        if location or cause:
            frames.append((location or cause).group().strip())
    return bool(matches or frames), [counts] + list(dict.fromkeys(frames))[:12]


def check_result(output):
    if "FAILURES!!!" in output or "INSTRUMENTATION_FAILED" in output or "shortMsg=" in output:
        raise AssertionError("Instrumentation failed. See runner output.")
    if not re.search(r"(?m)^OK \(1 test\)\s*$", output):
        raise AssertionError("Expected one completed test in runner output.")


class Device:
    def __init__(self, serial, avd):
        if not re.fullmatch(r"emulator-[0-9]+", serial) or not avd.strip():
            raise Blocked("Specify an emulator serial and exact AVD name.")
        self.serial = serial
        self.avd = avd
        self.adb = str(Path(os.environ["ANDROID_HOME"]) / "platform-tools/adb") if "ANDROID_HOME" in os.environ else "adb"

    def run(self, *parts, timeout=45):
        result = subprocess.run([self.adb, "-s", self.serial, *map(str, parts)], check=True,
                                stdout=subprocess.PIPE, timeout=timeout)
        return result.stdout.decode("utf-8", "replace").strip()

    def shell(self, *parts, **kwargs):
        return self.run("shell", *parts, **kwargs)

    def identify(self):
        name = self.run("emu", "avd", "name").splitlines()
        if not name or name[0] != self.avd or self.shell("getprop", "ro.kernel.qemu") != "1":
            raise Blocked("Emulator identity mismatch.")

    def ready(self):
        self.run("wait-for-device", timeout=120)
        self.identify()
        deadline = time.monotonic() + 180
        while time.monotonic() < deadline:
            if self.shell("getprop", "sys.boot_completed") == "1":
                current = self.shell("am", "get-current-user")
                if current != "0":
                    raise Blocked("This check expects a fresh AVD running its primary user.")
                users = self.shell("dumpsys", "user")
                owner = re.search(r"UserInfo\{0:.*?(?=UserInfo\{\d+:|\Z)", users, re.S)
                if owner and "RUNNING_UNLOCKED" in owner.group():
                    # The Google APIs setup activity can briefly resolve HOME after unlock.
                    if self.shell("settings", "get", "secure", "user_setup_complete") == "1":
                        current_home = self.default_home()
                        if "googlesdksetup" not in current_home and "FallbackHome" not in current_home:
                            return
            time.sleep(2)
        raise Blocked("Timed out waiting for boot, user unlock and first-run setup.")

    def default_home(self):
        result = self.shell("cmd", "package", "resolve-activity", "--brief", "-a",
                            "android.intent.action.MAIN", "-c", "android.intent.category.HOME")
        lines = result.splitlines()
        if not lines or "/" not in lines[-1]:
            raise Blocked("No existing Android Home resolver.")
        return lines[-1]

    def home_identity(self):
        resolver = self.default_home()
        # Recent Android images expose role holders separately from intent resolution.
        # Older releases can still verify the resolver without the newer shell command.
        if int(self.shell("getprop", "ro.build.version.sdk")) < 35:
            return resolver, None
        holder = self.shell("cmd", "role", "get-role-holders", "--user", "0", "android.app.role.HOME")
        return resolver, holder

    def stable_home(self):
        # Setup can resolve HOME under several package names after user_setup_complete.
        # Don't install until the stock launcher actually owns HOME and is on screen.
        previous = None
        consecutive = 0
        deadline = time.monotonic() + 150
        while time.monotonic() < deadline:
            identity = self.home_identity()
            resolver, holder = identity
            app = resolver.split("/")[0]
            foreground = self.foreground().split("/")[0]
            if (app not in ("android", PACKAGE) and foreground == app
                    and holder in (None, app) and "setup" not in app.lower()):
                consecutive = consecutive + 1 if previous == identity else 1
                if consecutive >= 4:
                    return identity
            else:
                consecutive = 0
            previous = identity
            time.sleep(2)
        raise Blocked(f"Waiting for the original Home app to settle. Last Home {previous}, focus {foreground}.")

    def foreground(self):
        dump = self.shell("dumpsys", "window", "displays")
        if "mCurrentFocus=" not in dump:
            dump = self.shell("dumpsys", "window")
        return focused_component(dump)

    def focus(self):
        if self.foreground().split("/")[0] != PACKAGE:
            raise Blocked("Liquid Home lost focus. No further input sent.")

    def start(self):
        self.identify()
        self.foreground()  # Fail closed on system dialogs, even before starting the activity.
        result = self.shell("am", "start", "-W", "-n", MAIN, "-a", "android.intent.action.MAIN",
                            "-c", "android.intent.category.LAUNCHER", timeout=90)
        if "Status: ok" not in result:
            raise Blocked("Android could not start Liquid Home.")
        deadline = time.monotonic() + 60
        consecutive = 0
        while time.monotonic() < deadline:
            if self.foreground().split("/")[0] == PACKAGE:
                consecutive += 1
                if consecutive >= 3:
                    return
            else:
                consecutive = 0
            time.sleep(1)
        raise Blocked("Liquid Home never held stable foreground focus.")

    def install(self):
        files = [APK / "debug/LiquidHome-debug.apk", APK / "androidTest/debug/LiquidHome-debug-androidTest.apk"]
        if not all(path.is_file() for path in files):
            raise Blocked("Build both debug APKs first.")
        self.foreground()
        for path in files:
            self.identify()
            if "Success" not in self.run("install", "--no-streaming", "-r", path, timeout=180):
                raise Blocked("Android could not install " + path.name)
        # Verify only these two APKs up front, away from the instrumentation attach deadline.
        for package in (PACKAGE, PACKAGE + ".test"):
            self.identify()
            result = self.shell("cmd", "package", "compile", "-m", "verify", "-f", package, timeout=180)
            if "Success" not in result:
                print("Package verification unavailable for", package)

    def test(self, method, capture=False, suite="SessionTest"):
        self.identify()
        if method != "controllerCallbacks":
            self.focus()
        result = self.shell("am", "instrument", "-w", "-e", "capture", str(capture).lower(),
                            "-e", "class", PACKAGE + "." + suite + "#" + method, RUNNER,
                            # This method covers several drags and the whole reorder flow.
                            # Preserve the per-action deadlines on slower software GPUs.
                            timeout=320 if method == "gestures" else 240)
        print(method, result, sep="\n", flush=True)
        check_result(result)


def exercise_windows(device, capture, gallery=False):
    failures = []
    if gallery:
        device.start()
        try:
            device.test("controls", suite="GalleryTest")
            if device.avd == "LiquidHomeCi":
                device.start()
                device.test("mixed", suite="IconContrastTest")
        except AssertionError:
            failures.append("gallery")
    methods = ["silentSession", "gestures", "styleChoices", "alertChoices", "planHome", "pageNavigation", "lockPreview"]
    if gallery:
        methods.append("symbolTint")
    for method in methods:
        # The instrumentation process is fresh each time. Start still refuses
        # crash dialogs and checks the AVD and foreground before each test.
        device.start()
        try:
            device.test(method, capture)
        except AssertionError:
            failures.append(method)
    if failures:
        raise AssertionError("Failed instrumentation: " + ", ".join(failures))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--avd", required=True)
    parser.add_argument("--install", action="store_true", help="Install or update both launcher debug APKs.")
    parser.add_argument("--capture", action="store_true", help="Save test-only launcher screens to its private emulator cache.")
    parser.add_argument("--gallery", action="store_true", help="Measure the LiquidDroid Compose build against direct controls.")
    parser.add_argument("--controller-only", action="store_true", help="Run only the window-independent test.")
    args = parser.parse_args()
    device = Device(args.serial, args.avd)
    device.ready()
    previous = device.stable_home() if args.install else device.home_identity()
    print("Initial Home", previous, flush=True)
    try:
        if args.install:
            device.install()
        device.test("controllerCallbacks")
        if not args.controller_only:
            exercise_windows(device, args.capture, args.gallery)
    finally:
        device.identify()
        current = device.home_identity()
        if current != previous:
            raise AssertionError(f"Android Home changed from {previous} to {current}.")
        print("Home unchanged", previous)


if __name__ == "__main__":
    try:
        main()
    except (Blocked, subprocess.SubprocessError) as exc:
        raise SystemExit("Device check stopped. " + str(exc)) from exc

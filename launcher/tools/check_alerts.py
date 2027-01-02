"""Exercise a real listener on the hosted workflow's new, single-use AVD only."""
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
import os
import re
from pathlib import Path
import time

from verify_device import Device, PACKAGE, Blocked

POSTER = "dev.liquiddroid.probe.alerts"
APK = Path(__file__).resolve().parents[1] / "probe/build/outputs/apk/alerts/debug"


COMPONENT = PACKAGE + "/.AlertAccess"


def listeners(device):
    device.identify()
    value = device.shell("settings", "--user", "0", "get", "secure", "enabled_notification_listeners")
    return frozenset(row for row in value.split(":") if row and row != "null")


def check_restored(device, before, original):
    # Android persists the listener mirror asynchronously, even after the
    # listener API reports access revoked. Do not conflate it with HOME.
    deadline = time.monotonic() + 15
    while listeners(device) != before and time.monotonic() < deadline:
        time.sleep(.3)
    changed = []
    if listeners(device) != before:
        changed.append("notification listener access")
    if device.home_identity() != original:
        changed.append("the original Home role")
    if changed:
        raise AssertionError("Did not restore " + " and ".join(changed))


@contextmanager
def temporary_access(device, before, original):
    if listeners(device) != before or any(row.partition("/")[0] == PACKAGE for row in before):
        raise Blocked("Expected no previous Liquid Home listener grant.")
    role = home_role(device) if device.avd in ("LiquidHomeCompat29", "LiquidHomeCompat30") else None
    device.focus()
    try:
        device.identify()
        device.shell("cmd", "notification", "allow_listener", COMPONENT, "0")
        yield
    finally:
        # The grant may have taken effect even if the adb client timed out.
        # Never require Home focus to revoke access on the same named AVD.
        try:
            device.identify()
            device.shell("cmd", "notification", "disallow_listener", COMPONENT, "0")
        finally:
            check_restored(device, before, original)
            if role is not None and home_role(device) != role:
                raise AssertionError("HOME changed during the temporary grant.")


def check_interruption(device, before, original):
    class FixtureInterrupted(Exception):
        pass

    # Prove the abort path on the same Android image as the happy path. Do
    # this before the posting app runs so no fixture data can be left behind.
    try:
        with temporary_access(device, before, original):
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline:
                if any(row.partition("/")[0] == PACKAGE for row in listeners(device)):
                    raise FixtureInterrupted()
                time.sleep(.3)
            raise AssertionError("Could not confirm temporary access before interruption")
    except FixtureInterrupted:
        print("Interrupted fixture after grant. Listener set and original Home unchanged.", flush=True)


def home_role(device):
    # API 29/30 lack cmd role get-role-holders. Read only HOME from the
    # RoleManagerService text dump. Do not log the dump or other holders.
    device.identify()
    roles = device.shell("dumpsys", "role")
    if not re.search(r"name\s*=\s*android\.app\.role\.", roles):
        raise Blocked("Cannot verify HOME role on this image.")
    return tuple(" ".join(row.split()) for row in
                 re.findall(r"name\s*=\s*android\.app\.role\.HOME\b([^}]*)", roles))


def compatibility(device):
    original = device.stable_home()
    before = listeners(device)
    role = home_role(device)
    if device.shell("pm", "list", "packages", PACKAGE):
        raise Blocked("Expected a new compatibility emulator.")
    try:
        device.install()
        current = device.home_identity()
        # An implicit single match becomes a system chooser on some Android
        # 10/11 images. Never answer it or set a default. Check role ownership
        # separately, including on each interrupted listener grant.
        if current != original:
            if current[0] != "android/com.android.internal.app.ResolverActivity":
                raise Blocked("Installation resolved HOME to a different app.")
            print("Second HOME candidate routes to the Android system chooser.", flush=True)
        if home_role(device) != role:
            raise Blocked("Installing Home changed the actual role holder.")
        check_restored(device, before, current)
        exercise(device, current, before, True)
    finally:
        try:
            for package in (PACKAGE + ".test", PACKAGE):
                device.identify()
                if "package:" + package in device.shell("pm", "list", "packages", package).splitlines():
                    if "Success" not in device.run("uninstall", package, timeout=120):
                        raise AssertionError("Could not remove the compatibility fixture.")
        finally:
            check_restored(device, before, original)
            if home_role(device) != role:
                raise AssertionError("HOME role changed from pre-install state.")
            print("Pre-install resolver, HOME role and listeners verified after uninstall.", flush=True)


def main():
    if (os.getenv("GITHUB_ACTIONS") != "true" or os.getenv("RUNNER_ENVIRONMENT") != "github-hosted"
            or not os.getenv("RUNNER_TEMP") or os.getenv("ANDROID_AVD_HOME") !=
            str(Path(os.environ["RUNNER_TEMP"]) / "launcher-avd")):
        raise Blocked("Alert fixture requires the fresh hosted launcher AVD.")
    sdk = os.getenv("HOME_TEST_COMPAT_API")
    if sdk is None:
        device = Device("emulator-5584", "LiquidHomeCi")
    elif sdk in ("29", "30"):
        device = Device("emulator-5586", "LiquidHomeCompat" + sdk)
    else:
        raise Blocked("Only Android 10 or 11 can use the compatibility fixture.")
    device.ready()
    if sdk is not None:
        if device.shell("getprop", "ro.build.version.sdk") != sdk:
            raise Blocked("Unexpected Android version")
        return compatibility(device)
    exercise(device, device.home_identity(), listeners(device), False)


def exercise(device, original, before, compatibility_build):
    if any(row.partition("/")[0] == PACKAGE for row in before) or device.shell("pm", "list", "packages", POSTER):
        raise Blocked("Expected a new emulator with no Liquid Home listener or alert fixture.")
    apk, = APK.glob("*.apk")
    device.start()
    check_interruption(device, before, original)
    try:
        device.identify()
        if "Success" not in device.run("install", "--no-streaming", apk, timeout=120):
            raise AssertionError("Fixture installation failed")
        device.identify()
        if not compatibility_build:
            device.shell("pm", "grant", POSTER, "android.permission.POST_NOTIFICATIONS")
        result = device.shell("am", "instrument", "-w", POSTER + "/dev.liquiddroid.probe.AlertProbe")
        if "INSTRUMENTATION_RESULT: fixtureCount=4" not in result.splitlines():
            raise AssertionError("The posting app did not confirm four active notifications.")
        print("Posted four notifications from a separate UID", flush=True)
        device.start()
        device.focus()
        # Instrumentation force-stops its target. Grant only after the new
        # process is focused. Revoke in the same process and test disconnection.
        with ThreadPoolExecutor(max_workers=1) as pool:
            test = pool.submit(device.test, "postedAlerts", False, "AlertTest")

            def wait_for(stage):
                deadline = time.monotonic() + 75
                while not test.done() and time.monotonic() < deadline:
                    device.identify()
                    if device.shell("run-as", PACKAGE, "ls", "cache").splitlines().count("alert-" + stage):
                        return
                    time.sleep(.4)
                if test.done():
                    test.result()
                raise AssertionError("No handshake from alert test at " + stage)

            wait_for("ready")
            with temporary_access(device, before, original):
                wait_for("acted")
            test.result()
    finally:
        try:
            device.identify()
            if device.shell("pm", "list", "packages", POSTER):
                if "Success" not in device.run("uninstall", POSTER, timeout=120):
                    raise AssertionError("Fixture uninstall failed")
            if device.shell("pm", "list", "packages", POSTER):
                raise AssertionError("Posting app still installed")
        finally:
            check_restored(device, before, original)
        print("Posting app removed. Listener set and original Home unchanged on exit.", flush=True)


if __name__ == "__main__":
    main()

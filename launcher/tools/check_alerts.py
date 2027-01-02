"""Exercise a real listener on the hosted workflow's new, single-use AVD only."""
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
import os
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
        original = device.stable_home()
        device.install()
        if device.home_identity() != original:
            raise Blocked("The existing Home resolver changed during installation.")
    else:
        original = device.home_identity()
    before = listeners(device)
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
        if sdk is None:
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

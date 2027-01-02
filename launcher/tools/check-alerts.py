"""Exercise a real listener on the hosted workflow's new, single-use AVD only."""
from concurrent.futures import ThreadPoolExecutor
import os
from pathlib import Path
import time

from verify_device import Device, PACKAGE, Blocked

POSTER = "dev.liquiddroid.probe.alerts"
APK = Path(__file__).resolve().parents[1] / "probe/build/outputs/apk/alerts/debug"


def main():
    if (os.getenv("GITHUB_ACTIONS") != "true" or os.getenv("RUNNER_ENVIRONMENT") != "github-hosted"
            or not os.getenv("RUNNER_TEMP") or os.getenv("ANDROID_AVD_HOME") !=
            str(Path(os.environ["RUNNER_TEMP"]) / "launcher-avd")):
        raise Blocked("Alert fixture requires the fresh hosted launcher AVD.")
    device = Device("emulator-5584", "LiquidHomeCi")
    device.ready()
    original = device.home_identity()
    component = PACKAGE + "/.AlertAccess"

    def enabled():
        return PACKAGE in device.shell("settings", "get", "secure", "enabled_notification_listeners")

    if enabled() or device.shell("pm", "list", "packages", POSTER):
        raise Blocked("Expected a new emulator with no Liquid Home listener or alert fixture.")
    device.identify()
    apk, = APK.glob("*.apk")
    if "Success" not in device.run("install", "--no-streaming", apk, timeout=120):
        raise AssertionError("Fixture installation failed")

    try:
        device.identify()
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
            device.focus()
            try:
                device.identify()
                device.shell("cmd", "notification", "allow_listener", component, "0")
                wait_for("acted")
            finally:
                device.identify()
                device.shell("cmd", "notification", "disallow_listener", component, "0")
            test.result()
    finally:
        device.identify()
        if "Success" not in device.run("uninstall", POSTER, timeout=120):
            raise AssertionError("Fixture uninstall failed")
        deadline = time.monotonic() + 12
        while enabled() and time.monotonic() < deadline:
            time.sleep(.3)
        if enabled():
            raise AssertionError("Listener access was not revoked.")
        if device.home_identity() != original:
            raise AssertionError("The original Home role changed.")
        print("Revoked Alerts and verified original Home")


if __name__ == "__main__":
    main()

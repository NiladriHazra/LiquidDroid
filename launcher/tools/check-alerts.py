"""Exercise a real listener on the hosted workflow's new, single-use AVD only."""
import os
from pathlib import Path

from verify_device import Device, PACKAGE, Blocked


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

    if enabled():
        raise Blocked("Expected a new emulator with no Liquid Home listener.")
    device.start()
    device.focus()
    try:
        device.identify()
        device.shell("cmd", "notification", "allow_listener", component, "0")
        device.shell("cmd", "notification", "post", "-t", "HomeLaunch", "-c", "activity",
                     "-a", "android.intent.action.VIEW", "-n", PACKAGE + "/.HomeActivity",
                     "liquidhome://fixture/open", "home-open", "LiquidHomeFixture")
        device.shell("cmd", "notification", "post", "-t", "HomeDismiss", "home-dismiss", "LiquidHomeFixture")
        device.test("postedAlerts", suite="AlertTest")
    finally:
        device.identify()
        device.shell("cmd", "notification", "disallow_listener", component, "0")
        if enabled() or device.home_identity() != original:
            raise AssertionError("Listener access or the original Home role was not restored.")
        print("Revoked Alerts and verified original Home")


if __name__ == "__main__":
    main()

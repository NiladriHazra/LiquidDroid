"""Host-only checks. All device calls are replaced with local fixtures."""
import subprocess
import unittest
import xml.etree.ElementTree as xml
from unittest.mock import Mock, patch

from smoke import lookup, read_tree
from verify_device import Blocked, Device, PACKAGE, check_result, exercise_windows, focused_component, launcher_failures


class DeviceTests(unittest.TestCase):
    def setUp(self):
        self.device = Device("emulator-5584", "LiquidHomeTest")
        self.device.run = Mock()
        self.device.shell = Mock()

    def test_rejects_physical_device_and_wrong_name(self):
        with self.assertRaises(Blocked):
            Device("ABC123", "LiquidHomeTest")
        self.device.run.return_value = "OtherPhone\nOK"
        with self.assertRaises(Blocked):
            self.device.identify()
        self.device.shell.assert_not_called()

    def test_dialog_never_counts_as_launcher_focus(self):
        for title in ("Application Not Responding: com.android.systemui",
                      "Application Not Responding: " + PACKAGE,
                      "Application Error: " + PACKAGE):
            self.device.shell.return_value = "  mCurrentFocus=Window{123 u0 " + title + "}"
            with self.assertRaises(Blocked):
                self.device.focus()
        self.device.shell.return_value = "mCurrentFocus=Window{2 u0 android/android.app.Dialog}"
        with self.assertRaises(Blocked):
            self.device.focus()

    def test_sanitizes_dialog_and_launcher_failure_reports(self):
        with self.assertRaisesRegex(Blocked, "ANR in Liquid Home"):
            focused_component("mCurrentFocus=Window{abcd u0 Application Not Responding: " + PACKAGE + "}")
        events = ("I/am_anr( 800): [0,18,private.other,0,reason]\n"
                  "I/am_crash( 800): [0,77," + PACKAGE + ",0,private.message]")
        trace = ("Process: private.other, PID: 18\nprivate.OtherException: confidential\n"
                 f"Process: {PACKAGE}, PID: 77\njava.lang.IllegalStateException: confidential\n"
                 f"    at {PACKAGE}.Home.onCreate(Home.kt:38)\n")
        failed, report = launcher_failures(events, trace)
        self.assertTrue(failed)
        self.assertEqual(["Liquid Home ANRs=0 crashes=1", "java.lang.IllegalStateException",
                          "at " + PACKAGE + ".Home.onCreate(Home.kt:38)"], report)
        self.assertFalse(launcher_failures("I/am_anr( 800): [0,18,private.other,0,reason]", "")[0])

    def test_real_component_and_empty_window(self):
        self.assertEqual("", focused_component("mCurrentFocus=null"))
        component = PACKAGE + "/" + PACKAGE + ".HomeActivity"
        self.assertEqual(component, focused_component("  mCurrentFocus=Window{f59e1bf u0 " + component + "}"))
        self.assertEqual("", focused_component("mCurrentFocus=Window{a1 u10 " + component + "}"))

    @patch("verify_device.time.sleep")
    def test_waits_through_unlocking(self, sleep):
        self.device.run.return_value = "LiquidHomeTest\nOK"
        self.device.shell.side_effect = ["1", "1", "0", "UserInfo{0:Owner}\nState: RUNNING_UNLOCKING",
                                         "1", "0", "UserInfo{0:Owner}\nState: RUNNING_UNLOCKED",
                                         "1", "com.google.android.googlesdksetup/.DefaultActivity",
                                         "1", "0", "UserInfo{0:Owner}\nState: RUNNING_UNLOCKED",
                                         "1", "stock/.Home"]
        self.device.ready()
        self.assertEqual(2, sleep.call_count)

    @patch("verify_device.time.sleep")
    def test_requires_consecutive_focus(self, sleep):
        self.device.run.return_value = "LiquidHomeTest\nOK"
        self.device.shell.side_effect = ["1", "Status: ok"]
        app = PACKAGE + "/.HomeActivity"
        self.device.foreground = Mock(side_effect=["stock/.Home", app, "", app, app, app])
        self.device.start()
        self.assertEqual(6, self.device.foreground.call_count)

    @patch("verify_device.time.sleep")
    def test_install_waits_for_stable_home_role_and_focus(self, sleep):
        stock = ("stock/.Home", "stock")
        self.device.home_identity = Mock(side_effect=[
            ("android/.Resolver", "stock"), ("setup/.Home", "setup"),
            ("stock/.Home", ""), stock, stock, stock, stock, stock, stock, stock,
        ])
        self.device.foreground = Mock(side_effect=[
            "android/.Resolver", "setup/.Home", "stock/.Home", "stock/.Home",
            "stock/.Home", "", "stock/.Home", "stock/.Home", "stock/.Home", "stock/.Home",
        ])
        self.assertEqual(stock, self.device.stable_home())
        self.assertEqual(9, sleep.call_count)

    def test_role_check_is_read_only_and_older_devices_keep_the_resolver_check(self):
        self.device.shell.side_effect = ["stock/.Home", "35", "stock", "stock/.Home", "29"]
        self.assertEqual(("stock/.Home", "stock"), self.device.home_identity())
        self.device.shell.assert_called_with("cmd", "role", "get-role-holders", "--user", "0",
                                            "android.app.role.HOME")
        self.assertEqual(("stock/.Home", None), self.device.home_identity())

    def test_ui_suite_collects_failures_but_stops_at_a_focus_block(self):
        device = Mock()
        device.test.side_effect = [AssertionError(), None, AssertionError(), None, None]
        with self.assertRaisesRegex(AssertionError, "silentSession, styleChoices"):
            exercise_windows(device, False)
        self.assertEqual(device.start.call_count, 5)
        device = Mock()
        device.start.side_effect = [None, Blocked("unexpected dialog")]
        with self.assertRaises(Blocked):
            exercise_windows(device, False)
        self.assertEqual(device.test.call_count, 1)

    def test_edit_confirmation_needs_both_labels_in_the_same_owned_tree(self):
        root = xml.Element("hierarchy")
        xml.SubElement(root, "node", package="outside", text="Add an app")
        done = xml.SubElement(root, "node", package=PACKAGE, text="Done")
        self.assertIsNone(lookup(root, "Done", alongside="Add an app"))
        xml.SubElement(root, "node", {"package": PACKAGE, "content-desc": "Add an app"})
        self.assertIs(done, lookup(root, "Done", alongside="Add an app"))

    def test_stalled_tree_rechecks_focus_and_never_retries_input(self):
        device = Mock()
        timeout = subprocess.TimeoutExpired(["uiautomator"], 45)
        device.run.side_effect = [timeout, "<hierarchy></hierarchy>"]
        self.assertEqual("hierarchy", read_tree(device).tag)
        self.assertEqual(2, device.focus.call_count)
        self.assertEqual(2, device.run.call_count)
        for command in device.run.call_args_list:
            self.assertEqual(("exec-out", "uiautomator", "dump", "/dev/tty"), command.args)
        device.run.reset_mock()
        device.run.side_effect = [timeout]
        device.focus.side_effect = [None, Blocked("Lost focus")]
        with self.assertRaises(Blocked):
            read_tree(device)
        self.assertEqual(1, device.run.call_count)
        device.shell.assert_not_called()

    def test_instrumentation_success_is_explicit(self):
        check_result("dev.liquiddroid.launcher.SessionTest:.\nTime: 1.03\n\nOK (1 test)")
        for output in ("", "OK (0 tests)", "FAILURES!!!\nTests run: 1, Failures: 1",
                       "INSTRUMENTATION_RESULT: shortMsg=failed to attach\nINSTRUMENTATION_CODE: 0",
                       "INSTRUMENTATION_RESULT: shortMsg=Process crashed.\nINSTRUMENTATION_CODE: 0"):
            with self.assertRaises(AssertionError):
                check_result(output)


if __name__ == "__main__":
    unittest.main()

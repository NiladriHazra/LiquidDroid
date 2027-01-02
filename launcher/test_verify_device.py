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
        def fail_first_and_third(method, *args):
            if method in ("silentSession", "styleChoices"):
                raise AssertionError(method)
        device.test.side_effect = fail_first_and_third
        with self.assertRaisesRegex(AssertionError, "silentSession, styleChoices"):
            exercise_windows(device, False)
        self.assertEqual(device.start.call_count, 8)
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


class AlertFixtureTests(unittest.TestCase):
    """Failure injection for the disposable CI fixture. No adb connection."""

    def setUp(self):
        from tools import check_alerts
        self.fixture = check_alerts
        self.device = Mock()
        self.original = ("stock/.Home", "stock")
        self.device.home_identity.return_value = self.original
        self.before = frozenset({"stock/.SystemListener"})
        self.rows = set(self.before)
        self.grants = []
        self.device.shell.side_effect = self.shell

    def shell(self, *parts):
        if parts[0] == "settings":
            return ":".join(sorted(self.rows))
        self.assertEqual(parts[:2], ("cmd", "notification"))
        self.assertEqual(parts[3:], (PACKAGE + "/.AlertAccess", "0"))
        self.grants.append(parts[2])
        if parts[2] == "allow_listener":
            self.rows.add(parts[3])
        else:
            self.assertEqual(parts[2], "disallow_listener")
            self.rows.discard(parts[3])

    def access(self):
        return self.fixture.temporary_access(self.device, self.before, self.original)

    def test_exit_or_failure_does_not_leak_grant(self):
        for failure in (None, AssertionError("aborted"), KeyboardInterrupt()):
            with self.subTest(failure=failure):
                self.grants.clear()
                try:
                    with self.access():
                        self.assertNotEqual(self.rows, self.before)
                        if failure:
                            raise failure
                except BaseException as error:
                    self.assertIs(error, failure)
                self.assertEqual(["allow_listener", "disallow_listener"], self.grants)
                self.assertEqual(self.rows, self.before)
        self.assertEqual(3, self.device.home_identity.call_count)

    def test_grant_timeout_still_revokes(self):
        def timeout(*parts):
            result = self.shell(*parts)
            if "allow_listener" in parts:
                raise TimeoutError()
            return result
        self.device.shell.side_effect = timeout
        with self.assertRaises(TimeoutError):
            with self.access():
                self.fail("unexpected fixture body")
        self.assertEqual(self.rows, self.before)
        self.device.home_identity.assert_called_once()

    def test_access_refuses_preexisting_or_changed_listeners(self):
        self.rows.add(PACKAGE + "/.MusicAccess")
        for original in (self.rows, self.before):
            with self.assertRaises(Blocked):
                with self.fixture.temporary_access(self.device, original, self.original):
                    self.fail("unexpected grant")
        self.assertFalse(self.grants)

    def test_no_focus_no_grant(self):
        self.device.focus.side_effect = Blocked("no focus")
        with self.assertRaises(Blocked):
            with self.access():
                self.fail("unexpected grant")
        self.assertFalse(self.grants)

    def test_detects_both_failed_revoke_and_role_change(self):
        self.device.home_identity.return_value = ("different/.Home", "different")
        self.rows.add(PACKAGE + "/.AlertAccess")
        with patch.object(self.fixture.time, "monotonic", side_effect=[0, 16]):
            with self.assertRaisesRegex(AssertionError, "listener access and the original Home role"):
                self.fixture.check_restored(self.device, self.before, self.original)

    def test_countdown_permission_is_scoped_to_one_test_even_on_failure(self):
        def shell(*parts):
            if parts[0] == "pm":
                self.assertEqual(parts[2:], ("--user", "0", PACKAGE, "android.permission.POST_NOTIFICATIONS"))
                self.grants.append(parts[1])
                if parts[1] == "grant" and timeout:
                    raise TimeoutError()
                return ""
            return self.shell(*parts)

        self.device.shell.side_effect = shell
        for timeout, error in ((False, None), (False, AssertionError()), (True, None)):
            with self.subTest(timeout=timeout, error=error):
                self.grants.clear()
                self.device.test.side_effect = [None, None] if timeout else [None, error, None]
                try:
                    self.fixture.check_countdown(self.device, self.before, self.original)
                    self.assertFalse(timeout or error is not None)
                except TimeoutError:
                    self.assertTrue(timeout)
                except AssertionError as raised:
                    self.assertIs(raised, error)
                self.assertEqual(["grant", "revoke"], self.grants)
                self.device.test.assert_called_with("countdownPostingOff")
                self.assertEqual(self.rows, self.before)
        self.assertEqual(6, self.device.home_identity.call_count)

    def test_countdown_refuses_a_preexisting_grant_or_lost_focus(self):
        self.device.test.side_effect = [AssertionError("already allowed"), None]
        with self.assertRaisesRegex(AssertionError, "already allowed"):
            self.fixture.check_countdown(self.device, self.before, self.original)
        self.device.focus.side_effect = Blocked("no focus")
        with self.assertRaises(Blocked):
            self.fixture.check_countdown(self.device, self.before, self.original)
        self.assertFalse(self.grants)

    def test_deliberate_interruption_does_not_swallow_other_failures(self):
        self.fixture.check_interruption(self.device, self.before, self.original)
        self.assertEqual(self.rows, self.before)
        self.device.home_identity.return_value = ("changed/.Home", "changed")
        with self.assertRaisesRegex(AssertionError, "original Home role"):
            self.fixture.check_interruption(self.device, self.before, self.original)


if __name__ == "__main__":
    unittest.main()

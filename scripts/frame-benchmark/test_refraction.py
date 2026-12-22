"""Reject misplaced test gestures before calling Android's input service."""
import unittest

from refraction import confirm_target, PACKAGE


class RefractionTargetTests(unittest.TestCase):
    def dump(self, package=PACKAGE, bounds="[831,1032][978,1128]", enabled="true"):
        return (f'<hierarchy><node package="{PACKAGE}" text="Adaptive color"/>'
                f'<node package="{PACKAGE}" text="HDR highlights"/>'
                f'<node package="{PACKAGE}" text="Refraction"/>'
                f'<node package="{package}" content-desc="Refraction" '
                f'enabled="{enabled}" bounds="{bounds}"/></hierarchy>UI hierarchy dumped')

    def test_center_in_active_switch(self):
        confirm_target(self.dump())

    def test_require_enabled_refraction_on_the_gallery_at_the_test_point(self):
        for changed in ({"bounds": "[831,921][978,1017]"}, {"package": "other"}, {"enabled": "false"}):
            with self.subTest(changed=changed), self.assertRaises(ValueError):
                confirm_target(self.dump(**changed))

    def test_label_from_another_window_does_not_count(self):
        with self.assertRaises(RuntimeError):
            confirm_target(self.dump().replace(PACKAGE, "other", 1))

    def test_incomplete_dump_stops_before_input(self):
        with self.assertRaises(RuntimeError):
            confirm_target("<hierarchy>")

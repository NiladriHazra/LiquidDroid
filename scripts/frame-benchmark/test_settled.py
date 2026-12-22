"""Exercise settled motion capture without adb, an Android SDK or a device."""
import json
import shutil
import subprocess
import unittest
from pathlib import Path
from unittest.mock import Mock, call, patch

import motion


def history(times):
    return "8333333\n" + "".join(f"1 {t} 1\n" for t in times)


class SettledTests(unittest.TestCase):
    @unittest.skipUnless(shutil.which("sh"), "host shell unavailable")
    def test_changed_layer_never_receives_input(self):
        # Run the actual generated script with shell functions in place of
        # dumpsys, sleep and input. No device command or real sleep occurs.
        prefix = """
        stamp=1
        snapshot() { echo 8333333; echo "1 $stamp 1"; }
        swipe() { echo SWIPE >&2; }
        sleep() { stamp=$((stamp + switch)); }
        """
        app = Mock()
        swipes = []

        def run(command):
            switch = int(not swipes)
            result = subprocess.run(["sh", "-c", prefix + f"switch={switch}\n" + command],
                                    capture_output=True, text=True, check=True)
            swipes.append(result.stderr.strip())
            return result.stdout.strip()

        app.shell.side_effect = run
        raw, retries = motion.settled_capture(app, "snapshot", "swipe")
        self.assertEqual(["", "SWIPE"], swipes)
        self.assertEqual(1, retries)
        self.assertEqual(3, len(raw.split("MARK")))
        app.guard.assert_called_once()

    def test_continuous_motion_fails_without_a_sample(self):
        app = Mock()
        app.shell.return_value = "UNSTABLE"
        with self.assertRaisesRegex(RuntimeError, "No swipe injected"):
            motion.settled_capture(app, "snapshot", "swipe")
        self.assertEqual(motion.MAX_PROBES, app.shell.call_count)

    def test_never_retry_a_completed_or_broken_capture(self):
        app = Mock()
        app.shell.return_value = "MARK\nMARK"
        self.assertEqual(("MARK\nMARK", 0), motion.settled_capture(app, "snapshot", "swipe"))
        self.assertEqual(1, app.shell.call_count)

    def capture(self, settled):
        # The first interval straddles the lower window boundary. The ring
        # rolls over before the final read, so the middle history is required.
        old, first = 100_000_000, 2_000_000_000
        times = [first] + [first + 250_000_000 + i * 8_333_333 for i in range(56)]
        raw = "MARK\n".join((history([old]), history([old] + times[:19]), history(times[8:])))
        app = Mock()
        app.layer.return_value = "Gallery layer"
        app.shell.side_effect = ["Status: ok", "111", "Physical size: 1080x2340"] + [raw] * 4
        with patch.object(motion.time, "sleep") as sleep, patch("builtins.print"), \
                patch.object(Path, "write_text") as save:
            motion.timing(app, "Glass", 1, Path("."), 120, settled=settled)
        self.assertEqual([call(1.5)] + [call(1.1 if settled else .7)] * 4, sleep.call_args_list)
        for command in app.shell.call_args_list[-4:]:
            self.assertEqual(settled, "sleep 0.300" in command.args[0])
        return json.loads(save.call_args.args[0]), times

    def test_historical_schema_and_raw_window_unchanged(self):
        original, _ = self.capture(False)
        self.assertNotIn("protocol", original)
        self.assertEqual(2, len(original["samples"]))
        self.assertEqual({"before_ns", "after_ns", "pair", "direction", "intervals_ns"},
                         set(original["samples"][0]))
        settled, times = self.capture(True)
        self.assertEqual(("settled-v1", 1100, 300),
                         (settled["protocol"], settled["settle_ms"], settled["quiet_ms"]))
        self.assertEqual(original["results"], settled["results"])
        for new, old in zip(settled["samples"], original["samples"]):
            self.assertEqual(0, new["quiet_retries"])
            self.assertEqual([t - times[0] for t in times], new["active_offsets_ns"])
            self.assertEqual(old["intervals_ns"], new["intervals_ns"])
            self.assertEqual(250_000_000, new["intervals_ns"][0])


if __name__ == "__main__":
    unittest.main()

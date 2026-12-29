import contextlib
import io
import os
from unittest import TestCase, mock

import probe


def report():
    lines = []
    for mode in ("full", "plain", "mixed", "mixed", "plain", "full"):
        change = 0 if mode == "full" else 12
        lines += [f"pixels {mode} {change} 25", f"sample {mode} 6000 10 0 0 0 0 -1"]
    lines += ["sample switching 3000 50 10 0 1 10 20000000"]
    for _ in range(2):
        lines += ["sample miss 101 40 0 0 0 0 -1", "cache miss 0 32",
                  "sample hit 45 6 0 0 0 0 -1", "cache hit 32 32"]
    return "\n".join(lines + ["sample background 6000 1 0 0 0 0 -1"])


class ProbeTest(TestCase):
    def test_no_local_device(self):
        with mock.patch.dict(os.environ, {}, clear=True), mock.patch("probe.Device") as device:
            with self.assertRaises(probe.Blocked):
                probe.main()
            device.assert_not_called()

    def test_launch_requires_cold_success(self):
        data = f"Status: ok\nLaunchState: COLD\nActivity: {probe.MAIN}\nTotalTime: 432"
        self.assertEqual(432, probe.launch_ms(data))
        for broken in ("Status: ok", data.replace("ok", "timeout"), data.replace("COLD", "WARM"),
                       data.replace("432", "-1"), data.replace(probe.MAIN, "other/.Other")):
            with self.assertRaises(AssertionError):
                probe.launch_ms(broken)

    def test_events_only_match_launcher(self):
        app = probe.PACKAGE
        self.assertEqual(2, probe.faults(
            f"I/am_anr (  234): [0,431,{app},0,no focused window]\n"
            f"I/am_crash(  234): [0,71,{app}:renderer,0]\n"
            f"I/am_anr: [0,431,{app}.test,0]\nI/am_anr: [0,431,com.android.systemui,0]"))

    def test_counters_require_valid_idle_and_active_evidence(self):
        with contextlib.redirect_stdout(io.StringIO()) as out:
            probe.analyze(report())
            self.assertIn("p95 20.00 ms", out.getvalue())
            self.assertIn("p95 n/a", out.getvalue())
            for change in (
                ("full 6000 10 0", "full 6000 10 100"),
                ("mixed 6000", "mixed 600"),
                ("background 6000 1 0 0", "background 6000 1 0 1"),
                ("10 0 1 10 20000000", "0 0 0 0 -1"),
                ("hit 32 32", "hit 31 32"),
                ("pixels plain 12", "pixels plain 0"),
                ("pixels full 0 25", "pixels full 27 25"),
                ("sample background 6000 1 0 0 0 0 -1", ""),
            ):
                with self.subTest(change=change), self.assertRaises(AssertionError):
                    probe.analyze(report().replace(*change))

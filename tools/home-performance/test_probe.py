import contextlib
import io
import os
from unittest import TestCase, mock

import probe


def report():
    lines = []
    modes = ["full", "full_quiet", "plain", "mixed", "mixed_quiet", "reduced"]
    for mode in modes + modes[::-1]:
        change = 0 if mode.startswith("full") else 12
        lines += [f"sample settle_{mode} 8000 30 2 0 1 2 20000000 5500000",
                  f"pixels {mode} {change} 25", f"sample {mode} 6000 10 0 0 0 0 -1 100"]
        if mode.startswith("mixed"):
            lines += [f"compared {mode} 2 25"]
        if mode == "mixed_quiet":
            lines += ["parity mixed_quiet 0 25"]
    for mode in ("switching", "switching_quiet", "switching_quiet", "switching"):
        lines += [f"sample {mode} 3000 50 10 0 1 10 20000000 12000000"]
    for _ in range(2):
        lines += ["sample miss 101 40 0 0 0 0 -1 125", "sample hit 0 0 0 0 0 0 -1 20", "cache hit 32 32"]
    for suffix in ("", "_quiet", "_quiet", ""):
        lines += [f"sample open{suffix} 550 31 0 0 0 0 -1 800",
                  f"sample background{suffix} 6000 1 0 0 0 0 -1 120",
                  f"sample return{suffix} 1550 21 2 0 1 2 20000000 800"]
    return "\n".join(line + (" -1" if " -1 " in line else " 9000000") if line.startswith("sample ")
                     else line for line in lines)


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

    def test_wake_lock_owner_or_tag(self):
        device = mock.Mock()
        device.shell.side_effect = [
            f"package:{probe.PACKAGE}.test uid:1234\npackage:{probe.PACKAGE} uid:123",
            f"Wake Locks: size=3\n PARTIAL_WAKE_LOCK 'background' (uid=123 pid=4)\n"
            f" PARTIAL_WAKE_LOCK '{probe.PACKAGE}' (uid=900 pid=24)\n"
            " FULL_WAKE_LOCK 'unrelated' (uid=1234 pid=8)\n"]
        self.assertEqual(2, probe.locks(device))

    def test_counters_require_valid_idle_and_active_evidence(self):
        with contextlib.redirect_stdout(io.StringIO()) as out:
            probe.analyze(report())
            self.assertIn("p50/p95 9.00/20.00 ms", out.getvalue())
            self.assertIn("p50/p95 n/a", out.getvalue())
            self.assertIn("UI thread CPU 5.50 ms", out.getvalue())
            for change in (
                ("settle_mixed 8000", "settle_mixed 6000"),
                ("compared mixed 2", "compared mixed 0"),
                ("parity mixed_quiet 0", "parity mixed_quiet 1"),
                ("pixels full_quiet 0", "pixels full_quiet 1"),
                ("sample switching_quiet", "sample switching"),
                ("-1 100", "-1 -1"),
                ("full 6000 10 0", "full 6000 10 100"),
                ("mixed 6000", "mixed 600"),
                ("background 6000 1 0 0", "background 6000 1 0 1"),
                ("10 0 1 10 20000000", "0 0 0 0 -1"),
                ("hit 32 32", "hit 31 32"),
                ("pixels plain 12", "pixels plain 0"),
                ("pixels full 0 25", "pixels full 27 25"),
                ("pixels full 0 25\nsample full", "pixels full 1 25\nsample full"),
                ("sample open_quiet", "sample open"),
                ("sample background 6000 1 0 0 0 0 -1 120 -1\n", ""),
                ("return 1550 21 2 0 1 2 20000000 800 9000000", "return 1550 21 0 0 0 0 -1 800 -1"),
                ("20000000 800 9000000", "20000000 800 25000000"),
            ):
                with self.subTest(change=change), self.assertRaises(AssertionError):
                    probe.analyze(report().replace(*change))

import contextlib
import io
import json
import unittest
from unittest.mock import patch

import tab_switch as bench


def history(frames, event_ids=True, name="test.app/.Activity"):
    # Tuple fields are vsync and presentation (in ms), followed by the input ID.
    event = "InputEventId," if event_ids else ""
    lines = [f"Window: {name}", "---PROFILEDATA---",
             f"Flags,{event}IntendedVsync,DisplayPresentTime,"]
    for vsync, present, event_id in frames:
        identifier = f"{event_id}," if event_ids else ""
        lines.append(f"0,{identifier}{int(vsync * bench.MS)},{int(present * bench.MS)},")
    return "\n".join([*lines, "---PROFILEDATA---", ""])


TRACE = history([(5, 20, 0), (55, 100, -21), (65, 112.5, 0), (75, 145, 0), (455, 620, 0)])


class TabSwitchTests(unittest.TestCase):
    def test_anchor_and_window_ignore_earlier_frames_and_popup(self):
        text = history([]) + history([(10, 15, 2)], name="PopupWindow:123") + TRACE
        row = bench.summarize(text, 120)
        self.assertEqual("input_event", row["anchor"])
        self.assertEqual(1, row["pre_input_frames"])
        self.assertEqual(45, row["first_present_ms"])
        self.assertEqual([12.5, 32.5], row["intervals_ms"])
        self.assertEqual(32.5, row["max_gap_ms"])
        self.assertEqual(1, row["over_budget_intervals"])
        self.assertEqual(0, bench.summarize(text, 45)["over_budget_intervals"])
        self.assertIsNone(row["main_thread_max_ms"])

    def test_first_frame_fallback_does_not_enter_event_latency_median(self):
        for ids in (False, True):
            tap = bench.summarize(history([(10, 20, 0), (15, 30, 0)], ids), 120)
            self.assertEqual("first_frame", tap["anchor"])
            self.assertIsNone(tap["pre_input_frames"])
            self.assertIsNone(bench.report([tap])["median_event_frame_ms"])
            report = bench.report([tap, bench.summarize(TRACE, 120)])
            self.assertEqual(45, report["median_event_frame_ms"])
            self.assertEqual(3, report["interval_count"])

    def test_stage_deltas_and_slow_targets(self):
        raw = """Window: app/.Activity
---PROFILEDATA---
Flags,IntendedVsync,InputEventId,FrameInterval,HandleInputStart,DrawStart,SyncQueued,IssueDrawCommandsStart,SwapBuffers,DisplayPresentTime,
1,100,12,8333333,200,250,300,400,500,900,
0,1000000,11,8333333,1100000,3000000,5000000,6000000,8000000,11000000,
0,9000000,0,16666667,10000000,11000000,17000000,18000000,19000000,22000000,
---PROFILEDATA---"""
        row = bench.summarize(raw, 120)
        self.assertEqual(1, row["slower_target_frames"])
        self.assertEqual(7, row["main_thread_max_ms"])
        self.assertEqual(2, row["first_frame_stages"]["draw_to_sync_queued_ms"])
        self.assertEqual(2, row["first_frame_stages"]["issue_to_swap_ms"])

    def test_invalid_samples_do_not_silently_count_as_hitches(self):
        for value in [0, -1, 12, 18, 20, 1010, 1 << 63]:
            with self.subTest(value=value), self.assertRaises(ValueError):
                bench.summarize(history([(10, 20, 1), (16, value, 0)]), 120)
        for text in ("", TRACE + TRACE, history([(10, 20, 4)])):
            with self.assertRaises(ValueError):
                bench.summarize(text, 120)

    @patch("tab_switch.subprocess.check_output")
    def test_capture_rechecks_focus_and_owner(self, shell):
        focus = f"mCurrentFocus=Window{{123 u0 {bench.GALLERY}/.GalleryActivity}}"
        shell.side_effect = ["0", focus, TRACE, "0", "mCurrentFocus=other"]
        with self.assertRaisesRegex(ValueError, "focus"):
            bench.capture("target", [(123, 456), (654, 321)], 120)
        commands = [call.args[0] for call in shell.call_args_list]
        self.assertTrue(all(args[:4] == ["adb", "-s", "target", "shell"] for args in commands))
        self.assertEqual(1, sum("input tap" in args[-1] for args in commands))
        self.assertIn("input tap 123 456", commands[2][-1])
        shell.reset_mock()
        shell.side_effect = ["10"]
        with self.assertRaisesRegex(ValueError, "owner"):
            bench.capture("target", [(123, 456)], 120)
        self.assertEqual(1, shell.call_count)

    @patch("tab_switch.subprocess.check_output")
    def test_offline_and_device_flags_cannot_mix(self, shell):
        for args in (["--tap", "0", "1"], ["--serial", "device"], ["--serial", ""],
                     ["--group", "one", "*.raw", "--tap", "1", "2"],
                     ["--serial", "device", "--tap", "-1", "2"]):
            with patch("sys.argv", ["test", "--hz", "120", *args]), \
                    contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
                bench.main()
        shell.assert_not_called()

    @patch("tab_switch.glob.glob", return_value=["private2.raw", "private1.raw"])
    @patch("tab_switch.Path.read_text", return_value=TRACE)
    def test_offline_output_omits_paths_and_activity_identifiers(self, read, glob):
        output = io.StringIO()
        with patch("sys.argv", ["test", "--hz", "120", "--group", "day1", "*.raw"]), \
                contextlib.redirect_stdout(output):
            bench.main()
        text = output.getvalue()
        self.assertNotIn("private", text)
        self.assertNotIn("test.app", text)
        self.assertEqual(2, json.loads(text)["groups"]["day1"]["event_anchors"])


if __name__ == "__main__":
    unittest.main()

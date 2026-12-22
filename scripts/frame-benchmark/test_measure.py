"""Host-only tests for parsing and measurement. No device or APK needed."""
import unittest

import measure
import motion


class FrameTests(unittest.TestCase):
    def test_material_strokes_clear_dock_and_keep_original_distance(self):
        expected = [(360, 1227, 360, 595), (360, 595, 360, 1311)]
        self.assertEqual(expected, measure.list_swipes(1227, 595))
        self.assertEqual(expected, measure.list_swipes(1310, 678))
        for wrong in ((1498, 866), (1230, 1140), (1230, 880)):
            with self.assertRaises(RuntimeError):
                measure.list_swipes(*wrong)

    def test_active_rate_target_survives_idle_refresh_switch(self):
        # Samsung uses a VRI surface, and its idle refresh period can differ
        # from the rate selected during the gesture.
        label = f"VRI-{measure.PACKAGE}/{measure.PACKAGE}.GalleryActivity$_78#123"
        self.assertEqual([label, label[:-4]], list(measure.layer_names(
            f"RequestedLayerState{{{label} parentId=11}}", "compose")))
        first, step = 1000000000, 8333333
        frames = [first + i * step for i in range(78) if i not in (32, 33, 34)]
        selected = motion.windowed((16_666_667, [123]), (step, [123] + frames))
        self.assertEqual(4 * step, max(selected))
        self.assertEqual(3, motion.summarize(selected, step)["estimated_missed_slots"])
        with self.assertRaises(RuntimeError):
            motion.windowed((step, [123]), (step, frames))

    def test_press_scale_does_not_change_drag_distance(self):
        swipes = measure.pane_swipes((33, 506, 686, 783))
        self.assertEqual([(196, 644, 523, 644), (523, 644, 196, 644)], swipes)
        self.assertEqual(swipes, measure.pane_swipes((25, 502, 694, 787)))
        with self.assertRaises(RuntimeError):
            measure.pane_swipes((-10, 506, 686, 783))

    def test_real_layer_names_and_wrapper(self):
        component = measure.PACKAGE + "/" + measure.PACKAGE + ".GalleryActivity"
        view = f"SurfaceView[{component}](BLAST)#5"
        window = component + "#7"
        layers = "\n".join([f"RequestedLayerState{{{view} parentId=3}}", window,
                            "Background for " + view, "Splash Screen " + window,
                            "SurfaceView[other/.GalleryActivity]#1"])
        self.assertEqual([view, view[:-2]], list(measure.layer_names(layers, "rune")))
        self.assertEqual([window, window[:-2]], list(measure.layer_names(layers, "compose")))

    def test_only_actual_presentations_count(self):
        sample = f"16666666\n0 0 0\n1 123 3\n2 123 4\n6 {measure.PENDING} 0\n4 456 5"
        self.assertEqual((16666666, [123, 456]), measure.latency(sample))
        self.assertIsNone(measure.latency("16666666\n0 0 0\n"))
        self.assertIsNone(measure.latency("Permission denied"))

    def test_idle_time_excluded_but_one_hitch_counts(self):
        start = 10_000 * measure.MS
        period = 20 * measure.MS
        frames = [start + i * period for i in range(53) if i not in (13, 14)]
        actual, deltas = measure.trace((period, [100]), (period, [100] + frames + [2 * start]))
        self.assertEqual(frames + [2 * start], actual)
        summary = measure.metrics(deltas, period)
        self.assertEqual(28, summary["intervals"])
        self.assertEqual(20, summary["p50_ms"])
        self.assertEqual(60, summary["max_ms"])
        self.assertEqual(1, summary["late_intervals"])
        self.assertEqual(2, summary["estimated_missed_slots"])

    def test_hitch_straddling_start_is_preserved(self):
        period = 20 * measure.MS
        frames = [100 + i * period for i in range(56) if i not in (7, 8, 9, 10)]
        _, deltas = measure.trace((period, [10]), (period, [10] + frames))
        self.assertEqual(period * 5, deltas[0])

    def test_short_truncated_reordered_and_variable_rate_samples_rejected(self):
        period = 16_666_666
        frames = [100 + i * period for i in range(59)]
        for sample in ((period, frames[:20]), (period, frames[1:]), (period + 1, frames),
                       (period, frames[:21] + [frames[18]] + frames[21:])):
            with self.assertRaises(RuntimeError):
                measure.trace((period, [100]), sample)


if __name__ == "__main__":
    unittest.main()

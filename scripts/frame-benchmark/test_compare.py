"""Verify the phone report offline using synthetic captures and the recorder's own metrics."""
import hashlib
import io
import json
import unittest
from pathlib import Path
from unittest.mock import patch

import compare
import motion


class ComparisonTests(unittest.TestCase):
    def setUp(self):
        self.before, self.after = Path("before"), Path("after")
        self.records = {}
        for directory, interval, count in ((self.before, 50_000_000, 9), (self.after, 8_333_333, 51)):
            self.records[directory / "device.json"] = dict(
                model="Phone", api=35, apk_sha256=hashlib.sha256(directory.name.encode()).hexdigest())
            for page in compare.PAGES:
                samples = [dict(pair=i // 2 + 1, direction=i % 2, before_ns=16_666_667,
                                after_ns=8_333_333, intervals_ns=[interval] * count) for i in range(4)]
                size = [1080, 2340]
                self.records[directory / (page + ".json")] = dict(
                    page=page, target_period_ns=8_333_333, size=size, gestures=compare.gestures(page, size),
                    duration_ms=motion.DURATION, samples=samples,
                    results=motion.summarize([interval] * (count * 4), 8_333_333))
        self.glass = self.records[self.after / "Glass.json"]

    def report(self, apk=b"after"):
        def read(path, **kwargs):
            return json.dumps(self.records[path])

        with patch.object(Path, "read_text", read), patch.object(Path, "open", return_value=io.BytesIO(apk)):
            return compare.compare(self.before, self.after, Path("gallery.apk"))

    def test_rate_ratio_and_percentiles_with_variable_refresh(self):
        output = self.report()
        self.assertIn("| Glass | 36 → 204 | 20.0 → 120.0 | 6.00× | 50.000 → 8.333 |", output)
        self.assertIn("60 Hz, 120 Hz", output)

    def test_reject_comparison_across_settle_protocols(self):
        self.glass.update(protocol="settled-v1", settle_ms=1100, quiet_ms=300)
        with self.assertRaisesRegex(ValueError, "protocol"):
            self.report()

    def test_wrong_apk_or_device(self):
        with self.assertRaisesRegex(ValueError, "SHA-256"):
            self.report(b"wrong")
        self.records[self.after / "device.json"]["api"] = 36
        with self.assertRaisesRegex(ValueError, "API changed"):
            self.report()

    def test_gesture_and_summary_drift(self):
        self.glass["gestures"][0][1] += 1
        with self.assertRaisesRegex(ValueError, "gesture coordinates"):
            self.report()
        self.glass["gestures"][0][1] -= 1
        for key in self.glass["results"]:
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "results." + key):
                self.glass["results"][key] += 1
                try:
                    self.report()
                finally:
                    self.glass["results"][key] -= 1

    def test_target_change_with_valid_summary(self):
        self.glass["target_period_ns"] = 16_666_667
        self.glass["results"] = motion.summarize([8_333_333] * 204, 16_666_667)
        with self.assertRaisesRegex(ValueError, "target refresh"):
            self.report()

    def test_missing_pairs_invalid_intervals_and_truncated_windows(self):
        samples = self.glass["samples"]
        self.glass["samples"] = samples[:2]
        with self.assertRaisesRegex(ValueError, "two complete"):
            self.report()
        self.glass["samples"] = samples
        samples[1]["direction"] = 0
        with self.assertRaisesRegex(ValueError, "out of order"):
            self.report()
        samples[1]["direction"] = 1
        for intervals in ([0] * 6, [-1] * 6, [False] * 6, [1.5] * 6,
                          [8_333_333] * 48, [8_333_333] * 56):
            samples[0]["intervals_ns"] = intervals
            with self.subTest(intervals=intervals), self.assertRaisesRegex(ValueError, "pair 1"):
                self.report()


if __name__ == "__main__":
    unittest.main()

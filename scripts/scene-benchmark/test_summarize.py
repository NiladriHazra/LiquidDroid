"""Host-only checks for the scene benchmark summary."""

import csv
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from summarize import summarize


class TrialTests(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)

    def trial(self, level=1, tags=None, replace=(), truncate=False, baseline_bytes=80):
        tags = tags or {}
        rows = [["revision", "scenes", "thread_cpu_ns", "art_bytes", *tags.keys()]]
        # Five slow batches per trial distinguish the median of medians from pooling.
        times = iter([level] * 7 + [10 * level] * 5)
        for label in ("baseline", "current", "current", "baseline") * 6:
            cpu, allocated = (4, baseline_bytes) if label == "baseline" else (next(times), 60)
            rows.append([label, 2056, cpu * 1000 * 2056, allocated * 2056, *tags.values()])
        for batch, column, value in replace:
            rows[batch][column] = value
        if truncate:
            rows.pop()
        path = self.root / f"trial-{level}.csv"
        with path.open("w", newline="") as stream:
            csv.writer(stream).writerows(rows)
        return path

    def test_per_trial_medians_then_per_revision_medians(self):
        report = summarize([self.trial(n) for n in (1, 2, 3)])
        self.assertEqual(report["current"], {
            "trials": 3, "scenes": 74016, "cpu": 2, "bytes": 60,
            "runs": [[1, 60], [2, 60], [3, 60]],
        })
        self.assertEqual(report["speedup"], 2)
        self.assertEqual(report["fewer"], 25)

    def test_rejects_bad_pairs_missing_fields_and_invalid_counters(self):
        with self.assertRaises(ValueError):
            summarize([self.trial(truncate=True)])
        for replacements in (
            [(2, 0, "baseline")],
            [(1, 0, "current"), (2, 0, "baseline")],
            [(2, 3, "")],
            [(3, 1, 0)],
            [(4, 2, "NaN")],
            [(6, 3, -1)],
        ):
            with self.subTest(replacements=replacements), self.assertRaises(ValueError):
                summarize([self.trial(replace=replacements)])

    def test_zero_allocation_baseline_has_no_percentage(self):
        self.assertIsNone(summarize([self.trial(baseline_bytes=0)])["fewer"])

    def test_rejects_empty_or_duplicate_trials(self):
        trial = self.trial()
        for paths in ([], [trial, trial]):
            with self.assertRaises(ValueError):
                summarize(paths)

    def test_metadata_must_match_within_and_across_trials(self):
        tags = {"device": "test-device", "api": 35}
        first = self.trial(tags=tags)
        self.assertNotIn("test-device", json.dumps(summarize([first])))
        for other in (None, dict(tags, device="different"), dict(tags, api=31)):
            with self.assertRaisesRegex(ValueError, "metadata"):
                summarize([first, self.trial(2, other)])
        with self.assertRaisesRegex(ValueError, "metadata"):
            summarize([self.trial(3, tags, replace=[(8, -1, 31)])])

    def test_missing_input_error_omits_local_path(self):
        with self.assertRaises(ValueError) as error:
            summarize([self.root / "missing.csv"])
        self.assertNotIn(str(self.root), str(error.exception))


if __name__ == "__main__":
    unittest.main()

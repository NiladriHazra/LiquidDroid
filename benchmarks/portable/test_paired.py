import unittest
from pathlib import Path

from paired import parse_run


class PairedRunTest(unittest.TestCase):
    sample = (Path(__file__).parent / "results" / "reused-layer.txt").read_text()

    def test_reference_and_candidate_are_paired(self):
        rows = parse_run(self.sample)
        self.assertEqual(len(rows), 8)
        self.assertEqual([len(group) for group in rows.values()], [4] * 8)
        self.assertEqual(sum(row["late"] for row in rows["tint", True]), 2)
        self.assertEqual(sum(row["late"] for row in rows["tint", False]), 5)

    def test_reject_disturbed_or_incomplete_measurements(self):
        invalid = [
            self.sample.replace("complete", "interrupted\ncomplete"),
            self.sample.replace("complete", ""),
            self.sample.replace("trial=0", "trial=1", 1),
            self.sample.replace("old=true scroll", "old=false scroll", 1),
            self.sample.replace("lost=0", "lost=1", 1),
            self.sample.replace("frames=120", "frames=20", 1),
            self.sample.replace("total95=", "absent=", 1),
            self.sample.replace("total50=", "total50=nan other=", 1),
        ]
        for index, log in enumerate(invalid):
            with self.subTest(case=index), self.assertRaises(ValueError):
                parse_run(log)

    def test_reject_invisible_or_incorrect_lenses(self):
        for before, after in [
            ("live=true", "live=false"),
            ("resumed=true", "resumed=false"),
            ("fallback=true", "fallback=false"),
            ("mismatches=0", "mismatches=1"),
            ("check=7", "check=8"),
            ("pixels=1263600", "pixels=0"),
        ]:
            with self.subTest(field=before), self.assertRaises(ValueError):
                parse_run(self.sample.replace(before, after, 1))


if __name__ == "__main__":
    unittest.main()

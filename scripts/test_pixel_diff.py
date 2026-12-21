"""Run with python3 -B scripts/test_pixel_diff.py."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from PIL import Image

SCRIPT = Path(__file__).with_name("pixel-diff.py").resolve()


class PixelDiffTest(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory(dir=SCRIPT.parent)
        self.addCleanup(work.cleanup)
        self.folder = Path(work.name)
        self.source = self.folder / "reference.png"
        self.target = self.folder / "actual.png"
        Image.new("RGB", (12, 12)).save(self.source)

    def diff(self, *options, status=0):
        result = subprocess.run(
            [sys.executable, "-B", str(SCRIPT), str(self.source), str(self.target), *options],
            cwd=self.folder, text=True, capture_output=True,
        )
        self.assertEqual(result.returncode, status, result.stderr)
        return result.stderr if status == 2 else json.loads(result.stdout)

    def test_half_open_bounds_nearest_rank_and_heatmap(self):
        image = Image.new("RGBA", (12, 12), (0, 0, 0, 255))
        image.putpixel((11, 10), (255, 255, 255, 255))
        image.putpixel((10, 11), (255, 255, 255, 255))
        for x in range(1, 5):
            image.putpixel((x, 1), (1, 2, 3, 255))
        image.putpixel((10, 10), (64, 0, 0, 255))
        image.save(self.target)
        report = self.diff("--box", "1,1,11,11", "--gain", "4", "--heatmap", "delta.png",
                           "--json", "stats.json", "--max-mae", "0.29", status=1)
        self.assertEqual(report, json.loads((self.folder / "stats.json").read_text()))
        self.assertEqual((report["pixels"], report["exact"], report["different"]), (100, 95, 5))
        self.assertEqual((report["p95"], report["p99"], report["max"]), (0, 3, 64))
        self.assertEqual(report["mae"], 88 / 300)
        with Image.open(self.folder / "delta.png") as delta:
            self.assertEqual(delta.size, (10, 10))
            self.assertEqual([delta.getpixel(p) for p in [(0, 0), (4, 0), (9, 9)]], [12, 0, 255])

    def test_exact_threshold_bounds_and_input_preservation(self):
        original = self.source.read_bytes()
        self.target.write_bytes(original)
        report = self.diff("--max-mae", "0")
        self.assertTrue(report["passed"])
        self.assertEqual(report["exact"], 144)
        self.assertIn("inside", self.diff("--box", "0,0,13,1", status=2))
        self.assertIn("nonempty", self.diff("--box", "2,1,2,4", status=2))
        self.assertIn("overwrite", self.diff("--heatmap", self.source, status=2))
        self.assertEqual(original, self.source.read_bytes())

    def test_mismatch_and_transparency_are_rejected_before_crop(self):
        Image.new("RGB", (12, 11)).save(self.target)
        self.assertIn("dimensions differ", self.diff("--box", "0,0,1,1", status=2))
        image = Image.new("P", (12, 12))
        image.putpalette([0, 0, 0, 255, 255, 255])
        image.putpixel((11, 11), 1)
        image.save(self.target, transparency=1)
        self.assertIn("transparent", self.diff("--box", "0,0,1,1", status=2))


if __name__ == "__main__":
    unittest.main()

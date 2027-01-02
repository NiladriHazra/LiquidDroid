"""Offline checks for the four differences permitted in the Windows fixture."""
from copy import deepcopy
import unittest

from smooth_reference import EXCEPTIONS, layout_matches


def item(name, y, height=34):
    return {"name": name, "at": [7, y, 174, height]}


class Geometry(unittest.TestCase):
    def test_only_the_declared_row_can_change(self):
        for key, (old, new) in EXCEPTIONS.items():
            with self.subTest(view=key):
                height = 32 if key == "search" else 34
                source = {"at": [0, 0, 188, 116], "radius": 18,
                          "spots": [item("First", 7), item(old, 41, height), item("Last", 75)]}
                permitted = deepcopy(source)
                if new:
                    permitted["spots"][1]["name"] = new
                else:
                    permitted["at"][3] = 82
                    permitted["spots"] = [item("First", 7), item("Last", 41)]
                self.assertTrue(layout_matches(key, source, permitted))
                self.assertFalse(layout_matches(key, source, source))
                for box in ["frame", *range(len(permitted["spots"]))]:
                    for axis in range(4):
                        bad = deepcopy(permitted)
                        target = bad if box == "frame" else bad["spots"][box]
                        target["at"][axis] += 1
                        self.assertFalse(layout_matches(key, source, bad), (key, box, axis))
                bad = deepcopy(permitted)
                bad["spots"][0]["at"][0] = 10000
                self.assertFalse(layout_matches(key, source, bad))
                bad = deepcopy(permitted)
                bad["radius"] += 1
                self.assertFalse(layout_matches(key, source, bad))
                bad = deepcopy(permitted)
                bad["spots"].reverse()
                self.assertFalse(layout_matches(key, source, bad))
                bad = deepcopy(source)
                bad["spots"][0]["name"] = old
                self.assertFalse(layout_matches(key, bad, permitted))


if __name__ == "__main__":
    unittest.main()

#!/usr/bin/env python3
"""Smoke-test an installed gallery on an explicitly selected test device."""
import argparse
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "dev.runedroid.gallery"

class Gallery:
    def __init__(self, serial, path):
        self.adb = ["adb", "-s", serial]
        self.path = path
        path.mkdir(parents=True, exist_ok=True)

    def run(self, *args, timeout=30):
        return subprocess.check_output(self.adb + list(args), timeout=timeout).decode().strip()

    def foreground(self):
        focus = self.run("shell", "dumpsys window | grep mCurrentFocus")
        if PACKAGE not in focus:
            raise RuntimeError("Gallery is not in the foreground. Stopping before sending any input.")

    def start(self, mixer=False, *, browse=False):
        args = ["shell", "am", "start", "-W", "-S", "-n", PACKAGE + "/.GalleryActivity"]
        if not browse:
            args.extend(["--ez", "kotlin" if mixer else "rune", "true"])
        result = self.run(*args, timeout=90)
        if "Status: ok" not in result:
            raise RuntimeError(result)
        self.foreground()

    def tree(self):
        self.foreground()
        data = self.run("exec-out", "uiautomator", "dump", "/dev/tty")
        end = "</hierarchy>"
        if end not in data:
            return []
        nodes = []
        for node in ET.fromstring(data[:data.index(end)+len(end)]).iter("node"):
            if node.get("package") != PACKAGE:
                continue
            title = node.get("text") or node.get("content-desc")
            bounds = list(map(int, re.findall(r"-?\d+", node.get("bounds", ""))))
            if title and len(bounds) == 4:
                x, y, r, b = bounds
                if x < r and y < b:
                    nodes.append((title, ((x+r)//2, (y+b)//2), node.get("clickable") == "true"))
        return nodes

    def locate(self, label, clickable=False):
        for _ in range(4):
            nodes = self.tree()
            for title, point, active in nodes:
                if label == title and (not clickable or active):
                    return point
        raise RuntimeError(f"Missing {label!r} among visible controls {[n[0] for n in nodes]}")

    def tap(self, label, *, child=False):
        # Compose may place a label inside the clickable parent. In that case
        # use the child's center, then assert the resulting destination.
        x, y = self.locate(label, not child)
        self.foreground()
        self.run("shell", "input", "tap", str(x), str(y))

    def back(self):
        self.foreground()
        self.run("shell", "input", "keyevent", "4")

    def capture(self, name):
        self.foreground()
        data = subprocess.check_output(self.adb + ["exec-out", "screencap", "-p"], timeout=30)
        if not data.startswith(b"\x89PNG\r\n\x1a\n"):
            raise RuntimeError("Invalid screen capture")
        (self.path / (name + ".png")).write_bytes(data)
        print(name, len(data), "bytes", flush=True)

    def screen(self, name, *labels):
        time.sleep(0.65)
        for _ in range(4):
            nodes = self.tree()
            missing = set(labels).difference(n[0] for n in nodes)
            if not missing:
                self.capture(name)
                return
        raise RuntimeError(f"{name} missing {missing}. Visible controls {[n[0] for n in nodes]}")

    def browse(self):
        self.start(browse=True)
        self.screen("browse", "Components", "Rune gallery", "Kotlin mixer")
        labels = {n[0] for n in self.tree()}
        compact = "Show grid" in labels
        change, restore = ("Show grid", "Show list") if compact else ("Show list", "Show grid")
        self.tap(change, child=True)
        try:
            self.screen("alternate", restore, "Rune gallery", "Kotlin mixer")
        finally:
            self.tap(restore, child=True)
        self.locate(change)
        self.tap("Rune gallery", child=True)
        self.screen("native-entry", "All components", "Photo", "Fine tune")
        self.back()
        self.screen("return-to-browse", change, "Rune gallery", "Kotlin mixer")
        self.tap("Kotlin mixer", child=True)
        self.screen("mixer-entry", "Spatial audio", "Edit preset")
        for term, title, expected in (
            ("buttons", "Buttons", "Add one"),
            ("magnifier", "Magnifier", "Magnify the beach photograph"),
            ("morphing", "Morphing", "Spacing"),
            ("study", "Glass study", "Regular glass, switch to clear"),
        ):
            self.start(browse=True)
            self.tap("Search components", child=True)
            time.sleep(.6)
            self.foreground()
            self.run("shell", "input", "text", term)
            self.tap(title, child=True)
            self.screen(f"find-{term}", "Back", expected)
            if term in ("buttons", "morphing"):
                self.tap("Back")
            else:
                self.back()
            self.screen(f"return-{term}", "Search components", title, term)

    def smoke(self):
        self.start()
        self.screen("materials", "All components", "Photo", "Fine tune")
        self.tap("Photo")
        self.screen("photo", "Photo", "Controls")
        self.tap("All components")
        self.screen("catalog", "Navigation", "Buttons")
        self.back()
        self.screen("return", "Photo", "Fine tune")
        self.tap("Controls")
        self.screen("controls", "Favorite", "Fine tune")
        # In portrait the dock can cover the center of a partially visible
        # button. Scroll from the gap below the switch, then locate it again.
        x, bottom = self.locate("Lists", clickable=True)
        if self.locate("Fine tune", clickable=True)[1] >= bottom * .90:
            self.foreground()
            self.run("shell", "input", "swipe", str(x), str(round(bottom * .92)),
                     str(x), str(round(bottom * .68)), "540")
            time.sleep(.7)
        self.tap("Fine tune")
        self.screen("sheet", "Fine tune", "Apply scene")
        self.back()
        self.screen("dismissed", "Controls", "Layers")
        self.start(mixer=True)
        self.screen("mixer", "Spatial audio", "Edit preset")
        self.tap("Format · Stereo")
        self.screen("menu", "Mono", "Stereo", "Acoustics")
        self.tap("Acoustics")
        self.screen("submenu", "Back", "Hall")
        self.back()
        self.screen("menu-return", "Mono", "Acoustics")
        self.tap("Mono")
        self.screen("changed-format", "Format · Mono", "Edit preset")
        self.tap("Input · Microphone")
        self.screen("choices", "Line in", "USB", "Cancel")
        self.tap("Cancel")
        self.screen("dismissed-choices", "Input · Microphone")
        self.tap("Input · Microphone")
        self.tap("USB")
        self.screen("changed-input", "Input · USB")
        self.tap("Edit preset")
        self.screen("editor", "Select All", "Done")

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--browse", action="store_true", help="Also verify both directory views and renderer shortcuts")
    args = parser.parse_args()
    gallery = Gallery(args.serial, args.output)
    if args.browse:
        gallery.browse()
    gallery.smoke()

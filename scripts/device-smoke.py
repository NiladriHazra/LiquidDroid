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

    def start(self, mixer=False):
        args = ["shell", "am", "start", "-W", "-S", "-n", PACKAGE + "/.GalleryActivity"]
        if mixer:
            args.extend(["--ez", "kotlin", "true"])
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

    def tap(self, label):
        x, y = self.locate(label, True)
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
    args = parser.parse_args()
    Gallery(args.serial, args.output).smoke()

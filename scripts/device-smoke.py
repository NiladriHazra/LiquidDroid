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
        self.screen("browse", "组件", "Rune 画廊", "Kotlin 调音台")
        labels = {n[0] for n in self.tree()}
        compact = "网格视图" in labels
        change, restore = ("网格视图", "列表视图") if compact else ("列表视图", "网格视图")
        self.tap(change, child=True)
        try:
            self.screen("alternate", restore, "Rune 画廊", "Kotlin 调音台")
        finally:
            self.tap(restore, child=True)
        self.locate(change)
        self.tap("Rune 画廊", child=True)
        self.screen("native-entry", "全部组件", "照片", "微调")
        self.back()
        self.screen("return-to-browse", change, "Rune 画廊", "Kotlin 调音台")
        self.tap("Kotlin 调音台", child=True)
        self.screen("mixer-entry", "空间音频", "编辑预设")
        for term, title, expected in (
            ("buttons", "按钮", "添加一个"),
            ("magnifier", "放大镜", "放大海滩照片"),
            ("morphing", "变形融合", "间距"),
            ("study", "玻璃效果对比", "常规玻璃，切换到通透"),
        ):
            self.start(browse=True)
            self.tap("搜索组件", child=True)
            time.sleep(.6)
            self.foreground()
            self.run("shell", "input", "text", term)
            self.tap(title, child=True)
            self.screen(f"find-{term}", "返回", expected)
            if term in ("buttons", "morphing"):
                self.tap("返回")
            else:
                self.back()
            self.screen(f"return-{term}", "搜索组件", title, term)

    def smoke(self):
        self.start()
        self.screen("materials", "全部组件", "照片", "微调")
        self.tap("照片")
        self.screen("photo", "照片", "控件")
        self.tap("全部组件")
        self.screen("catalog", "导航", "按钮")
        self.back()
        self.screen("return", "照片", "微调")
        self.tap("控件")
        self.screen("controls", "收藏", "微调")
        # In portrait the dock can cover the center of a partially visible
        # button. Scroll from the gap below the switch, then locate it again.
        x, bottom = self.locate("列表", clickable=True)
        if self.locate("微调", clickable=True)[1] >= bottom * .90:
            self.foreground()
            self.run("shell", "input", "swipe", str(x), str(round(bottom * .92)),
                     str(x), str(round(bottom * .68)), "540")
            time.sleep(.7)
        self.tap("微调")
        self.screen("sheet", "微调", "应用场景")
        self.back()
        self.screen("dismissed", "控件", "图层")
        self.start(mixer=True)
        self.screen("mixer", "空间音频", "编辑预设")
        self.tap("格式 · 立体声")
        self.screen("menu", "单声道", "立体声", "声学环境")
        self.tap("声学环境")
        self.screen("submenu", "返回", "大厅")
        self.back()
        self.screen("menu-return", "单声道", "声学环境")
        self.tap("单声道")
        self.screen("changed-format", "格式 · 单声道", "编辑预设")
        self.tap("输入 · 麦克风")
        self.screen("choices", "线路输入", "USB", "取消")
        self.tap("取消")
        self.screen("dismissed-choices", "输入 · 麦克风")
        self.tap("输入 · 麦克风")
        self.tap("USB")
        self.screen("changed-input", "输入 · USB")
        self.tap("编辑预设")
        self.screen("editor", "全选", "完成")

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

#!/usr/bin/env python3
"""Exercise an already installed debug build on a named, disposable Android emulator."""
import argparse
import re
import subprocess
import time
import xml.etree.ElementTree as xml
from verify_device import Blocked, Device, PACKAGE


def read_tree(device):
    # Obtaining the accessibility tree is read-only. If UiAutomator stalls,
    # recheck ownership before retrying this read. Never repeat an input.
    for attempt in range(2):
        device.focus()
        try:
            raw = device.run("exec-out", "uiautomator", "dump", "/dev/tty")
        except subprocess.TimeoutExpired:
            if attempt:
                raise
            continue
        start = raw.find("<hierarchy")
        end = raw.find("</hierarchy>")
        if start >= 0 and end > start:
            return xml.fromstring(raw[start:end + len("</hierarchy>")])
        return None


def lookup(tree, label, prefix=False, alongside=None):
    nodes = [n for n in tree.iter("node") if n.get("package") == PACKAGE]
    if alongside and not any(alongside in (n.get("text"), n.get("content-desc")) for n in nodes):
        return None
    parents = {child: parent for parent in nodes for child in parent}
    for node in nodes:
        for key in ("content-desc", "text"):
            value = node.get(key, "")
            if value == label or (prefix and value.startswith(label)):
                parent = parents.get(node)
                if parent is not None and parent.get("checkable") == "true":
                    return parent
                return node
    return None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--avd", required=True)
    args = parser.parse_args()
    device = Device(args.serial, args.avd)
    device.ready()
    default_home, focus, start = device.default_home, device.focus, device.start
    shell = device.shell
    previous = default_home()

    def find(label, prefix=False, scroll=False, alongside=None):
        for _ in range(10 if scroll else 5):
            time.sleep(.45)
            tree = read_tree(device)
            if tree is None:
                continue
            node = lookup(tree, label, prefix, alongside)
            if node is not None:
                return node
            if scroll:
                # Compose LazyColumn is a RecyclerView, not a ScrollView. Restrict
                # input to the largest launcher-owned vertical viewport.
                panes = [n for n in tree.iter("node") if n.get("package") == PACKAGE
                         and n.get("scrollable") == "true" and "Horizontal" not in n.get("class", "")]
                if not panes:
                    continue
                bounds = [tuple(map(int, re.findall(r"-?\d+", n.get("bounds")))) for n in panes]
                x1, y1, x2, y2 = max(bounds, key=lambda b: b[3] - b[1])
                if y2 - y1 < 150 or x1 < 0 or y1 < 0:
                    continue
                x = (x1 + x2) // 2
                focus()
                shell("input", "swipe", x, y2 - (y2-y1)//4, x, y1 + (y2-y1)//4, 450)
        raise AssertionError(f"Missing accessible element: {label}")

    def tap(label, prefix=False, scroll=False, alongside=None):
        node = find(label, prefix, scroll, alongside)
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
        focus()
        shell("input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)

    def hold_search():
        node = find("Search App Library", prefix=True)
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
        pos = ((x1 + x2) // 2, (y1 + y2) // 2)
        focus()
        shell("input", "swipe", *pos, *pos, 1250)

    start()
    tap("Search App Library", prefix=True)
    tap("Control Center")
    tap("Edit")
    find("Remove ", prefix=True)
    tap("Done")
    tap("Close Control Center")
    tap("Return home")
    print("PASS  Control Center and edit mode")
    tap("Search App Library", prefix=True)
    find("Search apps")
    focus()
    shell("input", "text", "zzliquidnonexistent")
    find("No matching apps")
    tap("Clear search")
    tap("Return home")
    print("PASS  Library search, empty state and clear")
    hold_search()
    print("Checking settings scroll and accessible switches")
    tap("Icons and dock", scroll=True)
    previous_large = find("Large icons", scroll=True).get("checked")
    if previous_large not in ("true", "false"):
        raise AssertionError("Missing switch state for Large icons")
    tap("Large icons", scroll=True)
    tap("Done")
    find("Search App Library", prefix=True)
    focus()
    print("Checking saved preferences after cold start")
    shell("am", "force-stop", PACKAGE)
    start()
    hold_search()
    tap("Icons and dock", scroll=True)
    expected = "false" if previous_large == "true" else "true"
    if find("Large icons", scroll=True).get("checked") != expected:
        raise AssertionError("Large icons did not survive relaunch")
    tap("Large icons", scroll=True)
    if find("Large icons", scroll=True).get("checked") != previous_large:
        raise AssertionError("Large icons preference did not restore")
    print("Checking Home editing and unchanged default")
    tap("Back to Home settings")
    tap("Edit Home Screen", scroll=True)
    # Validate both edit actions in the same frame before leaving edit mode.
    tap("Done", alongside="Add an app")
    find("Search App Library", prefix=True)
    if previous != default_home():
        raise AssertionError("The default Home resolver changed during preview")
    print("PASS  Persisted settings, Home editing and unchanged default resolver")


if __name__ == "__main__":
    try:
        main()
    except Blocked as exc:
        raise SystemExit(str(exc)) from exc

"""Hosted comparison of clean Smooth renderers with the built LiquidDroid shell.

The only command run on any shell binary is --render. Clean executables, icon
layers and build directories stay in the runner's temporary directory. Evidence
contains app-rendered demo panels and their layout, never a desktop capture.
"""
from copy import deepcopy
from pathlib import Path
import csv
import hashlib
import json
import os
import struct
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
REPOSITORY = "https://github.com/fursonek/smooth.git"
REVISIONS = {
    "smooth-0.6.0": "f8599a83c7216d11eca02cb884f4af203839281f",
    "smooth-0.7.2": "ab01cff09f4b0603bb0640538bc5282001fb2d7b",
}
VIEWS = (
    "bar", "home", "start", "search", "quick", "wifi", "bluetooth",
    "sound", "switcher", "menu-start", "settings-look",
)


# More pages for the new pin. Keep the small common set on 0.6, which
# has no corresponding renderer for some of these.
EXTRA = (
    "calendar", "notes", "player", "windows", "power", "mixer", "vpn",
    "wifi-password", "wifi-refreshing", "quick-all", "menu-bar", "menu-power",
    "menu-desktops", "menu-system", "note", "start-folder", "start-rename",
    "settings-general", "settings-bar", "settings-islands", "settings-apps",
    "settings-home", "settings-quick", "settings-search", "settings-alerts",
    "settings-keys", "settings-ai", "settings-feeds", "settings-privacy", "settings-about",
)


def run(*args, cwd, timeout=120):
    subprocess.run(args, check=True, cwd=cwd, timeout=timeout)


def clean_build(tmp, name, revision):
    path = tmp / name
    path.mkdir()
    run("git", "init", "-q", cwd=path)
    run("git", "fetch", "-q", "--depth=1", REPOSITORY, revision, cwd=path)
    run("git", "-c", "core.autocrlf=false", "checkout", "-q", "--detach", revision, cwd=path)
    actual = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=path).decode().strip()
    if actual != revision or (path / "LICENSE").read_text() != (ROOT / "shell/COPYING").read_text():
        raise RuntimeError(f"Unexpected source or licence for {name}")
    target = tmp / "target"
    run("cargo", "build", "--release", "--locked", "-p", "smooth-shell",
        "--bin", "smooth", "--target-dir", target, cwd=path, timeout=720)
    return target / "release/smooth.exe"


def measure(exe, folder, tmp, version):
    panels = VIEWS if folder.name == "smooth-0.6.0" else VIEWS + EXTRA
    folder.mkdir()
    capture = {}
    for theme in ("light", "dark"):
        paper = ROOT.parent / f"gallery/art/rune_pearl_{theme}.png"
        for view in panels:
            name = f"{theme}-{view}.png"
            png = folder / name
            run(exe, "--render", view, png, "en", theme, "scale=1", "accent=#146de6",
                f"wall={paper}", cwd=tmp, timeout=45)
            data = png.read_bytes()
            if not data.startswith(b"\x89PNG\r\n\x1a\n"):
                raise RuntimeError(f"Missing PNG for {view}")
            width, height = struct.unpack(">II", data[16:24])
            capture[name] = dict(width=width, height=height, sha256=hashlib.sha256(data).hexdigest())

    # Both upstream versions export the same layout fields. These are the
    # declarative spots, not a count of all native or scrolling hit targets.
    layers = tmp / (folder.name + "-layers")
    run(exe, "--render", "layers", layers, "scale=1", "en", *panels, cwd=tmp, timeout=90)
    raw = json.loads((layers / "layers.json").read_text(encoding="utf-8"))
    views = {k: {f: v[f] for f in ("at", "radius", "spots")} for k, v in raw.items() if k != "palette"}
    for view in panels:
        if not any(k.split("/")[0] == view for k in views):
            raise RuntimeError(f"No geometry for {view}")
    result = dict(revision=version, frames=capture, views=views)
    (folder / "layout.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
    print(folder.name, version, len(capture), "frames,", len(views), "surfaces", flush=True)


# Exceptions are specific actions, never whole panels. Removing one menu
# row can reflow later rows and change the menu size.
EXCEPTIONS = {
    "menu-bar": ("Restart Explorer", "Lock screen"),
    "menu-system": ("Terminal (Admin)", None),
    "menu-start": ("Run as administrator", None),
    "search": ("Run as administrator", None),
}


def layout_matches(key, source, actual):
    """Predict the permitted reflow using only the clean renderer's geometry."""
    if key not in EXCEPTIONS:
        return source == actual
    remove, add = EXCEPTIONS[key]
    expected = deepcopy(source)
    spots = expected["spots"]
    rows = [i for i, spot in enumerate(spots) if spot["name"] == remove]
    if len(rows) != 1:
        return False
    index = rows[0]
    if add:
        # Lock keeps the original rectangle and every other field.
        spots[index]["name"] = add
    else:
        # Menu rows are contiguous. The Search command column uses a
        # two-pixel gap. Only the rows below this action and the bottom
        # edge move. Positions, widths, radii and all other hits stay fixed.
        removed = spots.pop(index)
        step = removed["at"][3] + (2 if key == "search" else 0)
        expected["at"][3] -= step
        for spot in spots[index:]:
            spot["at"][1] -= step
    return expected == actual


def compare(out):
    def surfaces(which):
        path = out / which / "layout.json"
        return json.loads(path.read_text(encoding="utf-8"))["views"]

    original = surfaces("smooth-0.7.2")
    port = surfaces("liquiddroid")
    if original.keys() != port.keys():
        raise RuntimeError(f"Unmatched surfaces: {original.keys() ^ port.keys()}")
    failures = []
    with (out / "geometry.csv").open("w", encoding="utf-8", newline="") as f:
        rows = csv.writer(f)
        rows.writerow(["view", "source_hits", "shell_hits", "identical_hits", "frame_equal",
                       "radius_equal", "expected_action_change", "status"])
        for key, source in original.items():
            actual = port[key]
            left, right = source["spots"], actual["spots"]
            equal = sum(item in right for item in left)
            frame = source["at"] == actual["at"]
            radius = source["radius"] == actual["radius"]
            change = ""
            ok = layout_matches(key, source, actual)
            if key in EXCEPTIONS:
                remove, add = EXCEPTIONS[key]
                change = f"{remove} -> {add or 'removed'}"
            rows.writerow([key, len(left), len(right), equal, frame, radius, change, "pass" if ok else "fail"])
            if not ok:
                failures.append(key)
                print("Mismatch", key, source["at"], actual["at"], flush=True)
                for i, (one, two) in enumerate(zip(left, right)):
                    if one != two:
                        print("First difference", i, one, two, flush=True)
                        break
    if failures:
        raise RuntimeError(f"Unexpected Smooth layout differences: {failures}")
    print("Checked", len(original), "surfaces against Smooth 0.7.2", flush=True)


def main():
    if (sys.platform != "win32" or os.getenv("RUNNER_ENVIRONMENT") != "github-hosted"
            or os.getenv("GITHUB_EVENT_NAME") != "workflow_dispatch"):
        raise SystemExit("Reference runs use manual dispatch on a hosted Windows runner.")
    dist = ROOT / "target/LiquidDroid-Windows-x64"
    out = dist / "evidence/references"
    out.mkdir()
    with tempfile.TemporaryDirectory(dir=os.environ["RUNNER_TEMP"]) as work:
        tmp = Path(work)
        for name, sha in REVISIONS.items():
            print("Building", name, sha, flush=True)
            exe = clean_build(tmp, name, sha)
            measure(exe, out / name, tmp, sha)
        measure(dist / "Shell/liquiddroid-shell.exe", out / "liquiddroid", tmp, os.environ["GITHUB_SHA"])
        compare(out)


if __name__ == "__main__":
    main()

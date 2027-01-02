"""Hosted comparison of clean Smooth renderers with the built LiquidDroid shell.

The only command run on any shell binary is --render. Clean executables, icon
layers and build directories stay in the runner's temporary directory. Evidence
contains app-rendered demo panels and their layout, never a desktop capture.
"""
from pathlib import Path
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
    folder.mkdir()
    capture = {}
    for theme in ("light", "dark"):
        paper = ROOT.parent / f"gallery/art/rune_pearl_{theme}.png"
        for view in VIEWS:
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
    run(exe, "--render", "layers", layers, "scale=1", "en", *VIEWS, cwd=tmp, timeout=90)
    raw = json.loads((layers / "layers.json").read_text(encoding="utf-8"))
    views = {k: {f: v[f] for f in ("at", "radius", "spots")} for k, v in raw.items() if k != "palette"}
    for view in VIEWS:
        if not any(k.split("/")[0] == view for k in views):
            raise RuntimeError(f"No geometry for {view}")
    result = dict(revision=version, frames=capture, views=views)
    (folder / "layout.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
    print(folder.name, version, len(capture), "frames,", len(views), "surfaces", flush=True)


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


if __name__ == "__main__":
    main()

"""Assemble the standalone GPL shell from a pinned, verified upstream tree."""
from __future__ import annotations
import argparse
import os
from pathlib import Path
import subprocess
import tarfile
import tempfile
import shutil

HERE = Path(__file__).resolve().parent
REV = "ab01cff09f4b0603bb0640538bc5282001fb2d7b"
REPO = "https://github.com/fursonek/smooth.git"


def assemble(out: Path, source: Path | None):
    out.mkdir(parents=True, exist_ok=False)
    with tempfile.TemporaryDirectory() as tmp:
        if source is None:
            source = Path(tmp) / "upstream"
            subprocess.run(["git", "init", "-q", str(source)], check=True)
            subprocess.run(["git", "-C", str(source), "fetch", "-q", "--depth=1", REPO, REV], check=True)
        archive = Path(tmp) / "source.tar"
        subprocess.run(["git", "-C", str(source), "-c", "core.autocrlf=false", "archive", "-o", str(archive), REV,
                        "Cargo.lock", "Cargo.toml", "crates", "LICENSE"], check=True)
        with tarfile.open(archive) as tree:
            tree.extractall(out, filter="data")
    if (out / "LICENSE").read_text() != (HERE / "COPYING").read_text():
        raise ValueError("Upstream license mismatch")
    # Confine the patch to this newly extracted, exact Git revision.
    subprocess.run(["git", "-c", "core.autocrlf=false", "apply", "--unidiff-zero", "--whitespace=error", str(HERE / "liquid.patch")],
                   cwd=out, check=True, env=dict(os.environ, GIT_CEILING_DIRECTORIES=str(out.parent)))
    (out / "crates/shell/res/smooth.ico").unlink()
    shutil.copytree(HERE / "overlay", out, dirs_exist_ok=True)
    shutil.copytree(HERE.parent / "blood", out / "blood")
    for name in ("README.md", "prepare.py", "liquid.patch", "build.ps1", "preview-test.ps1", "film.py", "COPYING", "NOTICES.txt", "LICENSE-APACHE"):
        shutil.copyfile(HERE / name, out / name)
    print(f"LiquidDroid Shell based on Smooth {REV}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", type=Path, help="Existing, unmodified upstream checkout")
    parser.add_argument("--out", type=Path, default=HERE.parent / "target" / "shell")
    args = parser.parse_args()
    assemble(args.out.resolve(), args.source)

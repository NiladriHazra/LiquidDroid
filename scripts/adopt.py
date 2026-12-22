#!/usr/bin/env python3
"""Preview a RuneDroid installation, or apply it with --apply. Run from the extracted ZIP."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import stat
import sys
import tempfile
from typing import NamedTuple

sys.dont_write_bytecode = True
from adopt_controls import CONTROLS, _tokens, migrate, share_theme

BUNDLE = Path(__file__).resolve().parent
VENDOR = Path("vendor/runedroid")
REPO = 'apply(from = "vendor/runedroid/runedroid.settings.gradle")'
DEPENDENCY = "implementation(runedroid.compose)"


class Edit(NamedTuple):
    path: Path
    before: bytes
    after: bytes


def inside(root: Path, name: str | Path) -> Path:
    relative = Path(name)
    if relative.is_absolute() or any(
        item.startswith(".") or item == "build" or "\\" in item or ":" in item for item in relative.parts
    ):
        raise ValueError(f"Use a project-relative path without hidden or build folders: {name}")
    path = root
    for item in relative.parts:
        path /= item
        if path.is_symlink():
            raise ValueError(f"Refusing symbolic link: {path}")
    return path


def package_files(bundle: Path, project: Path) -> dict[Path, bytes]:
    inventory = json.loads(inside(bundle, "runedroid-files.json").read_bytes())
    if not isinstance(inventory, dict) or not {"runedroid.settings.gradle", "coordinate.txt", "LICENSE"} <= inventory.keys():
        raise ValueError("Incomplete package inventory. Extract a fresh RuneDroid ZIP.")
    source, dest = inside(bundle, VENDOR), inside(project, VENDOR)
    files = {}
    for name, digest in inventory.items():
        src = inside(source, name)
        data = src.read_bytes()
        if hashlib.sha256(data).hexdigest() != digest:
            raise ValueError(f"Package file changed: {name}. Extract a fresh ZIP.")
        if dest.exists():
            existing = inside(dest, name)
            if not existing.is_file() or existing.read_bytes() != data:
                raise ValueError(f"Different {VENDOR} in project. Review the existing installation before upgrading.")
        else:
            files[Path(name)] = data
    if dest.exists():
        for item in dest.rglob("*"):
            if item.is_symlink() or (not item.is_dir() and item.relative_to(dest).as_posix() not in inventory):
                raise ValueError(f"Unexpected existing vendor file: {item}. Review it first.")
    return files


def gradle_edit(path: Path, settings: bool) -> Edit | None:
    data = path.read_bytes()
    text = data.decode("utf-8")
    # Ignore instructions in comments, but keep string arguments for the Gradle settings path.
    code = " ".join(text[t.start:t.end] for t in _tokens(text))
    if settings:
        if 'apply ( from = "vendor/runedroid/runedroid.settings.gradle" )' in code:
            return None
        if '"runedroid"' in code or 'runedroid.settings.gradle' in code:
            raise ValueError(f"Check the existing runedroid version catalog or settings script in {path}")
        addition = REPO
    else:
        minimums = re.findall(r"\bminSdk(?:Version)?\s*(?:=|\()\s*(\d+)", code)
        if any(int(n) < 31 for n in minimums):
            raise ValueError(f"RuneDroid requires Android 12 (minSdk 31). Review {path} first.")
        if re.search(r"\b(?:implementation|api) \( runedroid \. compose \)", code):
            return None
        if "dev.runedroid:compose:" in code:
            raise ValueError(f"Existing RuneDroid dependency in {path}. Use one installation method.")
        addition = "dependencies {\n    " + DEPENDENCY + "\n}"
    newline = "\r\n" if "\r\n" in text else "\n"
    append = ("\n" if text.endswith("\n") else "\n\n") + addition + "\n"
    return Edit(path, data, data + append.replace("\n", newline).encode())


def sources(project: Path, modules: list[Path], selected: list[str]) -> list[Path]:
    roots = [inside(module, f"src/main/{folder}") for module in modules for folder in ("java", "kotlin")]
    if selected:
        paths = {inside(project, name) for name in selected}
        for path in paths:
            if not path.is_file() or path.suffix != ".kt" or not any(root in path.parents for root in roots):
                raise ValueError(f"Choose a main Kotlin source inside a selected module: {path}")
        return sorted(paths)
    paths = set()
    for root in roots:
        for parent, dirs, names in os.walk(root):
            folder = Path(parent)
            dirs[:] = [d for d in dirs if not d.startswith(".") and d != "build" and not (folder / d).is_symlink()]
            for name in names:
                if name.endswith(".kt") and not name.startswith("."):
                    path = inside(project, (folder / name).relative_to(project))
                    if path.is_file():
                        paths.add(path)
    return sorted(paths)


def replace(path: Path, content: bytes) -> None:
    mode = stat.S_IMODE(path.stat().st_mode)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as handle:
        temp = Path(handle.name)
        try:
            handle.write(content)
            handle.close()
            temp.chmod(mode)
            temp.replace(path)
        finally:
            temp.unlink(missing_ok=True)


def apply(project: Path, files: dict[Path, bytes], edits: list[Edit]) -> None:
    dest = project / VENDOR
    written = []
    installed = False
    created_parent = False
    with tempfile.TemporaryDirectory(prefix=".runedroid-", dir=project) as workspace:
        staged = Path(workspace) / "package"
        for name, data in files.items():
            path = staged / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
        try:
            if files:
                if not dest.parent.exists():
                    dest.parent.mkdir()
                    created_parent = True
                if inside(project, VENDOR).exists():
                    raise ValueError("The vendor directory changed during installation.")
                staged.rename(dest)
                installed = True
            for edit in edits:
                if inside(project, edit.path.relative_to(project)).read_bytes() != edit.before:
                    raise ValueError(f"Changed during installation: {edit.path}")
                replace(edit.path, edit.after)
                written.append(edit)
        except BaseException as failure:
            incomplete = []
            for edit in reversed(written):
                try:
                    if edit.path.read_bytes() == edit.after:
                        replace(edit.path, edit.before)
                    else:
                        incomplete.append(edit.path)
                except OSError:
                    incomplete.append(edit.path)
            if installed:
                try:
                    shutil.rmtree(dest)
                except OSError:
                    incomplete.append(dest)
            if created_parent:
                try:
                    dest.parent.rmdir()
                except OSError:
                    incomplete.append(dest.parent)
            if incomplete:
                raise OSError(f"{failure}. Check incomplete rollback in {', '.join(map(str, incomplete))}") from failure
            raise


def run(args: argparse.Namespace, bundle: Path) -> None:
    project = args.project.resolve(strict=True)
    modules = [inside(project, m) for m in dict.fromkeys(args.module or ["app"])]
    if len(set(modules)) != len(modules):
        raise ValueError("Specify each module once.")
    if project == bundle or bundle in project.parents:
        raise ValueError("Use --project to select your own Android project outside the extracted example.")
    files = package_files(bundle, project)
    edits = []
    for path in [project / "settings.gradle.kts", *(m / "build.gradle.kts" for m in modules)]:
        path = inside(project, path.relative_to(project))
        if not path.is_file():
            raise ValueError(f"Missing {path}. Select a Kotlin DSL Android module with --module.")
        if edit := gradle_edit(path, path.name == "settings.gradle.kts"):
            edits.append(edit)
    if files:
        print(f"Install {len(files)} verified files in {VENDOR}/")
    for edit in edits:
        print(f"Configure {edit.path.relative_to(project)}")
    paths = [] if args.setup_only else sources(project, modules, args.file)
    count = skipped = hosts = 0
    sources_to_write = {}
    for path in paths:
        before = path.read_bytes()
        result, messages = migrate(before.decode("utf-8"), only=set(args.only) if args.only else None)
        after = result.encode("utf-8")
        if before != after or b"setContent" in before:
            sources_to_write[path] = Edit(path, before, after)
        for message in messages:
            print(f"{path.relative_to(project)}:{message}")
            if ": adapted " in message:
                count += 1
            else:
                skipped += 1
    for path, edit in sources_to_write.items():
        if count and not (args.only or args.file or args.controls_only) and b"setContent" in edit.after:
            result, messages = share_theme(edit.after.decode("utf-8"))
            edit = Edit(path, edit.before, result.encode("utf-8"))
            for message in messages:
                print(f"{path.relative_to(project)}:{message}")
                if ": shared " in message:
                    hosts += 1
                else:
                    skipped += 1
        if edit.before != edit.after:
            edits.append(edit)
    if not args.setup_only:
        print(f"Scanned {len(paths)} files. {count} controls to adapt. {hosts} app hosts to add. {skipped} for manual review.")
    if not files and not edits:
        print("No edits needed.")
        return
    if not args.apply:
        print("Preview only. Run again with --apply to write these changes.")
        return
    apply(project, files, edits)
    print("Installed. Review your diff and build the selected modules.")
    if not hosts:
        print("Optional: wrap your navigation graph with RuneDroidApp { ... } inside your theme.")


def main(argv: list[str] | None = None, bundle: Path = BUNDLE) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project", type=Path, default=Path.cwd(), help="Android project root (default: current directory)")
    parser.add_argument("--module", action="append", help="Android module path, repeatable (default: app)")
    parser.add_argument("--file", action="append", default=[], help="Only adapt this project-relative .kt file, repeatable")
    parser.add_argument("--only", action="append", choices=sorted(CONTROLS), help="Limit adaptation to these names, repeatable")
    parser.add_argument("--setup-only", action="store_true", help="Install the library without changing Kotlin files")
    parser.add_argument("--controls-only", action="store_true", help="Keep the activity root unchanged")
    parser.add_argument("--apply", action="store_true", help="Write the previewed edits")
    args = parser.parse_args(argv)
    if args.setup_only and (args.only or args.file):
        parser.error("--setup-only cannot be combined with --only or --file")
    try:
        run(args, bundle.resolve())
    except (OSError, ValueError) as error:
        print(f"RuneDroid stopped: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

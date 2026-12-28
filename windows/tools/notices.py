"""Collect license texts for the locked binaries; never copy sources or local paths."""
import json
from pathlib import Path
import shutil
from subprocess import check_output
import sys

dest = Path(sys.argv[1])
target = sys.argv[2] if len(sys.argv) > 2 else "x86_64-pc-windows-msvc"
meta = json.loads(check_output(["cargo", "metadata", "--locked", "--format-version=1",
                                "--features=blood", "--filter-platform", target]))
dest.mkdir(parents=True, exist_ok=True)
entries = []
for pkg in sorted(meta["packages"], key=lambda p: p["name"]):
    if pkg["source"] is None:
        continue
    name = pkg["name"] + "-" + pkg["version"]
    entries.append(f"{name}  {pkg.get('license') or 'See license text'}  {pkg.get('repository') or ''}")
    root = Path(pkg["manifest_path"]).parent
    roots = [root]
    if pkg["source"].startswith("git+"):
        roots += [root.parent, root.parent.parent]
    for base in roots:
        files = {p for p in base.iterdir() if p.is_file() and p.name.lower().startswith(
            ("license", "licence", "notice", "copyright", "copying", "unlicense"))}
        if files:
            (dest/name).mkdir(exist_ok=True)
            for path in files:
                shutil.copyfile(path, dest/name/path.name)
            break
    else:
        print(f"Review notices for {name}")
(dest/"packages.txt").write_text("\n".join(entries)+"\n", encoding="utf8")


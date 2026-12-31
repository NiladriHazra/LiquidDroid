"""Package the built studio and local-only server without any build tools."""
from argparse import ArgumentParser
from pathlib import Path
from tempfile import NamedTemporaryFile
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile, ZipInfo

WEB = Path(__file__).resolve().parent
SITE = WEB / "build/site"


def package(destination):
    if SITE in destination.parents:
        raise ValueError("Choose an output location outside the static site")
    for relative in ("index.html", "style.css", "studio.js", "source.js", "catalog.js",
                     "type/OFL.txt", "liquiddroid-web.tgz", "liquiddroid/index.js", "liquiddroid/rune_bg.wasm",
                     "liquiddroid/rune_bg.wasm.br", "liquiddroid/rune_bg.wasm.gz",
                     "liquiddroid/licenses/dependencies.tsv", "liquiddroid/NOTICES.md"):
        if not (SITE / relative).is_file():
            raise ValueError(f"Missing {relative}. Run npm run build in web/ first.")
    files = {name: WEB / name for name in ("README.md", "NOTICES.md", "surface-guide.md", "react-guide.md", "serve.py", "Open LiquidDroid.command")}
    files["LICENSE"] = WEB.parent / "LICENSE"
    for path in SITE.rglob("*"):
        relative = path.relative_to(SITE)
        if path.is_symlink():
            raise ValueError(f"Unexpected symlink {path}")
        if not path.is_file() or any(part.startswith(".") for part in relative.parts):
            continue
        if path.suffix not in {".js", ".ts", ".svg", ".wasm", ".br", ".gz", ".html", ".css",
                               ".md", ".tsv", ".txt", ".json", ".ttf", ".webp", ".mp4", ".png", ".tgz"} and \
                not path.name.upper().startswith(("COPYING", "NOTICE", "LICENSE")):
            raise ValueError(f"Unexpected asset in build directory: {relative}")
        files["site/" + relative.as_posix()] = path
    destination.parent.mkdir(parents=True, exist_ok=True)
    with NamedTemporaryFile(dir=destination.parent, delete=False) as tmp:
        temp = Path(tmp.name)
    try:
        with ZipFile(temp, "w") as out:
            for name, path in sorted(files.items()):
                item = ZipInfo(name)
                item.create_system = 3
                item.external_attr = (0o100755 if name.endswith(".command") else 0o100644) << 16
                method = ZIP_STORED if path.suffix in {".gz", ".br", ".webp", ".mp4"} else ZIP_DEFLATED
                out.writestr(item, path.read_bytes(), compress_type=method)
        with ZipFile(temp) as archive:
            corrupt = archive.testzip()
            if corrupt:
                raise ValueError(f"Invalid archive entry {corrupt}")
        temp.replace(destination)
    finally:
        temp.unlink(missing_ok=True)
    print(f"{destination} ({len(files)} files, {destination.stat().st_size / 1048576:.1f} MiB)")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--output", default=WEB / "build/LiquidDroid-Web.zip", type=Path)
    package(parser.parse_args().output.resolve())

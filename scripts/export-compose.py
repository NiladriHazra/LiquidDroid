#!/usr/bin/env python3
"""Export a runnable Android starter with a self-contained local Maven repository."""
import hashlib
import io
import json
from pathlib import Path
import subprocess
import sys
import tempfile
from time import strftime, gmtime
from zipfile import ZIP_DEFLATED, ZipFile
from bundle_layout import INVENTORY, VENDOR, inventory, starter_files

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "dependencies/compose"
GROUP = "io.github.neoruaa.glasmio"
LIBRARIES = ["glasmio-" + s for s in ("core", "icons", "glass", "ui", "preference", "scaffold")]
ARTIFACTS = ["liquid", "compose", *LIBRARIES]
NATIVE = {"liquid": "libliquiddroid_glass.so", "glasmio-glass": "libglasmio_liquid_menu_sdf.so"}


def git(directory, *args):
    return subprocess.check_output(["git", *args], cwd=directory, text=True).strip()


def verify_aar(path, name):
    with ZipFile(path) as aar:
        if name in NATIVE:
            aar.getinfo("jni/arm64-v8a/" + NATIVE[name])
        if name == "glasmio-glass":
            aar.getinfo("jni/arm64-v8a/libliquiddroid_optics.so")
        with ZipFile(io.BytesIO(aar.read("classes.jar"))) as classes:
            if name in LIBRARIES:
                for notice in ("LICENSE", "THIRD_PARTY_NOTICES.md", "licenses/Apache-2.0.txt"):
                    if classes.read(f"META-INF/glasmio/{name}/{notice}") != (SOURCE / notice).read_bytes():
                        raise SystemExit(f"{name} contains an outdated {notice}")
            elif name == "liquid":
                for notice in (ROOT / "docs/licenses").glob("*.txt"):
                    if classes.read(notice.name) != notice.read_bytes():
                        raise SystemExit(f"{name} contains an outdated {notice.name}")


def add_module(bundle, name, versions):
    group = GROUP if name in LIBRARIES else "dev.liquiddroid"
    version = versions[group]
    build = (SOURCE if name in LIBRARIES else ROOT / "library") / name / "build"
    release = build / "publications/release"
    aar = build / f"outputs/aar/{name}-release.aar"
    verify_aar(aar, name)
    directory = f"{VENDOR}maven/{group.replace('.', '/')}/{name}/{version}"
    base = f"{name}-{version}"
    metadata = json.loads((release / "module.json").read_bytes())
    component = metadata["component"]
    if (component["group"], component["module"], component["version"]) != (group, name, version):
        raise SystemExit(f"Unexpected component coordinates for {name}")
    # The dependency also generates source and Javadoc variants. Only ship
    # binary variants and their original attributes, constraints and hashes.
    metadata["variants"] = [
        v for v in metadata["variants"] if v["attributes"].get("org.gradle.category") != "documentation"
    ]
    digest = hashlib.sha256(aar.read_bytes()).hexdigest()
    files = [f for v in metadata["variants"] for f in v.get("files", [])]
    if not files or any(f["url"] != base + ".aar" or f["sha256"] != digest for f in files):
        raise SystemExit(f"Release metadata did not match {aar}")
    for variant in metadata["variants"]:
        for dep in variant.get("dependencies", []):
            if dep["group"] in versions:
                requirement = dep.get("version", {})
                if requirement.get("strictly", requirement.get("requires")) != versions[dep["group"]]:
                    raise SystemExit(f"Unpinned dependency in {name}: {dep['module']}")
    bundle.write(aar, f"{directory}/{base}.aar")
    bundle.write(release / "pom-default.xml", f"{directory}/{base}.pom")
    bundle.writestr(f"{directory}/{base}.module", json.dumps(metadata, indent=2) + "\n")


def main():
    pin = git(ROOT, "rev-parse", "HEAD:dependencies/compose")
    if (not (SOURCE / "settings.gradle.kts").is_file()
            or git(SOURCE, "rev-parse", "HEAD") != pin or git(SOURCE, "status", "--porcelain")):
        raise SystemExit("Initialize a clean pinned dependency with git submodule update --init --recursive")
    properties = dict(line.split("=", 1) for line in (SOURCE / "gradle.properties").read_text().splitlines()
                      if "=" in line)
    # Version the host-selected icon set along with the source pin. A new
    # local version also avoids stale Gradle caches during working tree edits.
    stamp = strftime("%Y%m%d%H%M%S", gmtime())
    version = f"0.3.0-local.{stamp}"
    source_version = f"{properties['VERSION_NAME']}-ld.{pin[:12]}.{stamp}"
    versions = {"dev.liquiddroid": version, GROUP: source_version}
    command = ["./scripts/liquiddroid", "--no-daemon", "-I", "scripts/export-compose.gradle",
               *sys.argv[1:], f"-PruneExportVersion={version}", f"-PVERSION_NAME={source_version}"]
    for name in ARTIFACTS:
        project = (":compose-source:" if name in LIBRARIES else ":") + name
        # We only ship the binary variants. Keep the normal publication tasks
        # intact while avoiding six unused documentation sites on every export.
        if name in LIBRARIES:
            command.extend(["-x", f"{project}:javaDocReleaseGeneration"])
        for task in ("bundleReleaseAar", "generatePomFileForReleasePublication", "generateMetadataFileForReleasePublication"):
            command.append(f"{project}:{task}")
    subprocess.run(command, cwd=ROOT, check=True)
    target = ROOT / "build/deliverables/LiquidDroid-Compose-arm64.zip"
    target.parent.mkdir(parents=True, exist_ok=True)
    coordinate = f"dev.liquiddroid:compose:{version}"
    with tempfile.TemporaryDirectory(dir=target.parent) as temp:
        archive = Path(temp) / target.name
        with ZipFile(archive, "w", compression=ZIP_DEFLATED, compresslevel=1) as bundle:
            for name in ARTIFACTS:
                add_module(bundle, name, versions)
            bundle.writestr(VENDOR + "coordinate.txt", coordinate + "\n")
            bundle.writestr(VENDOR + "compose-source-revision.txt", pin + "\n")
            for name, source in starter_files().items():
                bundle.write(source, name)
            bundle.writestr(INVENTORY, inventory(bundle))
        archive.replace(target)
    print(f"{target}\n{coordinate}")


if __name__ == "__main__":
    main()

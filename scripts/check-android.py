#!/usr/bin/env python3
"""Check a built arm64 AAR and the minified gallery APK before distributing either."""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
from zipfile import ZipFile

from bundle_layout import INVENTORY, VENDOR, inventory, starter_files

ROOT = Path(__file__).resolve().parents[1]
SOURCE_GROUP = "io.github.neoruaa.glasmio"
COMPONENTS = ("core", "glass", "ui", "icons", "preference", "scaffold")


def check(ok, message):
    if not ok:
        raise SystemExit(message)


def unique_entries(archive):
    entries = archive.namelist()
    check(len(entries) == len(set(entries)), "Duplicate archive entry")
    return set(entries)


def source_revision():
    return subprocess.check_output(
        ["git", "rev-parse", "HEAD:dependencies/compose"], cwd=ROOT, text=True,
    ).strip()


def module_path(group, module, version):
    return f"{VENDOR}maven/{group.replace('.', '/')}/{module}/{version}/{module}-{version}"


def verify_module(repo, group, module, versions):
    version = versions[group, module]
    base = module_path(group, module, version)
    path = base + ".aar"
    data = json.loads(repo.read(base + ".module"))
    component = data["component"]
    check((component["group"], component["module"], component["version"]) == (group, module, version),
          f"Incorrect component metadata for {module}")
    digest = hashlib.sha256(repo.read(path)).hexdigest()
    size = repo.getinfo(path).file_size
    usages = set()
    for variant in data["variants"]:
        usages.add(variant["attributes"]["org.gradle.usage"])
        files = variant["files"]
        check(len(files) == 1, f"Expected one AAR in each variant of {module}")
        item = files[0]
        check(item["name"] == item["url"] == f"{module}-{version}.aar", f"Incorrect AAR link for {module}")
        check(item["sha256"] == digest and item.get("size", size) == size,
              f"AAR digest or size mismatch for {module}")
        for dep in variant.get("dependencies", []):
            if dep["group"] in ("dev.runedroid", SOURCE_GROUP):
                target = (dep["group"], dep["module"])
                requirement = dep["version"]
                required = requirement.get("strictly", requirement.get("requires"))
                check(target in versions and required == versions[target],
                      f"Unresolved bundle dependency in {module}: {dep['module']}")
    check(usages == {"java-api", "java-runtime"}, f"Missing API or runtime variant for {module}")


def verify_bundle(bundle, aar):
    """Check the standalone starter and its vendored Maven repository together."""
    with ZipFile(bundle) as repo:
        entries = unique_entries(repo)
        check(repo.testzip() is None, "Damaged Compose bundle")
        starter = starter_files()
        for name, source in starter.items():
            check(name in entries, f"Missing starter file: {name}")
            check(repo.read(name) == source.read_bytes(), f"Starter file differs from checkout: {name}")
        coordinate_path = VENDOR + "coordinate.txt"
        pin_path = VENDOR + "compose-source-revision.txt"
        check({coordinate_path, pin_path} <= entries, "Missing bundle coordinates or pin")
        pin = source_revision()
        check(repo.read(pin_path).decode().strip() == pin,
              "Bundle Compose source does not match the checkout")
        coordinate = repo.read(coordinate_path).decode().strip().split(":")
        check(len(coordinate) == 3 and coordinate[:2] == ["dev.runedroid", "compose"],
              "Unexpected Compose coordinate")
        version = coordinate[2]
        check(re.fullmatch(r"[\w.+-]+-local\.\d{14}", version), "Unexpected local export version")
        properties = (ROOT / "dependencies/compose/gradle.properties").read_text()
        match = re.search(r"^VERSION_NAME=(\S+)$", properties, re.MULTILINE)
        check(match, "Missing Compose source version")
        source_version = f"{match[1]}-rd.{pin[:12]}.{version.rsplit('.', 1)[1]}"
        versions = {("dev.runedroid", name): version for name in ("compose", "liquid")}
        versions.update({(SOURCE_GROUP, "glasmio-" + name): source_version for name in COMPONENTS})
        expected = set(starter) | {coordinate_path, pin_path, INVENTORY}
        for (group, module), revision in versions.items():
            base = module_path(group, module, revision)
            expected.update(base + "." + ext for ext in ("aar", "module", "pom"))
        missing = expected - entries
        check(not missing, f"Missing bundle files: {sorted(missing)}")
        extra = entries - expected
        check(not extra, f"Unexpected starter bundle entries: {sorted(extra)}")
        for group, module in versions:
            try:
                verify_module(repo, group, module, versions)
            except (KeyError, ValueError, TypeError, AttributeError) as exc:
                raise SystemExit(f"Invalid Gradle module metadata for {module}: {exc}") from exc
        path = module_path("dev.runedroid", "liquid", version) + ".aar"
        check(repo.read(path) == aar.read_bytes(), "Bundle and standalone Rune AAR differ")
        check(repo.read(INVENTORY) == inventory(repo), "Invalid installer inventory")
        print("Verified starter files, eight modules and their source pin. Compose bundle and standalone Rune AAR agree")


def verify(aar, apk):
    sdk = Path(os.environ["ANDROID_HOME"])
    tools = sdk / "build-tools" / "37.0.0"
    ndk = Path(os.environ.get("ANDROID_NDK_HOME", sdk / "ndk" / "27.1.12297006"))
    readelf = next((ndk / "toolchains/llvm/prebuilt").glob("*/bin/llvm-readelf"))
    library = "arm64-v8a/librunedroid_glass.so"
    licenses = Path(__file__).resolve().parents[1] / "docs" / "licenses"
    with ZipFile(aar) as archive, ZipFile(apk) as demo:
        unique_entries(archive)
        unique_entries(demo)
        libs = [name for name in demo.namelist() if name.startswith("lib/") and name.endswith(".so")]
        check(libs and all(name.startswith("lib/arm64-v8a/") for name in libs), f"Unexpected APK libraries {libs}")
        check(archive.read("jni/" + library) == demo.read("lib/" + library), "AAR and demo native libraries differ")
        rules = archive.read("proguard.txt").decode()
        for cls in ("dev.rune.**", "dev.runedroid.liquid.NativeScene", "dev.runedroid.series.NativeSeries"):
            check(f"-keep class {cls} " in rules, f"Missing consumer keep rule for {cls}")
        with ZipFile(io.BytesIO(archive.read("classes.jar"))) as classes:
            for notice in sorted(licenses.glob("*.txt")):
                original = notice.read_bytes()
                check(classes.read(notice.name) == original == demo.read(notice.name), f"Missing notice {notice}")
        source = licenses.parents[1] / "dependencies" / "compose"
        for component in COMPONENTS:
            for notice in ("LICENSE", "THIRD_PARTY_NOTICES.md", "licenses/Apache-2.0.txt"):
                path = f"META-INF/glasmio/glasmio-{component}/{notice}"
                check(demo.read(path) == (source / notice).read_bytes(), f"Missing or outdated notice {path}")
        check("lib/arm64-v8a/libglasmio_liquid_menu_sdf.so" in libs, "Missing native menu contour library")
        import tempfile
        with tempfile.TemporaryDirectory() as out:
            for entry in libs:
                path = Path(out) / Path(entry).name
                path.write_bytes(demo.read(entry))
                output = subprocess.check_output([readelf,"-lW",path], text=True)
                segments = [int(line.split()[-1], 16) for line in output.splitlines() if line.lstrip().startswith("LOAD ")]
                check(segments and min(segments) >= 16384, f"{entry} has insufficient ELF alignment")
                if entry == "lib/" + library:
                    symbols = subprocess.check_output([readelf,"--dyn-syms","--wide",path], text=True)
                    for symbol in [
                        "JNI_OnLoad", "Java_dev_runedroid_liquid_NativeScene_submit",
                        "Java_dev_runedroid_liquid_NativeScene_events",
                        "Java_dev_runedroid_liquid_NativeScene_appearance",
                        "Java_dev_runedroid_liquid_NativeScene_drawnFrames",
                    ]:
                        check(symbol in symbols, f"Missing {symbol}")
                print(f"{path.name} passed ELF checks ({len(segments)} segments)")
    subprocess.run([tools / "zipalign", "-c", "-P", "16", "4", apk], check=True)
    subprocess.run([tools / "apksigner", "verify", apk], check=True)
    print("AAR, notices, APK alignment and signature verified")

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--aar", type=Path, default=Path("liquid/build/outputs/aar/liquid-release.aar"))
    parser.add_argument("--apk", type=Path, default=Path("gallery/build/outputs/apk/demo/gallery-demo.apk"))
    parser.add_argument("--bundle", type=Path, help="Also verify the exported Compose ZIP against this AAR")
    args = parser.parse_args()
    verify(args.aar, args.apk)
    if args.bundle:
        verify_bundle(args.bundle, args.aar)

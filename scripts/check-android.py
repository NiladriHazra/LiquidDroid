#!/usr/bin/env python3
"""Check a built arm64 AAR and the minified gallery APK before distributing either."""
import argparse
import io
import os
from pathlib import Path
import subprocess
from zipfile import ZipFile

def check(ok, message):
    if not ok:
        raise SystemExit(message)

def verify_bundle(bundle, aar):
    """Catch stale exports before mixing a new Gallery with an old local repository."""
    with ZipFile(bundle) as repo:
        check(repo.testzip() is None, "Damaged Compose bundle")
        coordinate = repo.read("coordinate.txt").decode().strip().split(":")
        check(len(coordinate) == 3 and coordinate[:2] == ["dev.runedroid", "compose"],
              "Unexpected Compose coordinate")
        version = coordinate[2]
        for module in ("compose", "liquid"):
            base = f"maven/dev/runedroid/{module}/{version}/{module}-{version}"
            for extension in ("aar", "module", "pom"):
                check(f"{base}.{extension}" in repo.namelist(), f"Missing {module} {extension}")
        path = f"maven/dev/runedroid/liquid/{version}/liquid-{version}.aar"
        check(repo.read(path) == aar.read_bytes(), "Bundle and standalone Rune AAR differ")
        print("Compose bundle and standalone Rune AAR agree")

def verify(aar, apk):
    sdk = Path(os.environ["ANDROID_HOME"])
    tools = sdk / "build-tools" / "37.0.0"
    ndk = Path(os.environ.get("ANDROID_NDK_HOME", sdk / "ndk" / "27.1.12297006"))
    readelf = next((ndk / "toolchains/llvm/prebuilt").glob("*/bin/llvm-readelf"))
    library = "arm64-v8a/librunedroid_glass.so"
    licenses = Path(__file__).resolve().parents[1] / "docs" / "licenses"
    with ZipFile(aar) as archive, ZipFile(apk) as demo:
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
        for component in ("core", "glass", "ui", "icons", "preference", "scaffold"):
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
                    for symbol in ["JNI_OnLoad", "Java_dev_runedroid_liquid_NativeScene_submit", "Java_dev_runedroid_liquid_NativeScene_events", "Java_dev_runedroid_liquid_NativeScene_appearance"]:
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

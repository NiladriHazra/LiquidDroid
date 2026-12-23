#!/usr/bin/env python3
"""Verify the starter and an independent Material 3 consumer from a locally exported ZIP."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
BUNDLE = ROOT / "build/deliverables/LiquidDroid-Compose-arm64.zip"


def snapshot(root):
    paths = [root / "settings.gradle.kts", root / "app/build.gradle.kts"]
    for folder in ("app/src", "vendor"):
        paths.extend(p for p in (root / folder).rglob("*") if p.is_file())
    return {p: hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}


def fixture(starter, project):
    src = project / "app/src/main"
    src.mkdir(parents=True)
    shutil.copytree(starter / "gradle", project / "gradle")
    for name in ("gradlew", "gradlew.bat", "gradle.properties"):
        shutil.copy2(starter / name, project / name)
    settings = (starter / "settings.gradle.kts").read_text().split("apply(from")[0]
    (project / "settings.gradle.kts").write_text(settings + 'rootProject.name = "Consumer"\ninclude(":app")\n')
    gradle = (starter / "build.gradle.kts").read_text().replace("dev.liquiddroid.starter", "dev.liquiddroid.consumer")
    (project / "app/build.gradle.kts").write_text(gradle.replace(
        "    implementation(liquiddroid.compose)",
        '    implementation(platform("androidx.compose:compose-bom:2026.09.00"))\n'
        '    implementation("androidx.compose.material3:material3:1.4.0")'))
    manifest = (starter / "src/main/AndroidManifest.xml").read_text()
    (src / "AndroidManifest.xml").write_text(manifest.replace("LiquidDroid Starter", "Consumer Example"))
    for folder in ("mipmap-anydpi-v26", "drawable"):
        shutil.copytree(starter / "src/main/res" / folder, src / "res" / folder)
    screen = src / "kotlin/dev/liquiddroid/consumer/MainActivity.kt"
    screen.parent.mkdir(parents=True)
    shutil.copy2(ROOT / "scripts/fixtures/MaterialActivity.kt", screen)
    return screen


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True, help="Fresh build directory")
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    starter = output / "starter"
    project = output / "project"
    with zipfile.ZipFile(BUNDLE) as z:
        z.extractall(starter)
    (starter / "gradlew").chmod(0o755)
    screen = fixture(starter, project)

    def install(*options):
        result = subprocess.check_output([sys.executable, str(starter / "adopt.py"), "--project", ".", *options],
                                         cwd=project, text=True)
        print(result, flush=True)
        return result

    def build(path, *tasks):
        flags = ["--offline"] if args.offline else []
        subprocess.run(["./gradlew", "--no-daemon", "--max-workers=1", *flags, *tasks], cwd=path, check=True)

    original = snapshot(project)
    assert "1 controls to adapt" in install("--only", "Switch")
    assert original == snapshot(project)
    assert "11 controls to adapt" in install()
    assert original == snapshot(project)
    assert "1 app hosts" in install("--apply")
    migrated = screen.read_text()
    assert "Button(onClick = save, colors = ButtonDefaults.buttonColors())" in migrated
    assert "onCheckedChange = { enabled = it }" in migrated
    assert "dev.liquiddroid.compose.material3.FilledTonalButton as QuietButton" in migrated
    assert "dev.liquiddroid.compose.LiquidDroidApp" in migrated
    installed = snapshot(project)
    assert "No edits needed" in install("--apply")
    assert installed == snapshot(project)
    print("Preview, scoped selection, migration and second pass verified.", flush=True)
    paired = starter / "examples/paired"
    android = screen.parent / "SettingsScreen.kt"
    shutil.copy2(paired / "android/SettingsScreen.kt", android)
    swift = paired / "ios/SettingsView.swift"
    reference = swift.read_bytes()
    plan = output / "migration.json"
    preview = snapshot(project)
    install("--ios", str(swift), "--report", str(plan))
    first = json.loads(plan.read_bytes())
    assert first["summary"] == {"ready": 4, "review": 1, "android_only": 12}
    assert all(Path(control["file"]).name == screen.name for control in first["android_only"])
    assert preview == snapshot(project)
    install("--ios", str(swift), "--apply")
    result = android.read_text()
    assert "FilledTonalButton(onClick = onPreview" in result and "Button(onClick = onSave" in result
    assert "DatePicker(state = start" in result
    assert screen.read_text() == migrated
    once = snapshot(project)
    install("--ios", str(swift), "--apply")
    assert snapshot(project) == once and swift.read_bytes() == reference
    # The worked example scopes this manual change to a calendar-only, unrestricted picker.
    shutil.copy2(paired / "reviewed/ReviewedCalendar.kt", screen.parent)
    android.write_text(result.replace("DatePicker(state = start", "ReviewedCalendar(state = start")
                       .replace("import androidx.compose.material3.DatePicker\n", ""))
    reviewed = output / "reviewed.json"
    finished = snapshot(project)
    install("--ios", str(swift), "--report", str(reviewed), "--apply")
    after = json.loads(reviewed.read_bytes())
    assert after["summary"] == {"existing": 5, "android_only": 12}
    assert first["android_only"] == after["android_only"]
    assert finished == snapshot(project) and swift.read_bytes() == reference
    print("Verified all five controls after the calendar review. Repeat application made no edits.", flush=True)
    build(project, ":app:assembleDebug", ":app:lintDebug")
    build(starter, "assembleDebug", "lintDebug")


if __name__ == "__main__":
    if not __debug__:
        raise SystemExit("Verification needs Python assertions. Remove -O.")
    main()

"""Release ZIP paths. Ship only source files from this explicit list."""
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
VENDOR = "vendor/liquiddroid/"
INVENTORY = "liquiddroid-files.json"


def inventory(bundle: ZipFile) -> bytes:
    files = {name[len(VENDOR):]: hashlib.sha256(bundle.read(name)).hexdigest()
             for name in bundle.namelist() if name.startswith(VENDOR)}
    return (json.dumps(files, sort_keys=True, indent=2) + "\n").encode()


def starter_files() -> dict[str, Path]:
    starter = ROOT / "examples/android"
    files = {name: ROOT / name for name in (
        "gradlew", "gradlew.bat", "gradle/wrapper/gradle-wrapper.jar",
        "gradle/wrapper/gradle-wrapper.properties", "LICENSE",
    )}
    for name in (
        "build.gradle.kts", "settings.gradle.kts", "gradle.properties",
        "src/main/AndroidManifest.xml", "src/main/kotlin/dev/liquiddroid/starter/MainActivity.kt",
    ):
        files[name] = starter / name
    files["README.md"] = ROOT / "docs/local-bundle.md"
    files["AGENTS.md"] = ROOT / "docs/agent-starter.md"
    for name in (
        ".agents/skills/liquid-glass/SKILL.md", ".agents/skills/liquiddroid-port/SKILL.md", "docs/swiftui-controls.md",
        "examples/paired/README.md", "examples/paired/ios/SettingsView.swift",
        "examples/paired/android/SettingsScreen.kt", "examples/paired/reviewed/ReviewedCalendar.kt",
    ):
        files[name] = ROOT / name
    for name in ("adopt.py", "adopt_controls.py", "android_inventory.py", "swift_reference.py", "parity.py"):
        files[name] = ROOT / "scripts" / name
    files["src/main/res/drawable-nodpi/lagoon.jpg"] = ROOT / "library/glass/assets/lagoon.jpg"
    for icon in ("mipmap-anydpi-v26/ic_launcher.xml", "drawable/prism.xml",
                 "drawable/prism_mono.xml", "drawable/prism_background.xml"):
        resource = "src/main/res/" + icon
        files[resource] = ROOT / "gallery" / resource
    files[VENDOR + "liquiddroid.settings.gradle"] = ROOT / "scripts/liquiddroid.settings.gradle"
    files[VENDOR + "LICENSE"] = ROOT / "LICENSE"
    for notice in sorted((ROOT / "docs/licenses").glob("*.txt")):
        files[VENDOR + "licenses/" + notice.name] = notice
    for name in ("LICENSE", "THIRD_PARTY_NOTICES.md", "licenses/Apache-2.0.txt"):
        files[VENDOR + "compose-source/" + name] = ROOT / "dependencies/compose" / name
    return files

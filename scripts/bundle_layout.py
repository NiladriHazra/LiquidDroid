"""Release ZIP paths. Ship only source files from this explicit list."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VENDOR = "vendor/runedroid/"


def starter_files() -> dict[str, Path]:
    starter = ROOT / "examples/android"
    files = {name: ROOT / name for name in (
        "gradlew", "gradlew.bat", "gradle/wrapper/gradle-wrapper.jar",
        "gradle/wrapper/gradle-wrapper.properties", "LICENSE",
    )}
    for name in (
        "build.gradle.kts", "settings.gradle.kts", "gradle.properties",
        "src/main/AndroidManifest.xml", "src/main/kotlin/dev/runedroid/starter/MainActivity.kt",
    ):
        files[name] = starter / name
    files["README.md"] = ROOT / "docs/local-bundle.md"
    files["src/main/res/drawable-nodpi/lagoon.jpg"] = ROOT / "glass/assets/lagoon.jpg"
    files[VENDOR + "runedroid.settings.gradle"] = ROOT / "scripts/runedroid.settings.gradle"
    files[VENDOR + "LICENSE"] = ROOT / "LICENSE"
    for notice in sorted((ROOT / "docs/licenses").glob("*.txt")):
        files[VENDOR + "licenses/" + notice.name] = notice
    for name in ("LICENSE", "THIRD_PARTY_NOTICES.md", "licenses/Apache-2.0.txt"):
        files[VENDOR + "compose-source/" + name] = ROOT / "dependencies/compose" / name
    return files

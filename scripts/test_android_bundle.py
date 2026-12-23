"""Exercise the export checker without an Android SDK or generated artifacts."""
import hashlib
import importlib.util
from io import BytesIO
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import warnings
from zipfile import ZipFile

spec = importlib.util.spec_from_file_location("check_android", Path(__file__).with_name("check-android.py"))
checker = importlib.util.module_from_spec(spec)
spec.loader.exec_module(checker)

PIN = "abc12345" * 5
VERSION = "0.1.0-local.20261221000000"
SOURCE = f"0.1.7-ld.{PIN[:12]}.20261221000000"
VENDOR = "vendor/liquiddroid/"
HELPER = VENDOR + "liquiddroid.settings.gradle"
NATIVE = {"libliquiddroid_optics.so": b"optics", "libglasmio_liquid_menu_sdf.so": b"field"}


def native_archive(folder, files):
    data = BytesIO()
    with ZipFile(data, "w") as z:
        for name, content in files.items():
            z.writestr(f"{folder}/arm64-v8a/{name}", content)
    return data.getvalue()


class BundleTest(unittest.TestCase):
    def setUp(self):
        workspace = tempfile.TemporaryDirectory(dir=Path(__file__).resolve().parent)
        self.addCleanup(workspace.cleanup)
        root = Path(workspace.name)
        source = root / "dependencies/compose"
        source.mkdir(parents=True)
        (source / "gradle.properties").write_text("VERSION_NAME=0.1.7\n")
        self.aar = root / "standalone.aar"
        self.aar.write_bytes(b"liquid")
        self.apk = root / "gallery.apk"
        self.apk.write_bytes(native_archive("lib", NATIVE))
        self.starter = {"settings.gradle.kts": root / "settings.gradle.kts",
                        HELPER: root / "liquiddroid.settings.gradle"}
        self.files = {VENDOR + "coordinate.txt": "dev.liquiddroid:compose:" + VERSION,
                      VENDOR + "compose-source-revision.txt": PIN}
        for name, path in self.starter.items():
            path.write_text("// " + name + "\n")
            self.files[name] = path.read_bytes()
        modules = ["compose", "liquid"] + ["glasmio-" + c for c in checker.COMPONENTS]
        for name in modules:
            group, version = ("dev.liquiddroid", VERSION)
            if name.startswith("glasmio-"):
                group, version = checker.SOURCE_GROUP, SOURCE
            base = f"{name}-{version}"
            path = f"{VENDOR}maven/{group.replace('.', '/')}/{name}/{version}/{base}"
            data = native_archive("jni", NATIVE) if name == "glasmio-glass" else name.encode()
            artifact = dict(name=base + ".aar", url=base + ".aar", size=len(data),
                            sha256=hashlib.sha256(data).hexdigest())
            self.files[path + ".aar"] = data
            self.files[path + ".pom"] = "<project/>"
            self.files[path + ".module"] = json.dumps(dict(
                component=dict(group=group, module=name, version=version),
                variants=[dict(attributes={"org.gradle.usage": usage}, files=[artifact])
                          for usage in ("java-api", "java-runtime")],
            ))
            if name == "glasmio-ui":
                self.ui = path

    def verify(self, duplicate=False):
        data = BytesIO()
        with ZipFile(data, "w") as z:
            for name, content in self.files.items():
                z.writestr(name, content)
            if checker.INVENTORY not in self.files:
                z.writestr(checker.INVENTORY, checker.inventory(z))
            if duplicate:
                with warnings.catch_warnings():
                    warnings.simplefilter("ignore", UserWarning)
                    z.writestr(VENDOR + "coordinate.txt", self.files[VENDOR + "coordinate.txt"])
        with patch.object(checker, "ROOT", self.aar.parent), \
                patch.object(checker, "source_revision", return_value=PIN), \
                patch.object(checker, "starter_files", return_value=self.starter):
            checker.verify_bundle(data, self.aar, self.apk)

    def test_complete_export(self):
        self.verify()

    def test_rejects_missing_native_libraries_on_either_side(self):
        for name in NATIVE:
            partial = {k: v for k, v in NATIVE.items() if k != name}
            with self.subTest(apk=name), self.assertRaisesRegex(SystemExit, "Missing native library lib/"):
                self.apk.write_bytes(native_archive("lib", partial))
                self.verify()
            self.apk.write_bytes(native_archive("lib", NATIVE))
            with self.subTest(aar=name), self.assertRaisesRegex(SystemExit, "Missing native library jni/"):
                checker.verify_glass(native_archive("jni", partial), self.apk)

    def test_stale_library_alongside_renamed_one(self):
        self.apk.write_bytes(native_archive("lib", {**NATIVE, "librunedroid_optics.so": b"old"}))
        with self.assertRaisesRegex(SystemExit, "Stale native library"):
            self.verify()

    def test_optics_must_match_without_stripping(self):
        self.apk.write_bytes(native_archive("lib", {**NATIVE, checker.OPTICS: b"old"}))
        with patch.object(checker, "strip_field") as strip, self.assertRaisesRegex(SystemExit, checker.OPTICS):
            self.verify()
        strip.assert_not_called()

    def test_field_ignores_only_debug_stripping(self):
        with patch.object(checker, "strip_field", side_effect=lambda data: data.removesuffix(b":debug")):
            self.apk.write_bytes(native_archive("lib", {**NATIVE, checker.FIELD: b"field:debug"}))
            self.verify()
            self.apk.write_bytes(native_archive("lib", {**NATIVE, checker.FIELD: b"changed:debug"}))
            with self.assertRaisesRegex(SystemExit, checker.FIELD):
                self.verify()

    def test_stale_installer_inventory(self):
        self.files[checker.INVENTORY] = "{}"
        with self.assertRaisesRegex(SystemExit, "installer inventory"):
            self.verify()

    def test_missing_starter_helper(self):
        del self.files[HELPER]
        with self.assertRaisesRegex(SystemExit, "Missing starter file: " + HELPER):
            self.verify()

    def test_changed_starter_helper(self):
        self.files[HELPER] = b"// stale repository configuration\n"
        with self.assertRaisesRegex(SystemExit, "Starter file differs from checkout: " + HELPER):
            self.verify()

    def test_unexpected_starter_file(self):
        self.files["local.properties"] = b""
        with self.assertRaisesRegex(SystemExit, "Unexpected starter bundle entries"):
            self.verify()

    def test_repository_must_live_under_vendor(self):
        self.files["coordinate.txt"] = self.files.pop(VENDOR + "coordinate.txt")
        with self.assertRaisesRegex(SystemExit, "Missing bundle coordinates"):
            self.verify()

    def test_missing_source_artifact(self):
        del self.files[self.ui + ".pom"]
        with self.assertRaisesRegex(SystemExit, "Missing bundle files"):
            self.verify()

    def test_wrong_revision_and_duplicate(self):
        with self.assertRaisesRegex(SystemExit, "Duplicate archive entry"):
            self.verify(duplicate=True)
        self.files[VENDOR + "compose-source-revision.txt"] = PIN[:-1] + "0"
        with self.assertRaisesRegex(SystemExit, "source does not match"):
            self.verify()

    def test_replaced_aar(self):
        self.files[self.ui + ".aar"] = b"glasmio-xx"
        with self.assertRaisesRegex(SystemExit, "digest or size mismatch"):
            self.verify()

    def test_malformed_runtime_variant(self):
        path = self.ui + ".module"
        original = self.files[path]
        for field, value in (("url", "wrong.aar"), ("size", 0), ("sha256", "0" * 64)):
            with self.subTest(field=field), self.assertRaises(SystemExit):
                metadata = json.loads(original)
                metadata["variants"][1]["files"][0][field] = value
                self.files[path] = json.dumps(metadata)
                self.verify()

    def test_mixed_dependency_versions(self):
        path = self.ui + ".module"
        metadata = json.loads(self.files[path])
        metadata["variants"][0]["dependencies"] = [
            dict(group=checker.SOURCE_GROUP, module="glasmio-glass", version=dict(requires="old"))
        ]
        self.files[path] = json.dumps(metadata)
        with self.assertRaisesRegex(SystemExit, "Unresolved bundle dependency"):
            self.verify()


if __name__ == "__main__":
    unittest.main()

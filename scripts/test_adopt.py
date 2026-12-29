"""Check the public installer in temporary Android projects, without invoking a build."""
from contextlib import redirect_stderr, redirect_stdout
import hashlib
import io
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import adopt


class InstallerTest(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory(dir=Path(__file__).parent)
        self.addCleanup(temp.cleanup)
        self.bundle = Path(temp.name) / "bundle"
        self.root = Path(temp.name) / "Android App"
        self.vendor = self.root / adopt.VENDOR
        payload = self.bundle / adopt.VENDOR
        inventory = {}
        for item in ("LICENSE", "coordinate.txt", "liquiddroid.settings.gradle", "maven/sample.aar"):
            target = payload / item
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(item)
            inventory[item] = hashlib.sha256(target.read_bytes()).hexdigest()
        (self.bundle / "liquiddroid-files.json").write_text(json.dumps(inventory))
        self.path = "app/src/main/kotlin/Screen.kt"
        self.screen = self.root / self.path
        self.screen.parent.mkdir(parents=True)
        self.screen.write_bytes(
            b"import androidx.compose.material3.*\r\n"
            b"@Composable fun Screen() {\r\n"
            b"    Button(onClick = ::save) { Text(\"Save\") }\r\n"
            b"    Switch(checked, ::setChecked)\r\n"
            b"    Button(colors = special, onClick = ::close) {}\r\n"
            b"}\r\n"
        )
        self.module = self.root / "app/build.gradle.kts"
        self.module.write_bytes(b"android { defaultConfig { minSdk = 31 } }\r\n// implementation(liquiddroid.compose)\r\n")
        self.settings = self.root / "settings.gradle.kts"
        self.settings.write_text("// " + adopt.REPO + '\ninclude(":app")')
        self.original = self.snapshot()

    def snapshot(self):
        return {p: p.read_bytes() for p in self.root.rglob("*") if p.is_file() and not p.is_symlink()}

    def invoke(self, *options, expected=0):
        output = io.StringIO()
        with redirect_stderr(output), redirect_stdout(output):
            code = adopt.main(["--project", str(self.root), *options], bundle=self.bundle)
        self.assertEqual(code, expected, output.getvalue())
        return output.getvalue()

    def test_previous_installation_requires_migration(self):
        for path, code in (
            (self.settings, 'apply(from = "vendor/runedroid/runedroid.settings.gradle")'),
            (self.module, 'implementation(runedroid.compose)'),
            (self.module, 'api("dev.runedroid:liquid:0.2.0")'),
            (self.module, 'implementation(libs.runedroid.compose)'),
            (self.module, 'api(project(":runedroid:liquid"))'),
            (self.module, 'implementation(projects.runedroid.liquid)'),
        ):
            with self.subTest(source=code):
                path.write_text(code)
                with self.assertRaisesRegex(ValueError, "Existing RuneDroid installation"):
                    adopt.gradle_edit(path, path == self.settings)
                self.assertEqual(path.read_text(), code)

    def test_standalone_or_mixed_install_stops_before_any_write(self):
        for declaration, reason in (
            ('implementation(files("libs/RuneDroid-Liquid-arm64.aar"))', "Standalone Rune AAR"),
            ('api(files("""../shared/LiquidDroid-Liquid-arm64.aar"""))', "Standalone Rune AAR"),
            ('implementation(files("LiquidDroid-Liquid-arm64.aar"))', "Standalone Rune AAR"),
            (r'api(files("..\\libs\\RuneDroid-Liquid-arm64.aar"))', "Standalone Rune AAR"),
            ('implementation("dev.liquiddroid:liquid:0.3.0")', "Existing LiquidDroid dependency"),
            ('api(libs.liquiddroid.compose)', "Existing LiquidDroid dependency"),
        ):
            with self.subTest(declaration=declaration):
                self.module.write_text(f"dependencies {{ implementation(liquiddroid.compose)\n {declaration} }}")
                before = self.snapshot()
                self.assertIn(reason, self.invoke("--apply", expected=1))
                self.assertEqual(before, self.snapshot())

    def test_project_names_comments_and_unrelated_files_are_allowed(self):
        self.settings.write_text('rootProject.name = "runedroid"\ninclude(":app")\n')
        self.module.write_text(
            '// implementation(files("libs/RuneDroid-Liquid-arm64.aar"))\n'
            'dependencies { implementation(files("libs/MyLiquidDroid-Liquid-arm64.aar")) }\n'
        )
        self.invoke("--apply")
        self.assertIn("implementation(liquiddroid.compose)", self.module.read_text())

    def test_preview_then_apply_twice(self):
        preview = self.invoke()
        self.assertIn("Preview only", preview)
        self.assertIn("2 controls to adapt", preview)
        self.assertIn("skipped Button", preview)
        self.assertEqual(self.original, self.snapshot())
        self.invoke("--apply")
        self.assertIn("dev.liquiddroid.compose.material3.Switch", self.screen.read_text())
        self.assertIn("Button(colors = special", self.screen.read_text())
        self.assertTrue((self.vendor / "maven/sample.aar").is_file())
        self.assertTrue(self.settings.read_text().endswith("\n" + adopt.REPO + "\n"))
        self.assertIn(b"dependencies {\r\n    implementation(liquiddroid.compose)", self.module.read_bytes())
        self.assertNotIn(b"\n", self.screen.read_bytes().replace(b"\r\n", b""))
        installed = self.snapshot()
        self.assertIn("No edits needed", self.invoke("--apply"))
        self.assertEqual(installed, self.snapshot())

    def test_one_file_and_one_type(self):
        other = self.screen.with_name("Other.kt")
        other.write_bytes(self.screen.read_bytes())
        self.invoke("--file", self.path, "--only", "Switch", "--apply")
        self.assertIn("dev.liquiddroid.compose.material3.Switch", self.screen.read_text())
        self.assertNotIn("dev.liquiddroid.compose.material3.Button", self.screen.read_text())
        self.assertEqual(other.read_bytes(), self.original[self.screen])

    def test_automatic_activity_host_across_files_and_existing_theme(self):
        activity = self.screen.with_name("Main.kt")
        original = (
            "import androidx.activity.compose.setContent\r\n"
            "fun start() { setContent {\r\n"
            "    MyTheme(dark = enabled) {\r\n"
            "        AppNavHost()\r\n"
            "    }\r\n"
            "} }\r\n"
        ).encode()
        activity.write_bytes(original)
        self.assertIn("1 app hosts", self.invoke())
        self.assertEqual(original, activity.read_bytes())
        self.invoke("--apply")
        self.assertIn(b"        dev.liquiddroid.compose.LiquidDroidApp {\r\n            AppNavHost()", activity.read_bytes())
        self.assertIn("No edits needed", self.invoke("--apply"))
        self.assertEqual(1, activity.read_text().count("LiquidDroidApp"))

    def test_limited_migration_never_changes_root(self):
        activity = self.screen.with_name("Main.kt")
        activity.write_text("import androidx.activity.compose.setContent\nfun start() { setContent { MyTheme { App() } } }")
        for flags in [("--only", "Button"), ("--controls-only",), ("--file", self.path)]:
            self.assertNotIn("shared app host", self.invoke(*flags))
        self.assertIn("shared app host", self.invoke())

    def test_manual_host_for_complex_activity(self):
        for block in ["App()", "MyTheme { return@MyTheme }", "MyTheme { LiquidGlassHost { } }",
                      "MyTheme { val s = \"\"\"hello\nworld\"\"\" }", "MyTheme { App() }\nFooter()"]:
            src = "import androidx.activity.compose.setContent\nfun start() { setContent { " + block + " } }"
            self.assertEqual(src, adopt.share_theme(src)[0])

    def test_host_mentions_in_comments_and_strings_do_not_disable_shared_settings(self):
        src = ('import androidx.activity.compose.setContent\n'
               '// TODO add LiquidDroidApp\n'
               'fun start() { setContent { MyTheme { Screen("LiquidGlassTheme") } } }')
        changed, notes = adopt.share_theme(src)
        self.assertIn('dev.liquiddroid.compose.LiquidDroidApp { Screen("LiquidGlassTheme") }', changed)
        self.assertEqual(1, len(notes))
        self.assertEqual((changed, []), adopt.share_theme(changed))

    def test_existing_live_hosts_are_not_double_wrapped(self):
        for name in ("LiquidDroidApp", "LiquidGlassTheme", "LiquidGlassHost", "LiquidWallpaperHost"):
            src = ("import androidx.activity.compose.setContent\n"
                   f"import dev.liquiddroid.compose.{name} as SurfaceHost\n"
                   "fun start() { setContent { MyTheme { SurfaceHost(image) { Screen() } } } }")
            self.assertEqual(src, adopt.share_theme(src)[0])

    def test_escaped_import_aliases_and_labeled_lambdas_keep_their_host(self):
        for name in ("LiquidDroidApp", "LiquidGlassTheme", "LiquidGlassHost", "LiquidWallpaperHost"):
            for imported, call in (("`" + name + "` as SurfaceHost", "SurfaceHost { Screen() }"),
                                   (name, name + " content@ { Screen() }"),
                                   (name + " as `Host`", "`Host` `screen`@ { Screen() }")):
                with self.subTest(imported=imported, call=call):
                    src = ("import androidx.activity.compose.setContent\n"
                           f"import dev.liquiddroid.compose.{imported}\n"
                           "fun start() { setContent { MyTheme { " + call + " } } }")
                    self.assertEqual(src, adopt.share_theme(src)[0])

    def test_each_activity_keeps_its_own_host_when_another_already_has_one(self):
        activity = self.screen.with_name("Activities.kt")
        existing = "fun first() { setContent { MyTheme { Shared { Home() } } } }"
        bare = "fun second() { setContent { MyTheme { Settings() } } }"
        src = ("import androidx.activity.compose.setContent\r\n"
               "import dev.liquiddroid.compose.LiquidDroidApp as Shared\r\n"
               + existing + "\r\n" + bare + "\r\n")
        activity.write_bytes(src.encode())
        self.assertIn("1 app hosts to add", self.invoke())
        self.assertEqual(src.encode(), activity.read_bytes())
        self.invoke("--apply")
        expected = src.replace("Settings()", "dev.liquiddroid.compose.LiquidDroidApp { Settings() }")
        self.assertEqual(expected.encode(), activity.read_bytes())
        self.assertEqual((expected, []), adopt.share_theme(expected))
        self.assertIn("No edits needed", self.invoke("--apply"))

    def test_existing_theme_in_a_later_root_does_not_block_the_first(self):
        prefix = "import androidx.activity.compose.setContent\n"
        hosted = "fun details() { setContent { LiquidGlassTheme { Details() } } }"
        src = prefix + "fun first() { setContent { MyTheme { Home() } } }\n" + hosted
        changed, notes = adopt.share_theme(src)
        self.assertEqual(src.replace("Home()", "dev.liquiddroid.compose.LiquidDroidApp { Home() }"), changed)
        self.assertEqual(1, len(notes))
        self.assertEqual((changed, []), adopt.share_theme(changed))

    def test_custom_theme_helpers_and_nested_set_content_stay_intact(self):
        prefix = "import androidx.activity.compose.setContent\n"
        root = "fun start() { setContent { MyTheme { Root() } } }"
        helper = "fun Root() { LiquidGlassTheme { Screen() } }"
        for body in (root + "\n" + helper, helper + "\n" + root):
            src = prefix + body
            self.assertEqual((src, []), adopt.share_theme(src))
        nested = prefix + root.replace("Root()", "setContent { AppTheme { Screen() } }")
        changed, notes = adopt.share_theme(nested)
        self.assertEqual(nested, changed)
        self.assertEqual(["L2: skipped app host (nested setContent)"], notes)
        activity = self.screen.with_name("Nested.kt")
        activity.write_bytes(nested.encode())
        for options in ((), ("--apply",)):
            self.assertIn("Nested.kt:" + notes[0], self.invoke(*options))
            self.assertEqual(nested.encode(), activity.read_bytes())

    def test_multiple_modules_and_excluding_tests(self):
        module = self.root / "features/feed"
        (module / "src/main/java").mkdir(parents=True)
        main = module / "src/main/java/Feed.kt"
        main.write_bytes(self.screen.read_bytes())
        tests = module / "src/androidTest/kotlin/Feed.kt"
        tests.parent.mkdir(parents=True)
        tests.write_bytes(self.screen.read_bytes())
        (module / "build.gradle.kts").write_text("dependencies { }")
        self.invoke("--module", "app", "--module", "features/feed", "--apply")
        self.assertEqual(main.read_bytes(), self.screen.read_bytes())
        self.assertIn(adopt.DEPENDENCY, (module / "build.gradle.kts").read_text())
        self.assertEqual(tests.read_bytes(), self.original[self.screen])

    def swift(self, body):
        ios = self.root.parent / "iOS"
        ios.mkdir()
        swift = ios / "SettingsView.swift"
        swift.write_text("import SwiftUI\nstruct SettingsView: View { var body: some View { " + body + " } }")
        return swift

    def test_two_projects_preview_scope_and_rerun(self):
        swift = self.swift('Button("Save") { save() }.buttonStyle(.glass).accessibilityIdentifier("save")')
        self.screen.write_bytes(self.screen.read_bytes().replace(b"onClick = ::save",
            b'onClick = ::save, modifier = Modifier.testTag("save")'))
        other = self.root / "features/feed"
        (other / "src/main/kotlin").mkdir(parents=True)
        (other / "src/main/kotlin/Feed.kt").write_bytes(self.original[self.screen])
        gradle = other / "build.gradle.kts"
        gradle.write_text("dependencies { }")
        plan = self.root.parent / "plan.json"
        before, reference = self.snapshot(), swift.read_bytes()
        options = ("--module", "app", "--module", "features/feed", "--ios", str(swift))
        self.invoke(*options, "--report", str(plan))
        self.assertEqual(json.loads(plan.read_bytes())["summary"]["ready"], 1)
        self.assertEqual(before, self.snapshot())
        self.invoke(*options, "--apply", "--report", str(plan), expected=1)
        self.assertEqual(before, self.snapshot())
        self.invoke(*options, "--apply")
        self.assertIn(adopt.DEPENDENCY, self.module.read_text())
        self.assertIn(b"dev.liquiddroid.compose.material3.FilledTonalButton(", self.screen.read_bytes())
        self.assertIn(b"\r\n    Switch(checked", self.screen.read_bytes())
        self.assertEqual(gradle.read_bytes(), before[gradle])
        after = self.snapshot()
        self.assertIn("No matching source edits", self.invoke(*options, "--apply"))
        self.assertEqual(after, self.snapshot())
        self.assertEqual(reference, swift.read_bytes())

    def test_unknown_id_does_not_install(self):
        swift = self.swift('Button("Save") {}.accessibilityIdentifier("unmatched")')
        self.assertIn("No matching source edits", self.invoke("--ios", str(swift), "--apply"))
        self.assertEqual(self.original, self.snapshot())

    def test_reference_and_reports_stay_separate(self):
        swift = self.swift('Button("Save") {}')
        plan = swift.parent / "plan.json"
        self.invoke("--ios", str(swift.parent), "--report", str(plan), "--apply", expected=1)
        self.assertFalse(plan.exists())
        self.invoke("--ios", str(self.screen.parent), "--apply", expected=1)
        self.assertEqual(self.original, self.snapshot())

    def test_setup_only_preserves_source(self):
        self.invoke("--setup-only", "--apply")
        self.assertEqual(self.original[self.screen], self.screen.read_bytes())
        self.assertTrue(self.vendor.exists())

    def test_preserve_existing_vendor_and_block_tampered_package(self):
        self.vendor.mkdir(parents=True)
        existing = self.vendor / "coordinate.txt"
        existing.write_text("existing")
        first = self.snapshot()
        self.invoke("--apply", expected=1)
        self.assertEqual(first, self.snapshot())
        existing.unlink()
        self.vendor.rmdir()
        (self.bundle / adopt.VENDOR / "maven/sample.aar").write_bytes(b"bad")
        self.invoke("--apply", expected=1)
        self.assertEqual(self.original, self.snapshot())

    def test_minsdk_and_conflicting_settings_block_writes(self):
        self.module.write_text("android { defaultConfig { minSdk = 31 } productFlavors { create(\"demo\") { minSdk = 28 } } }")
        self.assertIn("minSdk 31", self.invoke("--apply", expected=1))
        self.module.write_bytes(self.original[self.module])
        self.settings.write_text('versionCatalogs { create("liquiddroid") { } }')
        self.invoke("--apply", expected=1)
        self.assertFalse(self.vendor.exists())

    def test_no_traversal_or_links(self):
        for flags in [("--module", ".."), ("--file", "settings.gradle.kts"),
                      ("--file", str(self.screen)), ("--file", "app/../Screen.kt")]:
            self.invoke(*flags, "--apply", expected=1)
        self.screen.with_name("Link.kt").symlink_to(self.screen)
        self.invoke("--apply", expected=1)
        (self.root / "vendor").symlink_to(self.bundle / "vendor", target_is_directory=True)
        self.invoke("--setup-only", "--apply", expected=1)
        (self.root / "vendor").unlink()
        self.assertEqual(self.original, self.snapshot())

    def test_rollback_after_partial_write(self):
        replace = adopt.replace

        def fail_at_module(path, value):
            if path == self.module:
                raise OSError("test write failure")
            replace(path, value)

        with patch.object(adopt, "replace", side_effect=fail_at_module):
            self.invoke("--apply", expected=1)
        self.assertEqual(self.original, self.snapshot())
        self.assertFalse(self.vendor.exists())
        self.assertFalse(self.vendor.parent.exists())


if __name__ == "__main__":
    unittest.main()

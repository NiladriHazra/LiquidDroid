"""Run with python3 -B -m unittest discover -s scripts -p test_android_inventory.py."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

if __package__:
    from .adopt_controls import migrate
    from .android_inventory import scan_android, scan_source
else:
    from adopt_controls import migrate
    from android_inventory import scan_android, scan_source


class InventoryTests(unittest.TestCase):
    def scan(self, source):
        return scan_source(source, "app/src/main/kotlin/Profile.kt")

    def test_nested_controls_get_only_their_own_metadata(self):
        source = '''import androidx.compose.material3.*
@Composable
fun ProfileScreen() {
    Scaffold {
        NavigationBar {
            NavigationBarItem(selected = ui.selected, onClick = go,
                label = { Text("Home") }, icon = { Icon(home, null) })
        }
        Button(
            modifier = Modifier
                .testTag("settings.save"),
            onClick = { report("not a label") },
        ) {
            Icon(image, null)
            Text(text = "Save changes")
        }
    }
}'''
        scaffold, bar, item, save = self.scan(source)
        self.assertEqual([None, None, "Home", "Save changes"], [r["label"] for r in (scaffold, bar, item, save)])
        self.assertIsNone(scaffold["id"])
        self.assertEqual("selected", item["binding"])
        self.assertEqual(dict(file="app/src/main/kotlin/Profile.kt", line=9, screen="ProfileScreen",
                              library="material3", component="Button", label="Save changes",
                              id="settings.save", binding=None, style=None, start=source.index("Button(")), save)

    def test_aliases_qualified_calls_unicode_and_crlf_match_migration_offsets(self):
        source = '''import androidx.compose.material3.Switch as Flip
import androidx.compose.material3.Text as Caption
import androidx.compose.runtime.Composable as UI
@UI fun Profile() = Column {
    // Montréal 🇨🇦
    Flip(checked = settings.notifications, onCheckedChange = ::toggle)
    androidx /* package */ .compose.material3.Button(::run) label@ { Caption("Run") }
}'''.replace("\n", "\r\n")
        first, second = self.scan(source)
        self.assertEqual(("Switch", "Profile", "notifications", 6, "Flip"),
                         (first["component"], first["screen"], first["binding"], first["line"],
                          source[first["start"]:first["start"] + 4]))
        self.assertEqual(source.index("androidx /*"), second["start"])
        self.assertEqual("Run", second["label"])
        migrated, _ = migrate(source)
        self.assertEqual(["liquiddroid", "liquiddroid"], [r["library"] for r in self.scan(migrated)])

    def test_rune_controls_and_material_adapters(self):
        source = '''import dev.liquiddroid.compose.*
import dev.liquiddroid.compose.material3.Button as Accent
@androidx.compose.runtime.Composable
private fun ColumnScope.EditScreen() {
    LiquidButton("Publish", onClick = ::publish, style = ButtonStyle.Prominent)
    LiquidSwitch(uiState.sync.value, ::setSync)
    LiquidSegments(items = tabs, selected = model.current, onSelected = ::open)
    LiquidDatePicker(date = date, onDateChange = ::update, style = GlassDatePickerStyle.Inline)
    LiquidIconButton(symbol = symbol, contentDescription = "Back", onClick = ::close)
    LiquidAlert(visible = visible, title = "Confirm", buttons = buttons, onDismissRequest = ::close)
    Accent(::open) { Text("Open") }
    dev.liquiddroid.compose.material3.Slider(value = mixer.balance, onValueChange = ::adjust)
}'''
        records = self.scan(source)
        self.assertEqual(8, len(records))
        self.assertEqual({"liquiddroid"}, {row["library"] for row in records})
        self.assertEqual({"EditScreen"}, {row["screen"] for row in records})
        self.assertEqual([None, "sync", "current", "date", None, "visible", None, "balance"],
                         [r["binding"] for r in records])
        self.assertEqual("Prominent", records[0]["style"])
        self.assertEqual("Inline", records[3]["style"])
        self.assertEqual(["Back", "Confirm", "Open"], [row["label"] for row in records[4:7]])

    def test_fields_icons_menu_labels_and_comment_ids(self):
        source = '''import androidx.compose.material3.*
@Composable fun Editor() {
    // liquiddroid-id: form.title
    OutlinedTextField(value = state.title, onValueChange = ::setTitle, label = { Text("Title") })
    IconButton(onClick = ::remove) {
        Icon(vector, "Delete")
    } // liquiddroid-id: remove
    DropdownMenu(open, ::close) {
        DropdownMenuItem(text = { Text("""Paste""") }, onClick = ::paste)
    }
    Switch(
        checked = allowed && ui.sync,
        modifier = Modifier.semantics { contentDescription = "Sync" },
        onCheckedChange = ::sync
    ) // liquiddroid-id: form.sync
    Slider(volume, ::volume, Modifier.testTag("level")) // liquiddroid-id: ignored
}'''
        records = self.scan(source)
        self.assertEqual(["form.title", "remove", None, None, "form.sync", "level"], [r["id"] for r in records])
        self.assertEqual(["Title", "Delete", None, "Paste", "Sync", None], [r["label"] for r in records])
        self.assertIsNone(records[4]["binding"])

    def test_comments_interpolations_and_callbacks_are_not_controls_or_captions(self):
        source = r'''import androidx.compose.material3.*
/* Button("No") /* Switch() */ */
@Composable fun Payment() {
    // Button({}) { Text("Skip me") }
    val test = """Slider(0f, {}) // liquiddroid-id: hidden"""
    val literal = "${format("Button", "Switch")}"
    Button({ Text("Don't leak") }) { Text("Pay $amount") }
    TextField(value = "private", onValueChange = ::save, label = { Text("Amount") })
    Button(onClick = ::done) { Text("Pay \$5 \"now\"") }
}'''
        rows = self.scan(source)
        self.assertEqual(["Button", "TextField", "Button"], [r["component"] for r in rows])
        self.assertEqual([None, "Amount", 'Pay $5 "now"'], [r["label"] for r in rows])
        self.assertTrue(all(r["id"] is None for r in rows))

    def test_custom_controls_and_nested_composables(self):
        source = '''import androidx.compose.material3.*
import sample.design.Button
@Composable fun Shell() {
    @Composable fun Action() { Button({}) { Text("Custom") } }
    Switch(flag, ::save)
}
@Composable fun Settings() = DatePicker(state = pickerState)
@Composable fun Warning() = AlertDialog(onDismissRequest = ::close,
    title = { Text("Discard?") }, confirmButton = { TextButton(::ok) { Text("Yes") } })
'''
        rows = self.scan(source)
        self.assertEqual(["Action", "Shell", "Settings", "Warning", "Warning"], [r["screen"] for r in rows])
        self.assertEqual("custom", rows[0]["library"])
        self.assertEqual(["Discard?", "Yes"], [r["label"] for r in rows[-2:]])
        self.assertEqual("pickerState", rows[2]["binding"])

    def test_unparseable_files_and_no_raw_paths(self):
        for bad in ("Button(", "/* unclosed", 'TextField("missing', "{]"):
            self.assertEqual([], self.scan(bad))
        row, = scan_source('import androidx.compose.material3.*\nButton({}) { Text("/home/private") }',
                           "/home/private/Private.kt")
        self.assertEqual("Private.kt", row["file"])
        self.assertIsNone(row["label"])

    def test_positional_rune_buttons_and_compose_containers(self):
        rows = self.scan('''import dev.liquiddroid.compose.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.navigation.compose.NavHost
@Composable fun ItemScreen() {
    NavHost(navController = nav, startDestination = "item") {
        LazyColumn {
            item { Text("Private row caption") }
            item { LiquidIconButton(icon, "Refresh") { reload() } }
            item { LiquidButton("Next", go, Modifier, ButtonStyle.Prominent) }
            item { LiquidSegments(tabs, selectedTab, ::setTab) }
        }
    }
}''')
        self.assertEqual(["NavHost", "LazyColumn", "LiquidIconButton", "LiquidButton", "LiquidSegments"],
                         [r["component"] for r in rows])
        self.assertEqual([None, None, "Refresh", "Next", None], [r["label"] for r in rows])
        self.assertEqual("Prominent", rows[3]["style"])
        self.assertEqual("selectedTab", rows[4]["binding"])

    def test_selective_migration_agrees_on_exact_call_offsets(self):
        source = '''import androidx.compose.material3.*
@Composable fun Editor() {
    Button(::save) { Text("Save") }
    androidx.compose.material3.Button(::open) { Text("Open") }
}'''
        keep, change = self.scan(source)
        outcomes = {}
        result, _ = migrate(source, targets={change["start"]: "Button"}, outcomes=outcomes)
        self.assertEqual("adapted", outcomes[change["start"]])
        self.assertNotIn(keep["start"], outcomes)
        self.assertEqual(["material3", "liquiddroid"], [r["library"] for r in self.scan(result)])

    def test_walk_only_real_production_files_in_selected_modules(self):
        with TemporaryDirectory() as base:
            root = Path(base).resolve()
            module = root / "app"
            def write(name):
                path = module / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(b"import androidx.compose.material3.*\r\nSwitch(on, fn)")
                return path
            kotlin = write("src/main/kotlin/com/app/Profile.kt")
            java = write("src/main/java/Other.kt")
            for name in ("src/test/kotlin/Other.kt", "src/main/kotlin/.cache/Hidden.kt",
                         "src/main/kotlin/.Other.kt", "src/main/java/build/Fixture.kt", "src/main/kotlin/File.java",
                         "src/debug/kotlin/Debug.kt", "src/androidTest/java/Other.kt"):
                write(name)
            java.with_name("Link.kt").symlink_to(kotlin)
            kotlin.parent.with_name("redirect").symlink_to(java.parent, target_is_directory=True)
            alias = root / "alias"
            alias.symlink_to(module, target_is_directory=True)
            records = scan_android(root, [module, module, alias, root.parent])
            self.assertEqual([p.relative_to(root).as_posix() for p in (java, kotlin)], [r["file"] for r in records])
            self.assertEqual(kotlin.read_bytes().index(b"Switch"), records[1]["start"])


if __name__ == "__main__":
    unittest.main()

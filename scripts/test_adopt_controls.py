"""Kotlin migration tests. Run with python3 -B -m unittest discover -s scripts -p test_adopt_controls.py."""
import unittest

if __package__:
    from .adopt_controls import BUTTONS, MATERIAL, TARGET, _tokens, migrate
else:
    from adopt_controls import BUTTONS, MATERIAL, TARGET, _tokens, migrate


class MigrationTests(unittest.TestCase):
    def test_escaped_calls_and_slot_parameters_preserve_their_implementation(self):
        for source in (
            "import androidx.compose.material3.Button\n"
            "fun Screen() { Button(::ok) {}\n`Button`(onClick = ::save, colors = special) {} }",
            "import androidx.compose.material3.*\n"
            "fun Screen() { Dialog { Button, cancel -> Button(::save) { Text(\"OK\") } } }",
        ):
            with self.subTest(source=source):
                self.assertEqual(migrate(source)[0], source)

    def check(self, src, expected, only=None):
        migrated, notes = migrate(src, only)
        self.assertEqual(expected, migrated)
        self.assertEqual(migrated, migrate(migrated, only)[0], "second pass must be a no-op")
        return notes

    def test_gradle_api_level_is_one_number(self):
        self.assertEqual(["minSdk", "=", "31"], [t.text for t in _tokens("minSdk = 31")])

    def test_button_family_and_content_forms(self):
        for name in BUTTONS:
            for args in ("({ act() }) { Text(label) }",
                         "(::open, Modifier.size(48.dp), enabled) { Icon(icon, null) }",
                         "(click, enabled = canSend, content = { Text(user.name) },)",
                         "(content = body, modifier = Modifier, onClick = click)"):
                with self.subTest(control=name, args=args):
                    prefix = f"import {MATERIAL}.{name}\r\n"
                    notes = self.check(prefix + name + args, prefix.replace(MATERIAL, TARGET) + name + args)
                    self.assertEqual([f"L2: adapted {name}"], notes)

    def test_supported_switch_and_value_slider(self):
        prefix = f"import {MATERIAL}.*\nimport androidx.compose.runtime.*\n"
        for call in ("Switch(checked, null, Modifier, enabled = ok)",
                     "Switch(checked = a == b, onCheckedChange = { x -> a = x })",
                     "Slider(position, { value = it }, Modifier, true, 0f..1f, 3, ::finish)",
                     "Slider(value = n, onValueChange = cb, steps = 2, valueRange = range)",
                     "Slider(v, viewModel::update, enabled = ready)",
                     "Slider(v, onChange, modifier = padding, onValueChangeFinished = { save() })"):
            with self.subTest(call=call):
                self.check(prefix + call, prefix + TARGET + "." + call)

    def test_customizations_are_skipped_individually(self):
        prefix = f"import {MATERIAL}.*\n"
        for call in ("Button({}, mod, true, customShape) { A() }",
                     "Button(onClick = {}, colors = special) { }",
                     "IconButton({}, interactionSource = source) { }",
                     "Button(onClick = {}, content = body) { }",
                     "Switch(on, change, modifier, { Thumb() })",
                     "Switch(on, change, thumbContent = { Thumb() })",
                     "Slider(state = state, enabled = true)",
                     "Slider(state, Modifier.padding(8.dp))",
                     "Slider(rememberSliderState(), modifier)",
                     "Slider(state, otherModifier, true)",
                     "Slider(value, { change(it) }) { Track() }",
                     "Slider(value, { change(it) }, colors = custom)"):
            with self.subTest(call=call):
                notes = self.check(prefix + call + "\nButton({}) { }",
                                   prefix + call + "\n" + TARGET + ".Button({}) { }")
                self.assertIn("L2: skipped", notes[0])
                self.assertEqual("L3: adapted Button", notes[1])

    def test_aliased_import_and_mixed_overloads(self):
        prefix = f"import {MATERIAL}.Button as Save\n"
        unsupported = "Save(onClick = go, shape = custom) { }"
        self.check(prefix + "Save(go) { }\n" + unsupported,
                   prefix + TARGET + ".Button(go) { }\n" + unsupported)
        labeled = "Save({ return@Save }) action@ { return@action }"
        self.check(prefix + labeled, prefix.replace(MATERIAL, TARGET) + labeled)
        mixed = prefix + labeled + "\n" + unsupported
        self.assertIn("implicit alias label", self.check(mixed, mixed)[0])

    def test_fully_qualified_calls_comments_nested_lambdas_and_labels(self):
        call = """androidx /* namespace */ .compose.material3.Button(
    onClick = { if (x) return@Button; call(")", foo(1, 2)) },
    enabled = (values[3] ?: 0) > 1,
) outer@ {
    androidx.compose.material3.IconButton({}) { return@outer }
}"""
        self.check(call, call.replace("androidx", "dev.liquiddroid"))

    def test_strings_characters_and_nested_comments_remain_byte_identical(self):
        source = f"import {MATERIAL}.*\n" + '''// Button(go) {}
/* outer /* Slider(v, ::go) */ Switch(a, null) */
val c = ')'
val s = "Button(go) { \\"text\\" }"
val hidden = "${render("Button(go) {}")}"
val raw = """Switch(x, ::go)
androidx.compose.material3.Button(go) {}"""
'''
        self.assertEqual([], self.check(source, source))
        names = [t.text for t in _tokens('/* test */ plugins { id("app") } // trailing')]
        self.assertEqual(["plugins", "{", "id", "(", "<literal>", ")", "}"], names)

    def test_ambiguous_imports_declarations_and_receivers(self):
        for text in ("import other.Button\nButton(go) {}",
                     "import custom.*\nButton(go) {}",
                     "fun Button(onClick: () -> Unit) {}\nButton(go) {}",
                     "fun <T> Button(x: T) {}\nButton(go) {}",
                     "val Button = local\nButton(go) {}",
                     "fun Example(Button: Handler) { Button(go) {} }",
                     "class Button(onClick: () -> Unit) {}",
                     "object Box { fun Button(x: Int) {} }",
                     "x?.Button(go) {}\nvalue.Button(go) {}\n::Button",
                     "user.androidx.compose.material3.Button(go) {}"):
            with self.subTest(text=text):
                source = f"import {MATERIAL}.*\n" + text
                self.check(source, source)
        self.check("Button(go) {}", "Button(go) {}")

    def test_only_uses_canonical_names_and_does_not_report_disabled_types(self):
        prefix = f"import {MATERIAL}.Button as Run\nimport {MATERIAL}.*\n"
        body = "Run(go) {}\nSwitch(on, null)\nDatePicker(state)\nNavigationBar {}"
        notes = self.check(prefix + body, prefix.replace(MATERIAL, TARGET, 1) + body, {"Button"})
        self.assertEqual(["L3: adapted Run"], notes)
        self.assertEqual([], self.check(prefix + body, prefix + body, set()))
        notes = migrate(prefix + body)[1]
        self.assertEqual(1, sum("manual integration" in n for n in notes))
        self.assertIn("L6: adapted NavigationBar", notes)

    def test_a_screen_changes_only_its_imports(self):
        names = ("Scaffold", "TopAppBar", "NavigationBar", "NavigationBarItem", "FloatingActionButton",
                 "ModalBottomSheet", "AlertDialog", "DropdownMenu")
        imports = "".join(f"import {MATERIAL}.{name}\n" for name in names)
        body = """
Scaffold(topBar = { TopAppBar(title = { Text("Trips") }, scrollBehavior = scroll) },
    bottomBar = { NavigationBar { NavigationBarItem(on, ::go, { Icon(home) }, label = { Text("Home") }) } },
    floatingActionButton = { FloatingActionButton(onClick = add) { Icon(plus) } }) { padding -> Page(padding) }
ModalBottomSheet(onDismissRequest = close, sheetState = state) { Text("Next") }
AlertDialog(onDismissRequest = close, confirmButton = { Text("Yes") }, title = { Text("Sure?") })
DropdownMenu(open, close) { Text("Share") }
"""
        self.check(imports + body, imports.replace(MATERIAL, TARGET) + body)
        self.check(f"import {MATERIAL}.Scaffold\nScaffold {{ Page(it) }}",
                   f"import {TARGET}.Scaffold\nScaffold {{ Page(it) }}")

    def test_a_screen_keeps_overloads_without_a_counterpart(self):
        for name, call in (("TopAppBar", "TopAppBar(title = {}, subtitle = {})"),
                           ("TopAppBar", "TopAppBar(title = {}) {}"),
                           ("AlertDialog", "AlertDialog(onDismissRequest = close) { Custom() }"),
                           ("Scaffold", "Scaffold(modifier)"),
                           ("DropdownMenu", "DropdownMenu(open, close, content = {}) {}")):
            with self.subTest(call=call):
                source = f"import {MATERIAL}.{name}\n{call}"
                self.check(source, source)

    def test_segments_convert_only_without_multiple_choice(self):
        names = ("SegmentedButton", "SingleChoiceSegmentedButtonRow")
        imports = "".join(f"import {MATERIAL}.{name}\n" for name in names)
        body = 'SingleChoiceSegmentedButtonRow { SegmentedButton(on, ::go, shape) { Text("Day") } }\n'
        self.check(imports + body, imports.replace(MATERIAL, TARGET) + body)
        many = f"import {MATERIAL}.MultiChoiceSegmentedButtonRow\n" + imports + body
        many += 'MultiChoiceSegmentedButtonRow { SegmentedButton(on, ::go, shape) { Text("Day") } }'
        self.check(many, many)

    def test_row_items_get_an_import_because_a_package_name_cannot_call_them(self):
        body = 'NavigationBar { NavigationBarItem(on, ::go, { Icon(home) }) }\n'
        self.check(f"import {MATERIAL}.*\n" + body,
                   f"import {MATERIAL}.*\nimport {TARGET}.NavigationBarItem\n" + body.replace(
                       "NavigationBar {", f"{TARGET}.NavigationBar {{"))
        mixed = body + "NavigationBarItem(on, ::go, { Icon(home) }, interactionSource = presses)\n"
        for source in (f"import {MATERIAL}.*\n", f"import {MATERIAL}.NavigationBarItem\n"):
            changed, notes = migrate(source + mixed, {"NavigationBarItem"})
            self.assertEqual(source + mixed, changed)
            self.assertTrue(any("mixed row items" in note for note in notes))

    def test_state_holders_in_first_position_stay(self):
        for name, call in (("TextField", "TextField(textFieldState, Modifier.fillMaxWidth())"),
                           ("TextField", "TextField(draft, modifier)"),
                           ("OutlinedTextField", "OutlinedTextField(rememberTextFieldState(), field)"),
                           ("ModalDrawerSheet", "ModalDrawerSheet(drawerState) { Menu() }"),
                           ("TopAppBar", "TopAppBar({ Title() }, { Subtitle() })")):
            with self.subTest(call=call):
                source = f"import {MATERIAL}.{name}\n{call}"
                self.check(source, source)

    def test_a_multiple_choice_helper_in_its_own_file_stays(self):
        source = (f"import {MATERIAL}.MultiChoiceSegmentedButtonRowScope\nimport {MATERIAL}.SegmentedButton\n"
                  'fun MultiChoiceSegmentedButtonRowScope.Day() { SegmentedButton(on, ::go, shape) { Text("Day") } }')
        self.check(source, source)

    def test_a_call_that_listens_for_presses_stays(self):
        source = f"import {MATERIAL}.AssistChip\n"
        call = "AssistChip(onClick = go, label = { Text(name) }, interactionSource = presses)"
        self.check(source + call, source + call)
        call = call.replace("presses", "null")
        self.check(source + call, source.replace(MATERIAL, TARGET) + call)

    def test_components_without_a_counterpart_are_listed(self):
        for name in ("BasicAlertDialog", "Checkbox", "SecureTextField"):
            source = f"import {MATERIAL}.{name}\n{name}(state)"
            self.assertIn("manual integration", self.check(source, source)[0])

    def test_a_field_with_its_own_colors_stays(self):
        source = f"import {MATERIAL}.TextField\n"
        self.check(source + "TextField(name, ::edit, label = { Text(title) })",
                   source.replace(MATERIAL, TARGET) + "TextField(name, ::edit, label = { Text(title) })")
        self.check(source + "TextField(name, ::edit, colors = brand)", source + "TextField(name, ::edit, colors = brand)")

    def test_both_extended_floating_button_overloads(self):
        source = f"import {MATERIAL}.ExtendedFloatingActionButton\n"
        for call in ("ExtendedFloatingActionButton(onClick = add) { Text(name) }",
                     "ExtendedFloatingActionButton(text = { Text(name) }, icon = { Icon(plus) }, onClick = add)"):
            self.check(source + call, source.replace(MATERIAL, TARGET) + call)

    def test_reject_incomplete_source(self):
        for bad in ("Button({}) {", "/* unfinished", 'val x = "unfinished'):
            src = f"import {MATERIAL}.*\nButton({{}}) {{}}\n" + bad
            self.assertIn("skipped file", self.check(src, src)[0])


if __name__ == "__main__":
    unittest.main()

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
        self.assertEqual(2, sum("manual integration" in n for n in notes))

    def test_reject_incomplete_source(self):
        for bad in ("Button({}) {", "/* unfinished", 'val x = "unfinished'):
            src = f"import {MATERIAL}.*\nButton({{}}) {{}}\n" + bad
            self.assertIn("skipped file", self.check(src, src)[0])


if __name__ == "__main__":
    unittest.main()

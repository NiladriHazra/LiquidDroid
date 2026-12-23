"""Run with python3 -B -m unittest discover -s scripts -p test_parity.py."""
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from parity import load_mapping, plan, reconcile


class ParityTests(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory(dir=Path(__file__).resolve().parent)
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        self.swift = root / "ProfileView.swift"
        self.project = root / "Android"
        self.screen = self.project / "app/src/main/kotlin/ProfileScreen.kt"
        self.mapping = root / "mapping.json"

    def pair(self, swift, kotlin, mapping=None, only=None, imports="*"):
        self.swift.write_text(
            "import SwiftUI\nstruct ProfileView: View { var body: some View {\n"
            + swift + "\n} }\n", encoding="utf-8")
        if mapping is not None:
            self.mapping.write_text(json.dumps(mapping), encoding="utf-8")
        source = ("import androidx.compose.material3." + imports
                  + "\n@Composable fun ProfileScreen() {\n" + kotlin + "\n}\n")
        return reconcile(self.swift, self.project, {self.screen: source},
                         self.mapping if mapping is not None else None, only)

    def test_paired_example_preserves_behavior_and_stops_after_one_pass(self):
        example = Path(__file__).resolve().parents[1] / "examples/paired"
        swift = example / "ios"
        screen = self.project / "SettingsScreen.kt"
        original = (example / "android" / screen.name).read_text(encoding="utf-8")
        report, edits = reconcile(swift, self.project, {screen: original})
        self.assertEqual(report["summary"], {"ready": 4, "review": 1, "android_only": 0})
        self.assertEqual([r["ios"]["component"] for r in report["controls"]
                          if r["status"] == "review"], ["DatePicker"])
        adapted = edits[screen][0]
        self.assertIn('FilledTonalButton(onClick = onPreview, modifier = Modifier.testTag("settings.preview"))', adapted)
        self.assertIn('Text("Try it")', adapted)
        self.assertIn('material3.Button(onClick = onSave, modifier = Modifier.testTag("settings.save"))', adapted)
        self.assertIn('DatePicker(state = start, modifier = Modifier.testTag("settings.start"))', adapted)
        self.assertIn('steps = 3', adapted)
        again, edits = reconcile(swift, self.project, {screen: adapted})
        self.assertEqual(again["summary"], {"existing": 4, "review": 1, "android_only": 0})
        self.assertFalse(edits)

    def test_stable_id_disagreement_does_not_fall_back_to_matching_label(self):
        report, edits = self.pair(
            'Button("Save", action: save).accessibilityIdentifier("profile.save")',
            'Button(onClick = save, modifier = Modifier.testTag("prefs.save")) { Text("Save") }')
        self.assertEqual(report["summary"], {"review": 1, "android_only": 1})
        self.assertFalse(edits)

    def test_explicit_id_map_targets_only_one_of_two_calls_on_one_line(self):
        untouched = 'Button(onClick = share) { Text("Send") }'
        report, edits = self.pair(
            'Button("Send", action: submit).buttonStyle(.bordered).accessibilityIdentifier("profile.send")',
            untouched + '; Button(onClick = submit, modifier = Modifier.testTag("submit")) { Text("Send") }',
            mapping={"ids": {"profile.send": "submit"}})
        self.assertEqual(report["summary"], {"ready": 1, "android_only": 1})
        migrated = edits[self.screen][0]
        self.assertIn(untouched + '; dev.liquiddroid.compose.material3.OutlinedButton(onClick = submit', migrated)

    def test_ambiguous_same_line_candidates_are_manual(self):
        report, edits = self.pair(
            'Button("Send", action: submit)',
            'Button(onClick = share) { Text("Send") }; Button(onClick = submit) { Text("Send") }')
        row, = report["controls"]
        self.assertEqual(row["status"], "review")
        self.assertEqual(len(row["candidates"]), 2)
        self.assertFalse(edits)

    def test_two_ios_controls_cannot_claim_one_android_call(self):
        report, edits = self.pair(
            'Button("Delete", action: remove)\nButton("Delete", action: erase)',
            'Button(onClick = erase) { Text("Delete") }')
        self.assertEqual(report["summary"].get("review"), 2)
        self.assertFalse(edits)

    def test_duplicate_identifiers_on_either_platform_are_manual(self):
        ios = 'Button("Send", action: submit).accessibilityIdentifier("send")'
        android = 'Button(onClick = submit, modifier = Modifier.testTag("send")) { Text("Send") }'
        for left, right in ((2, 1), (1, 2)):
            with self.subTest(ios=left, android=right):
                report, edits = self.pair((ios + "\n") * left, (android + "\n") * right)
                self.assertEqual(report["summary"].get("review"), left)
                self.assertFalse(edits)

    def test_stable_id_cannot_override_a_role_mismatch(self):
        report, edits = self.pair(
            'Toggle("Subscribe", isOn: $news).accessibilityIdentifier("subscribe")',
            'Button(onClick = subscribe, modifier = Modifier.testTag("subscribe")) { Text("Subscribe") }')
        self.assertEqual(report["controls"][0]["status"], "review")
        self.assertFalse(edits)

    def test_conflicting_roles_mapped_to_one_target_block_both_edits(self):
        report, edits = self.pair(
            'Toggle("News", isOn: $news).accessibilityIdentifier("opt.in")\n'
            'Button("Join", action: join).accessibilityIdentifier("join")',
            'Button(onClick = join, modifier = Modifier.testTag("subscribe")) { Text("Join") }',
            mapping={"ids": {"opt.in": "subscribe", "join": "subscribe"}})
        self.assertEqual(report["summary"].get("review"), 2)
        self.assertFalse(edits)

    def test_alias_with_implicit_return_survives_compatible_import_change(self):
        call = 'SaveButton(onClick = { if (busy) return@SaveButton else save() }) { Text("Save") }'
        _, edits = self.pair('Button("Save", action: save)', call, imports="Button as SaveButton")
        migrated = edits[self.screen][0]
        self.assertIn('import dev.liquiddroid.compose.material3.Button as SaveButton', migrated)
        self.assertIn(call, migrated)
        report, edits = self.pair('Button("Save", action: save).buttonStyle(.glass)', call,
                                  imports="Button as SaveButton")
        self.assertEqual(report["controls"][0]["status"], "review")
        self.assertFalse(edits)

    def test_custom_style_or_unsupported_arguments_remain_unchanged(self):
        report, edits = self.pair(
            'Button("Save", action: save).buttonStyle(PrimaryButtonStyle())\nButton("Close", action: close)',
            'Button(onClick = save) { Text("Save") }\n'
            'Button(onClick = close, colors = customColors) { Text("Close") }')
        self.assertEqual(report["summary"].get("review"), 2)
        self.assertFalse(edits)

    def test_unresolved_and_non_switch_styles_are_not_defaulted(self):
        report, edits = self.pair(
            'Button("Save", action: save).buttonStyle(theme.style)\n'
            'Toggle("Alerts", isOn: $alerts).toggleStyle(.button)\n'
            'Button("Next", action: next).buttonStyle(.glass).buttonStyle(.bordered)',
            'Button(onClick = save) { Text("Save") }\n'
            'Switch(checked = alerts, onCheckedChange = ::setAlerts)\n'
            'Button(onClick = next) { Text("Next") }')
        self.assertEqual(report["summary"], {"review": 3, "android_only": 0})
        self.assertFalse(edits)

    def test_existing_adapter_with_incompatible_style_needs_review(self):
        source = 'Button(onClick = save) { Text("Save") }'
        _, edits = self.pair('Button("Save", action: save)', source)
        self.swift.write_text('struct ProfileView: View { var body: some View { '
                              'Button("Save", action: save).buttonStyle(.glass) } }', encoding="utf-8")
        report, edits = reconcile(self.swift, self.project, {self.screen: edits[self.screen][0]})
        self.assertEqual(report["summary"], {"review": 1, "android_only": 0})
        self.assertFalse(edits)

    def test_only_filters_source_type_even_when_adapter_changes(self):
        switch = 'Switch(checked = alerts, onCheckedChange = ::setAlerts)'
        report, edits = self.pair(
            'Button("Close", action: close).buttonStyle(.glass)\nToggle("Alerts", isOn: $alerts)',
            'Button(onClick = close) { Text("Close") }\n' + switch, only={"Button"})
        self.assertEqual(report["summary"], {"ready": 1, "excluded": 1, "android_only": 0})
        self.assertIn(switch, edits[self.screen][0])
        self.assertIn('material3.FilledTonalButton(onClick = close)', edits[self.screen][0])

    def test_screen_mapping_requires_consistent_label_and_binding(self):
        ios = [dict(component="Toggle", screen="PrefsView", label="News", binding="alerts")]
        targets = [dict(component="Switch", screen="ProfileScreen", library="material3",
                        label="News", binding="alerts")]
        mapping = {"screens": {"PrefsView": "ProfileRoute"}}
        self.assertEqual(plan(ios, targets, {})["controls"][0]["status"], "review")
        self.assertEqual(plan(ios, targets, mapping)["controls"][0]["status"], "candidate")
        targets[0]["binding"] = "daily"
        targets.append(dict(targets[0], binding="alerts", label="Notifications"))
        self.assertEqual(plan(ios, targets, mapping)["controls"][0]["status"], "review")

    def test_different_actions_cannot_match_by_removing_symbols(self):
        report, changes = self.pair('Button("A+") { grow() }', 'Button(::shrink) { Text("A-") }')
        self.assertFalse(changes)
        self.assertEqual(report["summary"]["review"], 1)

    def test_roles_and_unresolved_identifiers_require_review(self):
        for swift in ('Button("Remove", role: .destructive) { remove() }',
                      'Button("Remove") { remove() }.accessibilityIdentifier(model.id)'):
            with self.subTest(swift=swift):
                report, changes = self.pair(swift, 'Button(::remove) { Text("Remove") }')
                self.assertFalse(changes)
                self.assertEqual(report["summary"]["review"], 1)

    def test_invalid_maps_do_not_silently_change_matching(self):
        for data in ('{', '[]', '{"id": {}}', '{"ids": []}', '{"ids": {"save": null}}',
                     '{"screens": {" ": "Profile"}}', '{"ids": {"save": "a", "save": "b"}}'):
            with self.subTest(data=data):
                self.mapping.write_text(data, encoding="utf-8")
                with self.assertRaises(ValueError):
                    load_mapping(self.mapping)

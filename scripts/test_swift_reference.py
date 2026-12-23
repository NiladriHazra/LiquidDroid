"""Run with python3 -B -m unittest scripts.test_swift_reference."""
import tempfile
import unittest
from pathlib import Path

if __package__:
    from .swift_reference import scan_swift
else:
    from swift_reference import scan_swift


class SwiftReferenceTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory(dir=Path(__file__).resolve().parent)
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)

    def write(self, source, name="Profile.swift"):
        path = self.root / name
        path.parent.mkdir(exist_ok=True, parents=True)
        path.write_text(source, encoding="utf-8")
        return path

    def rows(self, source):
        self.write(source)
        return scan_swift(self.root)

    def test_swiftui_button_keeps_its_label_and_modifiers_after_action(self):
        rows = self.rows('''import SwiftUI
struct AccountView: View {
    var body: some View {
        SwiftUI.Button {
            log("internal action")
        } label: {
            Label("Save changes", systemImage: "checkmark")
                .font(.title2)
        }
        .padding(.top, 4)
        .buttonStyle(
            .glassProminent
        )
        .accessibilityIdentifier("account.save")
    }
}''')
        self.assertEqual(rows, [dict(file="Profile.swift", line=4, screen="AccountView",
                                     component="Button", label="Save changes", id="account.save",
                                     binding=None, style="glassProminent")])

    def test_nested_controls_have_independent_arguments_styles_and_screens(self):
        rows = self.rows('''struct ProfileView: View {
            var body: some View {
                NavigationStack(path: $path) {
                    Form {
                        Toggle(isOn: $notify) { Text("Notifications") }
                        TextField(
                            "Name", text: $name
                        ).textFieldStyle(.roundedBorder)
                        DatePicker("Day", selection: $start, displayedComponents: [.date])
                            .datePickerStyle(.graphical)
                        Picker(selection: $selected) {
                            Text("Option 1").tag(0)
                            Text("Option 2").tag(1)
                        } label: { Text("Theme") }
                        .pickerStyle(.segmented)
                        Slider(value: $volume, in: 0...100) { Text("Volume") }
                        Stepper("Repeat", value: $count, in: 1...10)
                        ColorPicker("Paint", selection: $tint)
                        Menu {
                            Button("Delete", role: .destructive) { remove() }
                                .accessibilityIdentifier("delete")
                        } label: { Label("Options", systemImage: "ellipsis") }
                    }
                }
                .accessibilityIdentifier("root")
            }
        }
        struct Reports: View { var body: some View { TabView(selection: $tab) { Text("Report") } } }
        extension ProfileView { var edit: some View { SecureField("PIN", text: $pin) } }''')
        self.assertEqual([row["component"] for row in rows], [
            "NavigationStack", "Form", "Toggle", "TextField", "DatePicker", "Picker",
            "Slider", "Stepper", "ColorPicker", "Menu", "Button", "TabView", "SecureField",
        ])
        self.assertEqual([row["label"] for row in rows], [
            None, None, "Notifications", "Name", "Day", "Theme", "Volume", "Repeat",
            "Paint", "Options", "Delete", None, "PIN",
        ])
        self.assertEqual([row["binding"] for row in rows], [
            "path", None, "notify", "name", "start", "selected", "volume", "count",
            "tint", None, None, "tab", "pin",
        ])
        self.assertEqual([r["style"] for r in rows if r["style"]], ["roundedBorder", "graphical", "segmented"])
        self.assertEqual([r["id"] for r in rows if r["id"]], ["root", "delete"])
        self.assertEqual([r["screen"] for r in rows], ["ProfileView"] * 11 + ["Reports", "ProfileView"])

    def test_comments_literals_and_interpolation_do_not_leak_source(self):
        rows = self.rows(r'''// Button("Ghost") {} // liquiddroid-id: skip
        /* TextField("fake", text: $secret)
           /* Button("fake") */ Toggle("fake", isOn: $fake) */
        let a = #"DatePicker("ghost", selection: $date)"#
        let b = """
           Button("ghost") {}
           // liquiddroid-id: wrong
        """
        let c = "ignored \(call("Button()", /* ) */ flag))"
        Button("Hello \(user.name)") { post("private") }
            .accessibilityIdentifier("dynamic-\(name)")
        Toggle(#"Raw "quoted""#, isOn: $viewModel.enabled)
        Button("Save \"Draft\" \u{2713}") {}
        TextField("Name" + suffix, text: Binding(get: { model.name }, set: update))
        Button("""
            Save
            Draft
            """) { go() }
        ''')
        self.assertEqual([r["label"] for r in rows],
                         [None, 'Raw "quoted"', 'Save "Draft" ✓', None, "Save\nDraft"])
        self.assertTrue(all(r["id"] is None and r["binding"] is None for r in rows))
        for text in ("private", "ghost", "viewModel", "user.name", "model.name", str(self.root)):
            self.assertNotIn(text, str(rows))

    def test_marker_scopes_and_literal_identifiers(self):
        rows = self.rows('''// liquiddroid-id: before
        Button("First") {}
        Toggle("Second", isOn: $active) // liquiddroid-id: settings.second
        Button(action: save) { Image(systemName: "heart") }
            .accessibilityLabel(Text("Favorite"))
            .accessibilityIdentifier("winner") // liquiddroid-id: ignored
        Menu { Button("Nested") {} } label: { Text("Menu") } // liquiddroid-id: menu-key
        Button("Left") {}; Button("Right") {} // liquiddroid-id: right
        DatePicker("Time", selection: $time)
            .datePickerStyle(WheelDatePickerStyle()) // liquiddroid-id: time
        ''')
        self.assertEqual([row["id"] for row in rows],
                         ["before", "settings.second", "winner", "menu-key", None, None, "right", "time"])
        self.assertEqual(rows[2]["label"], "Favorite")
        self.assertEqual(rows[-1]["style"], "wheel")

    def test_presentation_modifiers_and_non_view_lookalikes(self):
        rows = self.rows('''func Button() {}
        struct Toggle {}
        let item = OtherFramework.Button("Not SwiftUI")
        Text("Settings")
            .searchable(text: $query, prompt: "Search")
            .sheet(isPresented: $presented) { DatePicker("Date", selection: $day) }
            .alert("Delete?", isPresented: $confirm) { Button("Delete") {} }
            .confirmationDialog("Continue?", isPresented: $proceed) { Text("Detail") }
        ''')
        self.assertEqual([(row["component"], row["label"], row["binding"]) for row in rows], [
            ("Searchable", "Search", "query"), ("Sheet", None, "presented"),
            ("DatePicker", "Date", "day"), ("Alert", "Delete?", "confirm"),
            ("Button", "Delete", None), ("ConfirmationDialog", "Continue?", "proceed"),
        ])

    def test_toolbar_labels_and_unrelated_styles_do_not_drive_button_mapping(self):
        rows = self.rows('''NavigationView { Text("Hello") }
            .toolbar {
                ToolbarItem {
                    Button(action: send) {
                        HStack { Image(systemName: "send"); Text("Send") }
                    }.buttonStyle(.glassProminent).foregroundStyle(.white)
                }
                Button { go() } label: { Text("A"); Text("B") }
                Button(dynamicTitle) { Text("Private diagnostic") }
                Picker(selection: $tab) { Text("First") }.pickerStyle(.wheel)
            }''')
        self.assertEqual([r["component"] for r in rows], [
            "NavigationView", "Toolbar", "ToolbarItem", "Button", "Button", "Button", "Picker",
        ])
        self.assertEqual([r["label"] for r in rows if r["label"]], ["Send"])
        self.assertEqual([r["style"] for r in rows if r["style"]], ["glassProminent", "wheel"])

    def test_relative_order_skips_build_hidden_and_linked_sources(self):
        main = self.write('Button("Main") {}', "Z.swift")
        self.write('\ufeffstruct Foo: View {\n var body: some View { Toggle("A", isOn: $v) }\n}', "A/View.swift")
        for name in ["Pods", "build", "Build", "DerivedData", ".build", ".git", ".cache"]:
            self.write('Button("Ignored") {}', name + "/Other.swift")
        self.write("Slider(value: $fake)", ".draft.swift")
        self.write("Toggle()", "notes.md")
        file_link = self.root / "Linked.swift"
        file_link.symlink_to(main)
        (self.root / "Alias").symlink_to(self.root / "A", target_is_directory=True)
        rows = scan_swift(self.root)
        self.assertEqual([(r["file"], r["screen"]) for r in rows], [("A/View.swift", "Foo"), ("Z.swift", "Z")])
        self.assertEqual(scan_swift(main), rows[1:])
        self.assertEqual(scan_swift(file_link), [])

    def test_malformed_input_is_local_to_the_file(self):
        self.write('Button("Good", action: save)\n/* Toggle("unfinished")')
        self.write('TextField("unclosed"', "Partial.swift")
        self.write('Button("Still visible") {}', "Z.swift")
        self.assertEqual([r["label"] for r in scan_swift(self.root)], ["Good", "Still visible"])


if __name__ == "__main__":
    unittest.main()

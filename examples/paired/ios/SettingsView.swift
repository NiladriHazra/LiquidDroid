import SwiftUI

@available(iOS 26.0, *)
struct SettingsView: View {
    @State private var alerts = true
    @State private var level = 0.5
    @State private var start = Date()
    var onSave: () -> Void
    var onPreview: () -> Void

    var body: some View {
        VStack(spacing: 16) {
            Toggle("Notifications", isOn: $alerts)
                .accessibilityIdentifier("settings.alerts")
            Slider(value: $level, in: 0...1, step: 0.25)
                .accessibilityLabel("Level")
            HStack(spacing: 12) {
                Spacer()
                Button("Preview", action: onPreview)
                    .buttonStyle(.glass)
                    .accessibilityIdentifier("settings.preview")
                Button("Save", action: onSave)
                    .buttonStyle(.glassProminent)
                    .accessibilityIdentifier("settings.save")
            }
            DatePicker("Starts", selection: $start, displayedComponents: .date)
                .datePickerStyle(.graphical)
                .accessibilityIdentifier("settings.start")
        }
        .padding()
    }
}

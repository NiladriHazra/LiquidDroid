---
name: liquiddroid-port
description: Match a SwiftUI app to an existing Kotlin Compose app, adopt LiquidDroid across modules or one flow, and verify the Android behavior and appearance.
---

# Port a SwiftUI flow to LiquidDroid

## Establish scope once

Locate the iOS target, its SwiftUI sources and the corresponding Android application, library modules and navigation graph. Read project-specific instructions in both apps. Keep iOS read-only. Use only user-authorized source and screens. If several projects could be the target, resolve that ambiguity before edits.

Check Compose, Gradle Kotlin DSL, Android 12 minimum, compile SDK 37.1 and the arm64 release target. Keep existing deployment targets and other ABIs. For unsupported builds, choose an existing compatible feature or build variant if available. Report incompatibility before changing platform support.

## Compare the apps locally

Start with the existing app’s common controls. Look for shared design-system modules, semantic IDs, wrapped Material calls and state holders. Read [the control map](../../../docs/swiftui-controls.md) and [the example](../../../examples/paired/README.md). Use the extracted package’s `adopt.py` or the checkout’s `scripts/adopt.py`. Example from this checkout:

```sh
python3 scripts/adopt.py --project "$ANDROID" --ios "$IOS" --module app --report "$PLAN"
```

Use a new private JSON path for each report. Include all relevant modules by repeating `--module`. A scan is a source inventory, not a runtime trace. Open the referenced lines. Compare screen ownership, label, action, binding, style and navigation target. Verify a shared identifier names the same action on both platforms. Preserve intentional Android-only controls. Do not infer hidden behavior from a visual resemblance.

- Prefer existing iOS accessibility identifiers and Android test tags. For renamed screens or IDs use a local `--mapping` JSON as described in the example. No app edits are needed to supply a mapping.
- For ambiguous matches, inspect the route and event handlers. Collect any questions requiring product decisions into a single summary. Continue every independent conversion that can be verified.
- Reuse a shared Android composable when it owns many instances. Keep the single-control option when the user narrows the task.

## Migrate and review

When implementation is authorized, use the same scope and mapping with the verified package. The tool recomputes the plan. It never executes the report. Omit the previous report path.

```sh
python3 scripts/adopt.py --project "$ANDROID" --ios "$IOS" --module app --bundle "$LD" --apply
```

Review the diff. Preserve parameters, semantics, state restoration, side effects, validation, progress, analytics, focus and IME behavior. Add one `LiquidDroidApp` inside each relevant application theme if needed. Wrap live content in `LiquidGlassHost` only where a distinct source is available. Keep foreground controls outside the sampled layer. A standalone adapter can use the theme surface.

Complete manual cases in the same task. Follow existing controlled APIs for dates, selection limits, time zones, disabled values, sheet detents and back behavior. Never silently drop custom state, accessibility actions, a destructive confirmation or an unsupported control. Keep the old implementation where parity remains uncertain. Preserve one feedback event per accepted action and respect haptic opt-out.

## Verify before handing back

Run the Android app’s normal build and focused tests. Compare authorized iOS and Android captures at equivalent density, appearance, data and state. Check light and dark themes, large text, RTL, reduced transparency, TalkBack labels and reduced motion. Exercise taps, canceled drags, back, recreation, dismissal and repeated choices. Check haptics on real hardware if authorized. Rerun the same preview, investigate repeat edits, and return the matched controls, manual conversions, preserved exceptions and verification evidence in one summary.

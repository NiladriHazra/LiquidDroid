# One settings screen, two apps

The [iOS view](ios/SettingsView.swift) and [existing Android screen](android/SettingsScreen.kt) deliberately use different labels for the same action. The agent uses the iOS screen as a reference and edits the Android UI where it can verify the match.

## Try it without an app

From the extracted Compose ZIP, use Python 3.9 or newer. This example creates a disposable Kotlin source tree and previews the exact five controls below. The temporary project is for scanning. To build the actual example, see the verification command below.

```sh
LD="$PWD"
WORK="$(mktemp -d)"
mkdir -p "$WORK/app/src/main/kotlin"
cp "$LD/examples/paired/android/SettingsScreen.kt" "$WORK/app/src/main/kotlin/"
printf 'include(":app")\n' > "$WORK/settings.gradle.kts"
printf 'android { defaultConfig { minSdk = 31 } }\n' > "$WORK/app/build.gradle.kts"
python3 "$LD/adopt.py" --project "$WORK" --ios "$LD/examples/paired/ios" --report "$WORK/plan.json"
```

| SwiftUI | Android evidence | Result |
| --- | --- | --- |
| Notifications toggle | Both use `settings.alerts` | `Switch` retains its state and callback |
| Slider | Same screen and `level` binding | `Slider` keeps three intermediate steps |
| Preview with `.glass` | ID `settings.preview` points to **Try it** | `FilledTonalButton` keeps the Android label and preview action |
| Save with `.glassProminent` | ID `settings.save` | `Button` keeps the save action |
| Graphical date picker | ID `settings.start` | Review the date model before replacing |

Try the conversion in the disposable copy and verify a second preview proposes no repeat changes.

```sh
python3 "$LD/adopt.py" --project "$WORK" --ios "$LD/examples/paired/ios" --apply
diff -u "$LD/examples/paired/android/SettingsScreen.kt" "$WORK/app/src/main/kotlin/SettingsScreen.kt"
python3 "$LD/adopt.py" --project "$WORK" --ios "$LD/examples/paired/ios"
```

The first pass reports four ready and one review. The second reports four existing and the same review. A diff exits with status 1 when it shows edits.

## Resolve the calendar once

[ReviewedCalendar.kt](reviewed/ReviewedCalendar.kt) is the example’s manual conversion. Place it beside the migrated screen and replace the `DatePicker(state = start, …)` call with `ReviewedCalendar(state = start, …)`. Remove the old `DatePicker` import. Keep the state owner, test tag and modifier.

This specific app has an unrestricted, calendar-only picker. Its state stores dates and displayed months at midnight UTC. The bridge preserves an empty initial selection, month changes and the supported year range. The SwiftUI example starts on today. The Android app retains its own initial value. Ask the agent to inspect custom selectable dates, input modes, time zones and range restrictions before applying a bridge to another app.

The bridge is specific to this one setting. The `// liquiddroid-id: settings.start` marker immediately above `LiquidCalendar` lets the next scan recognize the reviewed control through its wrapper. All five matches now report `existing`. Do not put a single screen’s ID on a reusable design-system component.

## Use your own apps

Give your agent both source roots once. Read [the control map](../../docs/swiftui-controls.md) for the other controls. The [agent workflow](../../.agents/skills/liquiddroid-port/SKILL.md) covers shared design systems, complex cases and interaction checks.

> Read LiquidDroid’s AGENTS.md. Use liquiddroid-port with my iOS app as a read-only reference. Match the same screens across my Android modules, apply verified replacements, resolve manual cases in shared components and check the builds and interactions. Keep Android business logic and platform support intact. Give me one report of the results and remaining decisions.

Prefer existing `.accessibilityIdentifier("settings.save")` and `Modifier.testTag("settings.save")` on the actions. If both apps already have different names, pass a local JSON file with `--mapping /private/path/map.json`. Keys are iOS names and values are Android names. Use the same mapping when applying.

```json
{
  "screens": { "PreferencesView": "SettingsScreen" },
  "ids": { "ios.commit": "settings.save" }
}
```

An adjacent `// liquiddroid-id: settings.save` comment can also mark a call. Keep identifiers unique. Ambiguity, conflicting evidence, unsupported signatures and custom styles require review. Source analysis cannot see runtime view hierarchies or prove equivalent behavior. Keep plans private because they include labels, file names and identifiers.

For one component, repeat the same `--file` and `--only` filters on preview and apply. From a **library checkout**, use `scripts/adopt.py` and pass `--bundle "$LD"` to apply.

## Run the migrated app

From a library checkout with the Compose ZIP in `build/deliverables/`, choose a new output directory. The verifier checks both projects, the five-control match and repeatability, then builds and lints the starter and migrated app. Point `ANDROID_SERIAL` at an authorized arm64 test device.

```sh
python3 -B scripts/verify-adoption.py --output build/paired-check
adb -s "$ANDROID_SERIAL" install -r -t build/paired-check/project/app/build/outputs/apk/debug/app-debug.apk
adb -s "$ANDROID_SERIAL" shell am start -S -n dev.liquiddroid.consumer/.MainActivity --ez paired true
```

Tap **Try it** and **Save**. Each should increment only its own counter. Select a calendar day and change months. Launch the same activity without the extra to inspect the eleven-control Android-only pass.

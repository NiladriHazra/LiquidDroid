# LiquidDroid integration instructions

This is the extracted Android Studio starter. Run its `adopt.py` with Python 3.9 or newer and pass the separate **target Android project** with `--project`. Read `README.md` for prerequisites. Keep the libraries, license files and notices together.

For a SwiftUI reference, follow `.agents/skills/liquiddroid-port/SKILL.md`, `docs/swiftui-controls.md` and `examples/paired/README.md`. Use `python3 "$LD/adopt.py"` from the extracted folder instead of a checkout’s `scripts/adopt.py`. Set `LD` to this folder.

1. Identify the Android modules and shared design system. Keep the iOS app read-only. Preview the entire requested scope before editing. Use a new private report path outside both applications.
2. Verify screen, intent, binding, style and action for each proposed match. Apply confirmed changes within the requested scope. Keep unsupported behaviors intact and handle the review list in the same task.
3. Build the application and exercise the changes. Compare authorized screenshots and interactions in matching states. Report measured coverage, remaining differences and untested behavior. Do not claim visual parity from a source match.

```sh
python3 "$LD/adopt.py" --project "$ANDROID" --ios "$IOS" --module app --report "$PLAN"
python3 "$LD/adopt.py" --project "$ANDROID" --ios "$IOS" --module app --apply
```

For a targeted change, repeat the same `--file` and `--only` filters on both runs. For Android-only adoption, omit `--ios` and `--report`. Never upload private source, the plan, screenshots or credentials for matching.

# LiquidDroid agent instructions

## Port an existing iOS design to an Android app

When a user asks to match a SwiftUI app, adopt LiquidDroid app-wide or migrate one feature, start with the [porting workflow](.agents/skills/liquiddroid-port/SKILL.md) and [control map](docs/swiftui-controls.md). A working [pair of screens](examples/paired/README.md) shows an automated pass and a reviewed date-picker conversion.

- Identify the user’s iOS source, Android Gradle root, target modules and design-system owners. Treat iOS as a read-only visual and behavioral reference. Preserve the Android app’s business logic, navigation, view models, accessibility, localization, analytics and platform support.
- Preview once across the requested scope. From this checkout, run the following with the actual paths. No ZIP is required for source comparison.

```sh
python3 scripts/adopt.py --ios /path/to/iOS --project /path/to/Android --module app --report /path/to/new-plan.json
```

- Use a current extracted Compose release with `--bundle /path/to/LiquidDroid` for application. Verify its origin and checksums before executing its scripts. For one module or one control use `--module`, `--file` or `--only`. Follow the workflow to apply the authorized changes and resolve the review list as a batch. Keep reports out of source control. Never upload either app’s source to a service for matching.
- A shared host cannot replace arbitrary app controls. Trace custom components to the owning implementation. Handle complex screens with a direct LiquidDroid integration and test the result. Never claim that compiling proves visual or interaction parity. Keep incompatible or uncertain controls working, and return a single list of unresolved decisions.

## Work on the library itself

Use `./scripts/liquiddroid` for Android builds so the pinned source transforms are active. Keep the dependency checkout clean. Preserve licenses, change notices and bundled asset terms. Read [development](docs/development.md), [performance](docs/performance.md) and [release verification](docs/releasing.md) for the relevant checks. Keep signing material, external source, phone captures and local reports private. Use a named test device and confirm the gallery has focus before input. Do not publish, change repository visibility or install on a personal device without authorization.

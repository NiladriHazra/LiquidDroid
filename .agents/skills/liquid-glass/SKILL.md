---
name: liquid-glass
description: Turn an existing Kotlin and Jetpack Compose Android app into Liquid Glass with LiquidDroid. Use when someone asks to make their app Liquid Glass, add LiquidDroid to an app, or restyle a whole Compose app.
---

# Make a Compose app Liquid Glass

Finish with the whole app converted and building, before and after screenshots, and its behavior unchanged.

## Check the app first

If any of these is false, stop and tell the person before editing. Do not raise a version yourself, since that changes which phones the app supports.

- The screens are Kotlin and Jetpack Compose with Material 3. Flutter, React Native and XML layouts are not supported.
- `minSdk` is 31 or higher and `compileSdk` is 37.1 or higher.
- The app can ship an `arm64-v8a` build. Keep every other ABI it has.
- The Git working tree is clean, and the app builds before any change.

## Get LiquidDroid

Download `https://github.com/NiladriHazra/LiquidDroid/releases/latest/download/LiquidDroid-Compose-arm64.zip`, extract it outside the project, and set `LD` to that folder. Ask first if the person's setup requires approval for downloads.

## Convert

1. Create a branch named `liquid-glass`. Do not commit to the current branch, and never push.
2. Capture the main screens on an emulator, or on a device the person agreed to: home, a list scrolled halfway, one menu, dialog and sheet, in light and dark.
3. Preview, then apply. Repeat `--module` for each module with screens, starting with a shared design system.

   ```sh
   python3 "$LD/adopt.py" --project . --module app
   python3 "$LD/adopt.py" --project . --module app --apply
   ```

4. Build. Fix compile errors only in converted calls. If a call cannot be made to fit, put its Material import back and list it.

The tool swaps page layouts, top and bottom bars, tabs, sheets, dialogs, menus, drawers, buttons, chips, switches, sliders, text fields and messages. It lists every call it leaves on Material.

## Finish what the tool cannot see

- **Let pages scroll beneath the bars.** Glass over an empty strip looks flat. Where a list sits inside `Modifier.padding(innerPadding)`, pass `innerPadding` as the list's `contentPadding` instead. Keep the modifier on pages that do not scroll.
- **One host.** If the tool flags a custom entry point, wrap the app's content in one `LiquidDroidApp` inside its own theme.
- **Wrapped components.** Convert inside the app's own `AppButton` or `AppTopBar`, so every caller follows.

Keep callbacks, state, navigation, analytics, permissions, text and accessibility labels as they are. Do not add glass to list rows or cards, since many panes on one screen slow scrolling.

## Check before you say it is done

- The app builds, and its own tests give the same results as before.
- Capture the same screens again and look at every pair: text readable over light and dark content, the app's own colors kept, nothing clipped or under the system bars.
- Tap every bottom destination and drag across them. Open and dismiss each kind of sheet, dialog, menu and drawer, press Back, and rotate.
- Bar items and icon buttons still have their TalkBack names.

Report in plain words what changed, what stayed on Material and why, and what was not checked, with the before and after pictures. Leave the branch for the person to merge.

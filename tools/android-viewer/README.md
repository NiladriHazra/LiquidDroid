# Local Android viewer

Open one of the 51 LiquidDroid examples in a real Android emulator, then click or drag in the browser to interact with that app. The computer running the emulator also serves the page. There is no hosted Android instance or remote access.

**On an Android phone**, install [LiquidDroid Preview](https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.1-preview/LiquidDroid-Preview-arm64.apk). Browse the directory or open the Android action on the website to go straight to a component. Use Back to return to the list. The signed phone app has no emulator bridge. Use the debug build below for local streaming.

## Start a disposable emulator

Use an **empty, dedicated** Android Studio virtual device called `LiquidDroidPreview`. Choose an ARM64 Android 12 or newer system image. The preview APK currently packages only `arm64-v8a` native libraries. Keep personal accounts, private apps and files off this AVD. The viewer never discovers devices, creates an AVD, installs APKs or starts the emulator.

Use Python 3.9 or newer and put the Android SDK `platform-tools` and `emulator` directories on your PATH. Follow the [project setup](../../docs/development.md) for the Android build. Run these commands from the repository root.

1. Build the debug APK.

   ```sh
   ./scripts/liquiddroid :preview:assembleDebug
   ```

2. In a separate terminal, start the dedicated AVD with an unused port. The example reserves **5580** for this session. Read-only mode discards changes when the emulator closes.

   ```sh
   emulator -avd LiquidDroidPreview -port 5580 -read-only -no-snapshot -no-audio
   ```

3. Wait for Android to finish starting. Verify the selected emulator before installing the debug APK. The name must match on the first line.

   ```sh
   if [ "$(adb -s emulator-5580 emu avd name | head -n 1 | tr -d '\r')" = LiquidDroidPreview ]; then
     adb -s emulator-5580 install -r gallery/preview/build/outputs/apk/debug/preview-debug.apk
   fi
   ```

4. Leave the emulator unlocked and start the bridge. Both `--serial` and `--avd` are required. The initial component defaults to `dock`. Use `--help` to see all supported IDs. On first launch, dismiss Android's full-screen tip in the emulator if it appears.

   ```sh
   python3 tools/android-viewer/preview.py --serial emulator-5580 --avd LiquidDroidPreview --component calendar
   ```

5. Open the **private URL** printed by the script in a current browser on this same computer. Keep the terminal open. Choose an example from the list and use click, tap or drag. To stop, press Control-C in the terminal and close only the disposable emulator.

## How it works

- The viewer checks the serial, the exact AVD name, emulator properties and Android version before launching the preview. It refuses physical device serials, network serials and `emulator-5554`. Use a dedicated AVD name starting with `LiquidDroid` and an unused even emulator port from 5556 to 5682.
- The debug APK checks its build and emulator hardware. It accepts only a shell or root ADB peer with a fresh secret. The local client opens one ADB connection to that app socket. No additional device ports, screen capture permission, system input injection or Android network permission are needed.
- The browser server binds to `127.0.0.1` on a random port. It checks the host, origin and an independent session key for every frame or gesture. The key travels in the initial URL fragment and stays in the tab's session storage. Do not share the address, use a tunnel or publish the terminal output.
- Android copies the app window and its own rendering surfaces with PixelCopy. The app draws its own popup views separately. The viewer pauses when the preview loses focus, the device locks, or the browser tab is hidden. No system UI, keyboard or unrelated app surface is captured. Touch events go directly to the focused preview view. The release APK excludes the bridge.
- Frames use JPEG, at most 540 × 1120 pixels, with a 30 fps request ceiling during interactions and slower polling at rest. The browser keeps one frame in flight and combines queued drag moves. Frames stay in memory. There is no audio, keyboard forwarding or multi-touch. The browser stream adds latency and compression, so use the emulator window or device measurements for rendering benchmarks.
- If the browser says Paused, bring the preview to the foreground and unlock the AVD. If it disconnects, stop and restart the script. A release APK cannot serve the viewer.

## What the stream shows

Use **Phone frame** to show or hide the bezel. The actual display size comes from the AVD. The viewer samples the app at up to 30 images per second during input and reduces sampling while idle. Android renders the controls. JPEG transport, popup blur and the missing system keyboard can change what you see in the browser. Use the emulator window itself to judge motion and text input.

## Offline checks

These tests use mocked ADB responses, in-memory protocol data and a loopback HTTP listener. No Android device, browser or package installation is required.

```sh
python3 -B -m unittest discover -s tools/android-viewer -p 'test_*.py'
node --check tools/android-viewer/viewer.mjs
```

# Rendering and input

The app has two rendering paths. The [Compose host](compose.md) records the supplied backdrop separately from the controls. Android draws the composition using the graphics layer and platform effects. The same host accepts existing Compose content. Do not put a SurfaceView in the backdrop slot. Its pixels belong to a separate surface.

## The native surface

The native path renders a complete screen in one Rune window. The Kotlin entry points run on the Android main looper. The library owns the Android surface, touch dispatch, keyboard and frame scheduling. Rust owns the widget tree, layout, gesture state and graphics commands. The GPU executes the backdrop filters and optical shader through Rune’s GPU backend. The [optical shader](../library/glass/src/lens.wgsl) runs on the sampled backdrop. There is no extra JNI round trip for every glass pane.

## Hosting from Android

When opening the Rune gallery or mixer, the app calls `LiquidView.preloadRenderer()` on a worker thread. This optional step loads the shared library before UI construction. Create and release the actual view on the main thread. The Compose host accepts an `onFirstFrame` callback for the first presentation and an `onRenderError` callback for terminal renderer failures. The gallery keeps the system launch view until a frame arrives or a short timeout expires.

Use [LiquidDroid](../library/liquid/src/main/kotlin/dev/liquiddroid/liquid/LiquidDroid.kt) inside Compose or create a `LiquidView` for the Android View system. Only one active view is supported per process. For a manually hosted view, add it as a lifecycle observer, forward Back to the view and call `release()` when the view leaves its owner. The composable handles those responsibilities.

[LiquidScene](../library/liquid/src/main/kotlin/dev/liquiddroid/liquid/LiquidScene.kt) encodes a screen as an ordered list of keyed items. A packet contains a version, appearance flags, background, title and entries. Each entry carries an ID, kind, label, initial value and optional strings. Text uses UTF-8. The limits are 256 items, 255 strings per options list, 65,535 bytes per string and 1 MiB per packet. Use stable IDs across revisions. Give a new control a fresh ID when its meaning changes.

The [packet writer](../library/liquid/src/main/kotlin/dev/liquiddroid/liquid/ScenePacket.kt) appends fields to one bounded buffer. It writes ASCII directly and uses the platform UTF-8 encoder for other text. A rejected entry or group rolls back its bytes, keys and callbacks so a caller can retry with a shorter value. Finishing the scene takes an independent snapshot.

The [native parser](../library/glass/src/gallery/bridge/mod.rs) validates the complete packet before replacing the active scene. A changed callback with an identical packet needs no native submission. Reconciliation retains compatible native control models and live values. A host-provided replacement value overrides the old one. Selection and keyboard composition can therefore survive an unrelated label update.

Touch, keyboard and accessibility actions enter Rune through its Android host. Kotlin callbacks run on the main thread after the native frame commits the actions. This keeps callbacks outside the Rust model borrow. Keep them short. Avoid disk access or decoding images there. For a high-frequency value, update application state only when other screen content needs it. See the [mixer](../gallery/src/main/kotlin/dev/runedroid/gallery/GalleryActivity.kt) for controlled values and saveable state.

## Rendering order

1. Draw the background and the scene content behind each control. The gallery uses original procedural artwork. The initial software frame has a matching palette while the GPU warms up.
2. Blur the sampled region using Rune's pooled backdrop operations. Capture and blur apply inside this window. A glass surface cannot read another Compose subtree, Android window or arbitrary pixels from another process.
3. The [compositor](../library/glass/src/optics.rs) gathers visible effect instances, uploads their geometry and material data together and reuses GPU resources for the device. The [lens shader](../library/glass/src/lens.wgsl) computes the edge distance in logical points, bends the sample coordinates, adds directional reflections and uses the active contact to light the glass.
4. Draw sharp text and symbols above the optical layer. Keep a control's content after the material in paint order. Painting a solid fill under a clear lens hides the scene that should be refracted.

A scene without optical surfaces takes the normal Rune draw path. Kotlin never reads the rendered pixels back. The Android UI looper handles input, layout, drawing and command encoding. For a supported Vulkan surface, Rune can hand command buffer finalization, submission and presentation to a worker after the first frame. GLES, captures, pending video waits and device recovery take the inline path. Slow callbacks and layout can still delay a frame.

The compositor skips a GPU buffer write when the packed pane records are byte-for-byte identical to the last upload on that buffer. It still captures the current background and issues the draw, so a moving photograph stays live under a stationary lens. Replacing the buffer or device discards the old records.

## Local effects

Regular surfaces diffuse the image before refraction. Clear uses a tighter blur to retain texture. The smaller button surface transmits more detail. Its optional sRGB tint colors the image below the reflected light so a colored button can retain a moving highlight. Opaque mode bypasses the sampled pass.

The lens measures distance to its perimeter in logical points. Large panes follow the same continuous corners as the background. A rounded optical edge bends the image nearest the outline and leaves the center in place. The shader bounds its reads to the visible capture area, including when an element scrolls under a clipped viewport. It draws the label last.

For a broad pane, `Clear` bends the outer 18 points and reaches up to 32.5 points inward. `ClearLarge` and `RegularLarge` bend the outer 20 points and reach up to 60 points inward. The large styles limit that reach to half the shorter side. These are parameters of the LiquidDroid shader. A shared pooled blur lets `ClearLarge` sample the transmitted color once per visible fragment at either Balanced or Full quality. `RegularLarge` also scatters light toward the face and darkens the shoulder before the narrow reflection is applied.

The `large-panes` check in [the render suite](../scripts/render-gallery.sh) puts a white stripe 30 points inside a dark pane. The large transparent lens must show a second, narrow image of the stripe at the rim. The shallow lens must leave the rim dark. The same 3× capture checks continuous corners at radii of 46 and 48 points, on either side of the transition where the corner curves meet.

For a comparison against a second renderer, use [compare-panes.py](../scripts/compare-panes.py) with Python 3 and Pillow. Take unscaled PNG screenshots at 1170 × 2532 pixels. Both screens should show the same center-cropped photo and light or dark gradient. The reference needs a second capture without the controls. Keep the lower third still in both reference frames.

```sh
python3 scripts/compare-panes.py reference.png bare-reference.png android.png
```

Use two 354 × 144 point panes at x = 18 with a 30 point corner radius. Place Regular at y = 149.5 and Clear at y = 307.5. This matches a 390 × 844 point viewport with a 24 point status inset, normal type size and two consecutive `surface` calls in a titled Rune scene. For a SwiftUI reference, use [interactive glass effects](https://developer.apple.com/documentation/swiftui/applying-liquid-glass-to-custom-views) on continuous rounded rectangles. The background tint is white in light appearance and black in dark appearance. Use gradient stops of 76%, 56%, 4%, 4% and 48% opacity at 0%, 14%, 25%, 94% and 100% of the display height.

The script checks that the unobstructed reference background stayed fixed, converts tagged colors to sRGB and compares the original pixel positions. The score excludes the outer two points and the center label rectangle. The edge band extends to 28 points inside the contour. Each region reports its pixel count, mean absolute channel error and mean signed difference per channel. Positive bias means the Android channel is brighter. A small error in one scene gives no information about frame timing or other components.

The compositor reads the pointer once per frame. Only lenses containing the contact receive its position. A critically damped spring raises the light at 10 Hz. A slower 2 Hz spring expands and fades it on release. The compositor stops requesting frames once the light settles. A new press starts its own light, including during a previous release.

Thumbs on sliders and switches use their own optical pass. The resting body fades over the live rail. Their blur decreases to zero at full lift. A touch starts a resting lens with 8.33 ms of spring motion so even a first frame with zero elapsed time can show contact. A second press preserves a moving lens’s momentum. The lift starts to settle no sooner than 220 ms after contact, even after a quick tap. The action and haptic can finish on release while that animation continues. Reduced motion skips the wait.

The segmented control keeps its hit areas fixed while a dragged indicator follows the original grab point. Touching an unselected label dims it over 60 ms. The selection stays put until release. Moving off the target or cancelling fades the label back over 140 ms and leaves the selected value intact.

Glass effects apply their own opacity. A fading lens placed in an isolated layer would read an empty backdrop while it appears, letting the undistorted rail show through until the transition finishes. The [stationary contact test](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/NativeContactTest.kt) samples the Android surface during the hold, before moving the pointer. It checks the width of the green band as well as the colors of the switch and slider.

The Android host sends a new photo only when the `GlassBackdrop` instance changes. It copies the encoded data through JNI with the scene update. Rune decodes it on a worker, prepares a GPU texture and wakes the view. No Android bitmap is captured during a drag.

The [magnifier](../library/glass/src/magnifier.rs) follows the finger with an immediate source position and a spring for the lens itself. Its capture rectangle encloses both the magnified source and the destination because Rune also uses that rectangle to clip the draw. The [shader](../library/glass/src/lens.wgsl) takes a single filtered sample per pixel and keeps the interior neutral. Keep secure input outside any sampling area.

The [toolbar](../library/glass/src/actions.rs) uses a single optical pass for two to five circular buttons. At each pixel the two nearest circles determine the contour, including the narrow bridge as they separate. Each action remains a separate accessible button.

## Material and motion choices

| Option | Behavior |
| --- | --- |
| Regular | Diffusion and tint behind text and icons |
| RegularSmall | The same diffusion with a short exterior shadow for compact controls |
| RegularMedium and RegularLarge | A wider exterior shadow around a floating surface, with the same optical response at equal size |
| Clear | Lower diffusion, an 18-point refracting edge and no exterior shadow |
| Panel | Higher opacity for forms and long text |
| Frosted | Backdrop blur and an edge stroke, with refraction disabled |
| Balanced | Optical controls, cheaper panels and fewer blur passes for small lenses |
| Full | Optical panels and stronger scroll edge treatment |
| Automatic | Starts at Balanced and adjusts to observed update and encode cost |
| Reduced transparency | Opaque fills with visible boundaries |

Use regular glass for floating controls, a solid grouped background for dense rows and clear glass for images with predictable contrast. A full-screen stack of transparent layers increases overdraw. Keep the number of visible optical surfaces small, especially on a mid-range GPU.

[ControlMotion](../library/glass/src/interaction.rs) shares a transient lens between related controls. The [spring model](../library/glass/src/dynamics.rs) integrates elapsed time, retains velocity when retargeted and switches to the target immediately under reduced motion. Direct drags and predictive back events must not be animated a second time by layout. A canceled back preview restores its original detent or detail page.

## Live frame counter

Enable **Settings → Show FPS** in the gallery. This optional diagnostic remembers its setting across launches. It counts Android window frame reports on Compose screens and [drawn Rune frames](../library/glass/src/gallery/mod.rs) on the native surface. Android delivers [frame metrics](https://developer.android.com/reference/android/view/Window.OnFrameMetricsAvailableListener) per window. A separate, non-interactive popup keeps the readout’s own drawing out of the count.

Every half second the [meter](../gallery/src/main/kotlin/dev/runedroid/gallery/FrameRateOverlay.kt) divides new frames by actual elapsed time. A window with no frames reads **FPS idle**. A short burst can span only part of a window and produce a lower number. Pause, screen changes and disabling the switch release the meter. Use [presentation timestamps](../scripts/frame-benchmark/README.md) when measuring what reached the display.

## Automatic quality

The Android gallery and Mixer use [AdaptiveQuality](../library/glass/src/quality.rs). For custom Kotlin scenes, pass `quality = GlassQuality.Automatic` to `liquidScene`. The default for app scenes is Balanced. A Rust host can call `observe` from Rune's `on_frame_encoded` hook and use the result on the next redraw. No extra frame is requested to take a measurement.

The controller considers only drawn frames that report a refresh rate and CPU timings. It ignores the first six samples. It steps down one level if at least six of the last 24 samples exceed 90% of the current frame budget. After a step down, promotion requires two seconds of cooldown followed by three seconds of sustained headroom, counted in sampled display intervals. A refresh rate change resets the headroom check and retains evidence of missed budgets. This signal measures CPU work during update and command encoding. Display latency, thermal headroom and GPU completion require separate hardware measurements.

The two main material samples and the draggable study lens retain at least Balanced optics during automatic adjustment. This prevents a dropped frame from replacing refraction with a flat fill halfway through a drag. An explicit Frosted selection still takes effect.

## Extension points

The Kotlin builder covers the common screen composition model. For custom composition, implement a Rune view in Rust. Use `Glass::from_system(cx)` as the starting point, place the scene inside the safe area, install `GlassCompositor::default()` and advance active motion from the host poll hook. The [gallery host](../library/glass/src/gallery/mod.rs) demonstrates this setup. The independent [weekly example](../examples/weekly) and [optional series helper](../examples/series-jni) can be evaluated separately.

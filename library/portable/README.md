# Portable glass for Compose

Use a live glass surface behind an existing Android control while keeping its focus, input, semantics and drawing intact. The portable module has no native ABI requirement. It uses Compose UI and the Android graphics stack.

## Add it to an app

Copy this directory without its build outputs and include the root Apache 2.0 license. Add `include(":portable")` to your Android settings file and `implementation(project(":portable"))` to the consuming module. The host must provide the Android library and Kotlin Compose plugins. This module targets compile SDK 37, min SDK 26 and Compose UI 1.11.4. The example also uses Compose Foundation. For an existing Compose module you can use [RuneBackdrop.kt](src/main/kotlin/dev/liquiddroid/portable/RuneBackdrop.kt) directly with the same license.

## Start with two siblings

Remember one backdrop for a screen. Mark the content that scrolls behind the controls, then add a glass modifier to the foreground container. The glass samples only the recorded sibling. Include the background after the source modifier if it should be visible through the lens.

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.liquiddroid.portable.rememberRuneBackdrop
import dev.liquiddroid.portable.runeGlass
import dev.liquiddroid.portable.runeSource

@Composable
fun GlassPanel(
    surface: Color,
    timeline: @Composable () -> Unit,
    controls: @Composable () -> Unit,
) {
    val backdrop = rememberRuneBackdrop()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().runeSource(backdrop).background(surface)) {
            timeline()
        }
        Box(
            Modifier.align(Alignment.BottomCenter)
                .padding(8.dp)
                .fillMaxWidth()
                .runeGlass(
                    backdrop = backdrop,
                    shape = RoundedCornerShape(28.dp),
                    tint = surface.copy(alpha = .56f),
                    fallback = surface,
                )
                .padding(12.dp),
        ) {
            controls()
        }
    }
}
```

## Cost of one frosted panel

The source stays at display resolution. For blur radii below 8 physical pixels the intermediate layer also stays at full resolution. At 8 px it uses half the width and height, and at 24 px it uses one third. The shader coordinates, padding and blur radius follow the same scale. The border, text and icons render at full resolution.

For a 1080 × 144 px panel with a 54 px blur, the padded intermediate changes from 1242 × 306 to 414 × 102 px. That is **42,228 pixels instead of 380,052**. At a fixed relative position the panel records its reference to the live source once across 120 draws. Movement, detachment or cache recreation can trigger a new recording.

These are geometry and display-list checks in [GlassSampleTest](src/test/kotlin/dev/liquiddroid/portable/GlassSampleTest.kt). They measure requested layer dimensions and recording calls. Actual GPU work, frame times and optical quality depend on the device. For a visual comparison check fine stripes, scrolling text and a moving keyboard at the same density.

When animating a color, pass the current color as `tint` and keep the shape, backdrop, fallback and blur stable. The tint is read in the draw pass so the animation can reuse the cached lens and sampled layer. The [Samsung measurements and reproducible workload](../../benchmarks/portable/README.md) cover tint changes, a moving dock and synthetic scrolling.

## Rendering and checks

- Use one source per backdrop. Keep every lens outside its source tree in the same window. Position tracking supports translations, including keyboard insets. Keep the source and lens at the same scale and rotation.
- On Android 13 and newer, rounded rectangles with uniform radii use an edge refraction shader over a GPU blur. Android 12 uses a slight magnification over the blur. The sampled layer covers the panel plus a blur margin. It reuses the source display list without reading pixels back to the CPU.
- On Android 8 through 11, software canvases and detached sources, the fill is the opaque fallback color. To request reduced transparency, pass a null backdrop and omit the source modifier. Use theme colors that keep foreground text readable.
- Keep system windows, camera surfaces and independent video surfaces outside the sample. Give a scrollable timeline enough end padding to reveal the last item above the overlay.
- Verify with moving colored content, light and dark appearance, keyboard changes, navigation away and back, large text and a software or pre-31 device. The source should move through the lens while the foreground remains sharp.

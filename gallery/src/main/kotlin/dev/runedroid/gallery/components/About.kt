package dev.runedroid.gallery.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.runedroid.gallery.BuildConfig
import dev.runedroid.gallery.R
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val REPOSITORY = "https://github.com/NiladriHazra/LiquidDroid"

@Composable
internal fun AboutExample() {
    val colors = LocalGlassColors.current
    val handler = LocalUriHandler.current
    val feedback = LocalHapticFeedback.current
    var unavailable by remember { mutableStateOf<String?>(null) }
    fun open(url: String) {
        feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
        try {
            handler.openUri(url)
            unavailable = null
        } catch (_: IllegalArgumentException) {
            // Compose reports a missing browser here. Leave the full URL available for copying.
            unavailable = url
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GalleryIcon()
        Text(
            stringResource(R.string.app_name), style = IosTypography.title2, fontWeight = FontWeight.Bold,
            color = colors.content, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() },
        )
        Text(
            "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            style = IosTypography.subheadline, color = colors.secondaryContent, textAlign = TextAlign.Center,
        )
        Text(
            "Liquid glass controls for Android, built with Jetpack Compose, Rune and Rust.",
            style = IosTypography.body, color = colors.content, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    GlassGroupedList {
        AboutLink("Source code", "NiladriHazra/LiquidDroid", "chevron.left.forwardslash.chevron.right", first = true) {
            open(REPOSITORY)
        }
        AboutLink("Library license", "Apache License 2.0", "doc.text") {
            open("$REPOSITORY/blob/main/LICENSE")
        }
        AboutLink("Notices", "Software, fonts and artwork", "book.closed") {
            open("$REPOSITORY/blob/main/docs/development.md#licenses")
        }
    }
    unavailable?.let { address ->
        SelectionContainer {
            Text(
                "No browser available. Copy this link to open it elsewhere.\n$address",
                style = IosTypography.footnote, color = colors.secondaryContent,
                modifier = Modifier.padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun AboutLink(title: String, detail: String, icon: String, first: Boolean = false, onClick: () -> Unit) {
    GlassListRow(
        title, subtitle = detail, systemName = icon, showTopSeparator = !first, onClick = onClick,
        trailing = {
            SfIcon("arrow.up.forward", "Opens GitHub", tint = LocalGlassColors.current.secondaryContent, size = 16.dp)
        },
    )
}

@Composable
private fun GalleryIcon() {
    val resources = LocalResources.current
    val side = 88.dp
    val pixels = with(LocalDensity.current) { side.roundToPx() }
    // Rasterize the actual adaptive icon away from the navigation animation's UI thread.
    val icon by produceState<ImageBitmap?>(null, resources, pixels) {
        value = withContext(Dispatchers.Default) {
            resources.getDrawable(R.mipmap.ic_launcher, null).toBitmap(pixels, pixels)
                .apply { prepareToDraw() }.asImageBitmap()
        }
    }
    Box(Modifier.size(side)) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(side)) }
    }
}

package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassSymbol
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidIcon
import dev.liquiddroid.compose.LiquidIconButton
import dev.liquiddroid.liquid.ButtonStyle

/** Exercise regular, prominent and disabled states on the actual fade transport. */
@Composable
internal fun FadePlaybackActions(
    running: Boolean,
    started: Boolean,
    finished: Boolean,
    onReset: () -> Unit,
    onToggle: () -> Unit,
    onFinish: () -> Unit,
) {
    val label = when {
        running -> "Pause"
        finished -> "Replay fade"
        started -> "Resume"
        else -> "Preview fade"
    }
    val symbol = if (running) GlassSymbol.Pause else GlassSymbol.Play
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Leave room for both 48dp controls, gutters, the center button's insets and its label.
        val compact = maxWidth < 172.dp + 120.dp * LocalDensity.current.fontScale
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiquidIconButton(
                symbol = GlassSymbol.PreviousTrack,
                contentDescription = "Reset fade",
                enabled = started || running,
                onClick = onReset,
            )
            if (compact) {
                LiquidIconButton(symbol, label, prominent = true, size = 52.dp, onClick = onToggle)
            } else {
                LiquidButton(
                    onClick = onToggle,
                    modifier = Modifier.weight(1f),
                    style = ButtonStyle.Prominent,
                ) {
                    LiquidIcon(symbol, contentDescription = null, size = 16.dp)
                    Text(label, maxLines = 1)
                }
            }
            LiquidIconButton(
                symbol = GlassSymbol.NextTrack,
                contentDescription = "Finish fade",
                enabled = !finished,
                onClick = onFinish,
            )
        }
    }
}

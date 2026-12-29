package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassButtonSize
import dev.liquiddroid.compose.GlassRecipe
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidIconButton
import dev.liquiddroid.compose.LiquidMenu
import dev.liquiddroid.compose.LiquidMenuItem
import dev.liquiddroid.compose.LiquidMenuSeparator
import dev.liquiddroid.compose.LiquidPane
import dev.liquiddroid.compose.LiquidSwitch
import dev.runedroid.gallery.Page
import dev.liquiddroid.liquid.ButtonStyle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionGroup as GlassToolbarActionGroup
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionStyle as GlassToolbarActionStyle
import io.github.neoruaa.glasmio.glass.GlasmioToolbarContactRow as GlassToolbarContactRow
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import io.github.neoruaa.glasmio.ui.GlasmioPopover as GlassPopover
import io.github.neoruaa.glasmio.ui.glasmioGroupedListClip as glassGroupedListClip
import io.github.neoruaa.glasmio.ui.glasmioGroupedListRowBackground as glassGroupedListRowBackground

private val recipes = listOf(
    Triple(GlassRecipe.RegularSmall, "Regular Small", "Compact surfaces"),
    Triple(GlassRecipe.RegularMedium, "Regular Medium", "Floating controls"),
    Triple(GlassRecipe.RegularLarge, "Regular Large", "Large surfaces"),
    Triple(GlassRecipe.Clear, "Clear", "Minimal diffusion"),
)

internal fun LazyListScope.materialExamples(photo: Boolean, setPhoto: (Boolean) -> Unit, go: (Page) -> Unit) {
    item("adaptive") {
        GlassGroupedList {
            GlassListRow("Adaptive Glass", subtitle = "Drag a surface through light and shade",
                onClick = { go(Page.Adaptive) }, showTopSeparator = false)
        }
    }
    recipes.forEach { (material, label, detail) ->
        item(key = material.name) {
            LiquidPane(
                modifier = Modifier.fillMaxWidth().heightIn(min = 148.dp),
                recipe = material, alignment = Alignment.CenterStart, onClick = { setPhoto(!photo) },
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(label, style = IosTypography.title2)
                    Text(detail, style = IosTypography.subheadline, color = LocalGlassColors.current.secondaryContent)
                }
            }
        }
    }
    item("buttons") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Leave the backdrop in place through the whole release animation.
            LiquidButton("Glass", {}, Modifier.fillMaxWidth())
            LiquidButton("Glass Prominent", {}, Modifier.fillMaxWidth(), ButtonStyle.Prominent)
        }
    }
    item("actions") { ContactActions { setPhoto(!photo) } }
    item("popover") {
        var shown by remember { mutableStateOf(false) }
        GlassPopover(
            visible = shown, onDismissRequest = { shown = false }, adaptToSheet = false,
            anchor = { LiquidButton(onClick = { shown = true }, size = GlassButtonSize.Medium) { Text("Popover") } },
        ) { Text("Tap a pane to switch between Pearl and the lagoon.") }
    }
}

@Composable
private fun ContactActions(changeBackground: () -> Unit) {
    var separated by rememberSaveable { mutableStateOf(false) }
    var fusion by rememberSaveable { mutableStateOf(false) }
    var favorite by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val icon = if (favorite) "heart.fill" else "heart"
    val mark = if (favorite) "Unlike" else "Like"
    val toggleFavorite = { favorite = !favorite }
    val style = if (separated) GlassToolbarActionStyle.Separated else GlassToolbarActionStyle.Merged
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        GlassGroupedList(modifier = Modifier.glassGroupedListClip(), framed = false) {
            MaterialOption("Separate Actions", separated, false) { separated = it }
            MaterialOption("Glass Fusion", fusion, true) { fusion = it }
        }
        GlassToolbarContactRow(enabled = fusion) {
            GlassToolbarActionGroup(style = style) {
                LiquidIconButton(onClick = changeBackground) { SfIcon("plus", "Change background") }
                LiquidIconButton(onClick = { favorite = false }) { SfIcon("arrow.counterclockwise", "Reset") }
                LiquidIconButton(onClick = toggleFavorite) { SfIcon(icon, mark) }
            }
            LiquidMenu(
                expanded = menu, onExpandedChange = { menu = it },
                itemCount = 3, separatorCount = 1, reserveCheckmarkSpace = true,
                anchor = { open ->
                    LiquidIconButton(onClick = open) { SfIcon("ellipsis", "Material options") }
                },
            ) { layer, close ->
                LiquidMenuItem(
                    title = "Merge Actions", checked = !separated, backdrop = layer,
                    systemName = "circle.on.square.merge", onClick = { separated = !separated; close() },
                )
                LiquidMenuSeparator()
                LiquidMenuItem(title = mark, systemName = icon, backdrop = layer, onClick = {
                    toggleFavorite()
                    close()
                })
                LiquidMenuItem(title = "Reset", systemName = "arrow.counterclockwise", backdrop = layer, onClick = {
                    favorite = false
                    separated = false
                    close()
                })
            }
        }
    }
}

@Composable
private fun MaterialOption(title: String, active: Boolean, line: Boolean, change: (Boolean) -> Unit) {
    GlassListRow(
        title = title, showTopSeparator = line, modifier = Modifier.glassGroupedListRowBackground(),
        trailing = { LiquidSwitch(active, change, Modifier.semantics { contentDescription = title }) },
    )
}

@Composable
internal fun SettingSwitch(
    title: String, value: Boolean, showLine: Boolean = true, change: (Boolean) -> Unit,
) {
    val feedback = LocalHapticFeedback.current
    GlassListRow(
        title = title, showTopSeparator = showLine,
        modifier = Modifier.semantics { contentDescription = title }.toggleable(value, role = Role.Switch) { next ->
            change(next)
            feedback.performHapticFeedback(if (next) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        },
        showDisclosure = false,
        trailing = {
            // The row owns accessibility and keyboard focus. Leave direct thumb drags intact.
            Box(Modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                LiquidSwitch(value, change, Modifier.focusProperties { canFocus = false })
            }
        },
    )
}

package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.GlassButtonSize
import dev.runedroid.compose.GlassRecipe
import dev.runedroid.compose.LiquidButton
import dev.runedroid.compose.LiquidPane
import dev.runedroid.compose.LiquidSwitch
import dev.runedroid.gallery.Page
import dev.runedroid.liquid.ButtonStyle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionGroup
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionStyle
import io.github.neoruaa.glasmio.glass.GlasmioToolbarContactRow
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioMenuSeparator
import io.github.neoruaa.glasmio.ui.GlasmioPopover
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.glasmioGroupedListClip
import io.github.neoruaa.glasmio.ui.glasmioGroupedListRowBackground

private val recipes = listOf(
    Triple(GlassRecipe.RegularSmall, "Regular Small", "Compact surfaces"),
    Triple(GlassRecipe.RegularMedium, "Regular Medium", "Floating controls"),
    Triple(GlassRecipe.RegularLarge, "Regular Large", "Large surfaces"),
    Triple(GlassRecipe.Clear, "Clear", "Minimal diffusion"),
)

internal fun LazyListScope.materialExamples(photo: Boolean, setPhoto: (Boolean) -> Unit, go: (Page) -> Unit) {
    item("adaptive") {
        GlasmioGroupedList {
            GlasmioListRow("Adaptive Glass", subtitle = "Drag a surface through light and shade",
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
            LiquidButton("Glass", { setPhoto(!photo) }, Modifier.fillMaxWidth())
            LiquidButton("Glass Prominent", { go(Page.Settings) }, Modifier.fillMaxWidth(), ButtonStyle.Prominent)
        }
    }
    item("actions") { ContactActions { setPhoto(!photo) } }
    item("popover") {
        var shown by remember { mutableStateOf(false) }
        GlasmioPopover(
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
    val style = if (separated) GlasmioToolbarActionStyle.Separated else GlasmioToolbarActionStyle.Merged
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        GlasmioGroupedList(modifier = Modifier.glasmioGroupedListClip(), framed = false) {
            MaterialOption("Separate Actions", separated, false) { separated = it }
            MaterialOption("Glass Fusion", fusion, true) { fusion = it }
        }
        GlasmioToolbarContactRow(enabled = fusion) {
            GlasmioToolbarActionGroup(style = style) {
                GlasmioIconButton(onClick = changeBackground) { SfIcon("plus", "Change background") }
                GlasmioIconButton(onClick = { favorite = false }) { SfIcon("arrow.counterclockwise", "Reset") }
                GlasmioIconButton(onClick = toggleFavorite) { SfIcon(icon, mark) }
            }
            GlasmioMenu(
                expanded = menu, onExpandedChange = { menu = it },
                itemCount = 3, separatorCount = 1, reserveCheckmarkSpace = true,
                anchor = { open ->
                    GlasmioIconButton(onClick = open) { SfIcon("ellipsis", "Material options") }
                },
            ) { layer, close ->
                GlasmioMenuItem(
                    title = "Merge Actions", checked = !separated, backdrop = layer,
                    systemName = "circle.on.square.merge", onClick = { separated = !separated; close() },
                )
                GlasmioMenuSeparator()
                GlasmioMenuItem(title = mark, systemName = icon, backdrop = layer, onClick = {
                    toggleFavorite()
                    close()
                })
                GlasmioMenuItem(title = "Reset", systemName = "arrow.counterclockwise", backdrop = layer, onClick = {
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
    GlasmioListRow(
        title = title, showTopSeparator = line, modifier = Modifier.glasmioGroupedListRowBackground(),
        trailing = { GlasmioSwitch(active, change, Modifier.semantics { contentDescription = title }) },
    )
}

@Composable
internal fun SettingSwitch(
    title: String, value: Boolean, showLine: Boolean = true, change: (Boolean) -> Unit,
) {
    GlasmioListRow(
        title = title, showTopSeparator = showLine,
        onClick = { change(!value) }, showDisclosure = false,
        trailing = {
            Box(contentAlignment = Alignment.Center) {
                LiquidSwitch(value, change, Modifier.semantics { contentDescription = title })
            }
        },
    )
}

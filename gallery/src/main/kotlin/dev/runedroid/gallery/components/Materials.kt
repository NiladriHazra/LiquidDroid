package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.GlassRecipe
import dev.runedroid.compose.LiquidButton
import dev.runedroid.compose.LiquidPane
import dev.runedroid.compose.LiquidSwitch
import dev.runedroid.gallery.Page
import dev.runedroid.liquid.ButtonStyle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionGroup
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionStyle
import io.github.neoruaa.glasmio.glass.GlasmioToolbarContactRow
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem

private val samples = listOf(
    GlassRecipe.RegularLarge to "Regular Large",
    GlassRecipe.RegularMedium to "Regular Medium",
    GlassRecipe.RegularSmall to "Regular Small",
)

@Composable
internal fun MaterialExamples(photo: Boolean, setPhoto: (Boolean) -> Unit, go: (Page) -> Unit) {
    var sample by rememberSaveable { mutableIntStateOf(0) }
    var separated by rememberSaveable { mutableStateOf(false) }
    var fusion by rememberSaveable { mutableStateOf(false) }
    var favorite by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val panel = Modifier.fillMaxWidth().heightIn(min = 148.dp)
    val (material, label) = samples[sample]
    LiquidPane(panel, material, onClick = { sample = (sample + 1) % samples.size }) {
        Text(label, style = IosTypography.title2)
    }
    LiquidPane(panel, GlassRecipe.Clear, onClick = { setPhoto(!photo) }) {
        Text("Clear", style = IosTypography.title2)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LiquidButton(
            if (photo) "Pearl" else "Photo", { setPhoto(!photo) }, Modifier.fillMaxWidth(),
        )
        LiquidButton(
            "Fine tune", { go(Page.Settings) }, Modifier.fillMaxWidth(), ButtonStyle.Prominent,
        )
    }
    GlasmioGroupedList(framed = false) {
        SettingSwitch("Separate actions", separated, false) { separated = it }
        SettingSwitch("Glass fusion", fusion) { fusion = it }
    }
    GlasmioToolbarContactRow(enabled = fusion) {
        GlasmioToolbarActionGroup(style = if (separated) GlasmioToolbarActionStyle.Separated
            else GlasmioToolbarActionStyle.Merged) {
            GlasmioIconButton(onClick = { setPhoto(!photo) }) {
                SfIcon("photo", "Change background")
            }
            GlasmioIconButton(onClick = {
                setPhoto(false)
                sample = 0
                separated = false
                fusion = false
                favorite = false
            }) { SfIcon("arrow.counterclockwise", "Reset materials") }
            GlasmioIconButton(onClick = { favorite = !favorite }) {
                SfIcon(if (favorite) "heart.fill" else "heart", if (favorite) "Remove favorite" else "Favorite")
            }
        }
        GlasmioMenu(
            expanded = menu,
            onExpandedChange = { menu = it },
            itemCount = samples.size,
            reserveCheckmarkSpace = true,
            anchor = { open ->
                GlasmioIconButton(onClick = open) { SfIcon("ellipsis", "Choose glass size") }
            },
        ) { layer, close ->
            samples.forEachIndexed { index, (_, title) ->
                GlasmioMenuItem(
                    title = title, checked = index == sample, backdrop = layer,
                    onClick = { sample = index; close() },
                )
            }
        }
    }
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

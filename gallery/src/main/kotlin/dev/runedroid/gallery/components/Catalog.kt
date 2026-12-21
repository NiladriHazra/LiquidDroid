package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.GlassSettings
import dev.runedroid.compose.LiquidSlider
import dev.runedroid.gallery.Page
import dev.runedroid.liquid.GlassAppearance
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.scaffold.GlasmioContentUnavailableConfiguration
import io.github.neoruaa.glasmio.scaffold.GlasmioContentUnavailableView
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSearchBar
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import kotlin.math.roundToInt

private val directory = Page.entries.filterNot { it == Page.Catalog || it == Page.Search }

@Composable
internal fun CatalogExamples(go: (Page) -> Unit, openRune: (Boolean) -> Unit) {
    Renderers(openRune)
    Destinations(directory, go)
}

@Composable
private fun Destinations(pages: List<Page>, go: (Page) -> Unit) {
    GlasmioGroupedList {
        pages.forEachIndexed { index, page ->
            GlasmioListRow(
                title = page.label,
                subtitle = page.detail,
                showTopSeparator = index != 0,
                onClick = { go(page) },
            )
        }
    }
}

@Composable
internal fun SearchExamples(go: (Page) -> Unit) {
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var active by remember { mutableStateOf(true) }
    val focus = LocalFocusManager.current
    val results = remember(query.text) {
        val words = query.text.trim().split(Regex("\\s+"))
        directory.filter { page ->
            words.all { word -> (page.label + " " + page.detail).contains(word, ignoreCase = true) }
        }
    }
    GlasmioSearchBar(
        query = query, onQueryChange = { query = it }, active = active, onActiveChange = { active = it },
        onClose = { focus.clearFocus(); go(Page.Glass) }, placeholder = "Search components",
        closeContentDescription = "Close search", onSearch = { focus.clearFocus() },
        modifier = Modifier.fillMaxWidth(),
    )
    if (results.isEmpty()) {
        GlasmioContentUnavailableView(
            GlasmioContentUnavailableConfiguration.search("No results", "Try a control name, like slider."),
            modifier = Modifier.heightIn(min = 240.dp),
        )
    } else Destinations(results) { focus.clearFocus(); go(it) }
}

@Composable
internal fun SettingsExamples(
    settings: GlassSettings,
    changeScheme: (GlassAppearance) -> Unit,
    reduce: (Boolean) -> Unit,
    adaptive: (Boolean) -> Unit,
    diffuse: (Float) -> Unit,
    openRune: (Boolean) -> Unit,
) {
    GlasmioSegmentedControl(
        items = GlassAppearance.entries.map { it to it.name },
        selected = settings.appearance, onSelected = changeScheme,
        modifier = Modifier.fillMaxWidth(), backdrop = LocalGlassBackdrop.current,
    )
    GlasmioGroupedList {
        SettingSwitch("Reduce transparency", settings.reducedTransparency, false, reduce)
        SettingSwitch("Adaptive color", settings.adaptiveColor, change = adaptive)
    }
    GlasmioGroupedList {
        GlasmioListRow(
            "Diffusion", detail = "${(settings.diffusion * 100).roundToInt()}%", showTopSeparator = false,
        )
        LiquidSlider(
            settings.diffusion, diffuse,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp)
                .fillMaxWidth().semantics { contentDescription = "Glass diffusion" },
            enabled = !settings.reducedTransparency,
        )
    }
    Text(
        "Diffusion changes the balance between clear and tinted glass. Adaptive color responds to the scene under each surface.",
        style = IosTypography.footnote, color = LocalGlassColors.current.secondaryContent,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
    Renderers(openRune)
}

@Composable
private fun Renderers(open: (Boolean) -> Unit) {
    GlasmioGroupedList {
        GlasmioListRow(
            "Rune gallery", subtitle = "Explore the native GPU renderer", systemName = "square.3.layers.3d",
            onClick = { open(false) }, showTopSeparator = false,
        )
        GlasmioListRow(
            "Kotlin mixer", subtitle = "Edit a scene with live sound controls", systemName = "slider.horizontal.3",
            onClick = { open(true) },
        )
    }
}

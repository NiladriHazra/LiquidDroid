package dev.runedroid.gallery

import android.graphics.ImageDecoder
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.GlassSettings
import dev.runedroid.compose.LiquidGlassHost
import dev.runedroid.gallery.components.*
import dev.runedroid.liquid.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.GlasmioIconProvider
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioAdaptiveNavigationDefaults
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationBarWithTrailingItem
import io.github.neoruaa.glasmio.scaffold.GlasmioScaffold
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarStyle
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBarStyle
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import io.github.neoruaa.glasmio.ui.GlasmioTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class Page(val label: String, val detail: String) {
    Catalog("Components", "All components"),
    Glass("Materials", "Regular, Clear, buttons and fusion"),
    Controls("Controls", "Switches, sliders, segments and steppers"),
    Navigation("Navigation", "Tab selection, badges and toolbars"),
    Lists("Lists", "Swipe, reorder and preferences"),
    Presentations("Presentations", "Menus, alerts, popovers and sheets"),
    Pickers("Pickers", "Calendar, color, date, time and wheels"),
    Type("Typography", "System sizes and text styles"),
    Editing("Text editing", "Selection, magnification and input"),
    Messages("Messages", "Bubbles, reactions and replies"),
    Indicators("Indicators", "Progress, pages and empty states"),
    Search("Search", "Find a component"),
    Settings("Settings", "Appearance, accessibility and rendering"),
}

private val tabs = listOf(
    GlasmioTabItem(Page.Catalog, "Browse", SfSymbol.House),
    GlasmioTabItem(Page.Glass, "Materials", SfSymbol.Layers),
    GlasmioTabItem(Page.Controls, "Controls", SfSymbol.Waveform),
    GlasmioTabItem(Page.Settings, "Settings", SfSymbol.Gearshape),
)
private val search = GlasmioTabItem(Page.Search, "Search", SfSymbol.Search)

@Composable
internal fun Showcase(initialPage: String?, openRune: (Boolean) -> Unit) {
    var page by rememberSaveable {
        mutableStateOf(Page.entries.find { it.name.equals(initialPage, true) } ?: Page.Glass)
    }
    var parent by rememberSaveable { mutableStateOf(Page.Glass) }
    var scheme by rememberSaveable { mutableStateOf(GlassAppearance.System) }
    var photo by rememberSaveable { mutableStateOf(false) }
    var reduce by rememberSaveable { mutableStateOf(false) }
    var adaptive by rememberSaveable { mutableStateOf(false) }
    var diffusion by rememberSaveable { mutableFloatStateOf(.5f) }
    val settings = GlassSettings(scheme, reduce, adaptiveColor = adaptive, diffusion = diffusion)
    val dark = if (scheme == GlassAppearance.System) isSystemInDarkTheme() else scheme == GlassAppearance.Dark
    val pages = rememberSaveableStateHolder()
    val gallery = page == Page.Glass
    val canReturn = page != Page.Glass
    val onBack = {
        page = if (page in listOf(Page.Catalog, Page.Search, Page.Settings, Page.Controls)) Page.Glass else parent
    }
    fun navigate(target: Page) {
        if (target == page) return
        parent = if (page == Page.Search) Page.Search else Page.Catalog
        page = target
    }
    BackHandler(enabled = canReturn) { onBack() }
    GlasmioIconProvider {
        LiquidGlassHost(
            modifier = Modifier.fillMaxSize(),
            settings = settings,
            backdrop = {
                if (gallery) Wallpaper(photo, dark)
                else Spacer(Modifier.fillMaxSize().background(LocalGlassColors.current.groupedBackground))
            },
        ) {
            val active = if (tabs.any { it.key == page } || page == Page.Search) page else Page.Catalog
            val scroll = key(page) { rememberScrollState() }
            var expanded by remember(page) { mutableStateOf(true) }
            LaunchedEffect(scroll) {
                var last = scroll.value
                var distance = 0
                snapshotFlow { scroll.value }.collect { now ->
                    val dy = now - last
                    if (dy.toLong() * distance < 0) distance = 0
                    distance += dy
                    if (now < 8 || distance < -48) expanded = true
                    if (distance > 96) expanded = false
                    last = now
                }
            }
            val collapse = animateFloatAsState(
                if (expanded) 0f else 1f, spring(dampingRatio = .89f, stiffness = 510f), label = "Tab size",
            )
            GlasmioScaffold(
                containerColor = Color.Transparent,
                edgeBlur = true,
                topBar = {
                    GlasmioTopBar(
                        title = page.label,
                        modifier = Modifier.fillMaxWidth().statusBarsPadding(),
                        navigation = {
                            if (canReturn) GlasmioIconButton(onClick = onBack) {
                                SfIcon(SfSymbol.ChevronBack, "Back", mirrored = true)
                            } else GlasmioIconButton(onClick = { navigate(Page.Catalog) }) {
                                SfIcon("square.grid.2x2", "All components", size = 19.dp)
                            }
                        },
                        actions = {
                            GlasmioIconButton(onClick = {
                                scheme = if (dark) GlassAppearance.Light else GlassAppearance.Dark
                            }) {
                                SfIcon(if (dark) "sun.max" else "moon", if (dark) "Light mode" else "Dark mode", size = 19.dp)
                            }
                        },
                    )
                },
                bottomBar = {
                    if (page != Page.Search) {
                        val style = glasmioNavigationBarStyle()
                        val side = if (style == GlasmioNavigationBarStyle.Horizontal)
                            GlasmioAdaptiveNavigationDefaults.HorizontalLayoutSideMargin
                        else GlasmioAdaptiveNavigationDefaults.PortraitLayoutSideMargin
                        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 10.dp),
                            contentAlignment = Alignment.Center) {
                            GlasmioNavigationBarWithTrailingItem(
                                items = tabs, trailingItem = search, selectedKey = active,
                                onSelected = ::navigate,
                                onReselect = { if (page != it) navigate(it) else expanded = true },
                                compactProgress = collapse, onExpand = { expanded = true }, style = style,
                                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = side),
                            )
                        }
                    }
                },
            ) { padding ->
                AnimatedContent(
                    targetState = page, label = "Page",
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    modifier = Modifier.fillMaxSize(),
                ) { target ->
                    pages.SaveableStateProvider(target.name) {
                        val activeScroll = if (page == target) scroll else rememberScrollState()
                        Column(
                            modifier = Modifier.fillMaxSize().imePadding().verticalScroll(activeScroll)
                                .padding(padding).padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                when (target) {
                                    Page.Catalog -> CatalogExamples(::navigate, openRune)
                                    Page.Glass -> MaterialExamples(photo, { photo = it }, ::navigate)
                                    Page.Controls -> ControlExamples()
                                    Page.Pickers -> PickerExamples()
                                    Page.Presentations -> PresentationExamples()
                                    Page.Lists -> ListExamples()
                                    Page.Settings -> SettingsExamples(
                                        settings, { scheme = it }, { reduce = it },
                                        { adaptive = it }, { diffusion = it }, openRune,
                                    )
                                    Page.Search -> SearchExamples(::navigate)
                                    Page.Navigation -> NavigationExamples()
                                    Page.Type -> TypeExamples()
                                    Page.Editing -> EditingExamples()
                                    Page.Messages -> MessageExamples()
                                    Page.Indicators -> IndicatorExamples()
                                }
                            }
                            Spacer(Modifier.height(32.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Wallpaper(photo: Boolean, dark: Boolean) {
    val resource = when {
        photo -> R.drawable.lagoon
        dark -> R.drawable.rune_pearl_dark
        else -> R.drawable.rune_pearl_light
    }
    val resources = LocalResources.current
    val image by produceState<ImageBitmap?>(null, resource, resources) {
        value = withContext(Dispatchers.IO) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resources, resource)) { decoder, info, _ ->
                val metrics = resources.displayMetrics
                val factor = maxOf(metrics.widthPixels.toFloat() / info.size.width,
                    metrics.heightPixels.toFloat() / info.size.height).coerceAtMost(1f)
                decoder.setTargetSize((info.size.width * factor).toInt().coerceAtLeast(1),
                    (info.size.height * factor).toInt().coerceAtLeast(1))
            }.asImageBitmap()
        }
    }
    Box(Modifier.fillMaxSize().background(LocalGlassColors.current.groupedBackground)) {
        image?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

package dev.runedroid.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassSettings
import dev.liquiddroid.compose.GlassSymbol
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.compose.LiquidGlassTheme
import dev.liquiddroid.compose.LiquidIconButton
import dev.runedroid.gallery.components.PickerExamples
import dev.runedroid.gallery.components.PickerFocus
import dev.liquiddroid.liquid.GalleryPicker
import io.github.neoruaa.glasmio.core.IosPageHorizontalPadding
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors

/** Android supplies the picker, text editing and accessibility over the retained Rune scene. */
@Composable
internal fun HostedPickers(selected: GalleryPicker?, glass: GlassSettings, onClose: () -> Unit) {
    val pages = rememberSaveableStateHolder()
    var last by rememberSaveable { mutableStateOf(selected) }
    var visit by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(selected) {
        if (selected != null) last = selected
    }
    val page = selected ?: last
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val close: () -> Unit = {
        if (selected != null) {
            if (selected == GalleryPicker.Color) visit++
            onClose()
        }
    }
    BackHandler(enabled = selected != null, onBack = close)
    AnimatedVisibility(
        visible = selected != null,
        enter = slideInHorizontally(tween(310, easing = FastOutSlowInEasing)) { it * direction },
        exit = slideOutHorizontally(tween(255, easing = FastOutSlowInEasing)) { it * direction },
    ) {
        if (page == null) return@AnimatedVisibility
        val visitAtEntry = remember(page) { visit }
        val focus = PickerFocus.valueOf(page.name)
        val target = Page.entries.single { it.picker == focus }
        LiquidGlassTheme(glass) {
            val colors = LocalGlassColors.current
            WithGalleryArtwork(target, photo = false, dark = colors.isDark, onPresented = {}) {
                LiquidGlassHost(
                    background = colors.groupedBackground,
                    modifier = Modifier.fillMaxSize().semantics { paneTitle = target.label }
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
                ) {
                    pages.SaveableStateProvider(target.name) {
                        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                                LiquidIconButton(GlassSymbol.Back, "Back", onClick = close)
                                Text(
                                    target.label, style = IosTypography.headline, color = colors.content,
                                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 50.dp)
                                        .semantics { heading() },
                                )
                            }
                            Column(
                                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                                    .padding(horizontal = IosPageHorizontalPadding, vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(Modifier.widthIn(max = 560.dp)) {
                                    PickerExamples(focus, visitAtEntry) { }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

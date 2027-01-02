package dev.liquiddroid.launcher

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class SettingsPage(val title: String, val icon: Glyph) {
    Overview("Home settings", Glyph.Settings),
    Lock("Lock preview", Glyph.Display),
    Alerts("Alerts and activities", Glyph.Notifications),
    Icons("Icons and dock", Glyph.Apps),
    Screen("Wallpaper and clock", Glyph.Display),
    Access("Motion and access", Glyph.Accessibility),
    System("Android shortcuts", Glyph.Settings)
}

@Composable
internal fun PreferencesScreen(home: Home) {
    val host = home.host
    val style = home.style
    val save = home.store::customize
    var page by rememberSaveable { mutableStateOf(SettingsPage.Overview) }
    val overview = page == SettingsPage.Overview
    val rootScroll = rememberLazyListState()
    val scroll = if (overview) rootScroll else key(page) { rememberLazyListState() }
    var choosing by rememberSaveable { mutableStateOf(false) }
    // A change of scope can swap the list while the action is being
    // dispatched. A modal belongs to the screen, not a recycled list row.
    var reset by rememberSaveable { mutableStateOf(false) }
    if (page == SettingsPage.Alerts) {
        AlertPreferences(home) { page = SettingsPage.Overview }
        return
    }
    if (page == SettingsPage.Lock) {
        LockEditor(home) { page = SettingsPage.Overview }
        return
    }
    if (home.planning) {
        HomePlanner(home) { home.planning = false }
        return
    }
    if (choosing) {
        AppStylePicker(home) { choosing = false }
        return
    }
    BackHandler(!overview) { page = SettingsPage.Overview }
    SettingsColumn(
        Modifier.fillMaxSize().blockBackground().semantics { paneTitle = page.title }
            .safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HomeHeader(page.title, Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 6.dp),
            navigation = {
                if (overview) GlassButton("Plan Home", Glyph.Edit) { home.planning = true }
                else GlassButton("Back to Home settings", Glyph.Left) { page = SettingsPage.Overview }
            }) {
            Pill("Done", true) { home.settings = false }
        }
        BoxWithConstraints(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp).weight(1f)) {
            val preview = overview || page == SettingsPage.Icons || page == SettingsPage.Screen
            val pinPreview = preview && maxHeight >= 510.dp
            var intensity by remember(style.strength) { mutableFloatStateOf(style.strength) }
            if (pinPreview) StylePreview(home, intensity)
            // Only the active page owns live controls. Preserve the root scroll
            // position and preview while a detail page opens or closes.
            val settled = remember(page) { mutableStateOf(style.quiet || overview) }
            LaunchedEffect(page) { settled.value = true }
            val enter = key(page) {
                animateFloatAsState(if (settled.value || style.quiet) 1f else 0f,
                    tween(if (style.quiet) 0 else 270, easing = HomeEase), label = "Settings detail")
            }
            val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
            HomeListPage(Modifier.fillMaxWidth().padding(top = if (pinPreview) 124.dp else 0.dp)
                .graphicsLayer {
                    alpha = .7f + .3f * enter.value
                    val sign = if (rtl) -1 else 1
                    translationX = (1f - enter.value) * sign * 42.dp.toPx()
                }, scroll, PaddingValues(bottom = 26.dp)) {
                if (preview && !pinPreview) item("preview") { StylePreview(home, intensity) }
                if (overview) {
                    item("scope") {
                        val snapshot = home.store.snapshot
                        if (snapshot.undo != null) {
                            MenuItem("Undo plan", Glyph.Left) {
                                // An accessibility action may arrive on the outgoing
                                // overview in the same frame as entering the planner.
                                // Only the visible page owns this undo and its return path.
                                if (home.settings && !home.planning && page == SettingsPage.Overview &&
                                    !choosing && !reset) home.store.undoPlan(snapshot)
                            }
                        }
                        MenuItem("Lock preview", Glyph.Display) { page = SettingsPage.Lock }
                        Section("LiquidDroid style")
                        StyleChoices(home, requestReset = { reset = true }) { choosing = true }
                        MenuItem(if (host.isHome) "Change default Home app" else "Set Liquid Home as default",
                            Glyph.Home) { host.chooseHome() }
                    }
                    item("pack") {
                        Section("Icon pack")
                        PackPicker(home)
                    }
                    item("customize") {
                        Section("Customize")
                        HomeGroup {
                            SettingsPage.entries.drop(1).filter { it != SettingsPage.Lock }.forEach { next ->
                                MenuItem(next.title, next.icon) { page = next }
                            }
                        }
                    }
                    item("edit") {
                        Section("Edit")
                        HomeGroup {
                            MenuItem("Edit Home Screen", Glyph.Edit) { home.edit() }
                            MenuItem("Edit Control Center", Glyph.Controls) {
                                home.settings = false
                                home.editingTools = true
                                home.showControls(true)
                            }
                        }
                    }
                    item("panels") {
                        if (!style.styling.full) {
                            Section("Glass panels")
                            Text("Style panels independently of app icons.", color = Mist, fontSize = 14.sp)
                            HomeGroup {
                                HomeSurface.entries.forEach { panel ->
                                    Toggle(panel.label, panel in style.surfaces) { on ->
                                        save(style.copy(surfaces = if (on) style.surfaces + panel else style.surfaces - panel))
                                    }
                                }
                            }
                        }
                    }
                }
                if (page == SettingsPage.Icons) {
                    item("size") {
                        Section("App icons")
                        HomeGroup {
                            Toggle("Large icons", style.large) { save(style.copy(large = it)) }
                        }
                    }
                    item("theme") {
                        Section("Glass theme")
                        Choices("Glass theme", GlassTheme.entries, style.theme, { it.label }) {
                            save(style.copy(theme = it))
                        }
                    }
                    item("finish") {
                        Section(if (style.styling.full) "Icon finish" else "Selected icon finish")
                        val packs = Finish.entries.filter { style.styling.full || it != Finish.Original }
                        val shown = if (style.finish in packs) style.finish else Finish.Clear
                        Choices("Icon finish", packs, shown, { it.label }) { save(style.copy(finish = it)) }
                        Text(when (shown) {
                            Finish.Clear -> "Soft white symbols on clear glass."
                            Finish.ColorGlass -> "Keep each app’s colors on a clear lens."
                            Finish.Tinted -> if (style.symbolTint == null) "Tint symbols with the glass theme."
                                else "Use your chosen color for symbols."
                            Finish.Original -> "Keep the colors and background of each app."
                        }, color = Mist, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                        if (shown == Finish.Tinted) {
                            SymbolColor(style) { color ->
                                if (color != home.style.symbolTint) save(home.style.copy(symbolTint = color))
                            }
                        }
                    }
                    item("dock") {
                        Section("Dock")
                        Choices("Dock shape", DockShape.entries, style.dock, { it.label }) { save(style.copy(dock = it)) }
                        Text("Glass intensity", color = Mist, modifier = Modifier.padding(top = 18.dp))
                        HomeLevel(intensity, { intensity = it },
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = "Glass intensity" },
                            0f..1f, finished = { save(home.style.copy(strength = intensity)) })
                        HomeGroup {
                            Toggle("Show app names", style.labels) { save(style.copy(labels = it)) }
                        }
                    }
                }
                if (page == SettingsPage.Screen) {
                    item("layout") {
                        Section("Home layout")
                        HomeGroup {
                            Toggle("Minimal text list", style.minimal) { save(style.copy(minimal = it)) }
                            Toggle("Keep page dots visible", style.pageDots) { save(style.copy(pageDots = it)) }
                            Toggle("Clock and date", style.widgets) { save(style.copy(widgets = it)) }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (style.widgets) {
                            Choices("Home clock", ClockFace.entries, style.face, { it.name }) { save(style.copy(face = it)) }
                        }
                    }
                    item("wallpaper") {
                        Section("Wallpaper")
                        val previews = Sky.entries.map { it.file }.distinct().associateWith { rememberPhoto(it, miniature = true) }
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Sky.entries.forEach { sky ->
                                val active = sky == style.sky
                                val shape = RoundedCornerShape(17.dp)
                                Box(Modifier.width(57.dp).height(76.dp).clip(shape).landscape(sky, previews[sky.file])
                                    .then(if (active) Modifier.border(2.dp, Color.White, shape) else Modifier)
                                    .semantics { contentDescription = sky.name }
                                    .selectable(active, role = Role.RadioButton) { save(style.copy(sky = sky)) },
                                    Alignment.Center) {
                                    if (active) Symbol(Glyph.Check, 22.dp)
                                }
                            }
                        }
                        if (style.sky == Sky.Pearl || style.sky == Sky.Midnight) {
                            MenuItem("Preview ${style.sky.name} in Android", Glyph.Wallpaper) { host.previewWallpaper(style.sky) }
                            Text("Android asks before applying the wallpaper. Lock screen choices depend on your phone.",
                                color = Mist, fontSize = 14.sp, lineHeight = 19.sp)
                        }
                    }
                }
                if (page == SettingsPage.Access) {
                    item("access") {
                        Section("Accessibility")
                        HomeGroup {
                            if (home.store.systemQuiet) SystemEffect("Motion")
                            else Toggle("Reduce motion", style.quiet) { save(style.copy(quiet = it)) }
                            if (home.store.systemSolid) SystemEffect("Transparency")
                            else Toggle("Reduce transparency", style.solid) { save(style.copy(solid = it)) }
                        }
                    }
                    item("media") {
                        Section("Media")
                        var access by remember { mutableStateOf(false) }
                        MenuItem("Now Playing access", Glyph.Music) { access = true }
                        MediaPermission(host, access) { access = false }
                        Text("Manage or revoke notification access for active media sessions.", color = Mist, fontSize = 14.sp)
                    }
                }
                if (page == SettingsPage.System) {
                    item("keyboard") {
                        Section("Keyboard")
                        HomeGroup { KeyboardChoices(host) }
                    }
                    item("android") {
                        Section("System settings")
                        if (!host.isHome) MenuItem("Android Home app settings", Glyph.Settings) { host.open(Tool.Home) }
                        MenuItem("Android wallpaper and lock screen", Glyph.Wallpaper) { host.open(Tool.Wallpaper) }
                        Text("The depth clock appears on Home. Android controls lock screen options, which vary by device.",
                            color = Mist, fontSize = 14.sp, lineHeight = 19.sp)
                        MenuItem("Android settings", Glyph.Settings) { host.open(Tool.Settings) }
                        MenuItem("Display settings", Glyph.Display) { host.open(Tool.Display) }
                        MenuItem("Accessibility settings", Glyph.Settings) { host.open(Tool.Accessibility) }
                    }
                    item("gestures") {
                        Section("Gestures")
                        Text("Hold Search for Home settings. Swipe up for App Library or down to search. Pull down from the upper right below the status bar for Control Center. Touch and hold an app for options.",
                            color = Mist, fontSize = 15.sp, lineHeight = 21.sp)
                        Spacer(Modifier.height(12.dp))
                        Text("In Edit, hold and drag an icon, or choose Move to a position and tap a slot on any page. Moving onto another app swaps the two positions.",
                            color = Mist, fontSize = 15.sp, lineHeight = 21.sp)
                    }
                }
            }
        }
    }
    HomeConfirmation(reset, "Reset app choices?",
        "Return to Full launcher and clear app selections and individual icon edits. Your layout stays the same.",
        "Reset choices", "Cancel", destructive = true, close = { reset = false }) {
        home.store.styleApps(Styling())
        reset = false
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 22.dp, bottom = 10.dp).semantics { heading() })
}

@Composable
private fun SystemEffect(name: String) {
    Text("$name reduced by Android", color = Mist, fontSize = 16.sp,
        modifier = Modifier.padding(vertical = 14.dp))
}

@Composable
internal fun Toggle(title: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).toggleable(value, role = Role.Switch, onValueChange = change)
        .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
        HomeSwitch(value, change)
    }
}

@Composable
internal fun StylePreview(home: Home, intensity: Float, sample: Preferences = home.style) {
    val style = sample.copy(strength = intensity)
    val examples = remember(home.host.apps, home.layout, style.styling) {
        val favorites = dockSlots.mapNotNull { home.layout.cells[it] }
        home.host.apps.orEmpty().distinctBy { it.packageName }
            .sortedWith(compareBy<App> { !style.styling.full && it.installation !in style.styling.selected }
                .thenBy { favorites.indexOf(it.id).takeIf { position -> position >= 0 } ?: Int.MAX_VALUE })
            .take(4)
    }
    CompositionLocalProvider(LocalStyle provides style, LocalSurface provides HomeSurface.Dock) {
        PreviewBackdrop(Modifier.fillMaxWidth().height(116.dp).clip(RoundedCornerShape(28.dp))) {
            DockPane(style.dock, Modifier.fillMaxWidth(.91f).align(Alignment.Center)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    examples.forEach {
                        AppIcon(it, if (style.large) 58.dp else 50.dp, home.host.icons, inDock = true)
                    }
                }
            }
        }
    }
}

@Composable
internal fun <T> Choices(
    title: String, options: List<T>, current: T, name: (T) -> String, select: (T) -> Unit
) {
    val labels = options.map { it to name(it) }
    // A horizontally scrolling segment can swallow a thumb drag and hide
    // the current option. Use the gallery's checked menu if a label won't fit.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val labelWidth = remember(labels, measurer, density) {
            val type = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            val pixels = labels.maxOf { measurer.measure(it.second, type, softWrap = false).size.width }
            with(density) { pixels.toDp() }
        }
        if (maxWidth < (labelWidth + 14.dp) * labels.size || density.fontScale > 1.4f) {
            ChoiceMenu(title, labels, current, select)
            return@BoxWithConstraints
        }
        ChoiceStrip(labels, current, select, Modifier.fillMaxWidth()
            .semantics { contentDescription = title })
    }
}

package dev.liquiddroid.launcher

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun PreferencesScreen(home: Home) {
    val host = home.host
    val style = home.style
    val save = home.store::customize
    val scroll = rememberScrollState()
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (home.planning) {
        HomePlanner(home) { home.planning = false }
        return
    }
    if (choosing) {
        AppStylePicker(home) { choosing = false }
        return
    }
    Column(
        Modifier.fillMaxSize().blockBackground().background(Slate.copy(if (style.solid || !style.styling.full) 1f else .97f))
            .safeDrawingPadding().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Home settings", fontSize = 25.sp, letterSpacing = (-.7).sp, color = Color.White,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Pill("Done", true) { home.settings = false }
        }
        BoxWithConstraints(Modifier.widthIn(max = 600.dp).fillMaxWidth().weight(1f)) {
            val pinPreview = maxHeight >= 510.dp
            var intensity by remember(style.strength) { mutableFloatStateOf(style.strength) }
            if (pinPreview) StylePreview(home, intensity)
            Column(Modifier.fillMaxWidth().padding(top = if (pinPreview) 124.dp else 0.dp)
                .verticalScroll(scroll).padding(bottom = 26.dp)) {
                if (!pinPreview) StylePreview(home, intensity)
                Section("LiquidDroid style")
                StyleChoices(home) { choosing = true }
                MenuItem(if (host.isHome) "Change default Home app" else "Set Liquid Home as default",
                    Glyph.Home) { host.chooseHome() }
                Section("Icon pack")
                PackPicker(home)
                Section("Home layout")
                MenuItem("Plan Home", Glyph.Edit) { home.planning = true }
                if (home.undoPlan?.second == style) {
                    MenuItem("Undo plan", Glyph.Left) {
                        home.undoPlan?.takeIf { it.second == home.style }?.let { home.store.customize(it.first) }
                        home.undoPlan = null
                    }
                }
                Toggle("Minimal text list", style.minimal) { save(style.copy(minimal = it)) }
                Toggle("Clock and date", style.widgets) { save(style.copy(widgets = it)) }
                if (style.widgets) {
                    Choices("Home clock", ClockFace.entries, style.face, { it.name }) { save(style.copy(face = it)) }
                }
                if (!style.styling.full) {
                    Section("Glass panels")
                    Text("Style panels independently of app icons.", color = Mist, fontSize = 14.sp)
                    HomeSurface.entries.forEach { panel ->
                        Toggle(panel.label, panel in style.surfaces) { on ->
                            save(style.copy(surfaces = if (on) style.surfaces + panel else style.surfaces - panel))
                        }
                    }
                }
                Section("Glass theme")
                ThemePicker(style.theme) { save(style.copy(theme = it)) }
                Section("Wallpaper")
                val previews = Sky.entries.map { it.file }.distinct().associateWith { rememberPhoto(it, miniature = true) }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Sky.entries.forEach { sky ->
                        val active = sky == style.sky
                        val shape = RoundedCornerShape(17.dp)
                        Box(Modifier.width(57.dp).height(76.dp).clip(shape).landscape(sky, previews[sky.file])
                            .border(if (active) 2.dp else 1.dp, if (active) Color.White else Frost, shape)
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
                Section(if (style.styling.full) "Icon finish" else "Selected icon finish")
                val packs = Finish.entries.filter { style.styling.full || it != Finish.Original }
                val shown = if (style.finish in packs) style.finish else Finish.Clear
                Choices("Icon finish", packs, shown, { it.label }) { save(style.copy(finish = it)) }
                Text(when (shown) {
                    Finish.Clear -> "Soft white symbols on clear glass."
                    Finish.ColorGlass -> "Keep each app’s colors on a clear lens."
                    Finish.Tinted -> "Tint symbols with the glass theme."
                    Finish.Original -> "Keep the colors and background of each app."
                }, color = Mist, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                Section("Dock")
                Choices("Dock shape", DockShape.entries, style.dock, { it.label }) { save(style.copy(dock = it)) }
                Text("Glass intensity", color = Mist, modifier = Modifier.padding(top = 18.dp))
                Slider(intensity, { intensity = it },
                    Modifier.semantics { contentDescription = "Glass intensity" },
                    onValueChangeFinished = { save(home.style.copy(strength = intensity)) })
                Toggle("Large icons", style.large) { save(style.copy(large = it)) }
                Toggle("Show app names", style.labels) { save(style.copy(labels = it)) }
                Section("Accessibility")
                if (home.store.systemQuiet) SystemEffect("Motion")
                else Toggle("Reduce motion", style.quiet) { save(style.copy(quiet = it)) }
                if (home.store.systemSolid) SystemEffect("Transparency")
                else Toggle("Reduce transparency", style.solid) { save(style.copy(solid = it)) }
                Section("Home screen")
                MenuItem("Edit Home Screen", Glyph.Edit) { home.edit() }
                MenuItem("Edit Control Center", Glyph.Controls) {
                    home.settings = false
                    home.editingTools = true
                    home.showControls(true)
                }
                if (!host.isHome) MenuItem("Android Home app settings", Glyph.Settings) { host.open(Tool.Home) }
                MenuItem("Android wallpaper and lock screen", Glyph.Wallpaper) { host.open(Tool.Wallpaper) }
                Text("The depth clock appears on Home. Android controls lock screen options, which vary by device.",
                    color = Mist, fontSize = 14.sp, lineHeight = 19.sp)
                MenuItem("Android settings", Glyph.Settings) { host.open(Tool.Settings) }
                MenuItem("Display settings", Glyph.Display) { host.open(Tool.Display) }
                MenuItem("Accessibility settings", Glyph.Settings) { host.open(Tool.Accessibility) }
                Section("Media")
                var access by remember { mutableStateOf(false) }
                MenuItem("Now Playing access", Glyph.Music) { access = true }
                if (access) MediaPermission(host) { access = false }
                Text("Manage or revoke notification access for active media sessions.", color = Mist, fontSize = 14.sp)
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
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).toggleable(value, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
        Switch(value, onCheckedChange = null)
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
        Box(Modifier.fillMaxWidth().height(116.dp).clip(RoundedCornerShape(28.dp))
            .wallpaperPreview(), Alignment.Center) {
            val tray = if (style.dock == DockShape.Floating) Modifier
                else Modifier.crystal(style.dock.corner, .29f)
            Row(Modifier.fillMaxWidth(.91f).then(tray).padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                examples.forEach {
                    AppIcon(it, if (style.large) 58.dp else 50.dp, home.host.icons, inDock = true)
                }
            }
        }
    }
}

@Composable
private fun ThemePicker(selected: GlassTheme, choose: (GlassTheme) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassTheme.entries.forEach { theme ->
            val on = selected == theme
            val hue = Color(theme.accent)
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                .selectable(on, role = Role.RadioButton) { choose(theme) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(43.dp).background(Brush.linearGradient(
                    listOf(Color.White, hue, hue.copy(.27f), hue)), CircleShape)
                    .border(if (on) 2.dp else .6.dp, if (on) Color.White else Mist.copy(.4f), CircleShape),
                    Alignment.Center) {
                    if (on) Symbol(Glyph.Check, 21.dp, Slate)
                }
                Text(theme.label, color = if (on) Color.White else Mist, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
internal fun <T> Choices(
    title: String, options: List<T>, current: T, name: (T) -> String, select: (T) -> Unit
) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
        .semantics { contentDescription = title }, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        options.forEach { option ->
            val active = option == current
            Box(Modifier.heightIn(min = 48.dp).clip(CircleShape)
                .background(if (active) Color.White else Frost)
                .selectable(active, role = Role.RadioButton) { select(option) }
                .padding(horizontal = 13.dp, vertical = 7.dp), Alignment.Center) {
                Text(name(option), fontSize = 14.sp, color = if (active) Slate else Color.White)
            }
        }
    }
}

package dev.liquiddroid.launcher

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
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
        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(scroll)
            .padding(bottom = 26.dp)) {
            Box(Modifier.fillMaxWidth().height(121.dp).clip(RoundedCornerShape(28.dp))
                .landscape(style.sky), Alignment.Center) {
                Row(Modifier.fillMaxWidth(.91f).crystal(.39f, preview = true)
                    .padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    val examples = remember(host.apps, style.styling) {
                        host.apps.orEmpty().distinctBy { it.packageName }
                            .sortedBy { !style.styling.full && it.installation !in style.styling.selected }.take(4)
                    }
                    examples.forEach {
                        AppIcon(it, if (style.large) 58.dp else 50.dp, host.icons, preview = true)
                    }
                }
            }
            Section("LiquidDroid style")
            StyleChoices(home) { choosing = true }
            Section("Wallpaper")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Sky.entries.forEach { sky ->
                    val active = sky == style.sky
                    val shape = RoundedCornerShape(17.dp)
                    Box(Modifier.weight(1f).height(63.dp).clip(shape).landscape(sky)
                        .border(if (active) 2.dp else 1.dp, if (active) Color.White else Frost, shape)
                        .semantics { contentDescription = sky.name }
                        .selectable(active, role = Role.RadioButton) { save(style.copy(sky = sky)) },
                        Alignment.Center) {
                        if (active) Symbol(Glyph.Check, 22.dp)
                    }
                }
            }
            Section("App icons")
            if (style.styling.full) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Finish.entries.forEach { finish ->
                        val active = finish == style.finish
                        Box(Modifier.heightIn(min = 48.dp).clip(CircleShape)
                            .background(if (active) Color.White else Frost)
                            .selectable(active, role = Role.RadioButton) { save(style.copy(finish = finish)) }
                            .padding(horizontal = 13.dp), Alignment.Center) {
                            Text(finish.label, fontSize = 14.sp, color = if (active) Slate else Color.White)
                        }
                    }
                }
            }
            Text("Glass intensity", color = Mist, modifier = Modifier.padding(top = 18.dp))
            Slider(style.strength, { save(style.copy(strength = it)) },
                Modifier.semantics { contentDescription = "Glass intensity" })
            Toggle("Large icons", style.large) { save(style.copy(large = it)) }
            Toggle("Show app names", style.labels) { save(style.copy(labels = it)) }
            Toggle("Clock and date", style.widgets) { save(style.copy(widgets = it)) }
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
            MenuItem(if (host.isHome) "Change default Home app" else "Set Liquid Home as default",
                Glyph.Home) { host.chooseHome() }
            if (!host.isHome) MenuItem("Android Home app settings", Glyph.Settings) { host.open(Tool.Home) }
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
private fun Toggle(title: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).toggleable(value, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
        Switch(value, onCheckedChange = null)
    }
}

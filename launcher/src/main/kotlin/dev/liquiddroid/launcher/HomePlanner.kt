package dev.liquiddroid.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class PlanInspection(val style: Preferences, val panel: Boolean)

@Composable
internal fun HomePlanner(home: Home, close: () -> Unit) {
    val style = home.style
    var guide by rememberSaveable { mutableStateOf(false) }
    var request by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val apps = remember(home.host.apps) {
        home.host.apps.orEmpty().map { Target(it.name, it.installation, it.followsHome) }
    }
    // An installation or settings change invalidates a pending confirmation.
    var proposal by remember(style, apps) { mutableStateOf<Proposal?>(null) }
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    val pending = proposal
    LaunchedEffect(pending, error) { if (pending != null || error != null) scroll.scrollTo(0) }
    val previous = home.undoPlan?.takeIf { it.second == style }
    fun preview(value: String) {
        focus.clearFocus()
        error = null
        proposal = try {
            plan(value, style, apps)
        } catch (invalid: IllegalArgumentException) {
            error = invalid.message
            null
        }
    }
    // Leave both menus in one transition. Applying and undoing should show the
    // chosen Home immediately, even if panel animations are still in flight.
    fun showHome() {
        close()
        home.settings = false
        home.finishEdit()
        home.go(0, instant = true)
    }
    val inspection = home.inspection
    BackHandler {
        when {
            guide -> guide = false
            inspection != null -> home.inspection = null
            pending != null -> proposal = null
            else -> close()
        }
    }
    if (inspection != null) {
        if (pending?.style == inspection.style) {
            InspectPlan(home, inspection)
            return
        }
        // An app disappeared or the system changed a preference while inspecting.
        SideEffect { home.inspection = null }
    }
    SettingsColumn(Modifier.fillMaxSize().blockBackground().safeDrawingPadding()
        .imePadding().semantics { paneTitle = "Plan Home" },
        horizontalAlignment = Alignment.CenterHorizontally) {
        HomeHeader("Plan Home", Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 6.dp),
            navigation = { Pill("Cancel", false, close) }) {
            if (pending == null) Pill("Options") { focus.clearFocus(); guide = true }
        }
        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().weight(1f)
            .verticalScroll(scroll).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            error?.let { Text(it, color = Color.White, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            if (pending == null) {
                Text("Pick a look or write your own. Nothing changes until you apply it.",
                    color = Mist, fontSize = 15.sp, lineHeight = 21.sp)
                PlanField(request, { request = it.take(300); proposal = null; error = null }) { preview(request) }
                if (request.isNotBlank()) Pill("Preview plan", true) { preview(request) }
                if (previous != null) Pill("Undo plan") {
                    home.store.customize(previous.first)
                    home.undoPlan = null
                    showHome()
                }
                Text("Try a look", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() })
                HomeGroup {
                    for (preset in HomePreset.entries) {
                        val icon = when (preset) {
                            HomePreset.Minimal -> Glyph.Alarm
                            HomePreset.Vivid -> Glyph.Wallpaper
                            HomePreset.Classic -> Glyph.Home
                            HomePreset.Controls -> Glyph.Controls
                        }
                        PlanRow(preset.title, preset.detail, icon, preset.ordinal > 0) {
                            request = preset.request
                            preview(request)
                        }
                    }
                }
                Text("Plans run entirely on this phone.", color = Mist, fontSize = 14.sp)
            } else {
                Text("Review changes", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 19.sp,
                    modifier = Modifier.semantics { heading() })
                PlanPreview(home, pending.style)
                HomeGroup {
                    MenuItem("View Home", Glyph.Home) { home.inspection = PlanInspection(pending.style, false) }
                    MenuItem("View Control Center", Glyph.Controls) { home.inspection = PlanInspection(pending.style, true) }
                }
                val summary = pending.changes.joinToString(" · ").ifEmpty { "Home already matches." }
                Text(summary, color = Color.White, fontSize = 17.sp, lineHeight = 23.sp,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                pending.targets?.forEach {
                    Text("${it.label} · ${if (it.follows) "Icon and app" else "Icon only"}\n${it.pkg}",
                        color = Mist, fontSize = 14.sp)
                }
            }
        }
        if (pending != null) {
            Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                Pill("Edit plan") { proposal = null }
                if (pending.changes.isNotEmpty()) Pill("Apply plan", true) {
                    if (home.style == style && home.host.apps.orEmpty().map {
                            Target(it.name, it.installation, it.followsHome)
                        } == apps) {
                        home.store.customize(pending.style)
                        home.undoPlan = style to home.style
                        showHome()
                    } else error = "Your apps or preferences changed. Preview again."
                }
            }
        }
    }
    AppOptions(guide, "Plan options", { guide = false }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Separate choices with commas.", color = Mist, fontSize = 15.sp,
                modifier = Modifier.weight(1f).padding(end = 12.dp))
            Pill("Done", true) { guide = false }
        }
        Spacer(Modifier.height(12.dp))
        HomeGroup {
            PlanRow("Layout", "Classic, Minimal or Vivid", Glyph.Home, false)
            PlanRow("Glass", "Crystal, Ocean, Iris or Ember", Glyph.Display)
            PlanRow("Wallpaper", "Pearl or Midnight", Glyph.Wallpaper)
            PlanRow("Clock", "Depth clock, Digital clock or No clock", Glyph.Alarm)
            PlanRow("Home", "Page dots or Search pill. Show labels or Hide labels.", Glyph.Apps)
            PlanRow("Control Center", "Compact controls or Large controls. Show player or Hide player.", Glyph.Controls)
            PlanRow("App choices", "Type “only Calendar + Files” with exact app names or packages to replace your selection. “Controls only” clears it. “Full launcher” enables all apps that follow Home.", Glyph.Settings)
        }
    }
}

// A proposed wallpaper gets an isolated preview, without writing the live preference.
@Composable
private fun PlanPreview(home: Home, style: Preferences) {
    val window = LocalWallpaperFrame.current?.window ?: return
    if (style.sky == home.style.sky && (!PortableLenses || LocalOptics.current != null)) {
        StylePreview(home, style.strength, style)
        return
    }
    val source = rememberPhoto(style.sky.file, miniature = true)
    val wall = rememberWallpaper(style.sky, window, source)
    val lens = if (PortableLenses && style.needsGlass && !style.solid) rememberOptics(wall?.bitmap, window) else null
    CompositionLocalProvider(LocalWallpaperFrame provides wall, LocalOptics provides lens) {
        StylePreview(home, style.strength, style)
    }
}

// This is the sole touch target above the read-only scene. Its underlying
// nodes are hidden from accessibility and keyboard focus in LiquidHome.
@Composable
private fun InspectPlan(home: Home, sample: PlanInspection) {
    val title = if (sample.panel) "Control Center preview" else "Home preview"
    BoxWithConstraints(Modifier.fillMaxSize().blockBackground().safeDrawingPadding()
        .semantics { paneTitle = title }, contentAlignment = Alignment.BottomCenter) {
        val metrics = homeMetrics(maxWidth.coerceAtMost(536.dp), maxHeight, sample.style)
        val bottom = if (sample.panel) 0.dp else metrics.dock + 7.dp
        Row(Modifier.padding(bottom = bottom)
            .heightIn(min = if (sample.panel) 66.dp else metrics.navigation)
            .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Pill("Back to plan", true) { home.inspection = null }
            Pill(if (sample.panel) "See Home" else "See controls") {
                home.inspection = sample.copy(panel = !sample.panel)
            }
        }
    }
}

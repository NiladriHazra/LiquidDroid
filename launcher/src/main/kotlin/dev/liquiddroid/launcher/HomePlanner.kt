package dev.liquiddroid.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun HomePlanner(home: Home, close: () -> Unit) {
    val style = home.style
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
    BackHandler { if (pending != null) proposal = null else close() }
    Column(Modifier.fillMaxSize().blockBackground().background(Slate).safeDrawingPadding()
        .imePadding().padding(horizontal = 20.dp).semantics { paneTitle = "Plan Home" },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Plan Home", fontSize = 25.sp, color = Color.White, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).semantics { heading() })
            Pill("Cancel", false, close)
        }
        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().weight(1f)
            .verticalScroll(scroll).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            error?.let { Text(it, color = Color.White, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            if (pending == null) {
                Text("Combine local actions with commas. Nothing changes until you apply the plan.",
                    color = Mist, fontSize = 15.sp, lineHeight = 21.sp)
                OutlinedTextField(request, { request = it.take(300); proposal = null; error = null },
                    label = { Text("What should change?") }, placeholder = { Text("minimal, midnight, hide player") },
                    minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Pill("Preview plan", true) { preview(request) }
                    if (previous != null) Pill("Undo plan") {
                        home.store.customize(previous.first)
                        home.undoPlan = null
                        showHome()
                    }
                }
                Text("Try a plan", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                listOf("Minimal, midnight, digital clock", "Vivid, pearl, depth clock",
                    "Controls only, compact controls", "Classic, crystal, show player").forEach { example ->
                    MenuItem(example, Glyph.Edit) {
                        focus.clearFocus()
                        proposal = null
                        request = example
                        error = null
                    }
                }
                Text("Choose Classic, Minimal or Vivid. Add Crystal, Ocean, Iris or Ember. Try Pearl, Midnight, Depth clock, Digital clock, No clock, Show labels, Hide labels, Compact controls, Large controls, Show player or Hide player.",
                    color = Mist, lineHeight = 20.sp, fontSize = 14.sp)
                Text("For specific apps use “only” followed by exact app names or packages separated by +. This replaces the previous selection. “Full launcher” also enables all supporting apps. Rules run on your phone without sending your request anywhere.",
                    color = Mist, lineHeight = 20.sp, fontSize = 14.sp)
            } else {
                Text("Review changes", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 19.sp,
                    modifier = Modifier.semantics { heading() })
                PlanPreview(home, pending.style)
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
            Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 8.dp),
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
    val frame = remember(wall, window) { wall?.let { WallpaperFrame(it.asImageBitmap(), window) } }
    val lens = rememberOptics(if (style.needsGlass && !style.solid) wall else null, window)
    CompositionLocalProvider(LocalWallpaperFrame provides frame, LocalOptics provides lens) {
        StylePreview(home, style.strength, style)
    }
}

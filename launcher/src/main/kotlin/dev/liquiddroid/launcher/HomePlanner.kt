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
    var proposal by remember(style, apps, request) { mutableStateOf<Proposal?>(null) }
    val pending = proposal
    val previous = home.undoPlan?.takeIf { it.second == style }
    fun preview(value: String) {
        error = null
        proposal = try {
            plan(value, style, apps)
        } catch (invalid: IllegalArgumentException) {
            error = invalid.message
            null
        }
    }
    BackHandler { close() }
    Column(Modifier.fillMaxSize().blockBackground().background(Slate).safeDrawingPadding()
        .imePadding().padding(horizontal = 20.dp).semantics { paneTitle = "Plan Home" },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Plan Home", fontSize = 25.sp, color = Color.White, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).semantics { heading() })
            Pill("Done", true, close)
        }
        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().weight(1f)
            .verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Combine local actions with commas. Nothing changes until you apply the plan.",
                color = Mist, fontSize = 15.sp, lineHeight = 21.sp)
            OutlinedTextField(request, { request = it.take(300); error = null },
                label = { Text("What should change?") }, placeholder = { Text("minimal, midnight, hide player") },
                minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Pill("Preview plan", pending == null) { preview(request) }
                if (previous != null) Pill("Undo plan") {
                    home.store.customize(previous.first)
                    home.undoPlan = null
                    proposal = null
                    error = "Previous look restored."
                }
            }
            error?.let { Text(it, color = Color.White, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            if (pending != null) {
                val summary = pending.changes.joinToString(" · ").ifEmpty { "Home already matches." }
                Text(summary, color = Color.White, fontSize = 17.sp, lineHeight = 23.sp,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                pending.targets?.forEach {
                    Text("${it.label} · ${if (it.follows) "Icon and app" else "Icon only"}\n${it.pkg}",
                        color = Mist, fontSize = 14.sp)
                }
                if (pending.changes.isNotEmpty()) Pill("Apply plan", true) {
                    if (home.style == style && home.host.apps.orEmpty().map {
                            Target(it.name, it.installation, it.followsHome)
                        } == apps) {
                        home.store.customize(pending.style)
                        home.undoPlan = style to home.style
                        close()
                    } else error = "Your apps or preferences changed. Preview again."
                }
            }
            Text("Try a plan", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            listOf("Minimal, midnight, digital clock", "Vivid, pearl, depth clock",
                "Controls only, compact controls", "Classic, crystal, show player").forEach { example ->
                MenuItem(example, Glyph.Edit) { request = example; error = null }
            }
            Text("Choose Classic, Minimal or Vivid. Add Crystal, Ocean, Iris or Ember. Try Pearl, Midnight, Depth clock, Digital clock, No clock, Show labels, Hide labels, Compact controls, Large controls, Show player or Hide player.",
                color = Mist, lineHeight = 20.sp, fontSize = 14.sp)
            Text("For specific apps use “only” followed by exact app names or packages separated by +. This replaces the previous selection. “Full launcher” also enables all supporting apps. Rules run on your phone without sending your request anywhere.",
                color = Mist, lineHeight = 20.sp, fontSize = 14.sp)
        }
    }
}

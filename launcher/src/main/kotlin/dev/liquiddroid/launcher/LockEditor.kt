package dev.liquiddroid.launcher

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun LockEditor(home: Home, close: () -> Unit) {
    val store = home.store
    var raw by rememberSaveable { mutableStateOf(store.lockStyle.encode()) }
    var previous by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val draft = remember(raw) { LockStyle.restore(raw) }
    val source = lockPhoto(home, draft.sky)
    // Two input actions can arrive in one frame. Both the next change and
    // Done must read the latest editable state, even before recomposition.
    fun change(edit: LockStyle.() -> LockStyle) {
        val next = LockStyle.restore(raw).edit().encode()
        if (raw == next) return
        previous = raw
        raw = next
    }
    BackHandler { close() }
    Box(Modifier.fillMaxSize().blockBackground().background(Slate)) {
        SettingsColumn(Modifier.fillMaxSize().safeDrawingPadding().semantics { paneTitle = "Lock preview" }
            .then(if (expanded) Modifier.clearAndSetSemantics {} else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally) {
            LockActions(close) {
                store.saveLock(LockStyle.restore(raw))
                close()
            }
            BoxWithConstraints(Modifier.widthIn(max = 860.dp).fillMaxWidth().weight(1f)
                .padding(horizontal = 18.dp)) {
                val wide = maxWidth >= 560.dp || maxHeight < 355.dp && maxWidth > 420.dp
                val height = if (wide) minOf(maxHeight - 24.dp, 625.dp)
                    else (maxHeight * .46f).coerceIn(116.dp, 390.dp)
                val card = Modifier.height(height.coerceAtLeast(80.dp)).aspectRatio(.54f)
                    .clip(RoundedCornerShape(26.dp))
                    .semantics { contentDescription = "Enlarge preview, ${draft.sky.name}, ${draft.font.name} clock" }
                    .press { expanded = true }
                @Composable fun preview() {
                    // A single interactive preview target. Children are decorative
                    // here and become real shortcuts in the expanded view.
                    Box(card) {
                        LockPresentation(home, draft, source, Modifier.fillMaxSize().clearAndSetSemantics {},
                            preview = true, miniature = true)
                    }
                }
                @Composable fun controls(modifier: Modifier) {
                    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(13.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            Pill("Preview") { expanded = true }
                            if (previous != null) Pill("Undo") {
                                previous?.let { raw = it }
                                previous = null
                            }
                            Pill("Reset") { change { LockStyle() } }
                        }
                        Text("Appears in Liquid Home after Android unlocks. Android keeps your lock screen and security settings.",
                            fontSize = 14.sp, color = Mist, lineHeight = 19.sp)
                        LockSection("Clock")
                        Choices("Clock face", ClockFont.entries, draft.font, { it.name }) {
                            change { copy(font = it) }
                        }
                        Choices("Clock size", ClockSize.entries, draft.size, { it.name }) {
                            change { copy(size = it) }
                        }
                        Choices("Clock weight", ClockWeight.entries, draft.weight, { it.name }) {
                            change { copy(weight = it) }
                        }
                        Choices("Clock color", ClockInk.entries, draft.ink, { it.name }) {
                            change { copy(ink = it) }
                        }
                        LockSection("Wallpaper")
                        Choices("Wallpaper", LockStyle.wallpapers, draft.sky, { it.name }) {
                            change { copy(sky = it) }
                        }
                        HomeGroup {
                            Toggle("Increase contrast", draft.contrast) { change { copy(contrast = it) } }
                            if (draft.hasRidge && !draft.contrast && !home.style.solid) {
                                Toggle("Depth behind Pearl", draft.depth) { change { copy(depth = it) } }
                            }
                        }
                        LockSection("Widgets")
                        Choices("Widgets", GlanceWidget.entries, draft.widgets, { it.name }) {
                            change { copy(widgets = it) }
                        }
                        LockSection("Left shortcut")
                        Choices("Left shortcut", LockStyle.leading, draft.left, { it.title }) {
                            change { copy(left = it) }
                        }
                        LockSection("Right shortcut")
                        Choices("Right shortcut", LockStyle.trailing, draft.right, { it.title }) {
                            change { copy(right = it) }
                        }
                        LockSection("Privacy")
                        HomeGroup {
                            Toggle("Show notification count", draft.counts) { change { copy(counts = it) } }
                            Toggle("Show after unlock", draft.afterUnlock) { change { copy(afterUnlock = it) } }
                        }
                        Text("Only a count appears with Alerts access. Names and messages stay hidden. After unlock applies when Liquid Home is the default Home.",
                            fontSize = 14.sp, color = Mist, lineHeight = 19.sp)
                        LockSection("Android")
                        HomeGroup {
                            MenuItem("Wallpaper and lock screen", Glyph.Wallpaper) { home.host.open(Tool.Wallpaper) }
                            MenuItem("Security settings", Glyph.Settings) {
                                home.host.send(Intent(Settings.ACTION_SECURITY_SETTINGS), Settings.ACTION_SETTINGS)
                            }
                        }
                    }
                }
                if (wide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    preview()
                    controls(Modifier.weight(1f).fillMaxHeight())
                } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    preview()
                    controls(Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
        if (expanded) FullGlance(home, draft, preview = true, source = source) { expanded = false }
    }
}

// The gallery toolbar centers its title across the navigation slot. A text
// button's virtual label can then be entirely covered on Android. Keep both
// Liquid buttons and the heading in disjoint bounds, as in the icon editor.
@Composable
private fun LockActions(cancel: () -> Unit, save: () -> Unit) {
    BoxWithConstraints(Modifier.widthIn(max = 860.dp).fillMaxWidth().padding(vertical = 6.dp)) {
        val stacked = maxWidth < 332.dp || LocalDensity.current.fontScale > 1.15f
        if (stacked) {
            PlainHeader("Lock preview", { Pill("Cancel", action = cancel) },
                { Pill("Done", true, save) }, stacked = true)
        } else Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Pill("Cancel", action = cancel)
            Text("Lock preview", Modifier.weight(1f).padding(horizontal = 6.dp).semantics { heading() },
                textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                color = Color.White)
            Pill("Done", true, save)
        }
    }
}

@Composable
private fun LockSection(label: String) {
    Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
        modifier = Modifier.semantics { heading() })
}

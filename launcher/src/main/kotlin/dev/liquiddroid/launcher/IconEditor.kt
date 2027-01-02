package dev.liquiddroid.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A draft is local to this app sheet. Reuse the same loader, installed pack,
 * treatment and glass host that will render the committed icon on Home. */
@Composable
internal fun IconEditor(home: Home, app: App, close: () -> Unit) {
    val style = home.style
    val id = app.installation
    var picked by rememberSaveable(id) { mutableStateOf(style.styling.looks[id] ?: IconLook.Default) }
    fun preview(look: IconLook) = style.copy(styling = style.styling.withLook(id, look))
    val sample = preview(picked)
    val selectedByEdit = !style.styling.full && id !in style.styling.selected && id in sample.styling.selected
    Column(Modifier.fillMaxWidth().semantics { paneTitle = "Edit icon" },
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Pill("Cancel", action = close)
            Pill("Done", true) {
                if (home.host.apps.orEmpty().any { it.id == app.id && it.installation == id }) {
                    home.store.styleApps(home.style.styling.withLook(id, picked))
                } else home.host.note("This app is unavailable")
                close()
            }
        }
        CompositionLocalProvider(LocalStyle provides sample) {
            PreviewBackdrop(Modifier.fillMaxWidth().height(156.dp).clip(RoundedCornerShape(30.dp))) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppIcon(app, 80.dp, home.host.icons, preview = true)
                    Text(app.name, Modifier.background(Color.Black.copy(.55f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 3.dp), color = Color.White,
                        fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val count = if (maxWidth < 268.dp || LocalDensity.current.fontScale > 1.25f) 2 else 4
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                IconLook.entries.chunked(count).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { look ->
                            val selected = picked == look
                            val shape = RoundedCornerShape(18.dp)
                            Column(Modifier.weight(1f).clip(shape)
                                .background(if (selected) Accent.copy(.11f) else Color.Transparent)
                                .then(if (selected) Modifier.border(1.5.dp, Accent, shape) else Modifier)
                                .selectable(selected, role = Role.RadioButton) { picked = look }
                                .padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(52.dp), Alignment.Center) {
                                    val choice = preview(look)
                                    CompositionLocalProvider(LocalStyle provides choice) {
                                        AppIcon(app, 44.dp, home.host.icons, preview = true)
                                    }
                                    if (selected) Box(Modifier.align(Alignment.BottomEnd).size(20.dp)
                                        .background(Accent, CircleShape).border(1.dp, Slate, CircleShape),
                                        Alignment.Center) { Symbol(Glyph.Check, 12.dp, Slate) }
                                }
                                Text(look.label, color = if (selected) Accent else Color.White,
                                    fontSize = 13.sp, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
        Text(when {
            selectedByEdit && app.followsHome -> "Done also selects this app for glass inside the app."
            selectedByEdit -> "Done adds this app to your selected apps."
            picked == IconLook.Default -> "Follows your Home icon settings."
            else -> "Changes only how this app appears in Liquid Home."
        }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Mist, fontSize = 14.sp)
    }
}

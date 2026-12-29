package dev.liquiddroid.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val LocalIconPack = compositionLocalOf<IconPack?> { null }

@Composable
internal fun rememberIconPack(host: HomeActivity, selected: String?): IconPack? {
    if (selected == null) return null
    val pack = host.packs?.find { it.key == selected } ?: return null
    val apps = host.apps ?: return null
    val ids = remember(apps) { apps.mapTo(mutableSetOf()) { it.id } }
    return key(pack, ids) {
        produceState<IconPack?>(null) {
            value = withContext(Dispatchers.IO) { IconPack.open(host.packageManager, pack, ids) }
        }.value
    }
}

@Composable
internal fun PackPicker(home: Home) {
    var open by remember { mutableStateOf(false) }
    val packs = home.host.packs
    val key = home.style.iconPack
    val current = packs?.find { it.key == key }
    val active = LocalIconPack.current
    val title = current?.title ?: if (key == null) "App icons" else "Pack unavailable"
    MenuItem("Icon source · $title", Glyph.Apps) { open = true }
    val detail = when {
        packs == null -> "Checking installed packs…"
        key != null && current == null -> "Using app icons. Choose a pack again after reinstalling it."
        key != null && active == null -> "Using app icons until a supported pack loads."
        active != null -> {
            val count = home.host.apps.orEmpty().count { active.maps(it.id) }
            "$count matching shortcuts. Unsupported artwork keeps the app icon."
        }
        packs.isEmpty() -> "No compatible packs found. Choose a finish for your app icons below."
        else -> "Choose installed artwork, then adjust its finish."
    }
    Text(detail, color = Mist, fontSize = 14.sp, lineHeight = 19.sp)
    fun choose(value: String?) {
        home.store.customize(home.style.copy(iconPack = value))
        open = false
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Icon source") },
        text = {
            LazyColumn(Modifier.selectableGroup()) {
                item { SourceRow("App icons", "Original Android artwork", key == null) { choose(null) } }
                items(packs.orEmpty(), key = { it.key }) { pack ->
                    SourceRow(pack.title, pack.name, key == pack.key) { choose(pack.key) }
                }
                item {
                    Text("Liquid Home reads PNG or WebP icons from compatible installed packs. Choose packs you trust. In Selected apps only, other icons stay unchanged.",
                        color = Mist, lineHeight = 19.sp, fontSize = 14.sp,
                        modifier = Modifier.padding(top = 10.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } }
    )
}

@Composable
private fun SourceRow(label: String, detail: String, selected: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp)
        .selectable(selected, role = Role.RadioButton, onClick = choose).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(label, color = Color.White)
            Text(detail, color = Mist, fontSize = 13.sp)
        }
    }
}

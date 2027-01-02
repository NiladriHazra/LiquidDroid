package dev.liquiddroid.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class PackSelection(val artwork: IconPack? = null, val loading: Boolean = false)
internal val LocalIconPack = compositionLocalOf { PackSelection() }

@Composable
internal fun rememberIconPack(host: HomeActivity, selected: String?): PackSelection {
    if (selected == null) return PackSelection()
    val available = host.packs ?: return PackSelection(loading = true)
    val pack = available.find { it.key == selected } ?: return PackSelection()
    val apps = host.apps ?: return PackSelection(loading = true)
    val ids = remember(apps) { apps.mapTo(mutableSetOf()) { it.id } }
    return key(pack, ids) {
        produceState(PackSelection(loading = true)) {
            val artwork = withContext(Dispatchers.IO) { IconPack.open(host.packageManager, pack, ids) }
            value = PackSelection(artwork)
        }.value
    }
}

@Composable
internal fun PackPicker(home: Home) {
    var open by remember { mutableStateOf(false) }
    val packs = home.host.packs
    val key = home.style.iconPack
    val current = packs?.find { it.key == key }
    val selection = LocalIconPack.current
    val active = selection.artwork
    val title = when {
        key == null -> "App icons"
        packs == null -> "Checking packs"
        else -> current?.title ?: "Pack unavailable"
    }
    MenuItem("Icon source · $title", Glyph.Apps) { open = true }
    val detail = when {
        packs == null -> "Checking installed packs…"
        key != null && current == null -> "Using app icons. Choose a pack again after reinstalling it."
        selection.loading -> "Reading icon mappings…"
        key != null && active == null -> "Couldn’t read this pack. Using app icons. Choose another source to switch."
        active != null -> {
            val count = home.host.apps.orEmpty().count { active.maps(it.id) }
            "$count matching shortcuts. Unsupported artwork keeps the app icon."
        }
        packs.isEmpty() -> "No compatible packs found. Choose a finish for your app icons below."
        else -> "Choose installed artwork, then adjust its finish."
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!home.style.quiet && (packs == null || selection.loading)) {
            CatalogProgress()
            Spacer(Modifier.width(8.dp))
        }
        Text(detail, color = Mist, fontSize = 14.sp, lineHeight = 19.sp)
    }
    fun choose(value: String?) {
        home.store.customize(home.style.copy(iconPack = value))
        open = false
    }
    AppOptions(open, "Icon source", { open = false }) {
        HomeGroup {
            // Bound the nested list even with many installed packs and keep
            // the sheet action reachable in compact landscape windows.
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp).selectableGroup()) {
                item { SourceRow("App icons", "Original Android artwork", key == null) { choose(null) } }
                items(packs.orEmpty(), key = { it.key }) { pack ->
                    SourceRow(pack.title, pack.name, key == pack.key) { choose(pack.key) }
                }
            }
        }
        Text("Choose a trusted installed pack. Unmatched icons keep the app’s artwork.",
            color = Mist, lineHeight = 19.sp, fontSize = 14.sp,
            modifier = Modifier.padding(vertical = 12.dp))
        Pill("Close") { open = false }
    }
}

@Composable
private fun SourceRow(label: String, detail: String, selected: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp)
        .selectable(selected, role = Role.RadioButton, onClick = choose)
        .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (selected) Symbol(Glyph.Check, 24.dp, Accent) else Spacer(Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(label, color = Color.White)
            Text(detail, color = Mist, fontSize = 13.sp)
        }
    }
}

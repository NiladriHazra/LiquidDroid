package dev.liquiddroid.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun StyleChoices(home: Home, choose: () -> Unit) {
    val styling = home.style.styling
    var reset by remember { mutableStateOf(false) }
    val count = home.host.apps.orEmpty().asSequence().map { it.installation }
        .distinct().count { it in styling.selected }
    Column(Modifier.fillMaxWidth().selectableGroup().crystal(.12f, preview = true).padding(6.dp)) {
        StyleScope.entries.forEach { scope ->
            val active = scope == styling.scope
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp))
                .background(if (active) Frost else Color.Transparent)
                .selectable(active, role = Role.RadioButton) {
                    home.store.styleApps(styling.copy(scope = scope))
                }.padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(scope.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(scope.explanation, color = Mist, fontSize = 14.sp, lineHeight = 19.sp)
                }
                Spacer(Modifier.width(10.dp))
                RadioButton(selected = active, onClick = null)
            }
        }
    }
    if (!styling.full) {
        MenuItem("Choose apps", Glyph.Plus, choose)
        Text(if (count == 0) "Select an app to try glass on its icon."
             else if (count == 1) "1 app selected" else "$count apps selected",
             color = Accent, fontSize = 14.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    Text(if (styling.full) "All apps marked Follows Home can apply glass to their own screens."
        else "Only selected apps marked Follows Home can change inside. Android keeps its own system screens.",
        color = Mist, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 10.dp))
    if (!styling.full || styling.selected.isNotEmpty()) {
        MenuItem("Reset app choices", Glyph.Minus) { reset = true }
    }
    if (reset) AlertDialog(
        onDismissRequest = { reset = false },
        title = { Text("Reset app choices?") },
        text = { Text("Return to Full launcher and clear your app selections. Your layout and other settings stay the same.") },
        confirmButton = {
            TextButton(onClick = { home.store.styleApps(Styling()); reset = false }) { Text("Reset choices") }
        },
        dismissButton = { TextButton(onClick = { reset = false }) { Text("Cancel") } }
    )
}

@Composable
internal fun AppStylePicker(home: Home, close: () -> Unit) {
    val host = home.host
    val styling = home.style.styling
    val apps = remember(host.apps) { host.apps.orEmpty().distinctBy { it.packageName } }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppFilter.All) }
    val matches = remember(apps, query, filter, styling.selected) {
        val term = query.trim()
        apps.filter {
            filter.accepts(it.followsHome, it.installation in styling.selected) &&
                (it.name.contains(term, true) || it.packageName.contains(term, true))
        }
    }
    val count = apps.count { it.installation in styling.selected }
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    LaunchedEffect(query, filter) { list.scrollToItem(0) }
    BackHandler { close() }
    Column(Modifier.fillMaxSize().blockBackground().background(Slate).safeDrawingPadding()
        .padding(horizontal = 20.dp).semantics { paneTitle = "Choose apps" },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Choose apps", fontWeight = FontWeight.SemiBold, fontSize = 23.sp,
                color = Color.White, modifier = Modifier.weight(1f).semantics { heading() })
            Pill("Done", true, close)
        }
        OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
            label = { Text("Find an app") }, shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
            trailingIcon = {
                if (query.isNotEmpty()) GlassButton("Clear search", Glyph.Close) { query = "" }
            })
        Spacer(Modifier.height(12.dp))
        Box(Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
            Choices("Filter installed apps", AppFilter.entries, filter, { it.title }) {
                filter = it
                focus.clearFocus()
            }
        }
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxWidth().weight(1f), list,
            contentPadding = PaddingValues(vertical = 12.dp)) {
            item {
                Text("$count selected · Current profile", color = Accent, fontSize = 15.sp,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Text("Changes save immediately. Follows Home apps can also apply glass inside their screens. Other choices affect icons only.",
                    color = Mist, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(vertical = 8.dp))
            }
            if (host.error || host.apps == null) item {
                if (host.error) {
                    Text("Couldn't refresh apps", color = Color.White)
                    Pill("Try again") { host.refresh() }
                } else Text("Loading apps…", color = Mist)
            }
            if (matches.isEmpty() && host.apps != null && !host.error) item {
                Text(when {
                    query.isNotBlank() -> "No matching apps"
                    filter == AppFilter.Compatible -> "No installed apps support Follows Home. You can still style their icons."
                    filter == AppFilter.Chosen -> "Select apps in All apps to see them here."
                    else -> "No launchable apps available"
                },
                    color = Mist, modifier = Modifier.padding(vertical = 18.dp))
            }
            items(matches, key = { it.installation }) { app ->
                val selected = app.installation in styling.selected
                Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (selected) Color(home.style.theme.accent).copy(.11f) else Color.Transparent)
                    .toggleable(selected, role = Role.Checkbox) { checked ->
                        home.store.styleApps(home.style.styling.select(app.installation, checked))
                    }.padding(vertical = 8.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app, 45.dp, host.icons)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(app.name, fontSize = 17.sp, color = Color.White,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (app.followsHome) "Follows Home · Icon and app" else "Icon only",
                            color = if (app.followsHome) Accent else Mist, fontSize = 13.sp)
                        Text(app.packageName, fontSize = 13.sp, color = Mist,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Checkbox(checked = selected, onCheckedChange = null)
                }
            }
        }
    }
}

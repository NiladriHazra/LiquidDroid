package dev.liquiddroid.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun AlertPreferences(home: Home, back: () -> Unit) {
    var countdown by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (countdown) {
        CountdownEditor(home) { countdown = false }
        return
    }
    val host = home.host
    val policy = home.store.alertPolicy
    // Coalesced accessibility actions can update two switches before a new
    // frame. Keep the previous action when applying the next independent edit.
    fun update(edit: AlertPolicy.() -> AlertPolicy) {
        home.store.configureAlerts(home.store.alertPolicy.edit())
    }
    var query by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf(false) }
    var media by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    val installed = remember(host.apps) { host.apps.orEmpty().distinctBy { it.packageName } }
    val available = remember(installed, query) {
        val term = AppSearch(query)
        if (query.isBlank()) installed else installed.filter { it.rank(term) >= 0 }
    }
    val grant = remember(host.interactive, AlertAccess.connected) {
        host.interactive && host.alertsGranted()
    }
    val player = remember(host.interactive, MusicAccess.generation) { host.interactive && host.sessions.hasAccess() }
    BackHandler { back() }
    AskForAlerts(host, ask) { ask = false }
    MediaPermission(host, media) { media = false }
    SettingsColumn(Modifier.fillMaxSize().blockBackground().safeDrawingPadding().imePadding()
        .semantics { paneTitle = "Alerts and activities" }, horizontalAlignment = Alignment.CenterHorizontally) {
        HomeHeader("Alerts and activities", Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 6.dp)) {
            Pill("Done", true, back)
        }
        LaunchedEffect(query) { list.scrollToItem(0) }
        if (policy.selectedOnly) {
            HomeSearch(query, { query = it }, "Find apps", Modifier.widthIn(max = 600.dp).fillMaxWidth()
                .padding(horizontal = 18.dp)) { focus.clearFocus() }
        }
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxWidth().weight(1f), list,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)) {
            if (query.isBlank()) item {
                HomeGroup {
                    MenuItem("Home countdown", Glyph.Alarm) { countdown = true }
                    Toggle("Compact alerts", policy.compact) { update { copy(compact = it) } }
                    Toggle("Show ongoing activities", policy.activities) { update { copy(activities = it) } }
                    Toggle("Show Now Playing on Home", policy.playback) { update { copy(playback = it) } }
                }
                Detail("On unlocked Home, Alerts can show timers, progress, calls and navigation. Playback uses separate Now Playing access.")
                HomeGroup {
                    MenuItem(if (grant) "Manage alert access" else "Connect Alerts", Glyph.Notifications) {
                        if (grant) host.alertSettings() else ask = true
                    }
                    MenuItem(if (player) "Manage Now Playing" else "Connect Now Playing", Glyph.Music) {
                        if (player) host.sessions.settings(host) else media = true
                    }
                }
                Detail("Filter alerts, counts, players and activities together. This changes what Home displays. Android still grants listener access to all apps.")
                HomeGroup {
                    Toggle("Selected apps only", policy.selectedOnly) { update { copy(selectedOnly = it) } }
                }
            }
            if (policy.selectedOnly) {
                item {
                    val count = installed.count { it.installation in policy.selected }
                    Text("$count selected · Current profile", color = Accent, fontSize = 15.sp,
                        modifier = Modifier.padding(vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
                    if (available.isEmpty()) Text("No matching apps", color = Mist)
                }
                items(available, key = { it.installation }) { app ->
                    val selected = app.installation in policy.selected
                    fun change(value: Boolean) = update { select(app.installation, value) }
                    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp)
                        .toggleable(selected, role = Role.Switch, onValueChange = ::change),
                        verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app, 44.dp, host.icons)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(app.name, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                            Text(app.packageName, color = Mist, fontSize = 13.sp)
                        }
                        HomeSwitch(selected, ::change)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AskForAlerts(host: HomeActivity, visible: Boolean, close: () -> Unit) {
    HomeConfirmation(visible, "Show alerts in Home",
        "Android notification access can expose messages and allow dismissal. Choose Liquid Home · Alerts. " +
            "Home shows recent alerts only while unlocked and keeps no history. Revoke access in Android settings.",
        "Open Android settings", "Not now", destructive = false, close = close) {
        close()
        host.alertSettings()
    }
}

@Composable
private fun Detail(message: String) {
    Text(message, color = Mist, fontSize = 14.sp, lineHeight = 19.sp,
        modifier = Modifier.padding(vertical = 12.dp))
}

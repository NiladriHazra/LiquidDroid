package dev.liquiddroid.launcher

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun NotificationSettings(home: Home, back: () -> Unit) {
    var configure by remember { mutableStateOf(false) }
    if (configure) {
        AlertPreferences(home) { configure = false }
        return
    }
    val host = home.host
    // Never save alert data or searches across activity recreation.
    val policy = home.store.alertPolicy
    val filter = remember(policy, host.apps) { host.alertFilter() }
    val service = AlertAccess.connected
    val visible = host.interactive && !home.inspecting
    var granted by remember(visible, service) { mutableStateOf(visible && host.alertsGranted()) }
    var alerts by remember(visible, service, filter) { mutableStateOf<List<Alert>?>(null) }
    var ask by remember { mutableStateOf(false) }
    SecureSurface(host)
    LaunchedEffect(visible, service, granted, filter) {
        if (visible && granted && service != null) {
            service.revision.collectLatest {
                val rows = withContext(Dispatchers.IO) { service.read(filter) }
                granted = host.alertsGranted()
                alerts = rows.takeIf { granted && host.interactive && host.unlocked() }
            }
        }
    }
    fun act(alert: Alert, dismiss: Boolean) {
        if (host.interactive && host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            service?.act(host, alert, dismiss) == true) return
        alerts = null
        granted = host.alertsGranted()
        service?.revision?.let { it.value++ }
        host.note("Alert no longer available")
    }
    AskForAlerts(host, ask) { ask = false }
    var query by remember(visible, service, filter) { mutableStateOf("") }
    val apps = remember(host.apps, query) {
        val search = AppSearch(query)
        host.apps.orEmpty().distinctBy { it.packageName }.filter {
            it.rank(search) >= 0
        }
    }
    val shown = alerts.orEmpty().filter { row ->
        listOf(row.source, row.title, row.body).any { it.contains(query.trim(), ignoreCase = true) }
    }
    val list = rememberLazyListState()
    LaunchedEffect(query) { list.scrollToItem(0) }
    BackHandler { back() }
    SettingsColumn(Modifier.fillMaxSize().blockBackground().safeDrawingPadding()
        .imePadding().semantics { paneTitle = "Notification settings" },
        horizontalAlignment = Alignment.CenterHorizontally) {
        HomeHeader("Notifications", Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(vertical = 6.dp)) {
            Pill("Done", true, back)
        }
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        HomeSearch(query, { query = it }, "Find alerts or apps", Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 18.dp)) {
            focus.clearFocus()
        }
        LazyColumn(Modifier.widthIn(max = 560.dp).fillMaxWidth().weight(1f), list,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)) {
            item {
                HomeGroup {
                    val message = when {
                        !visible -> "Alerts hidden"
                        !granted -> "Access is off. Connect Alerts to see recent notifications here."
                        alerts == null -> "Waiting for Android to connect Alerts"
                        policy.selectedOnly && policy.selected.isEmpty() -> "Choose apps to show alerts"
                        alerts.isNullOrEmpty() -> "No active alerts"
                        shown.isEmpty() -> "No matching alerts"
                        Build.VERSION.SDK_INT < 31 -> "Open alerts from the Android notification shade."
                        else -> "Recent alerts"
                    }
                    Text(message,
                        fontSize = 15.sp, lineHeight = 20.sp, color = Color.White,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
                    if (visible) {
                        if (granted) MenuItem("Manage alert access", Glyph.Notifications) { host.alertSettings() }
                        else MenuItem("Connect Alerts", Glyph.Notifications) { ask = true }
                    }
                    MenuItem("Alerts and activities", Glyph.Controls) { configure = true }
                    MenuItem("System settings", Glyph.Settings) { host.open(Tool.Notifications) }
                }
            }
            if (visible && granted) items(shown, key = { it.key }) { alert ->
                val source = host.apps?.firstOrNull { it.packageName == alert.source }?.name ?: alert.source
                Spacer(Modifier.height(10.dp))
                HomeGroup {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp,
                        vertical = if (policy.compact) 6.dp else 12.dp)) {
                        Text(source, color = Mist, fontSize = 13.sp, maxLines = 1)
                        if (alert.title.isNotBlank()) Text(alert.title, color = Color.White,
                            fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = if (policy.compact) 1 else 2)
                        if (alert.body.isNotBlank()) Text(alert.body, color = Color.White,
                            fontSize = 15.sp, lineHeight = 20.sp, maxLines = if (policy.compact) 1 else 4)
                        if (alert.openable || alert.clearable || alert.reply) {
                            AlertActions(host, alert, source, { act(alert, false) }, { act(alert, true) }) { message ->
                                val accepted = service?.reply(host, alert, message) == true
                                if (!accepted) {
                                    alerts = null
                                    granted = host.alertsGranted()
                                    service?.revision?.let { it.value++ }
                                    host.note("Reply no longer available")
                                }
                                accepted
                            }
                        }
                    }
                }
            }
            item {
                Text("App notification settings", color = Color.White, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() })
            }
            if (apps.isEmpty()) item {
                Text("No matching apps", color = Mist, modifier = Modifier.padding(vertical = 18.dp))
            }
            items(apps, key = { it.installation }) { app ->
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).press { host.notifications(app) }
                    .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app, 44.dp, host.icons)
                    Text(app.name, fontSize = 17.sp, color = Color.White,
                        modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
                    Symbol(Glyph.Right, 17.dp, Mist)
                }
            }
        }
    }
}

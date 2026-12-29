package dev.liquiddroid.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// This panel only uses the existing current-profile launcher catalog. It never
// connects to a notification listener or requests access to another app's data.
@Composable
internal fun NotificationSettings(home: Home, back: () -> Unit) {
    val host = home.host
    var query by rememberSaveable { mutableStateOf("") }
    val apps = remember(host.apps, query) {
        val term = query.trim()
        host.apps.orEmpty().distinctBy { it.packageName }.filter {
            it.name.contains(term, true) || it.packageName.contains(term, true)
        }
    }
    val list = rememberLazyListState()
    LaunchedEffect(query) { list.scrollToItem(0) }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().blockBackground().background(Slate).safeDrawingPadding()
        .imePadding().padding(horizontal = 18.dp).semantics { paneTitle = "Notification settings" },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Notifications", fontSize = 24.sp, color = Color.White, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).semantics { heading() })
            Pill("Done", true, back)
        }
        OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
            label = { Text("Find an app") }, shape = RoundedCornerShape(18.dp),
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            trailingIcon = {
                if (query.isNotEmpty()) GlassButton("Clear search", Glyph.Close) { query = "" }
            })
        LazyColumn(Modifier.widthIn(max = 560.dp).fillMaxWidth().weight(1f), list,
            contentPadding = PaddingValues(vertical = 12.dp)) {
            item {
                Column(Modifier.fillMaxWidth().crystal(.2f, 1f).padding(15.dp)) {
                    Text("Choose an app to change its alerts in Android. Liquid Home never reads your notifications.",
                        fontSize = 15.sp, lineHeight = 20.sp, color = Color.White)
                    MenuItem("System settings", Glyph.Settings) { host.open(Tool.Notifications) }
                }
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

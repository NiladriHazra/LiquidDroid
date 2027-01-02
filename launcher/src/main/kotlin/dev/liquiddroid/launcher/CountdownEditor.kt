package dev.liquiddroid.launcher

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun CountdownEditor(home: Home, back: () -> Unit) {
    val host = home.host
    val timer = home.store.countdown
    var minutes by rememberSaveable { mutableIntStateOf(5) }
    var outside by rememberSaveable { mutableStateOf(false) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val access = remember(host.interactive, refused, outside) { host.countdownAccess() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        refused = !allowed
        outside = allowed
    }
    val canPost = access == Posting.Allowed
    LaunchedEffect(canPost, host.interactive) {
        if (host.interactive && !canPost) outside = false
    }
    BackHandler { back() }
    SettingsColumn(Modifier.fillMaxSize().blockBackground().safeDrawingPadding()
        .semantics { paneTitle = "Home countdown" }, horizontalAlignment = Alignment.CenterHorizontally) {
        HomeHeader("Home countdown", Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 6.dp)) {
            Pill("Done", true, back)
        }
        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)) {
            val remaining = if (timer != null && host.interactive) readout(LiveItem.Timer(timer)).text else null
            Symbol(Glyph.Alarm, 36.dp, Color(0xffffc068))
            Text(remaining ?: "$minutes:00", fontSize = 50.sp, color = Color.White, fontWeight = FontWeight.Medium,
                style = TextStyle(fontFeatureSettings = "tnum"))
            if (timer == null) {
                Choices("Duration", Countdown.choices, minutes, { "$it min" }) { minutes = it }
                Pill("Start countdown", true) {
                    host.startCountdown(minutes, outside && canPost)
                    if (home.store.countdown != null) home.reset()
                }
            } else {
                Pill("Stop countdown", true) { host.stopCountdown(timer) }
            }
            Text("A silent countdown on Home. It won’t ring, wake your device or change Do Not Disturb.",
                color = Mist, fontSize = 15.sp, lineHeight = 20.sp)
            if (timer == null) {
                HomeGroup {
                    Toggle("Show outside Home", outside && canPost) { enabled ->
                        when {
                            !enabled -> outside = false
                            canPost -> outside = true
                            access == Posting.Ask && Build.VERSION.SDK_INT >= 33 && !refused ->
                                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else -> host.countdownSettings(false)
                        }
                    }
                    if (refused || access == Posting.Disabled) {
                        MenuItem("Notification settings", Glyph.Notifications) { host.countdownSettings(false) }
                    }
                    if (canPost && Build.VERSION.SDK_INT >= 36) {
                        MenuItem("Android Live Updates", Glyph.Settings) { host.countdownSettings(true) }
                    }
                }
                val message = when {
                    !canPost && (refused || access == Posting.Disabled) ->
                        "Notifications are off. You can still run the countdown in Home."
                    Build.VERSION.SDK_INT >= 36 ->
                        "Android can show this countdown as a notification and, when eligible, a Live Update. Android controls the chip and lock screen."
                    else -> "Android can show a notification for this countdown. A status chip requires a device with Live Updates."
                }
                Text(message, color = Mist, fontSize = 14.sp, lineHeight = 19.sp)
            }
        }
    }
}

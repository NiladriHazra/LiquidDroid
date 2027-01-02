package dev.liquiddroid.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.BatteryManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.ContextCompat

internal fun showsChargingClock(enabled: Boolean, landscape: Boolean, charging: Boolean, activeHome: Boolean) =
    enabled && landscape && charging && activeHome

// Observe the power state only while visible and opted in. Do not wake
// the display, keep it on, run a background service or show over keyguard.
@Composable
internal fun chargingClock(host: HomeActivity): Boolean {
    val activeHome = host.isHome && host.interactive
    val enabled = host.store.lockStyle.bedside
    if (!enabled || !activeHome) return false
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (!landscape) return false
    fun powered() = host.getSystemService(BatteryManager::class.java)?.isCharging == true
    var charging by remember(host) { mutableStateOf(powered()) }
    DisposableEffect(host) {
        val updates = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                charging = intent.action != Intent.ACTION_POWER_DISCONNECTED && powered()
            }
        }
        ContextCompat.registerReceiver(host, updates, IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(BatteryManager.ACTION_CHARGING)
            addAction(BatteryManager.ACTION_DISCHARGING)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        charging = powered()
        onDispose { host.unregisterReceiver(updates) }
    }
    return showsChargingClock(enabled, landscape, charging, activeHome)
}

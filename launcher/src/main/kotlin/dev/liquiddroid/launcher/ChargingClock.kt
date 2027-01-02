package dev.liquiddroid.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.PowerManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.ContextCompat

internal fun chargeReading(
    direct: Int?, level: Int?, scale: Int?, charging: Boolean?, plugged: Boolean?, powerSaver: Boolean?
): String {
    val percent = direct?.takeIf { it in 0..100 }
        ?: if (scale != null && scale > 0 && level != null && level in 0..scale)
            (100L * level + scale / 2) / scale else null
    return when {
        percent != null -> "$percent%"
        charging == true -> "Charging"
        plugged == true -> "Plugged in"
        powerSaver == true -> "Saver on"
        powerSaver == false -> "Saver off"
        plugged == false -> "On battery"
        else -> "Power settings"
    }
}

internal fun batteryReading(context: Context): String {
    val manager = context.getSystemService(BatteryManager::class.java)
    val percent = runCatching { manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }.getOrNull()
    if (percent != null && percent in 0..100) return "$percent%"
    val update = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val plugged = update?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)?.takeIf { it >= 0 }
    return chargeReading(
        percent, update?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
        update?.getIntExtra(BatteryManager.EXTRA_SCALE, 0), runCatching { manager?.isCharging }.getOrNull(),
        plugged?.let { it != 0 }, runCatching {
            context.getSystemService(PowerManager::class.java)?.isPowerSaveMode
        }.getOrNull()
    )
}

internal fun showsChargingClock(enabled: Boolean, landscape: Boolean, charging: Boolean, activeHome: Boolean) =
    enabled && landscape && charging && activeHome

// Only a new Android wake can present a scene. A still-connected cable,
// a new percentage or the return from a shortcut must never reopen it.
@Composable
internal fun ObserveGlance(home: Home, wake: Int, defaultHome: Boolean, bedside: Boolean) {
    val active = home.host.interactive && defaultHome
    val enabled = home.store.lockStyle.afterUnlock || bedside
    LaunchedEffect(home.host.homePress) { if (home.host.homePress > 0) home.reset() }
    LaunchedEffect(active, enabled) {
        if (!active || !enabled) home.glance = false
    }
    LaunchedEffect(wake) {
        if (wake > 0 && active && enabled && !home.settings && !home.editing &&
            home.menu == null && home.host.unlocked()) home.glance = true
    }
}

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

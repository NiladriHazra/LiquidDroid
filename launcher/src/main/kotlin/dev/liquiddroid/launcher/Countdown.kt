package dev.liquiddroid.launcher

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.delay

/** Wall clock adjustments and Home restarts leave the deadline unchanged. */
@ConsistentCopyVisibility
internal data class Countdown private constructor(val start: Long, val minutes: Int, val boot: Int) {
    val duration get() = minutes * 60_000L
    fun remaining(now: Long) = if (now < start) 0L else (duration - (now - start)).coerceAtLeast(0)
    fun encode() = "$start,$minutes,$boot"

    companion object {
        val choices = listOf(1, 5, 15, 25)

        fun begin(now: Long, minutes: Int, boot: Int): Countdown {
            require(now >= 0 && minutes in choices)
            return Countdown(now, minutes, boot)
        }

        fun restore(encoded: String, now: Long, boot: Int): Countdown? {
            if (boot < 0 || encoded.length > 48) return null
            val fields = encoded.split(',')
            if (fields.size != 3 || fields[2].toIntOrNull() != boot) return null
            val start = fields[0].toLongOrNull()?.takeIf { it >= 0 } ?: return null
            val minutes = fields[1].toIntOrNull()?.takeIf { it in choices } ?: return null
            return Countdown(start, minutes, boot).takeIf { it.remaining(now) > 0 }
        }
    }
}

internal fun Context.bootCount() = runCatching {
    Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
}.getOrDefault(-1)

private const val Channel = "home-countdown"
private const val TimerId = 101

internal enum class Posting { Allowed, Ask, Disabled }

internal fun Context.countdownAccess(): Posting {
    if (Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
        return Posting.Ask
    }
    return runCatching {
        val manager = getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(Channel)?.importance == NotificationManager.IMPORTANCE_NONE)
            Posting.Disabled else Posting.Allowed
    }.getOrDefault(Posting.Disabled)
}

internal fun Context.canPromoteCountdown() = Build.VERSION.SDK_INT >= 36 && runCatching {
    getSystemService(NotificationManager::class.java).canPostPromotedNotifications()
}.getOrDefault(false)

internal fun HomeActivity.countdownSettings(promotion: Boolean) {
    val action = if (promotion && Build.VERSION.SDK_INT >= 36) Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS
        else Settings.ACTION_APP_NOTIFICATION_SETTINGS
    send(Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, packageName), Settings.ACTION_SETTINGS)
}

// Only our countdown may be posted. No title, key, intent or data from
// another app ever enters our notification or Android's Live Update chip.
internal fun Context.countdownNotification(left: Long, promote: Boolean): android.app.Notification {
    require(left in 1..1_500_000L)
    val home = Intent(this, HomeActivity::class.java)
        .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val action = PendingIntent.getActivity(this, TimerId, home, PendingIntent.FLAG_IMMUTABLE)
    return NotificationCompat.Builder(this, Channel)
        .setSmallIcon(R.drawable.countdown)
        .setContentTitle("Home countdown")
        .setContentText("Open Liquid Home to stop")
        .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        .setContentIntent(action)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setWhen(System.currentTimeMillis() + left)
        .setShowWhen(true)
        .setUsesChronometer(true)
        .setChronometerCountDown(true)
        .setTimeoutAfter(left)
        .setRequestPromotedOngoing(promote && Build.VERSION.SDK_INT >= 36)
        .build()
}

private fun Context.postCountdown(timer: Countdown): Boolean = runCatching {
    if (countdownAccess() != Posting.Allowed) return false
    val manager = getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(Channel, "Home countdown",
        NotificationManager.IMPORTANCE_DEFAULT).apply {
        setSound(null, null)
        enableVibration(false)
        setShowBadge(false)
    })
    val left = timer.remaining(SystemClock.elapsedRealtime())
    if (left == 0L) return false
    val promote = canPromoteCountdown()
    val candidate = countdownNotification(left, promote)
    // Early Android 16 releases can recognize a different set of templates.
    // The ordinary chronometer remains available without a promotion request.
    val notification = if (promote && Build.VERSION.SDK_INT >= 36 && !candidate.hasPromotableCharacteristics())
        countdownNotification(left, false) else candidate
    if (Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
    manager.notify(TimerId, notification)
    true
}.getOrDefault(false)

internal fun HomeActivity.startCountdown(minutes: Int, outside: Boolean) {
    if (!interactive || !hasWindowFocus() || !unlocked() || store.countdown != null) return
    val timer = Countdown.begin(SystemClock.elapsedRealtime(), minutes, bootCount())
    store.saveCountdown(timer)
    // One explicit start produces at most one post. Never auto-repost when
    // the user dismisses it, revokes access or returns from another app.
    if (outside && !postCountdown(timer)) note("Countdown started in Home only")
}

internal fun HomeActivity.stopCountdown(expected: Countdown) {
    if (store.countdown != expected) return
    store.saveCountdown(null)
    runCatching { getSystemService(NotificationManager::class.java).cancel(TimerId) }
}

@Composable
internal fun ObserveCountdown(host: HomeActivity) {
    val timer = host.store.countdown ?: return
    if (!host.interactive) return
    LaunchedEffect(timer) {
        delay(timer.remaining(SystemClock.elapsedRealtime()))
        host.stopCountdown(timer)
    }
}

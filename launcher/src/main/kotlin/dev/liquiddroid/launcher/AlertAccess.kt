package dev.liquiddroid.launcher

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

// Android binds this component independently of the existing session-only listener.
// Do not cache notifications, RemoteViews, application artwork or PendingIntents.
// Events invalidate the foreground list. No payloads cross this boundary.
class AlertAccess : NotificationListenerService() {
    internal companion object {
        var connected by mutableStateOf<AlertAccess?>(null)
            private set
    }

    internal val revision = MutableStateFlow(0L)

    override fun onListenerConnected() { connected = this }

    override fun onListenerDisconnected() {
        if (connected === this) connected = null
    }

    override fun onDestroy() {
        if (connected === this) connected = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) { revision.update { it + 1 } }
    override fun onNotificationRemoved(sbn: StatusBarNotification) { revision.update { it + 1 } }

    private fun eligible(item: StatusBarNotification): Boolean {
        val n = item.notification
        return item.user == Process.myUserHandle() && n.visibility != Notification.VISIBILITY_SECRET &&
            n.flags and Notification.FLAG_GROUP_SUMMARY == 0
    }

    internal fun read(): List<Alert>? = runCatching {
        if (!canRead()) return null
        val active = activeNotifications ?: return null
        active.asSequence().filter(::eligible).sortedByDescending { it.postTime }.take(40)
            .map { it.toAlert() }.toList().takeIf { canRead() }
    }.getOrNull()

    internal fun activeCount(): Int? = runCatching {
        if (!canRead()) return null
        activeNotifications?.count(::eligible)?.takeIf { canRead() }
    }.getOrNull()

    private fun canRead() = connected === this && unlocked() && alertsGranted()

    private fun StatusBarNotification.toAlert(): Alert {
        fun text(key: String) = runCatching {
            notification.extras.getCharSequence(key)?.take(240)?.toString()?.trim().orEmpty()
        }.getOrDefault("")
        return Alert(key, postTime, packageName, text(Notification.EXTRA_TITLE),
            text(Notification.EXTRA_TEXT), canOpenFromHome(notification.contentIntent),
            isClearable && !isOngoing)
    }

    // A notification can be replaced between pointer down and release. Recheck
    // its revision, user, grant and keyguard immediately before the action.
    internal fun act(host: HomeActivity, expected: Alert, dismiss: Boolean): Boolean = runCatching {
        if (!canRead() || !host.interactive || !host.hasWindowFocus() ||
            !host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return false
        val current = getActiveNotifications(arrayOf(expected.key))?.singleOrNull() ?: return false
        if (!eligible(current) || current.toAlert() != expected || !canRead()) return false
        when {
            dismiss && expected.clearable -> cancelNotification(current.key)
            !dismiss && expected.openable -> openFromTap(host, current.notification.contentIntent)
            else -> return false
        }
        true
    }.getOrDefault(false)

    // Android 14+ no longer lends the sender's foreground eligibility by
    // default. Only opt in for this user-requested activity PendingIntent,
    // never a service, broadcast, background update or listener callback.
    @Suppress("DEPRECATION")
    private fun openFromTap(host: HomeActivity, intent: PendingIntent) {
        val options = if (Build.VERSION.SDK_INT >= 34) {
            val mode = if (Build.VERSION.SDK_INT >= 36)
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
            else ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(mode).toBundle()
        } else null
        check(host.hasWindowFocus() && host.interactive && canRead())
        intent.send(host, 0, null, null, null, null, options)
    }
}

// Android 10 and 11 cannot publicly distinguish an activity intent from a
// broadcast or service. Keep the row and leave opening to the system shade.
internal fun canOpenFromHome(intent: PendingIntent?) =
    Build.VERSION.SDK_INT >= 31 && intent?.isActivity == true

internal data class Alert(
    val key: String, val posted: Long, val source: String, val title: String, val body: String,
    val openable: Boolean, val clearable: Boolean
)

internal fun Context.unlocked() = runCatching {
    val guard = getSystemService(KeyguardManager::class.java)
    getSystemService(PowerManager::class.java).isInteractive && !guard.isKeyguardLocked && !guard.isDeviceLocked
}.getOrDefault(false)

private fun Context.alertComponent() = ComponentName(this, AlertAccess::class.java)

internal fun Context.alertsGranted() = runCatching {
    getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(alertComponent())
}.getOrDefault(false)

internal fun HomeActivity.alertSettings() {
    val fallback = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
    if (Build.VERSION.SDK_INT >= 30) {
        send(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, alertComponent().flattenToString()), fallback)
    } else send(Intent(fallback))
}

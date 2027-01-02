package dev.liquiddroid.launcher

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.Notification
import android.app.NotificationManager
import android.app.RemoteInput
import android.os.Bundle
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
    override fun onNotificationRankingUpdate(rankingMap: RankingMap) { revision.update { it + 1 } }

    private fun eligible(item: StatusBarNotification): Boolean {
        val n = item.notification
        return item.user == Process.myUserHandle() && n.visibility != Notification.VISIBILITY_SECRET &&
            n.flags and Notification.FLAG_GROUP_SUMMARY == 0
    }

    internal fun read(
        filter: AlertFilter = AlertFilter.All, liveOnly: Boolean = false
    ): List<Alert>? = runCatching {
        if (!canRead()) return null
        val active = activeNotifications ?: return null
        active.asSequence()
            .filter { filter.accepts(it.packageName) && eligible(it) }
            .filter { !liveOnly || it.isOngoing && it.packageName != packageName }
            .sortedByDescending { it.postTime }
            .mapNotNull { item -> runCatching { item.toAlert() }.getOrNull() }
            .filter { !liveOnly || it.ongoing != null }
            .take(if (liveOnly) 8 else 40).toList().takeIf { canRead() }
    }.getOrNull()

    internal fun activeCount(filter: AlertFilter): Int? = runCatching {
        if (!canRead()) return null
        activeNotifications?.count { filter.accepts(it.packageName) && eligible(it) }?.takeIf { canRead() }
    }.getOrNull()

    private fun canRead() = connected === this && unlocked() && alertsGranted()

    // Only an explicit free-form reply addressed to the posting package.
    // Ignore authentication-required, ambiguous, immutable and activity actions.
    private fun StatusBarNotification.replyAction(): Notification.Action? {
        if (Build.VERSION.SDK_INT < 31) return null
        return notification.actions.orEmpty().singleOrNull { action ->
            val pending = action.actionIntent ?: return@singleOrNull false
            val input = action.remoteInputs?.singleOrNull() ?: return@singleOrNull false
            action.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY &&
                !action.isAuthenticationRequired && input.allowFreeFormInput &&
                !pending.isImmutable && (pending.isBroadcast || pending.isService) &&
                pending.creatorPackage == packageName && pending.creatorUserHandle == Process.myUserHandle()
        }
    }

    private fun StatusBarNotification.toAlert(): Alert {
        fun text(key: String) = runCatching {
            notification.extras.getCharSequence(key)?.take(240)?.toString()?.trim().orEmpty()
        }.getOrDefault("")
        val extras = notification.extras
        val activity = Ongoing.from(isOngoing, extras.getInt(Notification.EXTRA_PROGRESS, -1),
            extras.getInt(Notification.EXTRA_PROGRESS_MAX), extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE),
            extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER),
            extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN),
            notification.`when`, notification.category,
            Build.VERSION.SDK_INT >= 36 && notification.flags and Notification.FLAG_PROMOTED_ONGOING != 0)
        return Alert(key, postTime, packageName, text(Notification.EXTRA_TITLE),
            text(Notification.EXTRA_TEXT), canOpenFromHome(notification.contentIntent),
            isClearable && !isOngoing, activity, replyAction() != null,
            extras.containsKey(Notification.EXTRA_MEDIA_SESSION))
    }

    // A notification can be replaced between pointer down and release. Recheck
    // its revision, user, grant and keyguard immediately before the action.
    private fun verified(host: HomeActivity, expected: Alert): StatusBarNotification? {
        if (!canRead() || !host.interactive || !host.hasWindowFocus() ||
            !host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            !host.alertFilter().accepts(expected.source)) return null
        val current = getActiveNotifications(arrayOf(expected.key))?.singleOrNull() ?: return null
        return current.takeIf { eligible(it) && it.toAlert() == expected && canRead() }
    }

    internal fun act(host: HomeActivity, expected: Alert, dismiss: Boolean): Boolean = runCatching {
        val current = verified(host, expected) ?: return false
        when {
            dismiss && expected.clearable -> cancelNotification(current.key)
            !dismiss && expected.openable -> openFromTap(host, current.notification.contentIntent)
            else -> return false
        }
        true
    }.getOrDefault(false)

    internal fun reply(host: HomeActivity, expected: Alert, draft: String): Boolean = runCatching {
        if (!expected.reply || draft.isBlank() || draft.length > 1000) return false
        val action = verified(host, expected)?.replyAction() ?: return false
        val input = action.remoteInputs.single()
        val result = Intent()
        RemoteInput.addResultsToIntent(arrayOf(input), result, Bundle().apply { putCharSequence(input.resultKey, draft) })
        RemoteInput.setResultsSource(result, RemoteInput.SOURCE_FREE_FORM_INPUT)
        if (!host.hasWindowFocus() || !host.interactive || !canRead()) return false
        action.actionIntent.send(host, 0, result)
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
    val openable: Boolean, val clearable: Boolean, val ongoing: Ongoing? = null, val reply: Boolean = false,
    val media: Boolean = false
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

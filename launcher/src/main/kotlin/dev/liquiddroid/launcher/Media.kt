package dev.liquiddroid.launcher

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

// Android grants MediaSessionManager access to an enabled listener. Never process notifications.
// The manifest also excludes all four notification categories on platforms supporting filters.
class MusicAccess : NotificationListenerService() {
    internal companion object {
        var generation by mutableIntStateOf(0)
            private set
    }

    override fun onListenerConnected() { generation++ }
    override fun onListenerDisconnected() { generation++ }
    override fun onDestroy() {
        generation++
        super.onDestroy()
    }
}

internal data class Track(
    val token: MediaSession.Token,
    val app: String,
    val title: String,
    val artist: String,
    val cover: Bitmap?,
    val transport: Transport,
    val mediaId: String?,
    val source: String
) {
    val identity = ItemIdentity(token, mediaId, title, artist)
}

// Distinguish two tracks with the same title in one continuing session.
internal data class ItemIdentity(
    val token: MediaSession.Token, val mediaId: String?, val title: String, val artist: String
)

internal class Sessions(
    context: Context,
    private val labelFor: (String) -> String? = { null },
    private val unavailable: (String) -> Unit = {}
) {
    val component = ComponentName(context, MusicAccess::class.java)
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val access = context.getSystemService(NotificationManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var filter = AlertFilter.All
    private var multiple = false
    private var current: MediaController? = null
    private var controllers = emptyList<MediaController>()
    private var listening = false
    private val callbacks = mutableMapOf<MediaController, MediaController.Callback>()
    var tracks by mutableStateOf<List<Track>>(emptyList())
        private set
    val track get() = tracks.firstOrNull()
    var granted by mutableStateOf(false)
        private set
    private val updates = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        if (listening) {
            if (hasAccess()) connect(list.orEmpty()) else {
                stop()
                granted = false
            }
        }
    }

    private val appContext = context.applicationContext
    internal fun hasAccess() = appContext.unlocked() && runCatching {
        access.isNotificationListenerAccessGranted(component)
    }.getOrDefault(false)

    fun start(filter: AlertFilter = AlertFilter.All, multiple: Boolean = false) {
        stop()
        this.filter = filter
        this.multiple = multiple
        granted = hasAccess()
        if (!granted) return
        try {
            manager.addOnActiveSessionsChangedListener(updates, component, handler)
            listening = true
            connect(manager.getActiveSessions(component))
        } catch (_: RuntimeException) {
            stop()
            granted = false
        }
    }

    fun stop() {
        if (listening) runCatching { manager.removeOnActiveSessionsChangedListener(updates) }
        listening = false
        unbind()
        tracks = emptyList()
    }

    private fun unbind() {
        val old = callbacks.toMap()
        callbacks.clear()
        old.forEach { (controller, observer) -> runCatching { controller.unregisterCallback(observer) } }
        controllers = emptyList()
        current = null
    }

    // Observe non-selected sessions too. A paused app may resume before the system reorders
    // its list, or the foreground player may disappear during a seek.
    internal fun connect(sessions: List<MediaController>) {
        unbind()
        controllers = sessions.distinctBy { it.sessionToken }.filter { filter.accepts(it.packageName) }
        controllers.forEach { control ->
            val observer = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) = update()
                override fun onPlaybackStateChanged(state: PlaybackState?) = update()
                override fun onSessionDestroyed() {
                    if (callbacks[control] !== this) return
                    callbacks.remove(control)
                    controllers = controllers.filterNot { it == control }
                    refresh()
                }

                private fun update() {
                    if (callbacks[control] !== this) return
                    if (listening && !hasAccess()) {
                        stop()
                        granted = false
                    } else refresh()
                }
            }
            callbacks[control] = observer
            runCatching { control.registerCallback(observer, handler) }
                .onFailure { callbacks.remove(control) }
        }
        refresh()
    }

    private fun refresh() {
        val available = controllers.mapNotNull { control ->
            val state = runCatching { control.playbackState }.getOrNull() ?: return@mapNotNull null
            control to Transport(state.state, state.actions, state.position, -1, state.lastPositionUpdateTime,
                state.playbackSpeed)
        }
        val choices = if (multiple) available.sortedByDescending { it.second.rank }.take(4)
            else listOfNotNull(available.maxByOrNull { it.second.rank })
        current = choices.firstOrNull()?.first
        tracks = choices.map { (control, transport) ->
            val meta = runCatching { control.metadata }.getOrNull()
            val label = labelFor(control.packageName)
                ?: control.packageName.substringAfterLast('.').replaceFirstChar { it.titlecase() }
            fun text(key: String) = runCatching {
                meta?.getText(key)?.take(240)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            }.getOrNull()
            val title = text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?: text(MediaMetadata.METADATA_KEY_TITLE) ?: label
            val author = text(MediaMetadata.METADATA_KEY_ARTIST)
                ?: text(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: label
            val bitmap = runCatching {
                meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            }.getOrNull()?.takeIf { !it.isRecycled && it.width <= 4096 && it.height <= 4096 }
            Track(control.sessionToken, label, title, author, bitmap,
                transport.copy(duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: -1),
                text(MediaMetadata.METADATA_KEY_MEDIA_ID), control.packageName)
        }
    }

    private inline fun dispatch(expected: Track, action: (MediaController, Transport) -> Unit) {
        if (listening && !hasAccess()) {
            stop()
            granted = false
            return
        }
        val selected = controllers.firstOrNull { it.sessionToken == expected.token } ?: return
        val actual = tracks.firstOrNull { it.identity == expected.identity } ?: return
        if (!filter.accepts(actual.source)) return
        try {
            action(selected, actual.transport)
        } catch (_: RuntimeException) {
            unavailable("The player is no longer available")
            refresh()
        }
    }

    fun toggle(expected: Track) = dispatch(expected) { controller, state ->
        when {
            state.pause && state.supports(PlaybackState.ACTION_PAUSE) -> controller.transportControls.pause()
            !state.pause && state.supports(PlaybackState.ACTION_PLAY) -> controller.transportControls.play()
            state.supports(PlaybackState.ACTION_PLAY_PAUSE) -> {
                for (key in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                    controller.dispatchMediaButtonEvent(KeyEvent(key, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                }
            }
        }
    }

    fun skip(expected: Track, forward: Boolean) = dispatch(expected) { controller, state ->
        if (forward && state.supports(PlaybackState.ACTION_SKIP_TO_NEXT)) controller.transportControls.skipToNext()
        if (!forward && state.supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS)) controller.transportControls.skipToPrevious()
    }

    fun seek(expected: Track, ms: Long) = dispatch(expected) { controller, state ->
        if (state.canSeek && state.duration == expected.transport.duration) {
            controller.transportControls.seekTo(ms.coerceIn(0, state.duration))
        }
    }

    fun openPlayer(host: HomeActivity, expected: Track? = null) {
        if (!host.interactive || !host.hasWindowFocus() || !host.unlocked() ||
            !host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (listening && !hasAccess()) {
            stop()
            granted = false
            return
        }
        val control = if (expected == null) current else {
            if (tracks.none { it.identity == expected.identity } || !host.alertFilter().accepts(expected.source)) return
            controllers.firstOrNull { it.sessionToken == expected.token } ?: return
        }
        val app = host.apps?.firstOrNull { it.info.componentName.packageName == control?.packageName }
        when {
            app != null -> host.launchApp(app)
            control != null -> host.note("Open ${expected?.app ?: track?.app ?: "the player"} from App Library")
            else -> host.send(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
        }
    }

    fun settings(host: HomeActivity) {
        val list = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
        if (Build.VERSION.SDK_INT >= 30) {
            host.send(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString()), list)
        } else host.send(Intent(list))
    }
}

@Composable
internal fun ObserveMusic(sessions: Sessions, filter: AlertFilter, multiple: Boolean) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, sessions, MusicAccess.generation, filter, multiple) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> sessions.start(filter, multiple)
                Lifecycle.Event.ON_PAUSE -> sessions.stop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            sessions.stop()
        }
    }
}

package dev.liquiddroid.launcher

import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Transient models. Only the source app may report progress or start a clock. */
internal sealed class LiveItem(val key: Any) {
    data class Timer(val timer: Countdown) : LiveItem(timer)
    data class Player(val track: Track) : LiveItem(track.token)
    data class Posted(val row: Alert, val app: App?) : LiveItem(row.key)

    val title get() = when (this) {
        is Timer -> "Home countdown"
        is Player -> track.title
        is Posted -> row.title.ifBlank { app?.name ?: row.source }
    }

    val subtitle get() = when (this) {
        is Timer -> "${timer.minutes} min · Silent"
        is Player -> track.artist
        is Posted -> app?.name ?: row.source
    }

    val canOpen get() = when (this) {
        is Timer -> false
        is Player -> true
        is Posted -> row.openable
    }

    fun open(host: HomeActivity) {
        when (this) {
            is Timer -> Unit
            is Player -> host.sessions.openPlayer(host, track)
            is Posted -> if (AlertAccess.connected?.act(host, row, false) != true) {
                host.note("Activity no longer available")
            }
        }
    }
}

internal data class ActivityReadout(val text: String, val fraction: Float? = null)

internal fun LiveItem.readout(elapsed: Long, wall: Long): ActivityReadout = when (this) {
    is LiveItem.Timer -> {
        val left = timer.remaining(elapsed)
        ActivityReadout(clockLabel(left, true), left.toFloat() / timer.duration)
    }
    is LiveItem.Player -> {
        val transport = track.transport
        val position = transport.at(elapsed)
        val label = when {
            transport.loading -> "Loading"
            !transport.playing -> "Paused"
            position == null -> "Playing"
            else -> timelineLabel(position)
        }
        val progress = if (position == null || transport.duration <= 0) null
            else (position.toFloat() / transport.duration).coerceIn(0f, 1f)
        ActivityReadout(label, progress)
    }
    is LiveItem.Posted -> when (val task = row.ongoing) {
        is Ongoing.Progress -> ActivityReadout("${task.percent}%", task.fraction)
        is Ongoing.Clock -> ActivityReadout(clockLabel(task.duration(wall), task.down))
        Ongoing.State.Working -> ActivityReadout("Working")
        Ongoing.State.Navigation -> ActivityReadout("Route")
        Ongoing.State.Call -> ActivityReadout("In call")
        Ongoing.State.Live, null -> ActivityReadout("Live")
    }
}

internal fun clockLabel(ms: Long, countdown: Boolean) = timelineLabel(
    if (countdown && ms > 0) ms.coerceAtMost(Long.MAX_VALUE - 999) + 999 else ms
)

// The selected face alone ticks. Static progress, paused media, missing positions
// and an idle Home require no frame clock or periodic work.
@Composable
internal fun readout(item: LiveItem): ActivityReadout {
    val timer = (item as? LiveItem.Timer)?.timer
    val time = (item as? LiveItem.Posted)?.row?.ongoing as? Ongoing.Clock
    val state = (item as? LiveItem.Player)?.track?.transport
    var value by remember(item) {
        mutableStateOf(item.readout(SystemClock.elapsedRealtime(), System.currentTimeMillis()))
    }
    if (timer != null || time != null || state?.playing == true) LaunchedEffect(item) {
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val wall = System.currentTimeMillis()
            value = item.readout(now, wall)
            val left = timer?.remaining(now)
            if (left == 0L || time?.expired(wall) == true) break
            if (timer == null && time == null && state?.movingAt(now) != true) break
            val remainder = (left ?: time?.duration(wall))?.rem(1000)
            delay(when {
                remainder == null || remainder == 0L -> 1000L
                timer != null || time?.down == true -> remainder
                else -> 1000L - remainder
            })
        }
    }
    return value
}

@Composable
private fun liveRows(home: Home, filter: AlertFilter): List<Alert> {
    val listener = AlertAccess.connected ?: return emptyList()
    var rows by remember(listener, filter) { mutableStateOf(emptyList<Alert>()) }
    LaunchedEffect(listener, filter) {
        // StateFlow conflates bursts. Finish one bounded read even if progress
        // changes more frequently than the system can return the active list.
        listener.revision.collect {
            val items = withContext(Dispatchers.IO) { listener.read(filter, liveOnly = true) }
            rows = if (home.host.interactive && home.host.unlocked() && listener === AlertAccess.connected)
                items.orEmpty() else emptyList()
            delay(100)
        }
    }
    LaunchedEffect(rows) {
        val deadline = rows.mapNotNull { (it.ongoing as? Ongoing.Clock)?.takeIf { it.down }?.epoch }.minOrNull()
        if (deadline != null) {
            while (deadline > System.currentTimeMillis()) {
                delay((deadline - System.currentTimeMillis()).coerceIn(1L, 86_400_000L))
            }
            rows = rows.filterNot { (it.ongoing as? Ongoing.Clock)?.expired(System.currentTimeMillis()) == true }
        }
    }
    return rows
}

@Composable
private fun currentPlayers(home: Home, filter: AlertFilter): List<LiveItem.Player> {
    val players = mutableListOf<LiveItem.Player>()
    for (track in home.host.sessions.tracks.filter { filter.accepts(it.source) }) key(track.token) {
        val status = track.transport.status
        val active = track.transport.playing || track.transport.loading
        var recent by remember { mutableStateOf(active) }
        // A stale paused session should not wake an idle Home. Allow a pause
        // made here to be resumed without immediately removing the controls.
        LaunchedEffect(status) {
            if (!active && recent && status == PlaybackState.STATE_PAUSED) delay(30_000)
            recent = active
        }
        if (active || recent && status == PlaybackState.STATE_PAUSED) players += LiveItem.Player(track)
    }
    return players
}

@Composable
internal fun liveItems(home: Home): List<LiveItem> {
    if (home.inspecting || !home.host.interactive || home.glance || home.settings ||
        home.editing || home.menu != null || home.pager.currentPage == home.library) return emptyList()
    val policy = home.store.alertPolicy
    val own = home.store.countdown
    if (!policy.activities && !policy.playback && own == null) return emptyList()
    val filter = remember(policy, home.host.apps) { home.host.alertFilter() }
    val players = if (policy.playback) currentPlayers(home, filter) else emptyList()
    val rows = if (policy.activities) liveRows(home, filter) else emptyList()
    return remember(own, players, rows, home.host.apps) {
        val entries = rows.mapNotNull { entry ->
            if (entry.media && players.any { it.track.source == entry.source }) null
            else LiveItem.Posted(entry, home.host.apps?.firstOrNull { it.packageName == entry.source })
        }
        listOfNotNull(own?.let { LiveItem.Timer(it) }) + players + entries
    }
}

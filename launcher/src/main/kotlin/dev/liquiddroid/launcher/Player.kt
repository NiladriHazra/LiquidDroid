package dev.liquiddroid.launcher

import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.roundToLong

@Composable
internal fun MediaPermission(host: HomeActivity, close: () -> Unit) {
    Dialog(onDismissRequest = close) {
        Column(Modifier.background(Slate, RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState())
            .padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Symbol(Glyph.Music, 30.dp)
            Text("Show Now Playing", fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text("Android requires notification access to find active players. This is a broad system permission. Liquid Home uses it for media sessions only. It does not read or save notification content.",
                fontSize = 15.sp, lineHeight = 21.sp, color = Mist)
            Text("Choose Liquid Home · Now Playing in Android settings. You can turn access off there at any time.",
                fontSize = 14.sp, lineHeight = 20.sp, color = Mist)
            Pill("Open Android settings", true) { close(); host.sessions.settings(host) }
            Pill("Not now") { close() }
        }
    }
}

@Composable
internal fun MusicPanel(home: Home) {
    val sessions = home.host.sessions
    val track = sessions.track
    var permission by remember { mutableStateOf(false) }
    if (track == null) {
        LaunchedEffect(Unit) { home.expandedPlayer = false }
        HomePane(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                GlassButton("Open music", Glyph.Music) { sessions.openPlayer(home.host) }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Not Playing", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (sessions.granted) "Choose music" else "Now Playing", color = Mist, fontSize = 14.sp)
                }
                if (sessions.granted) {
                    Pill("Open") { sessions.openPlayer(home.host) }
                } else {
                    Pill("Connect") { permission = true }
                }
            }
        }
        if (permission) MediaPermission(home.host) { permission = false }
        return
    }
    val state = track.transport
    val expanded = home.expandedPlayer
    val quiet = home.style.quiet
    val duration = if (quiet) 0 else 270
    val title = when {
        state.failed -> "Playback unavailable"
        state.stopped -> "Stopped"
        else -> track.title
    }
    val secondary = when {
        state.loading -> "Buffering…"
        state.failed || state.stopped -> track.app
        else -> track.artist
    }
    val scale by animateFloatAsState(if (state.playing) 1f else .93f,
        animationSpec = tween(duration), label = "Artwork play state")
    fun expand() { home.expandedPlayer = !home.expandedPlayer }
    // Retain velocity if the user collapses the artwork during expansion.
    val expansion = remember { RuneMotion().apply { snap(if (expanded) 1f else 0f) } }
    val motionScope = rememberCoroutineScope()
    LaunchedEffect(expanded, quiet) {
        expansion.aim(motionScope, if (expanded) 1f else 0f, .36f, immediate = quiet)
    }
    HomePane(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Keep the same artwork node while its center travels from the compact row into
            // the expanded player. Measure the title first so large text cannot overlap it.
            Layout(content = {
                Cover(track, Modifier.artworkSwipe(track, sessions, quiet)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .semantics { contentDescription = if (expanded) "Open music app" else "Expand Now Playing" }
                    .press { if (expanded) sessions.openPlayer(home.host) else expand() })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).heightIn(min = 48.dp).press {
                        sessions.openPlayer(home.host)
                    }, verticalArrangement = Arrangement.Center) {
                        Crossfade(title, animationSpec = tween(if (quiet) 0 else 165), label = "Track title") {
                            Text(it, fontSize = 19.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
                                color = Color.White, maxLines = if (expanded) 3 else 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(secondary, fontSize = 14.sp, lineHeight = 18.sp, color = Mist, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                    }
                    GlassButton(if (expanded) "Collapse player" else "Expand player",
                        if (expanded) Glyph.Collapse else Glyph.Expand) { expand() }
                }
            }, modifier = Modifier.fillMaxWidth()) { children, constraints ->
                val width = constraints.maxWidth
                val f = expansion.value.coerceIn(0f, 1f)
                val small = minOf(68.dp.roundToPx(), width / 3)
                val large = minOf(185.dp.roundToPx(), width)
                val side = (small + (large - small) * f).roundToInt()
                val start = ((small + 13.dp.roundToPx()) * (1f - f)).roundToInt()
                val art = children[0].measure(androidx.compose.ui.unit.Constraints.fixed(side, side))
                val row = children[1].measure(androidx.compose.ui.unit.Constraints.fixedWidth((width - start).coerceAtLeast(1)))
                val top = ((maxOf(row.height, small) - small) * .5f * (1f - f) + f * (row.height + 12.dp.toPx())).roundToInt()
                val rowTop = ((small - row.height).coerceAtLeast(0) * .5f * (1f - f)).roundToInt()
                layout(width, maxOf(top + side, rowTop + row.height)) {
                    row.placeRelative(start, rowTop)
                    art.placeRelative(((width - side) * .5f * f).roundToInt(), top)
                }
            }
            if (!state.stopped && !state.failed) {
                Timeline(track, quiet) { sessions.seek(track, it) }
            } else {
                Spacer(Modifier.height(8.dp))
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 55.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly) {
                TransportButton("Previous track", state.supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS),
                    skip = -1) { sessions.skip(track, false) }
                TransportButton(if (state.pause) "Pause" else "Play", state.toggleEnabled,
                    pause = state.pause) { sessions.toggle(track) }
                TransportButton("Next track", state.supports(PlaybackState.ACTION_SKIP_TO_NEXT),
                    skip = 1) { sessions.skip(track, true) }
            }
            if (expanded) {
                Text(track.app, color = Mist, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Modifier.artworkSwipe(track: Track?, sessions: Sessions, quiet: Boolean): Modifier {
    if (track == null) return this
    val next = track.transport.supports(PlaybackState.ACTION_SKIP_TO_NEXT)
    val previous = track.transport.supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS)
    if (!next && !previous) return this
    var distance by remember(track.token, track.title, next, previous) { mutableFloatStateOf(0f) }
    val offset = animateFloatAsState(if (quiet) 0f else distance,
        spring(.86f, 870f), label = "Album swipe")
    return graphicsLayer { translationX = offset.value }.pointerInput(track.token, track.title, next, previous) {
        var travel = 0f
        detectHorizontalDragGestures(
            onDragStart = { travel = 0f },
            onDragCancel = { distance = 0f },
            onDragEnd = {
                if (abs(travel) > minOf(size.width * .54f, 64.dp.toPx()) &&
                    (if (travel < 0) next else previous)) sessions.skip(track, travel < 0)
                distance = 0f
            }
        ) { event, delta ->
            event.consume()
            travel += delta
            val allowed = if (travel < 0) next else previous
            val limit = if (allowed) 24.dp.toPx() else 6.dp.toPx()
            distance = travel / (1f + abs(travel) / limit)
        }
    }
}

@Composable
private fun Cover(track: Track?, modifier: Modifier) {
    val bitmap = track?.cover?.takeUnless { track.transport.stopped || track.transport.failed || it.isRecycled }
    val shape = RoundedCornerShape(19)
    Box(modifier.clip(shape).background(Frost), Alignment.Center) {
        Crossfade(bitmap, animationSpec = tween(if (LocalStyle.current.quiet) 0 else 200), label = "Artwork") {
            if (it != null && !it.isRecycled) Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Box(Modifier.fillMaxSize(), Alignment.Center) { Symbol(Glyph.Music, 32.dp, Mist) }
        }
    }
}

@Composable
private fun Timeline(track: Track, quiet: Boolean, seek: (Long) -> Unit) {
    val state = track.transport
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val duration = state.duration
    var scrubbing by remember(track.token, track.title, duration, state.canSeek) { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, state, scrubbing, quiet) {
        if (scrubbing) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            now = SystemClock.elapsedRealtime()
            while (state.playing && state.position >= 0 && state.speed != 0f) {
                delay(if (quiet || duration <= 0) 1000 else 250)
                now = SystemClock.elapsedRealtime()
            }
        }
    }
    val elapsed = state.at(now)
    val ratio = if (duration > 0) ((elapsed ?: 0L).toFloat() / duration).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        if (state.canSeek) {
            key(track.token, track.title, duration) {
                Playhead(ratio,
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
                        contentDescription = "Playback position"
                        stateDescription = timelineLabel(elapsed)
                    },
                    { seek((duration * it.coerceIn(0f, 1f).toDouble()).roundToLong()) },
                    { scrubbing = it })
            }
        } else if (duration > 0) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { ratio }, modifier = Modifier.fillMaxWidth(), color = Color.White, trackColor = Frost
            )
            Spacer(Modifier.height(6.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(timelineLabel(elapsed), color = Mist, fontSize = 12.sp)
            Text(if (duration > 0) timelineLabel(duration) else "Duration unknown", color = Mist, fontSize = 12.sp)
        }
    }
}

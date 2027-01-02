package dev.liquiddroid.launcher

import android.app.AlarmManager
import android.graphics.Bitmap
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private data class Readings(val battery: Int?, val alarm: String?)

@Composable
private fun readings(host: HomeActivity, now: ZonedDateTime, widget: GlanceWidget): Readings {
    val result by produceState(Readings(null, null), now, widget, host.interactive) {
        if (host.interactive && widget != GlanceWidget.None) {
            value = withContext(Dispatchers.IO) {
                val charge = if (widget != GlanceWidget.Alarm) runCatching {
                    host.getSystemService(BatteryManager::class.java)
                        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
                }.getOrNull() else null
                val alarm = if (widget != GlanceWidget.Battery) runCatching {
                    host.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime?.let {
                        DateFormat.getTimeFormat(host).format(Date(it))
                    }
                }.getOrNull() else null
                Readings(charge, alarm)
            }
        }
    }
    return result
}

// Never fetch message text for this surface. Only the editor uses example data.
@Composable
private fun glanceCount(host: HomeActivity, preview: Boolean): String {
    if (preview) return "3 alerts · Example"
    if (!host.interactive) return ""
    val listener = AlertAccess.connected ?: return "Alerts off"
    val filter = remember(host.store.alertPolicy, host.apps) { host.alertFilter() }
    val count by key(filter, listener) { produceState<Int?>(null, listener, filter) {
        listener.revision.collect {
            value = withContext(Dispatchers.IO) { listener.activeCount(filter) }
        }
    } }
    return when (count) {
        null -> "Alerts off"
        0 -> "No alerts"
        1 -> "1 alert"
        else -> "$count alerts"
    }
}

@Composable
internal fun lockPhoto(home: Home, sky: Sky): Bitmap? {
    // Share the full image between the editor and its interactive preview.
    // The existing Home frame may be cropped on the portable renderer.
    val shared = LocalWallpaperFrame.current
    // Lagoon in Home is already cropped and dimmed. Reusing that frame
    // would apply the same treatment twice and lose its original framing.
    val photo = if (home.style.sky == sky && sky != Sky.Lagoon && !PortableLenses) shared?.bitmap else null
    return photo ?: rememberPhoto(sky.file)
}

internal fun lockThumbnail(sky: Sky) = when (sky) {
    Sky.Pearl -> R.drawable.lock_pearl
    Sky.Midnight -> R.drawable.lock_midnight
    else -> R.drawable.lock_lagoon
}

// Draw the selected art immediately, including the first composition
// before onSizeChanged. A new preview can share the decoded editor photo.
// While that photo loads, use the small rendition of the same original.
@Composable
internal fun LockWallpaper(sky: Sky, source: Bitmap?, frame: WallpaperFrame?) {
    val fill = Modifier.fillMaxSize()
    if (frame != null) {
        Box(fill.wallpaper(frame))
        return
    }
    val image = source?.asImageBitmap() ?: ImageBitmap.imageResource(lockThumbnail(sky))
    Image(image, null, fill, contentScale = ContentScale.Crop)
    if (sky == Sky.Lagoon) Box(fill.background(Color(0x59000000)))
}

@Composable
internal fun LockPresentation(
    home: Home, design: LockStyle, source: Bitmap?, modifier: Modifier, preview: Boolean,
    miniature: Boolean = false, close: (() -> Unit)? = null
) {
    val host = home.host
    val style = home.style.copy(sky = design.sky)
    var window by remember { mutableStateOf(IntSize.Zero) }
    val origin = remember { mutableStateOf(Offset.Zero) }
    // Keep a frame while resizing the same scene, never while switching
    // wallpapers. Changing the choice should change the next visible frame.
    val frame = key(design.sky) { rememberWallpaper(design.sky, window, source) }
    val lens = if (PortableLenses && style.needsGlass && !style.solid)
        rememberOptics(frame?.bitmap, window) else null
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(host.interactive) {
        while (host.interactive) {
            now = ZonedDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000)
        }
    }
    val readings = readings(host, now, design.widgets)
    val caption = if (design.counts) glanceCount(host, preview) else null
    val layout = modifier.background(Slate).onSizeChanged { window = it }
        .onGloballyPositioned { origin.value = it.positionInRoot() }
    CompositionLocalProvider(LocalStyle provides style, LocalWallpaperFrame provides frame,
        LocalOptics provides lens, LocalSurface provides null, LocalGlass provides null) {
        LauncherContainer(layout, wallpaper = { LockWallpaper(design.sky, source, frame) }) {
            val dark = design.ink == ClockInk.Ink
            val shade = if (dark) Color.White else Color.Black
            val strength = if (design.contrast || style.solid) .74f else if (dark) .49f else .38f
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                shade.copy(strength), shade.copy(strength * .85f), Color.Transparent, Color.Black.copy(.32f)
            ))))
            BoxWithConstraints(Modifier.fillMaxSize().then(if (miniature) Modifier else Modifier.safeDrawingPadding()),
                contentAlignment = Alignment.TopCenter) {
                // Scale the composition to its actual constraints, independently of
                // system text scaling. Interactive shortcuts always retain 48dp targets.
                val height = maxHeight
                val width = minOf(maxWidth, maxHeight * .62f, 520.dp)
                val unit = width / 384
                val compact = maxHeight < 410.dp && !miniature
                val density = LocalDensity.current
                val textScale = if (miniature) 1f else density.fontScale.coerceAtMost(1.5f)
                fun type(size: Int) = with(density) { (unit * size * textScale).toSp() }
                val locale = LocalConfiguration.current.locales[0]
                val clock = if (DateFormat.is24HourFormat(host)) "HH:mm" else "h:mm"
                val date = DateTimeFormatter.ofPattern("EEEE, MMMM d", locale)
                val ink = Color(design.ink.argb)
                val shortcutSize = if (miniature) unit * 54 else 54.dp
                val typeSize = with(density) {
                    val limit = if (design.font == ClockFont.Mono) .287f else .306f
                    (width * minOf(design.size.fraction, limit)).toSp()
                }
                val depth = design.depth && design.hasRidge && !style.solid && !design.contrast
                Column(Modifier.width(width).fillMaxHeight().padding(horizontal = unit * 12),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(height * if (compact) .015f else .04f))
                    if (!miniature) {
                        Text(if (preview) "Liquid Home preview" else "Liquid Home · Unlocked",
                            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.background(Color.Black.copy(.65f), CircleShape)
                                .padding(horizontal = 12.dp, vertical = 5.dp))
                    }
                    Spacer(Modifier.height(height * if (compact) .03f else .065f))
                    Text(now.format(date), color = ink, fontSize = type(17), fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(now.format(DateTimeFormatter.ofPattern(clock, locale)),
                        color = ink, fontFamily = when (design.font) {
                            ClockFont.Sans -> FontFamily.SansSerif
                            ClockFont.Serif -> FontFamily.Serif
                            ClockFont.Mono -> FontFamily.Monospace
                        }, fontSize = typeSize, fontWeight = FontWeight(design.weight.value),
                        letterSpacing = (-.055).em, lineHeight = typeSize * 1.08f, maxLines = 1,
                        style = TextStyle(shadow = Shadow(shade.copy(.45f), Offset.Zero, 4f),
                            fontFeatureSettings = "tnum"),
                        modifier = if (depth && window.width > 0 && window.height > 0)
                            Modifier.pearlDepth(window, origin) else Modifier)
                    if (design.widgets != GlanceWidget.None && !compact) {
                        Row(horizontalArrangement = Arrangement.spacedBy(unit * 8)) {
                            @Composable fun small(icon: Glyph, value: String) {
                                HomePane(Modifier, shape = CircleShape) {
                                    Row(Modifier.padding(horizontal = unit * 13, vertical = unit * 9),
                                        horizontalArrangement = Arrangement.spacedBy(unit * 6),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Symbol(icon, unit * 17, LocalContentColor.current)
                                        Text(value, fontSize = type(14), color = LocalContentColor.current)
                                    }
                                }
                            }
                            if (design.widgets != GlanceWidget.Alarm)
                                small(Glyph.Battery, readings.battery?.let { "$it%" } ?: "Battery —")
                            if (design.widgets != GlanceWidget.Battery)
                                small(Glyph.Alarm, readings.alarm ?: "No alarm")
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (caption != null && !compact) {
                        HomePane(Modifier.fillMaxWidth(.95f), shape = CircleShape) {
                            Text(caption, fontSize = type(15), color = LocalContentColor.current,
                                modifier = Modifier.padding(vertical = unit * 15))
                        }
                    }
                    Spacer(Modifier.height(height * .04f))
                    Row(Modifier.fillMaxWidth().padding(horizontal = unit * 12),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        @Composable fun shortcut(tool: Tool) {
                            val action: (() -> Unit)? = if (miniature) null else ({
                                if (host.interactive && host.unlocked()) host.open(tool)
                            })
                            HomePane(Modifier.size(shortcutSize).semantics { contentDescription = tool.title },
                                shape = CircleShape, onClick = action) {
                                Symbol(Glyph.valueOf(tool.name), shortcutSize * .48f, LocalContentColor.current)
                            }
                        }
                        shortcut(design.left)
                        if (close != null) Pill(if (preview) "Edit" else "Home", action = close)
                        shortcut(design.right)
                    }
                    Spacer(Modifier.height(height * .04f))
                }
            }
        }
    }
}

@Composable
internal fun FullGlance(
    home: Home, design: LockStyle, preview: Boolean,
    source: Bitmap? = lockPhoto(home, design.sky), close: () -> Unit
) {
    val move = remember { RuneMotion() }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(close)
    val quiet = home.style.quiet
    var leaving by remember { mutableStateOf(false) }
    fun settle(toHome: Boolean) {
        leaving = toHome
        move.aim(scope, if (toHome) 1f else 0f, .32f, immediate = quiet)
    }
    BackHandler { settle(true) }
    LaunchedEffect(quiet) { if (quiet) move.finish() }
    LaunchedEffect(move) {
        snapshotFlow { leaving && move.value >= .999f }.first { it }
        latest()
    }
    // No show-when-locked window and no authentication UI. Android must
    // report an unlocked, interactive foreground before Home draws or acts.
    if (!home.host.interactive) return
    LockPresentation(home, design, source, Modifier.fillMaxSize().blockBackground()
        .semantics { paneTitle = if (preview) "Lock preview" else "Home after unlock" }
        .pointerInput(quiet) {
            detectVerticalDragGestures(
                onDragStart = {
                    leaving = false
                    move.snap(move.value)
                },
                onVerticalDrag = { change, delta ->
                    change.consume()
                    move.snap((move.value - delta / (size.height * .48f)).coerceIn(0f, 1f))
                },
                onDragCancel = { settle(false) },
                onDragEnd = { settle(move.value > .32f) }
            )
        }
        .graphicsLayer {
            alpha = 1f - move.value.coerceIn(0f, 1f)
            if (!quiet) translationY = -size.height * .43f * move.value
        }, preview, close = { settle(true) })
}

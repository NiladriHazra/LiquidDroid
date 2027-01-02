package dev.liquiddroid.launcher

import android.app.AlarmManager
import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.ZonedDateTime
import java.text.SimpleDateFormat
import java.time.temporal.WeekFields
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private data class Readings(val battery: String?, val alarm: String?)

@Composable
private fun readings(host: HomeActivity, now: ZonedDateTime, widget: GlanceWidget): Readings {
    val result by produceState(Readings(null, null), now.toEpochSecond() / 60, widget, host.interactive) {
        if (host.interactive && widget != GlanceWidget.None) {
            value = withContext(Dispatchers.IO) {
                val charge = if (widget != GlanceWidget.Alarm) runCatching {
                    batteryReading(host)
                }.getOrNull() else null
                val alarm = if (widget != GlanceWidget.Battery) runCatching {
                    host.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime?.let {
                        DateFormat.getTimeFormat(host).format(Date(it))
                    } ?: "No alarm"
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

// The wallpaper, live clock and editor share one backdrop at the actual window
// size. Changing an inspector never swaps the scene for a smaller rendition.
@Composable
internal fun SceneSurface(
    home: Home, design: LockStyle, source: Bitmap?, modifier: Modifier,
    original: Boolean = false, content: @Composable BoxScope.() -> Unit
) {
    val sky = if (design.art == LockArt.Gallery) design.sky else Sky.Midnight
    val style = home.style.copy(sky = sky)
    var window by remember { mutableStateOf(IntSize.Zero) }
    val frame = key(sky, design.art, design.photo) { rememberWallpaper(sky, window, source) }
    val lens = if (PortableLenses && style.needsGlass && !style.solid)
        rememberOptics(frame?.bitmap, window) else null
    val layout = modifier.background(Slate).onSizeChanged { window = it }
    CompositionLocalProvider(LocalStyle provides style, LocalWallpaperFrame provides frame,
        LocalOptics provides lens, LocalSurface provides null, LocalGlass provides null) {
        LauncherContainer(layout, wallpaper = {
            if (original && source != null) {
                // The Android handoff is the source image without Home’s
                // contrast treatment, including the usual Lagoon tint.
                Image(source.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else LockWallpaper(sky, source, frame)
            if (!original && frame != null) {
                val top = frame.tones.darkText(.5f, .055f, .93f)
                val bottom = frame.tones.darkText(.5f, .91f, .93f)
                // The controls themselves are gallery buttons. Support
                // their white ink only at the two edges of a light image.
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color.Black.copy(if (top) .52f else .14f),
                    .15f to Color.Transparent, .74f to Color.Transparent,
                    .95f to Color.Black.copy(if (bottom) .55f else .19f)
                )))
            }
        }, content = content)
    }
}

@Composable
private fun Modifier.target(editor: LockDraft?, part: LockPart, title: String): Modifier {
    if (editor == null) return this
    val active = editor.part == part
    val ring = RoundedCornerShape(22.dp)
    val tint = if (editor.design.ink == ClockInk.Ink) Color.Black else Color.White
    return heightIn(min = 48.dp).then(if (active) Modifier.border(1.5.dp, tint.copy(.57f), ring) else Modifier)
        .semantics { contentDescription = title; selected = active }.press { editor.part = part }
}

// Limit the contrast lift to the actual type, leaving the other parts of the
// wallpaper and the underlying glass optical field unaltered.
@Composable
private fun Modifier.clockWash(design: LockStyle): Modifier {
    val frame = LocalWallpaperFrame.current
    val dark = design.ink == ClockInk.Ink
    val strong = design.contrast || LocalStyle.current.solid
    val zone = remember { mutableStateOf(Rect.Zero) }
    return onGloballyPositioned { zone.value = it.boundsInRoot() }.drawBehind {
        val area = zone.value
        val clash = if (frame == null || area.width <= 0) true else {
            val w = frame.window.width.toFloat()
            val h = frame.window.height.toFloat()
            (1..4).any { row -> (1..5).any { col ->
                frame.tones.darkText((area.left + area.width * col / 6f) / w,
                    (area.top + area.height * row / 5f) / h, .12f) != dark
            } }
        }
        val opacity = when {
            strong -> .8f
            clash -> if (dark) .55f else .59f
            else -> if (dark) .14f else .17f
        }
        val shade = (if (dark) Color.White else Color.Black).copy(opacity)
        if (size.width <= 0 || size.height <= 0) return@drawBehind
        // Feather horizontally too. A vertical wash drawn at three times
        // the label width ended abruptly behind a narrow side inspector.
        val radius = size.height
        scale(size.width * 1.14f / radius, 1f) {
            drawCircle(Brush.radialGradient(0f to shade, .62f to shade, 1f to Color.Transparent,
                center = center, radius = radius), radius)
        }
    }
}

@Composable
internal fun GlanceScene(
    home: Home, design: LockStyle, modifier: Modifier, preview: Boolean, editor: LockDraft? = null,
    bedside: Boolean = false, close: (() -> Unit)? = null
) {
    val host = home.host
    val style = home.style
    val locale = LocalConfiguration.current.locales[0]
    val frame = LocalWallpaperFrame.current
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(host.interactive) {
        while (host.interactive) {
            now = ZonedDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000)
        }
    }
    val caption = if (design.counts) glanceCount(host, preview) else null
    val clock = if (DateFormat.is24HourFormat(host)) "HH:mm" else "h:mm"
    val time = remember(now, clock, locale) {
        SimpleDateFormat(clock, locale).format(Date.from(now.toInstant()))
    }
    val date = remember(now, design.date, locale) {
        val skeleton = when (design.date) {
            LockDate.Full -> "EEEEMMMMd"
            LockDate.Short -> "EEEMMMd"
            LockDate.Numeric -> "yMd"
            LockDate.Hidden -> null
        }
        skeleton?.let {
            SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, it), locale)
                .format(Date.from(now.toInstant()))
        }
    }
    val depth = design.depth && design.hasRidge && !style.solid && !design.contrast
    val ink = Color(design.ink.argb)
    if (bedside) {
        BoxWithConstraints(modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            val wide = maxWidth > maxHeight
            val readouts = if (maxWidth < 398.dp) GlanceWidget.Battery else GlanceWidget.Both
            val dial = minOf(maxWidth * .37f, maxHeight * if (wide) .56f else .38f)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                // Measure the action row first. At 200% font scale the
                // natural height of a wide face can otherwise steal even
                // the Home action's minimum touch area in landscape.
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(Modifier.fillMaxWidth().clockWash(design),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        if (date != null) FittedLabel(date, ink, size = 22)
                        TimeNumerals(time, design.font, design.weight, ink, dial, lifted = !style.solid)
                    }
                }
                Row(Modifier.widthIn(max = 590.dp).fillMaxWidth().padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                    GlanceReadouts(host, readouts, now, null, Modifier.weight(1f, fill = false))
                    if (close != null) ReturnAction(preview, close)
                }
            }
        }
        return
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        val width = minOf(maxWidth - 20.dp, 586.dp)
        val height = maxHeight
        val group = if (editor == null && design.widgets == GlanceWidget.None) 0.dp else 56.dp
        val baseline = if (editor == null && date == null) 0.dp else 48.dp
        val lower = if (editor == null && caption != null && height >= 368.dp) 128.dp else 68.dp
        val free = (height - baseline - lower - group).coerceAtLeast(66.dp)
        val maxType = minOf(free * .78f, width * design.size.fraction)
        if (editor != null) {
            Box(Modifier.matchParentSize().clearAndSetSemantics {}.clickable {
                editor.part = if (editor.part == null) LockPart.Background else null
            })
        }
        Column(Modifier.width(width).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            val position = design.position.fraction
            Spacer(Modifier.weight(position))
            Column(Modifier.fillMaxWidth().clockWash(design), horizontalAlignment = Alignment.CenterHorizontally) {
                if (date != null || editor != null) {
                    Box(Modifier.target(editor, LockPart.Date, "Edit date").padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center) {
                        FittedLabel(date ?: "Add date", ink, size = if (width >= 440.dp) 23 else 19,
                            weight = FontWeight.SemiBold)
                    }
                }
                Box(Modifier.widthIn(min = width * .67f).target(editor, LockPart.Time, "Edit time").padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center) {
                    TimeNumerals(time, design.font, design.weight, ink, maxType,
                        Modifier.heightIn(max = free).then(if (depth && frame != null)
                            Modifier.pearlDepth(frame.window) else Modifier), lifted = !style.solid)
                }
            }
            if (design.widgets != GlanceWidget.None || editor != null) {
                GlanceReadouts(host, design.widgets, now, editor)
            }
            Spacer(Modifier.weight(1f - position))
            if (lower > 68.dp && caption != null) {
                CountChip(caption, Modifier.padding(bottom = 10.dp), null)
            }
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                @Composable fun shortcut(left: Boolean) {
                    val tool = if (left) design.left else design.right
                    val shown = if (left) design.leftVisible else design.rightVisible
                    val part = if (left) LockPart.Left else LockPart.Right
                    if (!shown && editor == null) {
                        Spacer(Modifier.size(54.dp))
                    } else {
                        val name = if (editor == null) tool.title else "Edit " + part.title.lowercase()
                        HomePane(Modifier.size(54.dp).semantics { contentDescription = name },
                            shape = CircleShape, onClick = {
                                if (editor != null) editor.part = part
                                else if (host.interactive && host.unlocked()) host.open(tool)
                            }) {
                            Symbol(if (shown) Glyph.valueOf(tool.name) else Glyph.Plus, 25.dp, LocalContentColor.current)
                        }
                    }
                }
                shortcut(true)
                Box(Modifier.weight(1f).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                    if (editor != null) CountChip(caption ?: "Alerts hidden", Modifier, editor, width < 294.dp)
                    else if (close != null) ReturnAction(preview, close)
                }
                shortcut(false)
            }
        }
    }
}

@Composable
private fun ReturnAction(preview: Boolean, close: () -> Unit) {
    val title = if (preview) "Edit" else "Home"
    if (LocalDensity.current.fontScale <= 1.35f) {
        Pill(title, action = close)
    } else {
        // The gallery button's fixed line box can truncate enlarged type.
        // Keep its 48 dp target and fit a single line on the same material.
        HomePane(Modifier.height(48.dp).widthIn(min = 84.dp, max = 124.dp)
            .semantics { contentDescription = title }, shape = CircleShape, onClick = close) {
            FittedLabel(title, LocalContentColor.current, Modifier.padding(horizontal = 12.dp), size = 17)
        }
    }
}

@Composable
private fun CountChip(text: String, modifier: Modifier, editor: LockDraft?, compact: Boolean = false) {
    val action: (() -> Unit)? = if (editor == null) null else ({ editor.part = LockPart.Alerts })
    HomePane(modifier.heightIn(min = 48.dp).semantics {
        if (editor != null) {
            contentDescription = "Edit notification privacy"
            stateDescription = text
        }
    }, shape = CircleShape, onClick = action) {
        Row(Modifier.padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Symbol(Glyph.Notifications, 16.dp, LocalContentColor.current)
            val label = if (compact) (if (editor?.design?.counts == true) "Count" else "Hidden") else text
            FittedLabel(label, LocalContentColor.current, size = 14, fitFloor = if (compact) 13.dp else 18.dp)
        }
    }
}

@Composable
private fun GlanceReadouts(
    host: HomeActivity, widget: GlanceWidget, now: ZonedDateTime, editor: LockDraft?,
    modifier: Modifier = Modifier
) {
    val device = widget == GlanceWidget.Alarm || widget == GlanceWidget.Battery || widget == GlanceWidget.Both
    val status = if (device) readings(host, now, widget) else Readings(null, null)
    // Keep the hit targets in place as the two Android queries finish.
    // Extra width at large text scales still yields to the available slot.
    val span = with(LocalDensity.current) { maxOf(114.dp, 46.dp + 15.sp.toDp() * 4f) }
    val locale = LocalConfiguration.current.locales[0]
    val week = now.get(WeekFields.of(locale).weekOfWeekBasedYear())
    Row(modifier.target(editor, LockPart.Widgets, "Edit widgets").padding(4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        @Composable fun RowScope.instrument(icon: Glyph, value: String) {
            val shortcut = when {
                editor != null -> null
                icon == Glyph.Battery -> Tool.Battery
                icon == Glyph.Alarm -> Tool.Alarm
                else -> null
            }
            val action: (() -> Unit)? = shortcut?.let {
                { if (host.interactive && host.unlocked()) host.open(it) }
            }
            val cell = Modifier.weight(1f, fill = false)
            HomePane((if (device) cell.width(span) else cell).heightIn(min = 48.dp).semantics {
                if (shortcut != null) contentDescription = shortcut.title
            }, shape = CircleShape, onClick = action) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Symbol(icon, 18.dp, LocalContentColor.current)
                    FittedLabel(value, LocalContentColor.current, size = 15, fitFloor = 14.dp)
                }
            }
        }
        when (widget) {
            GlanceWidget.None -> instrument(Glyph.Plus, "Add widgets")
            GlanceWidget.Week -> instrument(Glyph.Calendar, "Week $week")
            GlanceWidget.Progress -> instrument(Glyph.Calendar, "Day ${now.dayOfYear} of ${now.toLocalDate().lengthOfYear()}")
            else -> {
                if (widget != GlanceWidget.Alarm)
                    instrument(Glyph.Battery, status.battery ?: "Power")
                if (widget != GlanceWidget.Battery) instrument(Glyph.Alarm, status.alarm ?: "Alarms")
            }
        }
    }
}

// Fraction and velocity use the same unit, one window height. A deliberate
// reversal wins over travel, while a very short noise spike cannot dismiss.
internal fun finishGlancePull(fraction: Float, speed: Float): Boolean =
    fraction >= .035f && speed > -.9f && (fraction >= .155f || speed >= 1.15f)

@Composable
internal fun FullGlance(
    home: Home, design: LockStyle, preview: Boolean,
    source: Bitmap? = lockArtwork(home, design).bitmap, bedside: Boolean = false, close: () -> Unit
) {
    val move = remember { RuneMotion() }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(close)
    val quiet = home.style.quiet
    val enter = remember { Animatable(if (!preview || quiet) 1f else 0f) }
    var leaving by remember { mutableStateOf(false) }
    fun settle(toHome: Boolean, release: Float? = null) {
        leaving = toHome
        move.aim(scope, if (toHome) 1f else 0f, .36f, release, immediate = quiet)
    }
    BackHandler { settle(true) }
    LaunchedEffect(quiet) {
        if (quiet) {
            move.finish()
            enter.snapTo(1f)
        } else if (enter.value < 1f) enter.animateTo(1f, tween(245, easing = HomeEase))
    }
    LaunchedEffect(move) {
        snapshotFlow { leaving && move.value >= .999f }.first { it }
        latest()
    }
    // No show-when-locked window and no authentication UI. Android must
    // report an unlocked, interactive foreground before Home draws or acts.
    if (!home.host.interactive) return
    SceneSurface(home, design, source, Modifier.fillMaxSize().blockBackground()
        .semantics { paneTitle = if (preview) "Lock preview" else "Home after unlock" }
        .pointerInput(quiet) {
            val velocity = VelocityTracker()
            detectVerticalDragGestures(
                onDragStart = {
                    velocity.resetTracking()
                    leaving = false
                    move.snap(move.value)
                },
                onVerticalDrag = { change, delta ->
                    change.consume()
                    velocity.addPosition(change.uptimeMillis, change.position)
                    move.snap((move.value - delta / size.height.coerceAtLeast(1)).coerceIn(0f, 1f))
                },
                onDragCancel = { settle(false) },
                onDragEnd = {
                    val speed = (-velocity.calculateVelocity().y / size.height.coerceAtLeast(1)).coerceIn(-5f, 5f)
                    settle(finishGlancePull(move.value, speed), speed)
                }
            )
        }
        .drawBehind {
            if (!quiet && move.value > 0f) drawRect(Color.Black.copy(.24f * (1f - move.value)))
        }
        .graphicsLayer {
            // Keep one opaque clock through the entire pull. The window
            // beneath is exposed only where the finger has moved the scene.
            if (!quiet) {
                val fraction = move.value.coerceIn(0f, 1f)
                translationY = -size.height * fraction
                scaleX = 1f + .027f * (1f - enter.value)
                scaleY = scaleX
                if (fraction > 0f) {
                    val edge = (fraction * 10).coerceAtMost(1f)
                    shape = RoundedCornerShape(bottomStart = 32.dp * edge, bottomEnd = 32.dp * edge)
                    clip = true
                    shadowElevation = 14.dp.toPx() * edge
                }
            }
        }) {
        Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.zIndex(1f).heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                FittedLabel(when {
                    preview && bedside -> "Charging clock preview"
                    preview -> "Liquid Home preview"
                    else -> "Liquid Home · Unlocked"
                },
                    ink = Color.White, size = 13, weight = FontWeight.Medium,
                    modifier = Modifier.heightIn(max = 48.dp).background(Color.Black.copy(.65f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp))
            }
            GlanceScene(home, design, Modifier.fillMaxWidth().weight(1f), preview,
                bedside = bedside, close = { settle(true) })
        }
    }
}

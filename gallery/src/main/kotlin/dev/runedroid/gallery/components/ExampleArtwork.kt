package dev.runedroid.gallery.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassRecipe
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.compose.LiquidPane
import dev.runedroid.gallery.PreviewWallpaper
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol

/** Only the tile is actionable. The preview has no child focus or touch targets. */
@Composable
internal fun ExampleArtwork(example: Example) {
    val palette = LocalGlassColors.current
    val tint = when (example) {
        Example.Pickers, Example.Date, Example.DateTime, Example.Calendar, Example.Presentations -> palette.destructive
        Example.Timer, Example.Countdown -> if (palette.isDark) Color(0xFFFF9F0A) else Color(0xFFFF9500)
        Example.Messages, Example.Lists -> if (palette.isDark) Color(0xFF30D158) else Color(0xFF34C759)
        Example.Settings, Example.Type -> palette.secondaryContent
        else -> palette.accent
    }
    Box(
        Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(20.dp)).clearAndSetSemantics {}
            .background(tint.copy(alpha = if (palette.isDark) .18f else .10f)),
        contentAlignment = Alignment.Center,
    ) {
        when (example) {
            Example.Rune, Example.Mixer, Example.Materials, Example.Adaptive,
            Example.Buttons, Example.Study -> GlassArtwork(example)
            Example.Type -> Text("Aa", style = IosTypography.largeTitle, color = palette.content, fontWeight = FontWeight.Bold)
            Example.Navigation -> Row(
                Modifier.background(palette.elevatedBackground, CircleShape).padding(horizontal = 13.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(15.dp),
            ) {
                for (icon in listOf(SfSymbol.MusicNote, SfSymbol.RadioWaves, SfSymbol.Star)) {
                    SfIcon(icon, null, tint = if (icon == SfSymbol.MusicNote) tint else palette.content, size = 18.dp)
                }
            }
            Example.Settings -> SfIcon(SfSymbol.Gearshape, null, tint = tint, size = 44.dp)
            Example.About -> SfIcon(SfSymbol.InfoCircle, null, tint = tint, size = 44.dp)
            else -> ControlArtwork(example, tint)
        }
    }
}

@Composable
private fun GlassArtwork(example: Example) {
    val dark = LocalGlassColors.current.isDark
    LiquidGlassHost(Modifier.fillMaxSize(), backdrop = {
        if (example == Example.Adaptive) {
            Row(Modifier.fillMaxSize()) {
                PreviewWallpaper(false, false, Modifier.weight(1f))
                PreviewWallpaper(false, true, Modifier.weight(1f))
            }
        } else {
            PreviewWallpaper(example == Example.Rune || example == Example.Study, example == Example.Mixer || dark)
        }
    }) {
        val middle = Modifier.align(Alignment.Center)
        when (example) {
            Example.Rune -> LiquidPane(middle.size(70.dp), GlassRecipe.Clear, CircleShape) {}
            Example.Study -> {
                LiquidPane(middle.offset(x = (-30).dp).size(55.dp), GlassRecipe.RegularMedium, CircleShape) {}
                LiquidPane(middle.offset(x = 30.dp).size(55.dp), GlassRecipe.Clear, CircleShape) {}
            }
            Example.Buttons -> Row(middle, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                LiquidPane(Modifier.size(38.dp), GlassRecipe.RegularSmall, CircleShape) {
                    SfIcon("plus", null, tint = LocalGlassColors.current.content, size = 17.dp)
                }
                Box(Modifier.size(75.dp, 38.dp).background(Color(0xFF0066D8), CircleShape), Alignment.Center) {
                    SfIcon("checkmark", null, tint = Color.White, size = 18.dp)
                }
            }
            Example.Mixer -> LiquidPane(middle.size(116.dp, 49.dp), GlassRecipe.Clear, CircleShape) {
                Canvas(Modifier.size(80.dp, 30.dp)) {
                    val stride = size.width / waveform.size
                    waveform.forEachIndexed { index, height ->
                        val x = stride * (index + .5f)
                        val half = size.height * height / 2
                        drawLine(Color.White, Offset(x, center.y - half), Offset(x, center.y + half),
                            strokeWidth = stride * .55f, cap = StrokeCap.Round)
                    }
                }
            }
            Example.Materials -> {
                LiquidPane(middle.offset(x = (-17).dp, y = (-9).dp).size(82.dp, 46.dp),
                    GlassRecipe.RegularSmall, RoundedCornerShape(17.dp)) {}
                LiquidPane(middle.offset(x = 17.dp, y = 9.dp).size(82.dp, 46.dp),
                    GlassRecipe.Clear, RoundedCornerShape(17.dp)) {}
            }
            Example.Adaptive -> LiquidPane(middle.size(108.dp, 48.dp), GlassRecipe.RegularMedium, CircleShape) {}
            else -> Unit
        }
    }
}

private val waveform = floatArrayOf(.12f, .24f, .50f, .29f, .67f, .91f, .42f, .21f, .36f, .72f, .55f, .24f, .13f)

/** Fixed-size specimens avoid installing gesture detectors or animation loops in scrolling rows. */
@Composable
private fun ControlArtwork(example: Example, tint: Color) {
    val palette = LocalGlassColors.current
    val surface = palette.elevatedBackground
    val muted = palette.secondaryContent.copy(alpha = .24f)
    val dark = palette.isDark
    Canvas(Modifier.size(132.dp, 88.dp)) {
        val factor = minOf(size.width / 132, size.height / 88)
        fun bar(x: Float, y: Float, w: Float, h: Float, fill: Color, radius: Float = h / 2) {
            drawRoundRect(fill, Offset(x, y), Size(w, h), CornerRadius(radius))
        }
        withTransform({
            translate((size.width - 132 * factor) / 2, (size.height - 88 * factor) / 2)
            scale(factor, factor, Offset.Zero)
        }) {
            when (example) {
            Example.Magnifier -> {
                for (i in 0..3) bar(20f, 20f + i * 14, if (i == 3) 64f else 92f, 5f, muted)
                val center = Offset(62f, 42f)
                drawCircle(surface, 31f, center)
                drawCircle(tint, 31f, center, style = Stroke(2f))
                bar(42f, 31f, 28f, 8f, palette.content)
                bar(42f, 48f, 39f, 8f, muted)
                bar(74f, 24f, 2.5f, 21f, tint)
            }
            Example.Morphing -> {
                // A single outline with a short neck, like the two joining actions in Rune.
                val join = Path().apply {
                    moveTo(24f, 44f)
                    cubicTo(24f, 17f, 50f, 13f, 62f, 25f)
                    cubicTo(72f, 35f, 74f, 26f, 87f, 26f)
                    cubicTo(114f, 26f, 114f, 62f, 87f, 62f)
                    cubicTo(74f, 62f, 72f, 53f, 62f, 63f)
                    cubicTo(50f, 75f, 24f, 71f, 24f, 44f)
                    close()
                }
                drawPath(join, tint)
                bar(38f, 42f, 21f, 4f, Color.White)
                bar(46.5f, 33.5f, 4f, 21f, Color.White)
                bar(80f, 42f, 14f, 4f, Color.White)
            }
                Example.Controls -> {
                    bar(39f, 13f, 54f, 27f, if (dark) Color(0xFF30D158) else Color(0xFF34C759))
                    bar(63f, 15.5f, 27f, 22f, Color.White)
                    bar(16f, 58f, 100f, 5f, muted)
                    bar(16f, 58f, 57f, 5f, tint)
                    bar(58f, 53f, 30f, 19f, Color.Black.copy(alpha = .08f))
                    bar(59f, 51f, 28f, 18f, Color.White)
                }
                Example.Presentations -> {
                    bar(26f, 12f, 80f, 60f, muted, 15f)
                    bar(20f, 21f, 92f, 57f, surface, 16f)
                    bar(55f, 26f, 22f, 3f, muted)
                    bar(34f, 38f, 44f, 5f, palette.content)
                    bar(34f, 54f, 64f, 13f, palette.accent)
                }
                Example.Color -> {
                    bar(21f, 11f, 90f, 66f, surface, 15f)
                    for (row in 0..4) for (column in 0..6) {
                        val x = 33f + column * 11f
                        val y = 22f + row * 11f
                        val hue = (column * 48f + 200f) % 360f
                        val color = Color.hsv(hue, .38f + .14f * row, 1f - .08f * row)
                        bar(x - 5f, y - 5f, 10f, 10f, color, 2f)
                    }
                    drawCircle(Color.White, 6.5f, Offset(77f, 44f), style = Stroke(2f))
                }
                Example.Time, Example.Timer -> {
                    val center = Offset(66f, 44f)
                    drawCircle(surface, 33f, center)
                    if (example == Example.Timer) {
                        drawCircle(muted, 29f, center, style = Stroke(4f))
                        drawArc(tint, -90f, 230f, false, Offset(37f, 15f), Size(58f, 58f),
                            style = Stroke(4f, cap = StrokeCap.Round))
                        bar(59f, 35f, 5f, 18f, tint)
                        bar(68f, 35f, 5f, 18f, tint)
                    } else {
                        repeat(12) { i ->
                            withTransform({ rotate(i * 30f, center) }) {
                                bar(65f, 15f, 2f, 5f, muted)
                            }
                        }
                        drawLine(palette.content, center, Offset(54f, 35f), 3f, StrokeCap.Round)
                        drawLine(palette.content, center, Offset(83f, 32f), 3f, StrokeCap.Round)
                        drawLine(tint, center, Offset(66f, 65f), 1.6f, StrokeCap.Round)
                        drawCircle(tint, 2.5f, center)
                    }
                }
                Example.Wheels, Example.Countdown, Example.MonthYear -> {
                    bar(12f, 10f, 108f, 68f, surface, 15f)
                    bar(17f, 34f, 98f, 20f, tint.copy(alpha = .15f), 7f)
                    val columns = if (example == Example.Wheels) 3 else 2
                    for (col in 0 until columns) for (row in -1..1) {
                        val x = 21f + (col + .5f) * 90f / columns
                        val width = when (example) {
                            Example.MonthYear -> if (col == 0) 35f else 22f
                            Example.Countdown -> if (row == 0) 30f else 14f
                            else -> 15f
                        }
                        bar(x - width / 2, 41f + row * 19f, width, 6f,
                            if (row == 0) palette.content else muted)
                    }
                }
                Example.Pickers, Example.Date, Example.DateTime, Example.Calendar -> {
                    bar(28f, 10f, 76f, 68f, surface, 15f)
                    bar(55f, 18f, 22f, 4f, tint)
                    if (example == Example.Calendar) bar(48f, 41.5f, 36f, 13f, tint.copy(alpha = .23f))
                    for (row in 0..2) for (col in 0..4) {
                        val point = Offset(42f + 12f * col, 34f + 14f * row)
                        val selected = row == 1 && (col == 3 || example == Example.Calendar && col == 1)
                        if (selected) drawCircle(tint, 6.5f, point)
                        drawCircle(if (selected) Color.White else muted, 2f, point)
                    }
                    if (example == Example.DateTime) {
                        val center = Offset(93f, 63f)
                        drawCircle(tint, 15f, center)
                        drawLine(Color.White, center, Offset(93f, 54f), 2f, StrokeCap.Round)
                        drawLine(Color.White, center, Offset(99f, 67f), 2f, StrokeCap.Round)
                    }
                }
                Example.Messages -> {
                    bar(16f, 16f, 67f, 25f, surface)
                    for (i in 0..2) drawCircle(muted, 3f, Offset(40f + i * 9, 28.5f))
                    bar(47f, 47f, 69f, 26f, palette.accent)
                    bar(60f, 58f, 43f, 4f, Color.White.copy(alpha = .90f))
                }
                Example.Lists -> repeat(3) { i ->
                    val y = 12f + i * 23f
                    bar(18f, y, 96f, 18f, surface, 7f)
                    drawCircle(if (i == 1) tint else palette.accent, 4.5f, Offset(29f, y + 9))
                    bar(40f, y + 7, if (i == 1) 41f else 55f, 4f, muted)
                }
                Example.Editing -> {
                    bar(19f, 14f, 94f, 60f, surface, 13f)
                    bar(31f, 27f, 45f, 6f, palette.content)
                    bar(31f, 42f, 70f, 4f, muted)
                    bar(31f, 54f, 31f, 4f, muted)
                    bar(65f, 49f, 2f, 14f, tint)
                }
                Example.Indicators -> {
                    drawCircle(muted, 24f, Offset(66f, 37f), style = Stroke(6f))
                    drawArc(tint, -90f, 245f, false, Offset(42f, 13f), Size(48f, 48f),
                        style = Stroke(6f, cap = StrokeCap.Round))
                    for (i in 0..3) drawCircle(if (i == 1) tint else muted, 2.5f, Offset(51f + i * 10, 75f))
                }
                else -> Unit
            }
        }
    }
}

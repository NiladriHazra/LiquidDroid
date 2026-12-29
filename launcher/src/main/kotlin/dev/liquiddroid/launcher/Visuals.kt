package dev.liquiddroid.launcher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquiddroid.portable.RuneBackdrop
import dev.liquiddroid.portable.runeGlass

internal val Mist = Color(0xCFFFFFFF)
internal val Accent = Color(0xFFA3E9FF)
internal val Slate = Color(0xFF192A42)
internal val Frost = Color.White.copy(alpha = .12f)
internal val LocalStyle = compositionLocalOf { Preferences() }
internal val LocalSurface = compositionLocalOf<HomeSurface?> { null }
internal val LocalGlass = staticCompositionLocalOf<RuneBackdrop?> { null }

@Composable
internal fun Modifier.landscape(sky: Sky, photo: android.graphics.Bitmap?): Modifier {
    var size by remember { mutableStateOf(IntSize.Zero) }
    return onSizeChanged { size = it }.wallpaper(rememberWallpaper(sky, size, photo))
}

@Composable
internal fun Modifier.glass(shape: Shape, dark: Boolean = false): Modifier {
    val style = LocalStyle.current
    if (!(LocalSurface.current?.let(style::glassFor) ?: style.styling.full)) return background(Color(0xFF344763), shape)
    if (LocalOptics.current != null && shape == CircleShape) return crystal(.5f, if (dark) .92f else .26f)
    val tint = if (dark) Color.Black.copy(.17f + .12f * style.strength)
        else Color.White.copy(.095f + style.strength * .19f)
    return runeGlass(
        if (style.solid) null else LocalGlass.current,
        shape, tint, if (dark) Slate else Color(0xFF344763), 10.dp + (style.strength * 17).dp
    )
}

@Composable
internal fun Modifier.press(action: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (down) .93f else 1f, spring(.78f, 850f), label = "Press")
    val quiet = LocalStyle.current.quiet
    return graphicsLayer {
        scaleX = if (quiet) 1f else scale.value
        scaleY = scaleX
        alpha = if (down) .79f else 1f
    }.clickable(interactionSource = source, indication = null, role = Role.Button, onClick = action)
}

@Composable
internal fun GlassButton(label: String, icon: Glyph, action: () -> Unit) {
    Box(Modifier.size(48.dp).semantics { contentDescription = label }.press(action), Alignment.Center) {
        Box(Modifier.size(40.dp).glass(CircleShape, true), Alignment.Center) { Symbol(icon, 21.dp) }
    }
}

@Composable
internal fun Pill(title: String, primary: Boolean = false, action: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).press(action), Alignment.Center) {
        Box(
            Modifier.background(if (primary) Color.White else Frost, CircleShape)
                .border(.8.dp, Frost, CircleShape).padding(horizontal = 17.dp, vertical = 9.dp)
        ) {
            Text(title, color = if (primary) Slate else Color.White, fontWeight = FontWeight.Medium, fontSize = 15.sp)
        }
    }
}

internal enum class Glyph(val path: String) {
    Music("M9 17V6L20 3V14M9 10L20 7M9 17Q9 21 5 21Q1 21 3 18Q4 16 9 16M20 14Q20 18 16 18Q12 18 14 15Q15 13 20 13"),
    Expand("M14 4H20V10M4 14V20H10M20 4L14 10M4 20L10 14"),
    Collapse("M20 10H14V4M10 20V14H4M14 10L20 4M10 14L4 20"),
    Plus("M5 12H19M12 5V19"),
    Minus("M6 12H18"),
    Close("M6 6L18 18M18 6L6 18"),
    Search("M18 10.5A7.5 7.5 0 1 1 3 10.5A7.5 7.5 0 1 1 18 10.5M16 16L21 21"),
    Controls("M3 6H10M16 6H21M3 18H7M13 18H21M16 6A3 3 0 1 1 10 6A3 3 0 1 1 16 6M13 18A3 3 0 1 1 7 18A3 3 0 1 1 13 18"),
    Edit("M4 16L16 4Q17 3 18 4L20 6Q21 7 20 8L8 20L3 21ZM14 6L18 10"),
    Check("M4 12L10 18L20 6"),
    Left("M14 5L7 12L14 19"),
    Right("M10 5L17 12L10 19"),
    Home("M2 11L12 2L22 11M5 9V20H10V14H14V20H19V9"),
    Apps("M3 3H10V10H3ZM14 3H21V10H14ZM3 14H10V21H3ZM14 14H21V21H14Z"),
    Wifi("M2 8Q12 0 22 8M5 12Q12 6 19 12M8 16Q12 12 16 16M11.6 19H12.4"),
    Network("M4 20V17M9 20V13M14 20V8M19 20V4"),
    Bluetooth("M6 6L18 17L12 22V2L18 7L6 18"),
    Camera("M2 9Q2 7 4 7H7L9 4H15L17 7H20Q22 7 22 9V18Q22 20 20 20H4Q2 20 2 18ZM16 13A4 4 0 1 1 8 13A4 4 0 1 1 16 13"),
    Alarm("M20 13A8 8 0 1 1 4 13A8 8 0 1 1 20 13M12 8V13L15 15M3 6L6 3M18 3L21 6"),
    Battery("M2 7H19V17H2ZM22 11V13M5 10V14M8 10V14M11 10V14"),
    Display("M17 12A5 5 0 1 1 7 12A5 5 0 1 1 17 12M12 2V4M12 20V22M2 12H4M20 12H22M5 5L6 6M18 18L19 19M19 5L18 6M6 18L5 19"),
    Sound("M3 9H7L12 5V19L7 15H3ZM16 9Q19 12 16 15M19 6Q25 12 19 18"),
    Settings("M15 12A3 3 0 1 1 9 12A3 3 0 1 1 15 12M10 2H14L15 5L19 5L21 9L19 12L21 15L19 19H15L14 22H10L9 19H5L3 15L5 12L3 9L5 5H9Z"),
    Calendar("M3 5H21V21H3ZM3 10H21M8 3V7M16 3V7M8 15H9M14 15H15"),
    Airplane("M2 10L10 8V4Q12 0 14 4V8L22 10V13L14 12V17L17 19V21L12 20L7 21V19L10 17V12L2 13Z"),
    Accessibility("M14 4A2 2 0 1 1 10 4A2 2 0 1 1 14 4M3 8L12 10L21 8M12 10V14L8 22M12 14L16 22"),
    Location("M19 10Q19 15 12 22Q5 15 5 10A7 7 0 1 1 19 10M14 10A2 2 0 1 1 10 10A2 2 0 1 1 14 10"),
    Notifications("M4 17L6 14V9A6 6 0 1 1 18 9V14L20 17ZM10 20Q12 23 14 20"),
    Files("M3 6Q3 4 5 4H10L12 7H19Q21 7 21 9V18Q21 20 19 20H5Q3 20 3 18ZM3 10H21"),
    Photos("M4 3H20Q21 3 21 5V19Q21 21 19 21H5Q3 21 3 19V5Q3 3 4 3M3 17L9 11L14 16L17 13L21 17M17 8A2 2 0 1 1 13 8A2 2 0 1 1 17 8"),
    Wallpaper("M6 2H18Q20 2 20 4V20Q20 22 18 22H6Q4 22 4 20V4Q4 2 6 2M4 15L10 9L16 15L20 11M10 19H14"),
    Calculator("M5 2H19V22H5ZM8 6H16M9 11H10M14 11H15M9 15H10M14 15H15M9 19H10M14 19H15")
}

@Composable
internal fun Symbol(icon: Glyph, size: Dp = 24.dp, color: Color = Color.White) {
    val path = remember(icon) { PathParser().parsePathString(icon.path).toPath() }
    val stroke = remember { Stroke(1.85f, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    Canvas(Modifier.size(size)) {
        val factor = this.size.width / 24f
        withTransform({ scale(factor, factor, Offset.Zero) }) { drawPath(path, color, style = stroke) }
    }
}

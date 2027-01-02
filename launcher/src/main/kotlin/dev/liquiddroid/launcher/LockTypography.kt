package dev.liquiddroid.launcher

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// Use exactly the same numeral faces and weights in the editor, samples and
// full scene. Avoid mixing two typefaces within a localized run of digits.
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
@Composable
internal fun lockTypeface(face: ClockFont, weight: ClockWeight, value: String): FontFamily {
    if (value.any { it.isDigit() && it !in '0'..'9' }) return FontFamily.SansSerif
    return remember(face, weight) {
        val stroke = FontWeight(weight.value)
        val file = when (face) {
            ClockFont.Sans -> R.font.urbanist
            ClockFont.Serif -> R.font.fraunces
            ClockFont.Mono -> R.font.oxanium
            ClockFont.Narrow -> when (weight) {
                ClockWeight.Light -> R.font.barlowcondensed_light
                ClockWeight.Medium -> R.font.barlowcondensed_medium
                ClockWeight.Bold -> R.font.barlowcondensed_bold
            }
        }
        val axes = when (face) {
            ClockFont.Narrow -> FontVariation.Settings()
            ClockFont.Serif -> FontVariation.Settings(FontVariation.weight(weight.value),
                FontVariation.Setting("opsz", 104f))
            else -> FontVariation.Settings(FontVariation.weight(weight.value))
        }
        FontFamily(Font(file, weight = stroke, variationSettings = axes))
    }
}

@Composable
internal fun TimeNumerals(
    value: String, face: ClockFont, weight: ClockWeight, ink: Color, size: Dp,
    modifier: Modifier = Modifier, lifted: Boolean = false
) {
    val density = LocalDensity.current
    val maximum = with(density) { size.coerceAtLeast(18.dp).toSp() }
    val minimum = with(density) { minOf(size * .57f, 48.dp).coerceAtLeast(10.dp).toSp() }
    val tracking = when (face) {
        ClockFont.Sans -> -.029f
        ClockFont.Serif -> .004f
        ClockFont.Mono -> -.009f
        ClockFont.Narrow -> .002f
    }
    val shade = if (ink == Color(ClockInk.Ink.argb)) Color.White else Color.Black
    BasicText(value, modifier, style = TextStyle(
        fontFamily = lockTypeface(face, weight, value),
        fontWeight = FontWeight(weight.value), color = ink,
        fontFeatureSettings = "tnum,lnum", letterSpacing = tracking.em,
        lineHeight = 1.01.em,
        lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
            androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
            androidx.compose.ui.text.style.LineHeightStyle.Trim.None
        ),
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        shadow = if (!lifted) null else Shadow(shade.copy(.36f),
            Offset(0f, density.density), density.density * 4),
        textAlign = TextAlign.Center
    ), maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
        autoSize = TextAutoSize.StepBased(minimum, maximum, 1.sp))
}

@Composable
internal fun FittedLabel(
    value: String, ink: Color, modifier: Modifier = Modifier, size: Int = 16,
    weight: FontWeight = FontWeight.Medium
) {
    BasicText(value, modifier, style = TextStyle(color = ink, fontWeight = weight,
        textAlign = TextAlign.Center, platformStyle = PlatformTextStyle(includeFontPadding = false)),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minOf(11, size).sp, size.sp, .5.sp))
}

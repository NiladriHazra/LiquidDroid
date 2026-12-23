package dev.liquiddroid.starter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.*
import dev.liquiddroid.liquid.GlassAppearance
import dev.liquiddroid.liquid.GlassBackground
import dev.liquiddroid.liquid.GlassQuality
import dev.liquiddroid.liquid.LiquidDroid
import dev.liquiddroid.liquid.SurfaceStyle
import dev.liquiddroid.liquid.liquidScene
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Example() }
    }
}

@Composable
private fun Example() {
    var night by rememberSaveable { mutableStateOf(false) }
    var haptics by rememberSaveable { mutableStateOf(true) }
    var showRune by rememberSaveable { mutableStateOf(false) }
    var showPlan by rememberSaveable { mutableStateOf(false) }
    var visit by rememberSaveable { mutableStateOf<LocalDateTime?>(null) }
    var marker by rememberSaveable { mutableIntStateOf(0xFF007AFF.toInt()) }
    val appearance = if (night) GlassAppearance.Dark else GlassAppearance.Light
    BackHandler(enabled = showRune) { showRune = false }

    LiquidDroidApp(
        settings = GlassSettings(appearance = appearance, haptics = haptics),
        preserveMaterialTheme = false,
    ) {
        if (showRune) {
            // The native scene reads the same Kotlin state and owns its own background.
            val scene = remember(night) {
                liquidScene(
                    title = "Lagoon",
                    background = GlassBackground.Lagoon,
                    quality = GlassQuality.Automatic,
                    appearance = appearance,
                ) {
                    toggle(1, "Night mode", night) { night = it }
                    button(2, "Return") { showRune = false }
                    surface(3, "Clear Large", SurfaceStyle.ClearLarge) { night = !night }
                    surface(4, "Regular Large", SurfaceStyle.RegularLarge) { night = !night }
                }
            }
            LiquidDroid(scene, Modifier.fillMaxSize())
            return@LiquidDroidApp
        }

        val photo = ImageBitmap.imageResource(R.drawable.lagoon)
        LiquidGlassHost(Modifier.fillMaxSize(), backdrop = {
            Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (night) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.36f)))
        }) {
            Row(
                Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                visit?.let { time ->
                    val locale = LocalConfiguration.current.locales[0]
                    val label = remember(time, locale) {
                        time.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale))
                    }
                    LiquidButton(onClick = { showPlan = true }, modifier = Modifier.weight(1f, fill = false)) {
                        Box(Modifier.size(12.dp).background(Color(marker), CircleShape))
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                LiquidIconButton(GlassSymbol.Named("slider.horizontal.3"), "Plan a visit") { showPlan = true }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LiquidSwitch(
                    checked = night,
                    onCheckedChange = { night = it },
                    modifier = Modifier.semantics { contentDescription = "Night mode" },
                )
                LiquidButton(
                    title = if (night) "Explore by night" else "Explore by day",
                    onClick = { showRune = true },
                    modifier = Modifier.weight(1f),
                )
            }

            // Keep the sheet composed while it dismisses. Only save a visit on confirmation.
            VisitSheet(
                visible = showPlan, photo = photo, visit = visit, marker = marker,
                haptics = haptics, onHapticsChange = { haptics = it },
                onDismiss = { showPlan = false },
                onSave = { time, color ->
                    visit = time
                    marker = color
                    showPlan = false
                },
            )
        }
    }
}

@Composable
private fun VisitSheet(
    visible: Boolean,
    photo: ImageBitmap,
    visit: LocalDateTime?,
    marker: Int,
    haptics: Boolean,
    onHapticsChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSave: (LocalDateTime, Int) -> Unit,
) {
    LiquidSheet(visible = visible, onDismissRequest = onDismiss, title = "Plan a visit", fitContent = true) {
        var time by rememberSaveable { mutableStateOf(visit ?: LocalDate.now().plusDays(1).atTime(9, 0)) }
        var color by rememberSaveable { mutableIntStateOf(marker) }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Plan a visit", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                LiquidIconButton(GlassSymbol.Check, "Save visit", prominent = true) { onSave(time, color) }
            }
            VisitRow("Date") {
                LiquidDatePicker(time.toLocalDate(), { time = time.with(it) })
            }
            VisitRow("Time") {
                LiquidTimePicker(time.toLocalTime(), { time = time.with(it) })
            }
            VisitRow("Marker") {
                LiquidColorWell(
                    color = Color(color), onColorChange = { color = it.toArgb() },
                    title = "Marker color", contentDescription = "Change marker color",
                    modifier = Modifier.size(44.dp), eyedropperSource = photo,
                )
            }
            VisitRow("Haptic feedback") {
                LiquidSwitch(haptics, onHapticsChange, Modifier.semantics { contentDescription = "Haptic feedback" })
            }
        }
    }
}

@Composable
private fun VisitRow(label: String, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        control()
    }
}

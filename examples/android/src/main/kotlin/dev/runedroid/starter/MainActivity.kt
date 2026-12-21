package dev.runedroid.starter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.GlassSettings
import dev.runedroid.compose.LiquidButton
import dev.runedroid.compose.LiquidGlassHost
import dev.runedroid.compose.LiquidSwitch
import dev.runedroid.liquid.GlassAppearance
import dev.runedroid.liquid.GlassBackground
import dev.runedroid.liquid.GlassQuality
import dev.runedroid.liquid.RuneDroid
import dev.runedroid.liquid.SurfaceStyle
import dev.runedroid.liquid.liquidScene

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Example() }
    }
}

@Composable
private fun Example() {
    var night by rememberSaveable { mutableStateOf(false) }
    var showRune by rememberSaveable { mutableStateOf(false) }
    val appearance = if (night) GlassAppearance.Dark else GlassAppearance.Light
    BackHandler(enabled = showRune) { showRune = false }

    if (showRune) {
        // Optional. A complete scene can share the same Kotlin state.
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
        RuneDroid(scene, Modifier.fillMaxSize())
        return
    }

    // Replace Image with the content you already draw in Compose.
    LiquidGlassHost(Modifier.fillMaxSize(), settings = GlassSettings(appearance = appearance), backdrop = {
        Image(
            painterResource(R.drawable.lagoon),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        if (night) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.36f)))
    }) {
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
    }
}

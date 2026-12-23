package dev.runedroid.gallery

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassSettings
import dev.liquiddroid.compose.LiquidDroidApp
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.liquid.GlassAppearance

/** The standalone preview and the Samsung recorder use the same renderer and inputs. */
@Composable
internal fun ComponentStage(id: String, backdrop: Int) = key(id) {
    if (id in nativeIds) {
        FilmNative(id)
    } else {
        val photo = ImageBitmap.imageResource(backdrop)
        LiquidDroidApp(GlassSettings(GlassAppearance.Light, haptics = false)) {
            LiquidGlassHost(Modifier.fillMaxSize(), backdrop = {
                Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }) {
                if (id in pickerIds) {
                    Box(
                        Modifier.align(Alignment.Center).widthIn(max = 412.dp).fillMaxSize().padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) { FilmPickers(id) }
                } else FilmControls(id, photo)
            }
        }
    }
}

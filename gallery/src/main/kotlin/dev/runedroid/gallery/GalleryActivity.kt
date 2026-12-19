package dev.runedroid.gallery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import dev.runedroid.liquid.RuneDroid
import dev.runedroid.liquid.liquidScene

class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val scene = if (intent.getBooleanExtra("kotlin", false)) sampleScene() else null
        setContent { RuneDroid(scene, Modifier.fillMaxSize()) }
    }

    private fun sampleScene() = liquidScene("From Kotlin") {
        section(1, "Listening")
        toggle(2, "Spatial audio", true) { title = "Spatial audio $it" }
        slider(3, "Volume", 0.65f) { title = "Volume $it" }
        segments(4, "Room", listOf("Studio", "Hall", "Live"), 0) { title = "Room $it" }
        field(5, "Preset name", "Blue hour") {}
        picker(6, "Balance", listOf("Left", "Center", "Right"), 1) {}
        menu(7, "Format", listOf("Mono", "Stereo", "Surround")) {}
        alert(8, "Save preset?", "Keep these settings for next time?", "Save", "Cancel") {}
        sheet(9, "Choose a source", listOf("Microphone", "Line in", "USB")) {}
    }
}

package dev.liquiddroid.liquid

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class GalleryScenePickerTest {
    @Test fun legacyAndNullCallbacksKeepTheNativeGallery() {
        val legacy = galleryScene(GalleryExample.Materials, GlassAppearance.Light, true, {})
        val explicit = galleryScene(GalleryExample.Materials, GlassAppearance.Light, true, null) {}
        assertArrayEquals(byteArrayOf(0x52, 0x47, 1, 0, 36), legacy.packet)
        assertArrayEquals(legacy.packet, explicit.packet)
        assertFalse(legacy.listeners.containsKey(1))
        assertFalse(explicit.listeners.containsKey(1))
    }

    @Test fun hostedGalleryDecodesEveryPickerAndKeepsBackSeparate() {
        val picks = mutableListOf<GalleryPicker>()
        var backs = 0
        val scene = galleryScene(
            GalleryExample.Materials, GlassAppearance.Dark, reduceTransparency = true,
            onPicker = { picks += it },
        ) { backs++ }
        assertArrayEquals(byteArrayOf(0x52, 0x47, 1, 0, 56), scene.packet)
        val names = listOf("Color", "Date", "Time", "DateTime", "Countdown", "Wheels", "Calendar", "MonthYear", "Timer")
        names.forEach { scene.dispatch(event(1, it)) }
        assertEquals(GalleryPicker.entries.toList(), picks)
        assertEquals(0, backs)
        scene.dispatch(event(0, ""))
        assertEquals(1, backs)
        assertEquals(names.size, picks.size)
    }

    @Test fun invalidPickerNamesAndUnrelatedEventsAreIgnored() {
        val scene = galleryScene(GalleryExample.Materials, onPicker = { error("Unexpected picker") }) {
            error("Unexpected back")
        }
        assertArrayEquals(byteArrayOf(0x52, 0x47, 1, 0, 16), scene.packet)
        listOf("", "color", "Color ", "DateTime\u0000", "9", "Unknown").forEach { scene.dispatch(event(1, it)) }
        scene.dispatch(event(2, "Color"))
    }

    private fun event(id: Int, text: String): ByteArray {
        val bytes = text.encodeToByteArray()
        return ByteBuffer.allocate(8 + bytes.size).putInt(id).putInt(bytes.size).put(bytes).array()
    }
}

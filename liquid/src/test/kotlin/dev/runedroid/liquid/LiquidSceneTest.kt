package dev.runedroid.liquid

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class LiquidSceneTest {
    private fun batch(vararg events: Pair<Int, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            for ((id, value) in events) {
                val encoded = value.encodeToByteArray()
                output.writeInt(id)
                output.writeInt(encoded.size)
                output.write(encoded)
            }
        }
        return bytes.toByteArray()
    }

    @Test fun samePacketAsRustMixer() {
        val scene = liquidScene("Mixer", appearance = GlassAppearance.Light) {
            toggle(1, "Spatial audio", false) {}
            slider(2, "Volume", 0.5f) {}
            segments(3, "Channel", listOf("One", "Two", "Three"), 0) {}
        }
        val expected = checkNotNull(javaClass.getResource("/mixer.hex")).readText().trim()
        assertEquals(expected, scene.packet.joinToString("") { "%02x".format(it) })
    }

    @Test fun adaptiveSteppedAndSizedControlsMatchRust() {
        val scene = liquidScene("Tuning", appearance = GlassAppearance.Light) {
            adaptiveSlider(1, "Focus", 0.6f, listOf("Soft", "Auto", "Strong"), true) {}
            steppedSlider(2, "Level", 0.32f, 4) {}
            button(3, "Apply", ButtonSize.Small, ButtonStyle.Prominent) {}
        }
        val expected = checkNotNull(javaClass.getResource("/tuning.hex")).readText().trim()
        assertEquals(expected, scene.packet.joinToString("") { "%02x".format(it) })
    }

    @Test fun typedEventsAreOrderedAndUseUtf8ByteLengths() {
        val output = mutableListOf<Any>()
        val scene = liquidScene("試験") {
            field(1, "Name", "") { output.add(it) }
            slider(2, "Volume", 0.8f) { output.add(it) }
            toggle(3, "Mute", true) { output.add(it) }
            calendar(4, "Date", LocalDate.of(2024, 1, 1)) { output.add(it) }
            timePicker(5, "Time", LocalTime.MIDNIGHT) { output.add(it) }
            colorPicker(6, "Color", 0xffffff) { output.add(it) }
            navigationBar(7, listOf(Tab("One", GlassIcon.Glass), Tab("Two", GlassIcon.Heart)), 0) { output.add(it) }
        }
        scene.dispatch(batch(1 to "語 🌊", 2 to "0.43", 991 to "old", 3 to "false", 4 to "2024-02-29",
            5 to "17:30", 6 to "#55BBDD", 7 to "1"))
        assertEquals(listOf("語 🌊", 0.43f, false, LocalDate.of(2024, 2, 29), LocalTime.of(17, 30), 0x55bbdd, 1), output)
    }

    @Test fun rejectDuplicateIdsInvalidChoicesAndNonFiniteValues() {
        fun invalid(block: SceneBuilder.() -> Unit) = assertThrows(IllegalArgumentException::class.java) {
            liquidScene("Test", content = block)
        }
        invalid { section(1, "First"); section(1, "Second") }
        invalid { toggle(0, "No key", true) {} }
        invalid { segments(1, "Pick one", listOf("One"), 1) {} }
        invalid { picker(1, "Pick one", listOf(""), 0) {} }
        invalid { slider(1, "Invalid value", Float.NaN) {} }
        invalid { steppedSlider(1, "Step", 0f, 0) {} }
        invalid { adaptiveSlider(1, "Focus", 1f, listOf("Low", "High")) {} }
        invalid { adaptiveSlider(1, "Focus", Float.POSITIVE_INFINITY, listOf("Low", "Mid", "High")) {} }
        invalid { stepper(1, "Value", 5, 0..2) {} }
        invalid { field(1, "Name", "🫧".repeat(17_000)) {} }
        invalid { repeat(257) { section(it + 1, "Label") } }
        invalid { menu(1, "List", List(256) { "Entry" }) {} }
        invalid { navigationBar(1, listOf(Tab("Only", GlassIcon.Grid)), 0) {} }
    }

    @Test fun newListenerWithSameVisualModelStillReceivesEvents() {
        var destination = 0
        fun create(next: Int) = liquidScene("Glass", background = GlassBackground.Pearl) {
            surface(1, "Clear", SurfaceStyle.Clear) { destination = next }
            iconButton(2, "Like", GlassIcon.Heart) {}
            searchToken(3, "Water") {}
            unavailable(4, "Nothing here", "Try another filter", "Clear") {}
        }
        val before = create(1)
        val after = create(2)
        assertArrayEquals(before.packet, after.packet)
        after.dispatch(batch(1 to ""))
        assertEquals(2, destination)
    }

    @Test fun corruptEventDoesNotReachListener() {
        val scene = liquidScene("Glass") { field(1, "Name", "") { fail() } }
        val event = batch(1 to "gone")
        for (size in 1 until event.size) {
            assertThrows(IllegalStateException::class.java) { scene.dispatch(event.copyOf(size)) }
        }
        for (length in listOf(-1, Int.MIN_VALUE, Int.MAX_VALUE)) {
            java.nio.ByteBuffer.wrap(event).putInt(4, length)
            assertThrows(IllegalStateException::class.java) { scene.dispatch(event) }
        }
    }

    @Test fun signedBytesInKeysAndLengthsPreserveEventBoundaries() {
        val result = mutableListOf<String>()
        val key = 0x7f80feff
        val text = "波".repeat(128)
        val scene = liquidScene("Name") { field(key, "Name", "") { result.add(it) } }
        scene.dispatch(batch(77 to "stale", key to text, key to ""))
        assertEquals(listOf(text, ""), result)
    }
}

package dev.runedroid.liquid

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class LiquidSceneTest {
    @Test fun backdropIsImmutableAndIndependentOfControlPackets() {
        val bytes = byteArrayOf(-1, -40, -1, -32)
        val photo = GlassBackdrop.jpeg(bytes)
        bytes[3] = 0
        assertEquals(-32, photo.encoded[3].toInt())
        val base = liquidScene("Photo") { text(1, "Lagoon") }
        val scene = base.withBackdrop(photo)
        assertSame(base.packet, scene.packet)
        assertSame(base.listeners, scene.listeners)
        assertSame(scene, scene.withBackdrop(photo))
        assertNull(scene.withBackdrop(null).backdrop)
        assertThrows(IllegalArgumentException::class.java) { GlassBackdrop.jpeg(byteArrayOf()) }
        assertThrows(IllegalArgumentException::class.java) { GlassBackdrop.jpeg(ByteArray(16)) }
        assertThrows(IllegalArgumentException::class.java) { GlassBackdrop.jpeg(ByteArray(4_194_305)) }
    }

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

    @Test fun floatingSearchAndBadgedTabsShareTheBottomEdge() {
        var term = ""
        var selected = 0
        val scene = liquidScene("Places", quality = GlassQuality.Automatic, appearance = GlassAppearance.Light) {
            row(1, "Lagoon", "Coast") {}
            floatingSearch(2, "Find places", "") { term = it }
            navigationBar(3, listOf(Tab("Places", GlassIcon.Glass), Tab("Saved", GlassIcon.Heart, "3")), 0) {
                selected = it
            }
        }
        val expected = checkNotNull(javaClass.getResource("/places.hex")).readText().trim()
        assertEquals(expected, scene.packet.joinToString("") { "%02x".format(it) })
        scene.dispatch(batch(2 to "Lagoon", 3 to "1"))
        assertEquals("Lagoon", term)
        assertEquals(1, selected)
    }

    @Test fun groupedRowsKeepKeysAndDeliverSwipeAndReorderEvents() {
        val events = mutableListOf<String>()
        val scene = liquidScene("Library", appearance = GlassAppearance.Light) {
            group(4, "Presets") {
                swipeRow(1, "Blue hour", "Studio",
                    leading = SwipeAction("Use") { events.add("use") },
                    trailing = SwipeAction("Delete", destructive = true) { events.add("delete") },
                ) { events.add("open") }
                row(2, "Aurora", "Hall") { events.add("aurora") }
                toggle(3, "Sync presets", true) { events.add(it.toString()) }
            }
            text(5, "Drag a handle to change the playback order.", TextRole.Footnote)
            reorderableList(6, "Playback order", listOf(
                ReorderItem(10, "Blue hour"), ReorderItem(20, "Aurora"), ReorderItem(30, "Horizon"),
            )) { from, to -> events.add("$from to $to") }
        }
        val expected = checkNotNull(javaClass.getResource("/library.hex")).readText().trim()
        assertEquals(expected, scene.packet.joinToString("") { "%02x".format(it) })
        scene.dispatch(batch(1 to "0", 1 to "1", 1 to "2", 2 to "", 3 to "false", 6 to "0,2", 6 to "0,3"))
        assertEquals(listOf("open", "use", "delete", "aurora", "false", "0 to 2"), events)
    }

    @Test fun readingCardAndSelectionBarUseTheNativeScene() {
        var caption = ""
        val scene = liquidScene("Reading", appearance = GlassAppearance.Light) {
            magnifiedText(1, "Island notes", "Sunlight turns the shallows a vivid turquoise. Touch and hold to magnify this passage.", 2f)
            editor(2, "Caption", "Golden hour") { caption = it }
        }
        val expected = checkNotNull(javaClass.getResource("/reading.hex")).readText().trim()
        assertEquals(expected, scene.packet.joinToString("") { "%02x".format(it) })
        scene.dispatch(batch(2 to "Golden 🌅"))
        assertEquals("Golden 🌅", caption)
    }

    @Test fun toolbarActionsValidateLabelsAndKeepLogicalOrder() {
        val items = listOf(ToolbarAction("Save", GlassIcon.Heart), ToolbarAction("Zoom", GlassIcon.Magnifier))
        var selected = -1
        val scene = liquidScene("Toolbar", rightToLeft = true) {
            actionGroup(10, "Actions", items, -8f) { selected = it }
        }
        scene.dispatch(batch(10 to "1"))
        assertEquals(1, selected)
        assertThrows(IllegalArgumentException::class.java) {
            liquidScene("Toolbar") { actionGroup(10, "Actions", items.take(1)) {} }
        }
        assertThrows(IllegalArgumentException::class.java) {
            liquidScene("Toolbar") { actionGroup(10, "Actions", items, Float.NaN) {} }
        }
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
        invalid { floatingSearch(1, "Places", "") {}; floatingSearch(2, "Names", "") {} }
        invalid { stepper(1, "Value", 5, 0..2) {} }
        invalid { field(1, "Name", "🫧".repeat(17_000)) {} }
        invalid { repeat(257) { section(it + 1, "Label") } }
        invalid { menu(1, "List", List(256) { "Entry" }) {} }
        invalid { navigationBar(1, listOf(Tab("Only", GlassIcon.Grid)), 0) {} }
        invalid { group(2, "Empty") {} }
        invalid { group(1, "Settings") { group(2, "More") { section(3, "Test") } } }
        invalid { group(1, "Header") { floatingSearch(2, "Search", "") {} } }
        invalid { swipeRow(1, "Test") {} }
        invalid { magnifiedText(1, "Details", "Invalid zoom", Float.NaN) }
        invalid { editor(1, "Text", "", SelectionLabels(paste = "  ")) {} }
        invalid { reorderableList(1, "Order", listOf(ReorderItem(1, "A"), ReorderItem(1, "B"))) { _, _ -> } }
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

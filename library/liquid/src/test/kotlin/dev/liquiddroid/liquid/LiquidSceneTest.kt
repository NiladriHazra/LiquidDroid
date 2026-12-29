package dev.liquiddroid.liquid

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class LiquidSceneTest {
    @Test fun galleryLinksUseStableWireIdsAndDispatchBackToTheirOwnListener() {
        GalleryExample.entries.forEachIndexed { id, example ->
            var dismissed = 0
            val scene = galleryScene(example, GlassAppearance.Dark, reduceTransparency = true) { dismissed++ }
            assertArrayEquals(byteArrayOf(0x52, 0x47, 1, id.toByte(), 40), scene.packet)
            scene.dispatch(byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0))
            assertEquals(0, dismissed)
            scene.dispatch(ByteArray(8))
            assertEquals(1, dismissed)
        }
    }

    @Test fun materialsKeepTheirRustWireValues() {
        val scene = liquidScene("Materials", quality = GlassQuality.Full) {
            SurfaceStyle.entries.forEachIndexed { index, style ->
                surface(index + 1, style.name, style) {}
            }
        }
        val expected = checkNotNull(javaClass.getResource("/materials.hex")).readText().trim()
        assertEquals(expected, scene.packet.joinToString("") { "%02x".format(it) })
    }

    @Test fun rejectedGroupsAndSingletonsDoNotKeepRowsKeysOrCallbacks() {
        val oversize = "雪".repeat(22_000)
        val action = ToolbarAction("Favorite", GlassIcon.Heart)
        val tabs = listOf(Tab("Mixer", GlassIcon.Controls), Tab("Saved", GlassIcon.Heart))
        fun SceneBuilder.content() {
            group(1, "Tracks") { section(2, "Recently added") }
            pullToRefresh(3, "Refresh") {}
            floatingSearch(4, "Search", "") {}
            navigationAccessory(5, "Playing", GlassIcon.Heart, action) {}
            navigationBar(6, tabs, 0) {}
        }
        val actual = liquidScene("Music") {
            fun reject(block: SceneBuilder.() -> Unit) {
                assertThrows(IllegalArgumentException::class.java) { block() }
            }
            section(7, "Library")
            reject { group(1, oversize) { button(2, "Do not keep") {} } }
            reject { group(1, "Tracks") { button(2, "Play") {}; section(7, "Duplicate") } }
            reject { pullToRefresh(3, oversize) {} }
            reject { floatingSearch(4, "Search", oversize) {} }
            reject { navigationAccessory(5, oversize, GlassIcon.Heart, action) {} }
            reject { navigationBar(6, tabs + Tab(oversize, GlassIcon.List), 0) {} }
            content()
        }
        val expected = liquidScene("Music") {
            section(7, "Library")
            content()
        }
        assertArrayEquals(expected.packet, actual.packet)
        assertEquals(expected.listeners.keys, actual.listeners.keys)
    }

    @Test fun rejectedFieldsLeaveTheBuilderReadyForAShorterValue() {
        val actual = liquidScene("Options") {
            section(1, "Languages")
            assertThrows(IllegalArgumentException::class.java) {
                segments(2, "Name", listOf("First", "雪".repeat(22_000)), 0) {}
            }
            segments(2, "Name", listOf("First", "雪"), 0) {}
        }
        val expected = liquidScene("Options") {
            section(1, "Languages")
            segments(2, "Name", listOf("First", "雪"), 0) {}
        }
        assertArrayEquals(expected.packet, actual.packet)
        assertEquals(expected.listeners.keys, actual.listeners.keys)
    }

    @Test fun packetMatchesBigEndianStreamAcrossGrowthAndMixedText() {
        val strings = listOf(
            "", "0.62", "Tap\u0000twice", "Février", "صوت", "海辺", "🎧",
            "bad\ud800end", "a".repeat(245) + "🎞", "ü".repeat(32_767) + "x",
        )
        val expected = ByteArrayOutputStream()
        val actual = ScenePacket()
        DataOutputStream(expected).use { reference ->
            for ((i, value) in strings.withIndex()) {
                val field = value.encodeToByteArray()
                reference.writeInt(Int.MIN_VALUE + i)
                reference.writeByte(255 - i)
                reference.writeShort(field.size)
                reference.write(field)
                actual.writeInt(Int.MIN_VALUE + i)
                actual.writeByte(255 - i)
                actual.string(value)
            }
        }
        assertArrayEquals(expected.toByteArray(), actual.snapshot())
        assertThrows(IllegalArgumentException::class.java) { ScenePacket().string("ü".repeat(32_768)) }
    }

    @Test fun countFollowsUtf8TitleAndIncludesThe256thComponent() {
        val title = "夜の音 🌊"
        val scene = liquidScene(title) { repeat(256) { section(it + 1, "Channel $it") } }
        val encoded = title.encodeToByteArray()
        val offset = 5 + encoded.size
        assertArrayEquals(encoded, scene.packet.copyOfRange(5, offset))
        assertArrayEquals(byteArrayOf(1, 0), scene.packet.copyOfRange(offset, offset + 2))
        assertArrayEquals(byteArrayOf(0, 0), liquidScene("") {}.packet.takeLast(2).toByteArray())
        assertThrows(IllegalArgumentException::class.java) {
            liquidScene(title) { repeat(257) { section(it + 1, "Row") } }
        }
    }

    @Test fun sceneBudgetIncludesHeaderAndUtf8FieldLengths() {
        val full = "a".repeat(65_535)
        // Seven-byte header, 16 sections of ten fixed bytes plus the label.
        val remaining = 1_048_576 - 7 - 16 * 10 - 15 * full.length
        fun scene(extra: Int) = liquidScene("") {
            repeat(15) { section(it + 1, full) }
            section(16, full.take(remaining + extra))
        }
        assertEquals(1_048_576, scene(0).packet.size)
        assertThrows(IllegalArgumentException::class.java) { scene(1) }
        assertThrows(IllegalArgumentException::class.java) { liquidScene("é".repeat(32_768)) {} }
    }

    @Test fun menusAndSheetsKeepStableKeysAndDistinguishCancellation() {
        val events = mutableListOf<Int?>()
        val scene = liquidScene("Actions") {
            actionMenu(1, "Format", listOf(
                MenuEntry(10, "Mono", checked = true),
                MenuEntry(11, "Acoustics", GlassIcon.Layers, separated = true, children = listOf(
                    MenuEntry(20, "Hall", enabled = false),
                    MenuEntry(21, "Studio", checked = false),
                )),
            )) { events.add(it) }
            actionSheet(2, "Edit preset", listOf("Delete", "Rename"), message = "Blue hour", destructiveIndex = 0) {
                events.add(it)
            }
            pullToRefresh(3, "Reload presets") { events.add(99) }
        }
        val expected = checkNotNull(javaClass.getResource("/actions.hex")).readText().trim()
        assertEquals(expected, scene.packet.joinToString("") { "%02x".format(it) })
        scene.dispatch(batch(1 to "21", 2 to "", 2 to "0", 3 to ""))
        assertEquals(listOf(21, null, 0, 99), events)
    }

    @Test fun malformedActionsAreRejectedBeforeSubmission() {
        val a = MenuEntry(1, "Action")
        val b = MenuEntry(2, "Parent", children = listOf(a))
        val c = MenuEntry(3, "Deeper", children = listOf(b))
        for (bad in listOf(listOf(a, b), listOf(c), emptyList(), listOf(a.copy(title = " ")))) {
            assertThrows(IllegalArgumentException::class.java) { liquidScene("A") { actionMenu(1, "More", bad) {} } }
        }
        assertThrows(IllegalArgumentException::class.java) {
            liquidScene("A") { actionSheet(1, "Delete", listOf("Remove"), destructiveIndex = 1) {} }
        }
        assertThrows(IllegalArgumentException::class.java) {
            liquidScene("A") { pullToRefresh(1, "A") {}; pullToRefresh(2, "B") {} }
        }
    }

    @Test fun streamingMenuRecoversFromPartialWritesAndAcceptsAll255Fields() {
        val maximum = List(51) { i -> MenuEntry(if (i == 50) Int.MAX_VALUE else 90 + i, "音量 $i") }
        val expected = liquidScene("A") { actionMenu(1, "More", maximum) {} }
        val afterFailure = liquidScene("A") {
            for (invalid in listOf(maximum + MenuEntry(500, "Extra"), maximum.take(4) + maximum[1])) {
                assertThrows(IllegalArgumentException::class.java) { actionMenu(1, "More", invalid) {} }
            }
            actionMenu(1, "More", maximum) {}
        }
        assertArrayEquals(expected.packet, afterFailure.packet)
        val packet = ScenePacket()
        val reference = ScenePacket()
        for (value in (0..101) + Int.MAX_VALUE) {
            packet.numberString(value)
            reference.string(value.toString())
        }
        assertArrayEquals(reference.snapshot(), packet.snapshot())
    }

    @Test fun aRetainedBuilderCannotChangePublishedListeners() {
        lateinit var retained: SceneBuilder
        val scene = liquidScene("A") {
            retained = this
            button(1, "Open") {}
        }
        retained.button(2, "Later") { error("Unexpected callback") }
        scene.dispatch(batch(2 to ""))
        assertEquals(setOf(1), scene.listeners.keys)
        assertEquals(setOf(1, 2), retained.finish().listeners.keys)
    }

    @Test fun wheelDateUsesLocalDatesAndColorWellIsAnAction() {
        val leapDay = LocalDate.of(2024, 2, 29)
        var current = leapDay
        var calls = 0
        val scene = liquidScene("Pickers") {
            dateWheel(1, "Date", current) { current = it }
            colorWell(2, "Accent", 0x0088ff) { calls++ }
        }
        val expected = checkNotNull(javaClass.getResource("/wheel.hex")).readText().trim()
        assertEquals(expected, scene.packet.joinToString("") { "%02x".format(it) })
        scene.dispatch(batch(1 to "2025-02-28", 2 to ""))
        assertEquals(leapDay.plusYears(1), current)
        assertEquals(1, calls)
        assertThrows(IllegalArgumentException::class.java) {
            liquidScene("Date") { dateWheel(1, "Date", LocalDate.of(1899, 12, 31)) {} }
        }
    }

    @Test fun accessoryNeedsTabsAndHasAnIndependentAction() {
        var calls = 0
        val action = ToolbarAction("Favorite", GlassIcon.Heart)
        assertThrows(IllegalArgumentException::class.java) {
            liquidScene("Sounds") { navigationAccessory(40, "Blue hour", GlassIcon.Volume, action) {} }
        }
        val scene = liquidScene("Sounds", appearance = GlassAppearance.Light) {
            for (index in 1..18) row(index, "Preset $index", "Studio") {}
            navigationAccessory(40, "Blue hour", GlassIcon.Volume, action) { calls++ }
            navigationBar(41, listOf(Tab("Mixer", GlassIcon.Controls), Tab("Saved", GlassIcon.Heart)), 0) {}
        }
        val expected = checkNotNull(javaClass.getResource("/accessory.hex")).readText().trim()
        assertEquals(expected, scene.packet.joinToString("") { "%02x".format(it) })
        scene.dispatch(batch(40 to "click"))
        assertEquals(1, calls)
    }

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

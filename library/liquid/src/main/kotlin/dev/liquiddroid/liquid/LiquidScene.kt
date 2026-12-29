package dev.liquiddroid.liquid

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** A single Rune surface. Use stable positive keys for interactive elements. */
public class LiquidScene internal constructor(
    internal val packet: ByteArray,
    internal val listeners: Map<Int, (String) -> Unit>,
    internal val backdrop: GlassBackdrop? = null,
) {
    /**
     * Draw a host-provided photo behind this scene. The selected GlassBackground
     * is visible until decoding completes, on decode failure or when cleared.
     * Reuse the same GlassBackdrop across scene revisions.
     */
    public fun withBackdrop(image: GlassBackdrop?): LiquidScene =
        if (backdrop === image) this else LiquidScene(packet, listeners, image)

    // An event batch already resides in memory. Decode each UTF-8 slice in
    // place so a continuous drag doesn't allocate a buffered stream per frame.
    internal fun dispatch(data: ByteArray) {
        var offset = 0
        while (offset < data.size) {
            check(data.size - offset >= 8) { "Truncated LiquidDroid event header" }
            val key = data.intAt(offset)
            val length = data.intAt(offset + 4)
            offset += 8
            check(length in 0..(data.size - offset)) { "Invalid LiquidDroid event length" }
            val end = offset + length
            listeners[key]?.invoke(data.decodeToString(offset, end))
            offset = end
        }
    }

    private fun ByteArray.intAt(offset: Int): Int =
        (this[offset].toInt() shl 24) or
            ((this[offset + 1].toInt() and 255) shl 16) or
            ((this[offset + 2].toInt() and 255) shl 8) or
            (this[offset + 3].toInt() and 255)
}

/**
 * Immutable JPEG payload. The native cache decodes off the UI thread with a
 * 4096 px / 8 megapixel budget. Prepare once, preferably off the main thread.
 */
public class GlassBackdrop private constructor(internal val encoded: ByteArray) {
    public companion object {
        @JvmStatic
        public fun jpeg(bytes: ByteArray): GlassBackdrop {
            require(bytes.size in 4..4_194_304) { "Backdrop JPEG must fit in 4 MiB" }
            val copy = bytes.copyOf()
            require(copy[0] == 0xff.toByte() && copy[1] == 0xd8.toByte() && copy[2] == 0xff.toByte()) {
                "Expected a JPEG backdrop"
            }
            return GlassBackdrop(copy)
        }
    }
}

public enum class GlassBackground { Grouped, Pearl, Glacier, Coast, Lagoon }
/** The first three wire values are stable. Regular uses the large pane recipe. */
public enum class SurfaceStyle {
    Regular, Clear, Panel, RegularSmall, RegularMedium, RegularLarge,
    /** A floating transparent pane with the deeper edge of a large lens. */
    ClearLarge,
}
public enum class GlassIcon {
    Glass, Controls, List, Eyedropper, Layers, Moon, Sun, More, Heart, Close, Check, Search, Back, Shuffle,
    Volume, Grid, Message, Plus, Minus, Next, Edit, Reset, Button, Sheet, Dial, Type, Quiet, Mute, Magnifier,
    Soft, Auto, Strong,
}
public data class ToolbarAction(val label: String, val icon: GlassIcon)
public data class Tab(val title: String, val icon: GlassIcon, val badge: String? = null)

/** Automatic uses Rune's measured update and encode cost relative to display refresh. */
public enum class GlassQuality { Frosted, Balanced, Full, Automatic }
public enum class GlassAppearance { System, Light, Dark }
public enum class SliderStyle { Standard, Volume, Adaptive }
public enum class ButtonStyle { Regular, Prominent, Destructive }
public enum class ButtonSize { Small, Medium, Large }
public enum class TextRole { LargeTitle, Title, Title2, Title3, Headline, Body, Callout, Subheadline, Footnote, Caption, Caption2 }

public class SwipeAction(public val title: String, public val destructive: Boolean = false, public val onTrigger: () -> Unit) {
    init { require(title.isNotBlank()) }
}

/** Keys are local to the list and stay fixed when labels or positions change. */
public data class ReorderItem(val key: Int, val title: String) {
    init { require(key > 0 && title.isNotBlank()) }
}

public data class SelectionLabels(
    val selectAll: String = "Select All", val cut: String = "Cut",
    val copy: String = "Copy", val paste: String = "Paste",
)

/**
 * Creates an initial scene or a new revision. Native gesture state lives in Rust.
 * Keep the model stable during drags, e.g. remember the result in Compose.
 */
public fun liquidScene(
    title: String,
    quality: GlassQuality = GlassQuality.Balanced,
    appearance: GlassAppearance = GlassAppearance.System,
    reduceMotion: Boolean = false,
    reduceTransparency: Boolean = false,
    rightToLeft: Boolean = false,
    background: GlassBackground = GlassBackground.Grouped,
    content: SceneBuilder.() -> Unit,
): LiquidScene {
    val flags = quality.ordinal or (appearance.ordinal shl 2) or
        (if (reduceMotion) 16 else 0) or (if (reduceTransparency) 32 else 0) or
        (if (rightToLeft) 64 else 0)
    return SceneBuilder(title, flags, background).apply(content).finish()
}

public class SceneBuilder internal constructor(title: String, flags: Int, background: GlassBackground) {
    private val out = ScenePacket()
    private val countOffset: Int

    init {
        out.writeByte(2)
        out.writeByte(flags)
        out.writeByte(background.ordinal)
        out.string(title)
        countOffset = out.size
        out.writeShort(0)
    }
    private var listeners = linkedMapOf<Int, (String) -> Unit>()
    private var sharedListeners = false
    private val keys = linkedSetOf<Int>()
    private var pinned = false
    private var bottomSearch = false
    private var accessory = false
    private var refresh = false
    private var inGroup = false

    private fun item(
        id: Int, type: Int, label: String, initial: String = "", options: List<String> = emptyList(),
        listener: ((String) -> Unit)? = null,
    ) {
        require(options.size <= 255) { "A component accepts at most 255 options" }
        writeItem(id, type, label, initial, listener) {
            writeByte(options.size)
            options.forEach { string(it) }
        }
    }

    private inline fun writeItem(
        id: Int, type: Int, label: String, initial: String, noinline listener: ((String) -> Unit)?,
        writeOptions: ScenePacket.() -> Unit,
    ) {
        require(!inGroup || type !in 28..31 && type != 39 && type != 44) {
            "Place navigation, refresh, floating search and empty states outside groups"
        }
        require(keys.size < 256) { "A scene accepts at most 256 components" }
        require(label.isNotBlank()) { "Provide an accessible name" }
        require(id > 0 && keys.add(id)) { "Use a different positive key for each component" }
        val offset = out.size
        try {
            out.writeInt(id)
            out.writeByte(type)
            out.string(label)
            out.string(initial)
            out.writeOptions()
        } catch (error: IllegalArgumentException) {
            // A caller can catch a rejected field and supply a shorter value.
            out.rollback(offset)
            keys.remove(id)
            throw error
        }
        if (listener != null) {
            // A normal scene is built once. Only copy if an escaped builder is used again.
            if (sharedListeners) {
                listeners = LinkedHashMap(listeners)
                sharedListeners = false
            }
            listeners[id] = listener
        }
    }

    internal fun finish(): LiquidScene {
        require(!accessory || pinned) { "A navigation accessory needs a navigation bar" }
        // The count follows the UTF-8 title and is known only after composition.
        out.setShort(countOffset, keys.size)
        sharedListeners = true
        return LiquidScene(out.snapshot(), listeners)
    }

    public fun section(id: Int, title: String) = item(id, 1, title)
    public fun text(id: Int, text: String, role: TextRole = TextRole.Body) =
        item(id, 32, text, role.ordinal.toString())

    /** A reading card. Touch and hold to magnify text, or tap to pin a lens. */
    public fun magnifiedText(id: Int, title: String, text: String, zoom: Float = 1.8f) {
        require(text.isNotBlank() && zoom in 1.1f..4f)
        item(id, 36, title, text, listOf(zoom.toString()))
    }

    /** A single-line field with a selection toolbar. Reads the clipboard only on Paste. */
    public fun editor(id: Int, title: String, text: String, labels: SelectionLabels = SelectionLabels(), onEdit: (String) -> Unit) {
        val options = listOf(labels.selectAll, labels.cut, labels.copy, labels.paste)
        require(options.none(String::isBlank))
        item(id, 37, title, text, options, onEdit)
    }

    /** Renders a titled, inset group. Child keys still belong to the whole scene. */
    public fun group(id: Int, title: String, content: SceneBuilder.() -> Unit) {
        require(!inGroup) { "Groups cannot be nested" }
        val start = keys.size
        val offset = out.size
        var committed = false
        inGroup = true
        try {
            content()
            val count = keys.size - start
            require(count > 0) { "A group needs at least one row" }
            item(id, 35, title, count.toString())
            committed = true
        } finally {
            inGroup = false
            if (!committed) {
                // The group footer comes after its rows. Discard the whole
                // group if a row or the footer failed, including callbacks.
                out.rollback(offset)
                keys.drop(start).forEach { key ->
                    keys.remove(key)
                    listeners.remove(key)
                }
            }
        }
    }

    /** Leading and trailing actions mirror in right-to-left layouts. */
    public fun swipeRow(
        id: Int, title: String, subtitle: String = "",
        leading: SwipeAction? = null, trailing: SwipeAction? = null, onClick: () -> Unit,
    ) {
        require(leading != null || trailing != null)
        val options = listOf(leading, trailing).flatMap { listOf(it?.title.orEmpty(), if (it?.destructive == true) "1" else "0") }
        item(id, 33, title, subtitle, options) {
            when (it) {
                "0" -> onClick()
                "1" -> leading?.onTrigger?.invoke()
                "2" -> trailing?.onTrigger?.invoke()
            }
        }
    }

    /** [onMove] receives the original index and the final index after insertion. */
    public fun reorderableList(id: Int, title: String, rows: List<ReorderItem>, onMove: (Int, Int) -> Unit) {
        require(rows.size in 1..127 && rows.map { it.key }.toSet().size == rows.size)
        val options = rows.flatMap { listOf(it.key.toString(), it.title) }
        item(id, 34, title, options = options) {
            val from = it.substringBefore(',').toInt()
            val to = it.substringAfter(',').toInt()
            if (from in rows.indices && to in rows.indices && from != to) onMove(from, to)
        }
    }
    public fun button(id: Int, title: String, style: ButtonStyle = ButtonStyle.Regular, onClick: () -> Unit) =
        item(id, 2, title, style.ordinal.toString()) { onClick() }
    public fun button(id: Int, title: String, size: ButtonSize,
                      style: ButtonStyle = ButtonStyle.Regular, onClick: () -> Unit) =
        item(id, 2, title, style.ordinal.toString(), listOf(size.ordinal.toString())) { onClick() }
    public fun toggle(id: Int, title: String, checked: Boolean, onChange: (Boolean) -> Unit) =
        item(id, 3, title, checked.toString()) { onChange(it.toBooleanStrict()) }
    public fun slider(id: Int, title: String, value: Float, style: SliderStyle = SliderStyle.Standard,
                      onChange: (Float) -> Unit) {
        require(value in 0f..1f)
        item(id, 4, title, value.toString(), listOf(style.ordinal.toString())) { onChange(it.toFloat()) }
    }
    /** A normalized slider with [intervals] equal intervals and both endpoints. */
    public fun steppedSlider(id: Int, title: String, value: Float, intervals: Int, onChange: (Float) -> Unit) {
        require(value in 0f..1f && intervals in 1..1000)
        val snapped = (value * intervals).roundToInt().toFloat() / intervals
        item(id, 4, title, snapped.toString(), listOf("0", intervals.toString())) { onChange(it.toFloat()) }
    }
    /** A broad thumb, three captions in logical order and an optional three-stop response. */
    public fun adaptiveSlider(id: Int, title: String, value: Float, captions: List<String>,
                              discrete: Boolean = false, onChange: (Float) -> Unit) {
        require(value in 0f..1f && captions.size == 3 && captions.none(String::isBlank))
        val initial = if (discrete) (value * 2f).roundToInt() * 0.5f else value
        val options = listOf("2", if (discrete) "2" else "0") + captions
        item(id, 4, title, initial.toString(), options) { onChange(it.toFloat()) }
    }
    public fun segments(id: Int, title: String, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
        require(selected in labels.indices && labels.none(String::isBlank))
        item(id, 5, title, selected.toString(), labels) { onSelect(it.toInt()) }
    }
    public fun field(id: Int, title: String, text: String, search: Boolean = false, onEdit: (String) -> Unit) =
        item(id, if (search) 7 else 6, title, text, listener = onEdit)
    public fun picker(id: Int, title: String, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
        require(selected in labels.indices && labels.none(String::isBlank))
        item(id, 8, title, selected.toString(), labels) { onSelect(it.toInt()) }
    }
    public fun calendar(id: Int, title: String, date: LocalDate, onChange: (LocalDate) -> Unit) {
        require(date.year in 1..9999)
        item(id, 9, title, date.toString()) { onChange(LocalDate.parse(it)) }
    }
    /** Three linked wheels with leap-day clamping, from 1900 through 2100. */
    public fun dateWheel(id: Int, title: String, date: LocalDate, onChange: (LocalDate) -> Unit) {
        require(date.year in 1900..2100)
        item(id, 40, title, date.toString()) { onChange(LocalDate.parse(it)) }
    }
    public fun timePicker(id: Int, title: String, time: LocalTime, onChange: (LocalTime) -> Unit) =
        item(id, 10, title, time.format(DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.ROOT))) {
            onChange(LocalTime.parse(it))
        }
    public fun colorPicker(id: Int, title: String, rgb: Int, onChange: (Int) -> Unit) =
        item(id, 11, title, (rgb and 0xffffff).toString(16).padStart(6, '0')) { onChange(it.removePrefix("#").toInt(16)) }
    public fun colorWell(id: Int, title: String, rgb: Int, onClick: () -> Unit) =
        item(id, 41, title, (rgb and 0xffffff).toString(16).padStart(6, '0')) { onClick() }
    public fun progress(id: Int, title: String, value: Float, circular: Boolean = false) {
        require(value in 0f..1f)
        item(id, if (circular) 13 else 12, title, value.toString())
    }
    public fun activity(id: Int, title: String) = item(id, 14, title)
    public fun row(id: Int, title: String, subtitle: String = "", onClick: () -> Unit) =
        item(id, 15, title, subtitle) { onClick() }
    public fun stepper(id: Int, title: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
        require(value in range)
        item(id, 16, title, value.toString(), listOf(range.first.toString(), range.last.toString())) { onChange(it.toInt()) }
    }
    public fun menu(id: Int, title: String, options: List<String>, onSelect: (Int) -> Unit) {
        require(options.isNotEmpty() && options.none(String::isBlank))
        item(id, 17, title, options = options) { onSelect(it.toInt()) }
    }
    /** Anchored actions with optional checkmarks, icons and one level of submenus. */
    public fun actionMenu(
        id: Int, title: String, entries: List<MenuEntry>, backLabel: String = "Back", onSelect: (Int) -> Unit,
    ) {
        require(backLabel.isNotBlank())
        writeItem(id, 43, title, backLabel, { onSelect(it.toInt()) }) { writeMenu(entries) }
    }

    /** A short list of choices. Dismissal reports null, actions report their original zero-based index. */
    public fun actionSheet(
        id: Int, title: String, actions: List<String>, cancel: String = "Cancel",
        message: String = "", destructiveIndex: Int? = null, onResult: (Int?) -> Unit,
    ) {
        require(cancel.isNotBlank() && actions.size in 1..253 && actions.none(String::isBlank))
        require(destructiveIndex == null || destructiveIndex in actions.indices)
        item(id, 42, title, message, listOf(cancel, destructiveIndex?.toString().orEmpty()) + actions) {
            onResult(it.ifEmpty { null }?.toInt())
        }
    }

    /** Supply the host's in-flight state to suppress further gestures while refreshing. */
    public fun pullToRefresh(
        id: Int, label: String, refreshing: Boolean = false, onRefresh: () -> Unit,
    ) {
        require(!refresh) { "Use a single refresh action per scene" }
        item(id, 44, label, refreshing.toString()) { onRefresh() }
        refresh = true
    }
    public fun alert(id: Int, title: String, message: String, confirm: String, cancel: String, onResult: (Boolean) -> Unit) =
        alert(id, title, message, confirm, cancel, false, onResult)

    public fun alert(
        id: Int, title: String, message: String, confirm: String, cancel: String, destructive: Boolean,
        onResult: (Boolean) -> Unit,
    ) {
        require(confirm.isNotBlank() && cancel.isNotBlank())
        val options = if (destructive) listOf(confirm, cancel, "1") else listOf(confirm, cancel)
        item(id, 18, title, message, options) { onResult(it.toBooleanStrict()) }
    }
    public fun sheet(id: Int, title: String, actions: List<String>, onSelect: (Int) -> Unit) {
        require(actions.isNotEmpty() && actions.none(String::isBlank))
        item(id, 19, title, options = actions) { onSelect(it.toInt()) }
    }
    public fun message(id: Int, text: String, outgoing: Boolean, onOpen: () -> Unit) =
        item(id, 20, text, outgoing.toString()) { onOpen() }
    public fun badge(id: Int, title: String, value: String) = item(id, 21, title, value)
    public fun pageControl(id: Int, title: String, count: Int, selected: Int, onSelect: (Int) -> Unit) {
        require(count in 1..255 && selected in 0 until count)
        item(id, 22, title, selected.toString(), listOf(count.toString())) { onSelect(it.toInt()) }
    }
    public fun popover(id: Int, title: String, message: String) = item(id, 23, title, message)
    public fun tabRow(id: Int, title: String, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
        require(selected in labels.indices && labels.none(String::isBlank))
        item(id, 24, title, selected.toString(), labels) { onSelect(it.toInt()) }
    }

    public fun surface(id: Int, title: String, style: SurfaceStyle = SurfaceStyle.Regular, onClick: () -> Unit) =
        item(id, 25, title, style.ordinal.toString()) { onClick() }

    public fun iconButton(id: Int, title: String, icon: GlassIcon, onClick: () -> Unit) =
        item(id, 26, title, icon.ordinal.toString()) { onClick() }

    /** Animate spacing from -8 to 72 points to join and separate the glass outlines. */
    public fun actionGroup(
        id: Int, title: String, actions: List<ToolbarAction>, spacing: Float = 8f, onSelect: (Int) -> Unit,
    ) {
        require(actions.size in 2..5 && actions.none { it.label.isBlank() } && spacing in -8f..72f)
        val options = actions.flatMap { listOf(it.label, it.icon.ordinal.toString()) }
        item(id, 38, title, spacing.toString(), options) { onSelect(it.toInt()) }
    }

    public fun searchToken(id: Int, title: String, onRemove: () -> Unit) =
        item(id, 27, title) { onRemove() }

    /** Adds a trailing action which expands to a focused field. Closing clears the query. */
    public fun floatingSearch(id: Int, title: String, query: String, onEdit: (String) -> Unit) {
        require(!bottomSearch) { "Use one floating search per screen" }
        item(id, 31, title, query, listener = onEdit)
        bottomSearch = true
    }

    /** Place a persistent action above the tab bar. Scrolling down moves it inline. */
    public fun navigationAccessory(
        id: Int, title: String, icon: GlassIcon, action: ToolbarAction,
        expandLabel: String = "Expand tabs", onClick: () -> Unit,
    ) {
        require(!accessory && action.label.isNotBlank() && expandLabel.isNotBlank())
        val options = listOf(icon.ordinal.toString(), action.label, action.icon.ordinal.toString(), expandLabel)
        item(id, 39, title, options = options) { onClick() }
        accessory = true
    }
    public fun navigationBar(id: Int, tabs: List<Tab>, selected: Int, onChange: (Int) -> Unit) {
        require(!pinned && tabs.size in 2..5 && selected in tabs.indices && tabs.none { it.title.isBlank() })
        val badged = tabs.any { !it.badge.isNullOrBlank() }
        val entries = buildList {
            tabs.forEach { tab ->
                add(tab.title)
                add(tab.icon.ordinal.toString())
                if (badged) add(tab.badge.orEmpty())
            }
        }
        item(id, if (badged) 30 else 28, "Navigation", selected.toString(), entries) { onChange(it.toInt()) }
        pinned = true
    }

    public fun unavailable(id: Int, title: String, description: String, action: String, onClick: () -> Unit) =
        item(id, 29, title, description, listOf(action)) { onClick() }
}

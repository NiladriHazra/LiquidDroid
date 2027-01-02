package dev.liquiddroid.launcher

// Velocity is in dp per second. A deliberate reversal wins over distance already covered.
internal fun keepControlsOpen(progress: Float, velocity: Float, startedOpen: Boolean): Boolean {
    val speed = velocity.takeIf { it.isFinite() } ?: 0f
    return when {
        speed <= -840f -> false
        speed >= 840f -> true
        else -> progress >= if (startedOpen) .70f else .30f
    }
}

internal fun pageEdge(x: Float, width: Int, rtl: Boolean): Int {
    if (width <= 0 || !x.isFinite()) return 0
    val edge = when {
        x < width * .065f -> -1
        x > width * .935f -> 1
        else -> 0
    }
    return if (rtl) -edge else edge
}

internal val dockSlots = -4..-1
internal fun pageStart(page: Int) = if (page == 0) 0 else 16 + (page - 1) * 24
internal fun pageOf(slot: Int) = if (slot < 16) 0 else 1 + (slot - 16) / 24

// Includes only the dock for a minimal text page and a new blank edit page.
internal fun Layout.pageIcons(page: Int, includeGrid: Boolean): Set<String> = buildSet {
    dockSlots.mapNotNullTo(this, cells::get)
    if (includeGrid && page in 0 until pageCount) {
        (pageStart(page) until pageStart(page + 1)).mapNotNullTo(this, cells::get)
    }
}

// Warm in both directions after settling. Prioritize the next page, stop at
// App Library and never walk every installed app or request an empty slot.
internal fun Layout.neighborIcons(page: Int): List<String> {
    if (page !in 0 until pageCount) return emptyList()
    return listOf(page + 1, page - 1).filter { it in 0 until pageCount }.flatMap { neighbor ->
        (pageStart(neighbor) until pageStart(neighbor + 1)).mapNotNull(cells::get)
    }
}

/** Sparse positions let users leave space, including on earlier pages. Negative positions are the dock. */
internal data class Layout(
    val cells: Map<Int, String>,
    // The first app anchors a folder. Its slot can move without rewriting any members.
    val folders: Map<String, List<String>> = emptyMap()
) {
    val pageCount get() = pageOf(cells.keys.maxOrNull() ?: 0) + 1
    fun slotOf(id: String) = cells.entries.firstOrNull { it.value == id }?.key
    fun vacantHome() = (0..cells.size).first { it !in cells }
    fun vacantDock() = dockSlots.firstOrNull { it !in cells }

    fun move(id: String, slot: Int): Layout {
        val origin = slotOf(id)
        if (slot == origin) return this
        val result = cells.toMutableMap()
        if (origin != null) result.remove(origin)
        val other = result.put(slot, id)
        if (other != null) result[origin ?: vacantHome()] = other
        return copy(cells = result, folders = withoutChild(id))
    }

    private fun withoutChild(id: String): Map<String, List<String>> {
        val parent = folders.entries.firstOrNull { id in it.value } ?: return folders
        val rest = parent.value - id
        return if (rest.isEmpty()) folders - parent.key else folders + (parent.key to rest)
    }

    fun group(id: String, slot: Int): Layout {
        val anchor = cells[slot] ?: return this
        val members = folders[anchor].orEmpty()
        if (id == anchor || id in folders || id in members || members.size >= 3) return this
        return Layout(cells.filterValues { it != id }, withoutChild(id) + (anchor to members + id))
    }

    fun split(anchor: String): Layout {
        val members = folders[anchor] ?: return this
        var result = copy(folders = folders - anchor)
        for (member in members) result = result.move(member, result.vacantHome())
        return result
    }

    fun unpin(id: String): Layout {
        val slot = slotOf(id)
        val rest = folders[id]
        if (slot == null || rest == null) return Layout(cells.filterValues { it != id }, withoutChild(id))
        val promoted = rest.first()
        val next = if (rest.size == 1) folders - id else (folders - id) + (promoted to rest.drop(1))
        return Layout(cells + (slot to promoted), next)
    }

    // Flattened Android component names cannot contain tabs or newlines.
    // Existing single-app records keep their original representation.
    fun encode() = cells.entries.joinToString("\n") { (slot, id) ->
        "$slot:" + (listOf(id) + folders[id].orEmpty()).joinToString("\t")
    }

    companion object {
        fun restore(encoded: String): Layout {
            val ids = mutableSetOf<String>()
            val positions = mutableMapOf<Int, String>()
            val groups = mutableMapOf<String, List<String>>()
            encoded.lineSequence().forEach { line ->
                val slot = line.substringBefore(':').toIntOrNull() ?: return@forEach
                val row = line.substringAfter(':', "").split('\t', limit = 5)
                val id = row.first()
                if (slot in -4..100_000 && id.isNotBlank() && slot !in positions && ids.add(id)) {
                    positions[slot] = id
                    if (row.size in 2..4) groups[id] = row.drop(1)
                }
            }
            // A valid pin takes precedence over a stale or malformed folder member.
            return Layout(positions, groups.mapValues { (_, members) ->
                members.filter { it.isNotBlank() && ids.add(it) }
            }.filterValues { it.isNotEmpty() })
        }

        fun initial(ids: List<String>, favorites: List<String>): Layout {
            val dock = favorites.distinct().filter { it in ids }.take(4)
            val rest = ids.distinct().filterNot { it in dock }
            return Layout(dockSlots.zip(dock).toMap() + rest.indices.zip(rest).toMap())
        }
    }
}

internal enum class Finish(val label: String) {
    Clear("Clear"), ColorGlass("Color glass"), Tinted("Tinted"), Original("Original color")
}
internal enum class DockShape(val label: String, val corner: Float) {
    Tray("Tray", .37f), Capsule("Capsule", .5f), Floating("Floating", 0f)
}
internal enum class ControlLayout(val label: String, val columns: Int) {
    Tiles("Tiles", 3), Compact("Compact", 4)
}
internal enum class GlassTheme(val label: String, val accent: Long, val transmission: Float) {
    Crystal("Crystal", 0xffe5f6ff, 0f),
    Ocean("Ocean", 0xff7deaff, .23f),
    Iris("Iris", 0xffdeb0ff, .26f),
    Ember("Ember", 0xffffc181, .23f)
}
internal enum class Sky(val file: String = "lagoon.jpg") {
    Pearl("rune_pearl_light.png"), Midnight("rune_pearl_dark.png"), Lagoon, Dusk, Alpine, Ink
}

internal enum class Tool(val title: String) {
    Network("Internet"), Bluetooth("Bluetooth"), Camera("Camera"), Alarm("Alarms"),
    Battery("Battery"), Display("Display"), Sound("Volume"), Settings("Settings"),
    Calendar("Calendar"), Airplane("Airplane mode"), Accessibility("Accessibility"),
    Location("Location"), Notifications("Notifications"), Calculator("Calculator"),
    Home("Home apps"), Wifi("Wi-Fi"), Files("Files"), Photos("Photos"), Wallpaper("Wallpaper")
}

internal val defaultTools = Tool.entries.take(8) + Tool.Notifications

internal fun <T> List<T>.reorder(from: Int, to: Int): List<T> =
    if (from !in indices || to !in indices || from == to) this
    else toMutableList().apply { add(to, removeAt(from)) }

internal data class Preferences(
    val styling: Styling = Styling(),
    val finish: Finish = Finish.ColorGlass,
    val sky: Sky = Sky.Pearl,
    val iconPack: String? = null,
    val strength: Float = .55f,
    val large: Boolean = false,
    val labels: Boolean = true,
    val solid: Boolean = false,
    val quiet: Boolean = false,
    val widgets: Boolean = true,
    val tools: List<Tool> = defaultTools,
    val theme: GlassTheme = GlassTheme.Crystal,
    val symbolTint: Int? = null,
    val dock: DockShape = DockShape.Tray,
    val controls: ControlLayout = ControlLayout.Tiles,
    val showPlayer: Boolean = true,
    val minimal: Boolean = false,
    val pageDots: Boolean = false,
    val face: ClockFace = ClockFace.Classic,
    val surfaces: Set<HomeSurface> = emptySet()
) {
    // Tint affects the glyph only. Interpret alpha as the strength of the
    // ink on white, so an opacity slider can never make an icon disappear.
    val symbolInk: Long get() {
        val tint = symbolTint ?: return theme.accent
        val opacity = tint ushr 24
        fun channel(shift: Int): Long {
            val source = (tint ushr shift) and 255
            return (255L - ((255 - source) * opacity + 127) / 255) shl shift
        }
        return 0xff000000L or channel(16) or channel(8) or channel(0)
    }
    val needsGlass get() = styling.hasGlass || surfaces.isNotEmpty()
    fun glassFor(surface: HomeSurface) = styling.full || surface in surfaces
}

internal enum class ClockFace { Classic, Depth, Digital }
internal enum class HomeSurface(val label: String) { Dock("Dock"), Library("App Library"), Controls("Control Center") }

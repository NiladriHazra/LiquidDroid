package dev.liquiddroid.launcher

internal enum class ClockFont { Sans, Serif, Mono, Narrow }
internal enum class ClockSize(val fraction: Float) { Small(.225f), Medium(.282f), Large(.365f) }
internal enum class ClockWeight(val value: Int) { Light(300), Medium(500), Bold(700) }
internal enum class ClockInk(val argb: Long) {
    Snow(0xfffafcff), Mint(0xffadf6ed), Gold(0xffffdfa1), Rose(0xffffc8da),
    Sky(0xffb3ddff), Lilac(0xffe0ceff), Ink(0xff13142a)
}
internal enum class GlanceWidget { None, Battery, Alarm, Both, Week, Progress }
internal enum class LockDate { Full, Short, Numeric, Hidden }
internal enum class ClockPosition(val fraction: Float) { High(.09f), Middle(.5f), Low(.9f) }
internal enum class LockArt { Gallery, Tide, Silk, Orbit, Photo }

// Store a random local filename, never a provider URI, path or picker metadata.
internal fun validPhotoId(value: String?) = value?.length == 32 && value.all { it in 'a'..'f' || it in '0'..'9' }

/** A Home presentation after Android unlocks, never a keyguard policy. */
internal data class LockStyle(
    val sky: Sky = Sky.Midnight,
    val font: ClockFont = ClockFont.Sans,
    val size: ClockSize = ClockSize.Large,
    val weight: ClockWeight = ClockWeight.Medium,
    val ink: ClockInk = ClockInk.Snow,
    val contrast: Boolean = false,
    val depth: Boolean = true,
    val widgets: GlanceWidget = GlanceWidget.Both,
    val left: Tool = Tool.Alarm,
    val right: Tool = Tool.Camera,
    val counts: Boolean = false,
    val afterUnlock: Boolean = false,
    val date: LockDate = LockDate.Full,
    val position: ClockPosition = ClockPosition.High,
    val art: LockArt = LockArt.Gallery,
    val photo: String? = null,
    val leftVisible: Boolean = true,
    val rightVisible: Boolean = true,
    val bedside: Boolean = false
) {
    val hasRidge get() = art == LockArt.Gallery && (sky == Sky.Pearl || sky == Sky.Midnight)
    val title get() = if (art == LockArt.Gallery) sky.name else art.name

    fun encode() = listOf("v2", sky, font, size, weight, ink, contrast, depth, widgets,
        left, right, counts, afterUnlock, date, position, art,
        photo?.takeIf { art == LockArt.Photo && validPhotoId(it) }.orEmpty(),
        leftVisible, rightVisible, bedside).joinToString("|")

    fun selectWallpaper(choice: Sky) = copy(sky = choice, art = LockArt.Gallery, photo = null)

    fun assign(leftSide: Boolean, tool: Tool?): LockStyle {
        if (tool == null) return if (leftSide) copy(leftVisible = false) else copy(rightVisible = false)
        require(tool in shortcuts)
        // Choosing the other side's shortcut exchanges the two slots.
        return if (leftSide) copy(left = tool, right = if (right == tool) left else right, leftVisible = true)
        else copy(right = tool, left = if (left == tool) right else left, rightVisible = true)
    }

    companion object {
        val wallpapers = listOf(Sky.Pearl, Sky.Midnight, Sky.Lagoon)
        val shortcuts = listOf(Tool.Camera, Tool.Alarm, Tool.Calculator, Tool.Calendar,
            Tool.Photos, Tool.Files, Tool.Sound, Tool.Battery, Tool.Settings)

        fun restore(serialized: String?): LockStyle {
            val fields = serialized?.takeIf { it.length <= 256 }?.split('|') ?: return LockStyle()
            val legacy = fields.size == 13 && fields[0] == "v1"
            if (!legacy && (fields.size != 20 || fields[0] != "v2")) return LockStyle()
            fun <T : Enum<T>> pick(index: Int, choices: List<T>, fallback: T) =
                choices.find { it.name == fields.getOrNull(index) } ?: fallback
            val picture = pick(15, LockArt.entries, LockArt.Gallery)
            val photo = fields.getOrNull(16)?.takeIf { picture == LockArt.Photo && validPhotoId(it) }
            val left = pick(9, shortcuts, Tool.Alarm)
            val right = pick(10, shortcuts, Tool.Camera)
            return LockStyle(
                pick(1, wallpapers, Sky.Midnight), pick(2, ClockFont.entries, ClockFont.Sans),
                pick(3, ClockSize.entries, ClockSize.Large), pick(4, ClockWeight.entries, ClockWeight.Medium),
                pick(5, ClockInk.entries, ClockInk.Snow), fields[6] == "true", fields[7] == "true",
                pick(8, GlanceWidget.entries, GlanceWidget.Both), left,
                if (right != left) right else if (left == Tool.Camera) Tool.Alarm else Tool.Camera,
                fields[11] == "true", fields[12] == "true",
                pick(13, LockDate.entries, LockDate.Full), pick(14, ClockPosition.entries, ClockPosition.High),
                if (picture == LockArt.Photo && photo == null) LockArt.Gallery else picture, photo,
                legacy || fields[17] == "true", legacy || fields[18] == "true", !legacy && fields[19] == "true"
            )
        }
    }
}

// Presets only affect the composition. Preserve privacy, when Home appears,
// the user's shortcuts, widgets and high-contrast preference.
internal enum class LockLook {
    Midnight, Tide, Silk, Orbit, Pearl, Lagoon;

    fun applyTo(value: LockStyle) = with(value.copy(photo = null, depth = true, size = ClockSize.Large)) {
        when (this@LockLook) {
            Midnight -> selectWallpaper(Sky.Midnight).copy(font = ClockFont.Sans, weight = ClockWeight.Medium,
                ink = ClockInk.Snow, date = LockDate.Full, position = ClockPosition.High)
            Tide -> copy(art = LockArt.Tide, font = ClockFont.Narrow, weight = ClockWeight.Bold,
                ink = ClockInk.Mint, date = LockDate.Short, position = ClockPosition.High)
            Silk -> copy(art = LockArt.Silk, font = ClockFont.Serif, weight = ClockWeight.Medium,
                ink = ClockInk.Ink, date = LockDate.Full, position = ClockPosition.Middle)
            Orbit -> copy(art = LockArt.Orbit, font = ClockFont.Mono, weight = ClockWeight.Light,
                ink = ClockInk.Gold, date = LockDate.Numeric, position = ClockPosition.Low)
            Pearl -> selectWallpaper(Sky.Pearl).copy(font = ClockFont.Serif, weight = ClockWeight.Bold,
                ink = ClockInk.Ink, date = LockDate.Short, position = ClockPosition.High)
            Lagoon -> selectWallpaper(Sky.Lagoon).copy(font = ClockFont.Sans, weight = ClockWeight.Bold,
                ink = ClockInk.Snow, date = LockDate.Full, position = ClockPosition.Middle)
        }
    }
}

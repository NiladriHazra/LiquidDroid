package dev.liquiddroid.launcher

internal enum class ClockFont { Sans, Serif, Mono }
internal enum class ClockSize(val fraction: Float) { Small(.21f), Medium(.256f), Large(.305f) }
internal enum class ClockWeight(val value: Int) { Light(300), Medium(500), Bold(700) }
internal enum class ClockInk(val argb: Long) {
    Snow(0xfffafcff), Mint(0xffadf6ed), Gold(0xffffdfa1), Ink(0xff191523)
}
internal enum class GlanceWidget { None, Battery, Alarm, Both }

/** This is a Home presentation after Android unlocks, never a keyguard policy. */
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
    val afterUnlock: Boolean = false
) {
    val hasRidge get() = sky == Sky.Pearl || sky == Sky.Midnight

    fun encode() = listOf("v1", sky, font, size, weight, ink, contrast, depth, widgets,
        left, right, counts, afterUnlock).joinToString("|")

    companion object {
        val wallpapers = listOf(Sky.Pearl, Sky.Midnight, Sky.Lagoon)
        val leading = listOf(Tool.Alarm, Tool.Calendar, Tool.Calculator)
        val trailing = listOf(Tool.Camera, Tool.Photos, Tool.Files)

        fun restore(serialized: String?): LockStyle {
            val fields = serialized?.takeIf { it.length <= 256 }?.split('|') ?: return LockStyle()
            if (fields.size != 13 || fields.first() != "v1") return LockStyle()
            fun <T : Enum<T>> pick(index: Int, choices: List<T>, fallback: T) =
                choices.find { it.name == fields[index] } ?: fallback
            return LockStyle(
                pick(1, wallpapers, Sky.Midnight), pick(2, ClockFont.entries, ClockFont.Sans),
                pick(3, ClockSize.entries, ClockSize.Large), pick(4, ClockWeight.entries, ClockWeight.Medium),
                pick(5, ClockInk.entries, ClockInk.Snow), fields[6] == "true", fields[7] == "true",
                pick(8, GlanceWidget.entries, GlanceWidget.Both), pick(9, leading, Tool.Alarm),
                pick(10, trailing, Tool.Camera), fields[11] == "true", fields[12] == "true"
            )
        }
    }
}

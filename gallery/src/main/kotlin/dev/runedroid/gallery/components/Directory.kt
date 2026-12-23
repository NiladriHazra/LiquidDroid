package dev.runedroid.gallery.components

import dev.runedroid.gallery.Page
import dev.liquiddroid.liquid.GalleryExample

/** One index for Browse, search, the tablet sidebar and the two renderer shortcuts. */
internal enum class Example(
    val page: Page?,
    val keywords: String,
    val title: String = requireNotNull(page).label,
    val detail: String = requireNotNull(page).detail,
    val demo: GalleryExample? = null,
) {
    Rune(null, "rust native liquid glass wgpu clear large wallpaper lens pearl coast glacier lagoon",
        "Rune gallery", "Explore the native GPU renderer", GalleryExample.Materials),
    Mixer(null, "rune native audio playback equalizer volume", "Kotlin mixer", "Edit a scene with live sound controls"),
    Materials(Page.Glass, "liquid glass blur background photo capsule prominent translucent surface refraction small medium large"),
    Controls(Page.Controls, "toggle track thumb volume balance spatial audio segmented control button head tracking fade preview"),
    Presentations(Page.Presentations, "bottom sheet dialog action sheet modal overlay submenu context menu recording quality"),
    Pickers(Page.Pickers, "overview start appointment form"),
    Adaptive(Page.Adaptive, "tint contrast drag lens adaptive colors"),
    Navigation(Page.Navigation, "navigation bar tab bar tabbar toolbar buttons"),
    Lists(Page.Lists, "table row disclosure delete drag drop pull to refresh grid"),
    Messages(Page.Messages, "message bubble chat reply pin conversation send"),
    Type(Page.Type, "text font weight dynamic type"),
    Editing(Page.Editing, "keyboard text field textfield cursor notes magnifier cut copy paste"),
    Indicators(Page.Indicators, "loading spinner download page control album carousel pager"),
    Buttons(null, "rune native styles sizes plain prominent destructive icon",
        "Buttons", "Try button styles and sizes", GalleryExample.Buttons),
    Magnifier(null, "rune native zoom loupe magnify text edit selection",
        "Magnifier", "Enlarge text under your finger", GalleryExample.Magnifier),
    Morphing(null, "rune native toolbar animation separate merge",
        "Morphing", "Split and rejoin glass actions", GalleryExample.Morphing),
    Study(null, "rune native photo lens texture light refraction clear regular",
        "Glass study", "Compare lenses on a photo", GalleryExample.GlassStudy),
    Settings(Page.Settings, "theme transparency diffusion dark mode light mode refraction hdr fps frame rate performance haptic feedback vibration"),
    About(Page.About, "liquiddroid information build version github repository source code license licence apache notices"),
    // Each focused picker is also a direct Search and sidebar destination.
    Color(Page.Color, "color picker colour picker colour well hue saturation opacity hex rgb eyedropper"),
    Date(Page.Date, "datepicker calendar day month year"),
    Time(Page.Time, "timepicker clock compact wheel am pm"),
    DateTime(Page.DateTime, "date and time picker datetimepicker datepicker timepicker combined"),
    MonthYear(Page.MonthYear, "month and year picker monthyear date"),
    Calendar(Page.Calendar, "calendar picker range dates multi select"),
    Timer(Page.Timer, "clock hour minute second duration"),
    Countdown(Page.Countdown, "countdown picker clock count down"),
    Wheels(Page.Wheels, "wheel picker drum scroll snap hour minute second"),
    ;

    fun open(go: (Page) -> Unit, launch: (Example) -> Unit) {
        if (page == null) launch(this) else go(page)
    }

    companion object {
        fun submitted(query: String, results: List<Example>): Example? =
            results.singleOrNull() ?: results.firstOrNull { it.title.equals(query.trim(), ignoreCase = true) }

        private val space = Regex("[^\\p{L}\\p{N}]+")
        fun matching(query: String, titlesOnly: Boolean = false): List<Example> {
            if (query.isBlank()) return entries
            val terms = query.trim().split(space).filter(String::isNotEmpty)
            if (terms.isEmpty()) return emptyList()
            val words = if (!titlesOnly && terms.size > 2 && terms[0].equals("liquid", true) &&
                terms[1].equals("glass", true)) terms.drop(2) else terms
            val phrase = words.joinToString(" ")
            return entries.filter { entry ->
                val text = if (titlesOnly) entry.title else "${entry.title} ${entry.detail} ${entry.keywords}"
                words.all { text.contains(it, ignoreCase = true) }
            }.sortedBy { entry ->
                val title = space.replace(entry.title, " ")
                when {
                    title.equals(phrase, ignoreCase = true) -> 0
                    title.startsWith(phrase, ignoreCase = true) -> 1
                    title.contains(phrase, ignoreCase = true) -> 2
                    else -> 3
                }
            }
        }
    }
}

/** Browse is grouped by use. Query ranking and the tablet sidebar stay independent. */
internal data class DirectoryGroup(val heading: String?, val examples: List<Example>)

internal val directoryGroups = listOf(
    DirectoryGroup(null, listOf(Example.Materials, Example.Controls, Example.Pickers, Example.Color)),
    DirectoryGroup("Live demos", listOf(Example.Rune, Example.Mixer)),
    DirectoryGroup("Date and time", listOf(Example.Calendar, Example.Timer, Example.Date, Example.Time, Example.DateTime, Example.MonthYear, Example.Countdown, Example.Wheels)),
    DirectoryGroup("Navigation and actions", listOf(Example.Navigation, Example.Presentations, Example.Buttons, Example.Indicators, Example.Morphing, Example.Magnifier)),
    DirectoryGroup("Lists and text", listOf(Example.Lists, Example.Messages, Example.Type, Example.Editing)),
    DirectoryGroup("Glass effects", listOf(Example.Adaptive, Example.Study)),
    DirectoryGroup("Library", listOf(Example.Settings, Example.About)),
)

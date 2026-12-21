package dev.runedroid.gallery.components

import dev.runedroid.gallery.Page
import dev.runedroid.liquid.GalleryExample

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
    Pickers(Page.Pickers, "clock duration countdown datepicker timepicker colour well grid"),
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
    Settings(Page.Settings, "theme transparency diffusion dark mode light mode refraction hdr fps frame rate performance"),
    ;

    fun open(go: (Page) -> Unit, launch: (Example) -> Unit) {
        if (page == null) launch(this) else go(page)
    }

    companion object {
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
                when {
                    entry.title.equals(phrase, ignoreCase = true) -> 0
                    entry.title.startsWith(phrase, ignoreCase = true) -> 1
                    entry.title.contains(phrase, ignoreCase = true) -> 2
                    else -> 3
                }
            }
        }
    }
}

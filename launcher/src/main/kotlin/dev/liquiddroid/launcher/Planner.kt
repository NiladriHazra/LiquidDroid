package dev.liquiddroid.launcher

internal data class Target(val label: String, val installation: String, val follows: Boolean) {
    val pkg get() = installation.substringBefore('/')
}

internal data class Proposal(val style: Preferences, val targets: List<Target>?, val changes: List<String>)

/** Presets run through the same validation and review as a typed request. */
internal enum class HomePreset(val title: String, val detail: String, val request: String) {
    Minimal("Minimal", "A text list, Midnight and a digital clock", "Minimal, midnight, digital clock"),
    Vivid("Vivid", "Color icons, Pearl and a layered clock", "Vivid, pearl, depth clock"),
    Classic("Classic", "Clear icons, a clock and Now Playing", "Classic, crystal, show player"),
    Controls("Control Center only", "Compact controls. Clears app choices.", "Controls only, compact controls")
}

// The Blood host program generates these profile fields in a stable order.
// Never let a layout recipe change permissions, app access, pinning or Android settings.
private fun Preferences.profile(index: Int, color: GlassTheme): Preferences {
    val code = homeProfiles[index][color.ordinal]
    return copy(
        minimal = index == 1,
        strength = (code / 100000) / 100f,
        dock = listOf(DockShape.Tray, DockShape.Capsule, DockShape.Floating)[code / 10000 % 10],
        controls = if (code / 1000 % 10 == 1) ControlLayout.Compact else ControlLayout.Tiles,
        face = if (code / 100 % 10 == 1) ClockFace.Depth else ClockFace.Classic,
        widgets = true,
        finish = if (code / 10 % 10 == 1) Finish.ColorGlass else Finish.Clear,
        labels = code % 10 == 1
    )
}

/** Comma-separated local actions. Reject the entire request if any action or app is ambiguous. */
internal fun plan(text: String, base: Preferences, apps: List<Target>): Proposal {
    require(text.length in 1..300) { "Enter a short request." }
    val actions = text.split(',').map { it.trim().lowercase() }
    val layouts = listOf("classic", "minimal", "vivid")
    val profile = actions.filter { it in layouts }
    val themes = GlassTheme.entries.filter { it.label.lowercase() in actions }
    require(profile.size <= 1 && themes.size <= 1) { "Pick one layout and one theme." }
    val theme = themes.firstOrNull() ?: base.theme
    var next = base.copy(theme = theme)
    if (profile.isNotEmpty()) next = next.profile(layouts.indexOf(profile.first()), theme)
    var chosen: List<Target>? = null
    val seen = mutableSetOf<String>()
    fun once(field: String) = require(seen.add(field)) { "Choose one option for $field." }
    for (action in actions) {
        next = when {
            action in layouts || action == theme.label.lowercase() -> next
            action == "midnight" || action == "pearl" -> {
                once("wallpaper")
                next.copy(sky = if (action == "pearl") Sky.Pearl else Sky.Midnight)
            }
            action == "no clock" -> {
                once("clock")
                next.copy(widgets = false)
            }
            action == "depth clock" || action == "digital clock" -> {
                once("clock")
                next.copy(widgets = true,
                    face = if (action == "digital clock") ClockFace.Digital else ClockFace.Depth)
            }
            action == "page dots" || action == "search pill" -> {
                once("page control")
                next.copy(pageDots = action == "page dots")
            }
            action == "show labels" || action == "hide labels" -> {
                once("labels"); next.copy(labels = action == "show labels")
            }
            action == "compact controls" || action == "large controls" -> {
                once("controls")
                next.copy(controls = if (action == "compact controls") ControlLayout.Compact else ControlLayout.Tiles)
            }
            action == "show player" || action == "hide player" -> {
                once("player"); next.copy(showPlayer = action == "show player")
            }
            action == "full launcher" -> {
                once("scope")
                next.copy(styling = next.styling.copy(scope = StyleScope.Full))
            }
            action == "controls only" -> {
                once("scope")
                chosen = emptyList()
                next.copy(styling = Styling(StyleScope.Selected), surfaces = setOf(HomeSurface.Controls))
            }
            action.startsWith("only ") -> {
                once("scope")
                val matches = action.drop(5).split('+').map { input ->
                    val label = input.trim()
                    apps.filter { it.pkg.equals(label, true) || it.label.equals(label, true) }
                        .distinctBy { it.installation }.singleOrNull()
                        ?: throw IllegalArgumentException("Use one exact app name or package per item after “only”.")
                }.distinctBy { it.installation }
                chosen = matches
                next.copy(styling = Styling(StyleScope.Selected, matches.map { it.installation }.toSet()),
                    surfaces = emptySet())
            }
            else -> throw IllegalArgumentException("Unknown option “$action”. Separate options with commas.")
        }
    }
    val changes = buildList {
        if (next.minimal != base.minimal) add(if (next.minimal) "Text list" else "Icon grid")
        if (next.theme != base.theme) add(next.theme.label)
        if (next.sky != base.sky) add(next.sky.name)
        if (next.face != base.face || next.widgets != base.widgets)
            add(if (next.widgets) "${next.face} clock" else "Hide clock")
        if (next.finish != base.finish) add(next.finish.label)
        if (next.dock != base.dock) add("${next.dock.label} dock")
        if (next.controls != base.controls) add("${next.controls.label} controls")
        if (next.showPlayer != base.showPlayer) add(if (next.showPlayer) "Show player" else "Hide player")
        if (next.pageDots != base.pageDots) add(if (next.pageDots) "Keep page dots visible" else "Search pill")
        if (next.labels != base.labels) add(if (next.labels) "Show labels" else "Hide labels")
        if (next.strength != base.strength) add("${kotlin.math.round(next.strength * 100).toInt()}% intensity")
        if (next.styling != base.styling || next.surfaces != base.surfaces) {
            add(if (next.styling.full) "Full launcher and all supporting apps"
                else if (next.surfaces.isNotEmpty()) "Only Control Center, clear app choices"
                else "Replace selection, use plain panels")
        }
    }
    return Proposal(next, chosen, changes)
}

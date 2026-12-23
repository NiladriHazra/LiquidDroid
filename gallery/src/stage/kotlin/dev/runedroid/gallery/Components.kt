package dev.runedroid.gallery

/** Stable component identifiers shared by the recorder and the standalone Android preview. */
internal enum class Section(val title: String) {
    Glass("Glass"), Controls("Controls"), Pickers("Pickers"), Navigation("Navigation"),
    Overlays("Menus and dialogs"), Native("Native scenes"),
}

internal data class Component(val id: String, val title: String, val section: Section)

internal val components = listOf(
    Component("app", "App host", Section.Glass),
    Component("theme", "Glass theme", Section.Glass),
    Component("host", "Glass host", Section.Glass),
    Component("pane", "Glass pane", Section.Glass),
    Component("wallpaper", "Wallpaper host", Section.Glass),
    Component("wallpaper-layer", "Wallpaper layer", Section.Glass),
    Component("portable", "Android 8 backdrop", Section.Glass),
    Component("button", "Button", Section.Controls),
    Component("icon", "Icon", Section.Controls),
    Component("icon-button", "Icon button", Section.Controls),
    Component("badge", "Badged icon", Section.Controls),
    Component("switch", "Switch", Section.Controls),
    Component("slider", "Slider", Section.Controls),
    Component("adaptive-slider", "Adaptive slider", Section.Controls),
    Component("volume-slider", "Volume slider", Section.Controls),
    Component("stepper", "Stepper", Section.Controls),
    Component("segments", "Segments", Section.Controls),
    Component("material", "Material adapters", Section.Controls),
    Component("select", "Select", Section.Pickers),
    Component("calendar", "Calendar", Section.Pickers),
    Component("month-year", "Month and year", Section.Pickers),
    Component("date", "Date picker", Section.Pickers),
    Component("time", "Time picker", Section.Pickers),
    Component("date-time", "Date and time", Section.Pickers),
    Component("timer", "Timer", Section.Pickers),
    Component("countdown", "Countdown", Section.Pickers),
    Component("wheel", "Wheel picker", Section.Pickers),
    Component("color-well", "Color well", Section.Pickers),
    Component("color", "Color picker", Section.Pickers),
    Component("toolbar", "Toolbar", Section.Navigation),
    Component("dock", "Dock", Section.Navigation),
    Component("tab-host", "Tab host", Section.Navigation),
    Component("scaffold", "Scaffold", Section.Navigation),
    Component("list", "List page", Section.Navigation),
    Component("alert", "Alert", Section.Overlays),
    Component("sheet", "Sheet", Section.Overlays),
    Component("menu", "Menu", Section.Overlays),
    Component("menu-item", "Menu item", Section.Overlays),
    Component("menu-separator", "Menu separator", Section.Overlays),
    Component("native", "Native scene", Section.Native),
    Component("editor", "Text editor", Section.Native),
    Component("swipe", "Swipe actions", Section.Native),
    Component("reorder", "Reorderable list", Section.Native),
    Component("progress", "Progress and activity", Section.Native),
    Component("refresh", "Pull to refresh", Section.Native),
    Component("message", "Messages", Section.Native),
    Component("page-control", "Page control", Section.Native),
    Component("popover", "Popover", Section.Native),
    Component("search", "Search", Section.Native),
    Component("actions", "Action sheet", Section.Native),
    Component("unavailable", "Empty state", Section.Native),
)
internal val componentIds = components.mapTo(mutableSetOf()) { it.id }
internal val nativeIds = components.filter { it.section == Section.Native }.mapTo(mutableSetOf()) { it.id }
// Select is a menu-backed picker and shares its renderer with the controls.
internal val pickerIds = components.filter { it.section == Section.Pickers && it.id != "select" }
    .mapTo(mutableSetOf()) { it.id }

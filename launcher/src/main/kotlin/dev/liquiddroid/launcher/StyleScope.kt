package dev.liquiddroid.launcher

internal enum class StyleScope(val title: String, val explanation: String) {
    Full("Full launcher", "Glass across Home and inside apps that follow Home."),
    Selected("Selected apps only", "Choose icons and compatible apps. Keep other icons and controls plain.")
}

internal enum class IconTreatment { Clear, ColorGlass, Tinted, Original, Android }

internal enum class AppFilter(val title: String) {
    All("All apps"), Compatible("Follows Home"), Chosen("Selected");

    fun accepts(followsHome: Boolean, selected: Boolean) = when (this) {
        All -> true
        Compatible -> followsHome
        Chosen -> selected
    }
}

// Shared by every launchable activity of this package in the current Android user.
// Updates preserve the first install time. A reinstall needs a fresh choice.
internal fun installationKey(packageName: String, installedAt: Long) = "$packageName/$installedAt"

internal data class Styling(
    val scope: StyleScope = StyleScope.Full,
    val selected: Set<String> = emptySet()
) {
    val full get() = scope == StyleScope.Full
    val hasGlass get() = full || selected.isNotEmpty()

    fun icon(key: String, finish: Finish) = when {
        !full && key !in selected -> IconTreatment.Android
        full && finish == Finish.Original -> IconTreatment.Original
        finish == Finish.ColorGlass -> IconTreatment.ColorGlass
        finish == Finish.Tinted -> IconTreatment.Tinted
        else -> IconTreatment.Clear
    }

    fun select(key: String, enabled: Boolean) =
        copy(selected = if (enabled) selected + key else selected - key)

    fun withoutPackage(name: String) =
        copy(selected = selected.filterNotTo(mutableSetOf()) { it.substringBefore('/') == name })

    // A package can be unavailable temporarily. Prune only confirmed removals or replacements.
    fun reconcile(installed: Map<String, String>) = copy(selected = selected.filterTo(mutableSetOf()) {
        val current = installed[it.substringBefore('/')]
        current == null || current == it
    })
}

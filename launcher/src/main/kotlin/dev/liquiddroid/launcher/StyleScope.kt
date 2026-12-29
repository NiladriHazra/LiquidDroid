package dev.liquiddroid.launcher

internal enum class StyleScope(val title: String, val explanation: String) {
    Full("Full launcher", "Style Home, the dock, App Library, settings and Control Center with LiquidDroid."),
    Selected("Selected apps only", "Give chosen app icons clear glass. Keep other Android icons and use plain launcher controls.")
}

internal enum class IconTreatment { Clear, Original, Android }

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

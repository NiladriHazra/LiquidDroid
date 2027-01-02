package dev.liquiddroid.launcher

internal enum class StyleScope(val title: String, val explanation: String) {
    Full("Full launcher", "Glass across Home and inside apps that follow Home."),
    Selected("Selected apps only", "Choose icons and compatible apps. Keep other icons and controls plain.")
}

internal enum class IconTreatment { Clear, ColorGlass, Tinted, Original, Android }

/** Only the installation id and choice are persisted, never copied APK artwork. */
internal enum class IconLook(val label: String, val treatment: IconTreatment?, val tint: GlassTheme? = null) {
    Default("Default", null),
    Android("Android", IconTreatment.Android),
    Original("Original", IconTreatment.Original),
    Color("Glass", IconTreatment.ColorGlass),
    Clear("Clear", IconTreatment.Clear),
    Ocean("Ocean", IconTreatment.Tinted, GlassTheme.Ocean),
    Iris("Iris", IconTreatment.Tinted, GlassTheme.Iris),
    Ember("Ember", IconTreatment.Tinted, GlassTheme.Ember);

    companion object {
        fun decode(values: Set<*>?): Map<String, IconLook> = buildMap {
            for (entry in values.orEmpty()) {
                if (entry !is String) continue
                val key = entry.substringBefore(':')
                val look = IconLook.entries.find { it.name == entry.substringAfter(':', "") } ?: continue
                if (look != Default && key.substringBefore('/').isNotEmpty() &&
                    key.substringAfter('/', "").toLongOrNull()?.let { it >= 0 } == true) put(key, look)
            }
        }
    }
}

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
    val selected: Set<String> = emptySet(),
    val looks: Map<String, IconLook> = emptyMap()
) {
    val full get() = scope == StyleScope.Full
    val hasGlass get() = full || selected.isNotEmpty()

    fun icon(key: String, finish: Finish): IconTreatment = when {
        !full && key !in selected -> IconTreatment.Android
        looks[key]?.treatment != null -> requireNotNull(looks.getValue(key).treatment)
        full && finish == Finish.Original -> IconTreatment.Original
        finish == Finish.ColorGlass -> IconTreatment.ColorGlass
        finish == Finish.Tinted -> IconTreatment.Tinted
        else -> IconTreatment.Clear
    }

    fun select(key: String, enabled: Boolean) =
        if (enabled) copy(selected = selected + key)
        else copy(selected = selected - key, looks = looks - key)

    fun withLook(key: String, look: IconLook): Styling {
        if (look == IconLook.Default) return copy(looks = looks - key)
        // Never silently enable an app in selected mode. The picker displays
        // the resulting selection alongside its live preview before Done.
        val enroll = !full && look != IconLook.Android
        return copy(selected = if (enroll) selected + key else selected, looks = looks + (key to look))
    }

    private fun keepIf(keep: (String) -> Boolean) =
        copy(selected = selected.filterTo(mutableSetOf(), keep), looks = looks.filterKeys(keep))

    fun withoutPackage(name: String) = keepIf { it.substringBefore('/') != name }

    // A package can be unavailable temporarily. Prune only confirmed removals or replacements.
    fun reconcile(installed: Map<String, String>) = keepIf {
        val current = installed[it.substringBefore('/')]
        current == null || current == it
    }
}

// Gallery buttons drive their own highlights. The portable renderer can also
// illuminate a panel independently of the installed icons shown on that panel.
internal inline fun Preferences.motionTarget(
    surface: HomeSurface, portablePanel: Boolean,
    hasIcon: (selected: Set<String>?, includeGrid: Boolean) -> Boolean
): Boolean {
    if (quiet || solid) return false
    if (portablePanel && glassFor(surface)) return true
    if (surface == HomeSurface.Controls || !styling.hasGlass) return false
    if (styling.full && finish == Finish.Original) {
        val glass = styling.looks.filterValues {
            it.treatment in setOf(IconTreatment.Clear, IconTreatment.Tinted, IconTreatment.ColorGlass)
        }.keys
        return glass.isNotEmpty() && hasIcon(glass, !minimal)
    }
    // The full minimal list renders names. Its selected-only version retains
    // a small icon for each chosen app. Dock icons stay visible in both modes.
    return hasIcon(styling.selected.takeUnless { styling.full }, !minimal || !styling.full)
}

package dev.liquiddroid.launcher

/**
 * One generation of the user's preferences. A plan retains one undo snapshot.
 * A later manual edit starts a new generation, even if the user edits back to
 * identical values. System constraints only change the rendered copy.
 */
internal class SavedStyle(val preferences: Preferences, val undo: Preferences? = null) {
    fun plan(expected: SavedStyle, next: Preferences): SavedStyle? =
        if (this === expected && preferences != next) SavedStyle(next, preferences) else null

    fun restore(expected: SavedStyle): SavedStyle? =
        if (this === expected && undo != null) SavedStyle(undo) else null

    fun edit(input: Preferences, quiet: Boolean, solid: Boolean): SavedStyle {
        val next = input.copy(
            quiet = if (quiet) preferences.quiet else input.quiet,
            solid = if (solid) preferences.solid else input.solid
        )
        return if (next == preferences) this else SavedStyle(next)
    }
}

internal fun Preferences.effective(quiet: Boolean, solid: Boolean) =
    if ((!quiet || this.quiet) && (!solid || this.solid)) this
    else copy(quiet = this.quiet || quiet, solid = this.solid || solid)

package dev.liquiddroid.launcher

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

private inline fun <reified T : Enum<T>> named(value: String?, fallback: T): T =
    enumValues<T>().find { it.name == value } ?: fallback

internal class Store(context: Context) {
    private val data = context.getSharedPreferences("home-v1", Context.MODE_PRIVATE)

    // Don't turn a transiently empty package list or a user-cleared layout into a first run.
    var layout by mutableStateOf(data.getString("positions", null)?.let(Layout::restore))
        private set

    var systemQuiet by mutableStateOf(false)
    var systemSolid by mutableStateOf(false)
    val style get() = saved.copy(quiet = saved.quiet || systemQuiet, solid = saved.solid || systemSolid)
    private var saved by mutableStateOf(with(data) {
        Preferences(
            styling = Styling(
                named(getString("scope", null), StyleScope.Full),
                getStringSet("glassApps", emptySet()).orEmpty().toSet()
            ),
            finish = named(getString("finish", null), Finish.Clear),
            sky = named(getString("sky", null), Sky.Lagoon),
            strength = getFloat("strength", .55f).coerceIn(0f, 1f),
            large = getBoolean("large", false),
            labels = getBoolean("labels", true),
            solid = getBoolean("solid", false),
            quiet = getBoolean("quiet", false),
            widgets = getBoolean("widgets", true),
            tools = getString("tools", null)?.split(',')?.mapNotNull { name ->
                Tool.entries.find { it.name == name }
            }?.distinct() ?: defaultTools
        )
    })
        private set

    fun arrange(next: Layout) {
        layout = next
        data.edit { putString("positions", next.encode()) }
    }

    fun styleApps(styling: Styling) {
        if (saved.styling != styling) customize(saved.copy(styling = styling))
    }

    fun customize(input: Preferences) {
        val next = input.copy(
            solid = if (systemSolid) saved.solid else input.solid,
            quiet = if (systemQuiet) saved.quiet else input.quiet
        )
        val stylingChanged = next.styling != saved.styling
        saved = next
        data.edit {
            if (stylingChanged) {
                putString("scope", next.styling.scope.name)
                putStringSet("glassApps", next.styling.selected)
            }
            putString("finish", next.finish.name)
            putString("sky", next.sky.name)
            remove("tint")
            putFloat("strength", next.strength)
            putBoolean("large", next.large)
            putBoolean("labels", next.labels)
            putBoolean("solid", next.solid)
            putBoolean("quiet", next.quiet)
            putBoolean("widgets", next.widgets)
            putString("tools", next.tools.joinToString(",") { it.name })
        }
    }
}

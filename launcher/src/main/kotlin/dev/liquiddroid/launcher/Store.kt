package dev.liquiddroid.launcher

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

private inline fun <reified T : Enum<T>> named(value: String?, fallback: T): T =
    enumValues<T>().find { it.name == value } ?: fallback

internal fun Context.homePreferences() = getSharedPreferences("home-v1", Context.MODE_PRIVATE)

// Scope and selections are written together. Read one snapshot even when a caller races a change.
internal fun SharedPreferences.readStyling(): Styling {
    val values = all
    return Styling(
        named(values["scope"] as? String, StyleScope.Full),
        (values["glassApps"] as? Set<*>)?.filterIsInstance<String>()?.toSet().orEmpty()
    )
}

internal class Store(context: Context) {
    private val data = context.homePreferences()

    // Don't turn a transiently empty package list or a user-cleared layout into a first run.
    var layout by mutableStateOf(data.getString("positions", null)?.let(Layout::restore))
        private set

    var systemQuiet by mutableStateOf(false)
    var systemSolid by mutableStateOf(false)
    val style get() = saved.copy(quiet = saved.quiet || systemQuiet, solid = saved.solid || systemSolid)
    private var saved by mutableStateOf(with(data) {
        Preferences(
            styling = readStyling(),
            finish = named(getString("finish", null), Finish.ColorGlass),
            theme = named(getString("glassTheme", null), GlassTheme.Crystal),
            symbolTint = if (contains("symbolTint")) getInt("symbolTint", 0) else null,
            dock = named(getString("dockShape", null), DockShape.Tray),
            controls = named(getString("controlLayout", null), ControlLayout.Tiles),
            showPlayer = getBoolean("showPlayer", true),
            minimal = getBoolean("minimal", false),
            pageDots = getBoolean("pageDots", false),
            face = named(getString("clockFace", null), ClockFace.Classic),
            surfaces = getStringSet("surfaces", null).orEmpty().mapNotNull { key ->
                HomeSurface.entries.find { it.name == key }
            }.toSet(),
            sky = named(getString("sky", null), Sky.Pearl),
            iconPack = getString("iconPack", null),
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
            putString("iconPack", next.iconPack)
            putString("sky", next.sky.name)
            putString("glassTheme", next.theme.name)
            if (next.symbolTint == null) remove("symbolTint") else putInt("symbolTint", next.symbolTint)
            putString("dockShape", next.dock.name)
            putString("controlLayout", next.controls.name)
            putBoolean("showPlayer", next.showPlayer)
            putBoolean("minimal", next.minimal)
            putBoolean("pageDots", next.pageDots)
            putString("clockFace", next.face.name)
            putStringSet("surfaces", next.surfaces.map { it.name }.toSet())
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

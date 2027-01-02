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
        (values["glassApps"] as? Set<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
        IconLook.decode(values["iconLooks"] as? Set<*>)
    )
}

internal class Store(context: Context) {
    private val data = context.homePreferences()

    // Don't turn a transiently empty package list or a user-cleared layout into a first run.
    var layout by mutableStateOf(data.getString("positions", null)?.let(Layout::restore))
        private set

    var countdown by mutableStateOf(data.getString("countdown", null)?.let { saved ->
        Countdown.restore(saved, android.os.SystemClock.elapsedRealtime(), context.bootCount())
    })
        private set

    fun saveCountdown(timer: Countdown?) {
        countdown = timer
        data.edit { putString("countdown", timer?.encode()) }
    }

    var alertPolicy by mutableStateOf(AlertPolicy(
        selectedOnly = data.getBoolean("filterAlerts", false),
        selected = data.getStringSet("alertApps", null).orEmpty().toSet(),
        compact = data.getBoolean("compactAlerts", false),
        activities = data.getBoolean("activeAlerts", false),
        playback = data.getBoolean("activePlayback", false)
    ))
        private set

    fun configureAlerts(policy: AlertPolicy) {
        if (policy == alertPolicy) return
        alertPolicy = policy
        data.edit {
            putBoolean("filterAlerts", policy.selectedOnly)
            putStringSet("alertApps", policy.selected)
            putBoolean("compactAlerts", policy.compact)
            putBoolean("activeAlerts", policy.activities)
            putBoolean("activePlayback", policy.playback)
        }
    }

    var lockStyle by mutableStateOf(LockStyle.restore(data.getString("lockDesign", null)))
        private set

    fun saveLock(design: LockStyle) {
        if (lockStyle == design) return
        lockStyle = design
        data.edit { putString("lockDesign", design.encode()) }
    }

    var systemQuiet by mutableStateOf(false)
    var systemSolid by mutableStateOf(false)
    val style get() = effective(snapshot.preferences)
    fun effective(value: Preferences) = value.effective(systemQuiet, systemSolid)
    var snapshot by mutableStateOf(SavedStyle(with(data) {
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
    }))
        private set

    fun arrange(next: Layout) {
        layout = next
        data.edit { putString("positions", next.encode()) }
    }

    fun styleApps(styling: Styling) {
        if (snapshot.preferences.styling != styling) customize(snapshot.preferences.copy(styling = styling))
    }

    fun customize(input: Preferences) {
        commit(snapshot.edit(input, systemQuiet, systemSolid))
    }

    fun applyPlan(expected: SavedStyle, plan: Preferences) = commit(snapshot.plan(expected, plan))
    fun undoPlan(expected: SavedStyle) = commit(snapshot.restore(expected))

    private fun commit(change: SavedStyle?): Boolean {
        if (change == null || change === snapshot) return false
        val next = change.preferences
        val stylingChanged = next.styling != snapshot.preferences.styling
        snapshot = change
        data.edit {
            if (stylingChanged) {
                putString("scope", next.styling.scope.name)
                putStringSet("glassApps", next.styling.selected)
                putStringSet("iconLooks", next.styling.looks.map { (id, look) -> "$id:${look.name}" }.toSet())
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
        return true
    }
}

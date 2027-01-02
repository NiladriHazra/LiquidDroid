package dev.liquiddroid.launcher

/**
 * Filtering is local. It cannot narrow the listener permission Android grants.
 * Use first-install identity, like icon choices, so replacements do not inherit
 * access from an older installation of the same package.
 */
internal data class AlertPolicy(
    val selectedOnly: Boolean = false,
    val selected: Set<String> = emptySet(),
    val compact: Boolean = false,
    val activities: Boolean = false,
    val playback: Boolean = false
) {
    fun select(id: String, include: Boolean) =
        copy(selected = if (include) selected + id else selected - id)

    fun forget(packageName: String) =
        copy(selected = selected.filterTo(mutableSetOf()) { it.substringBefore('/') != packageName })

    // A disabled package may temporarily be missing from the launcher list.
    // Drop an old installation only on uninstall or confirmed replacement.
    fun reconcile(installed: Map<String, String>) = copy(selected = selected.filterTo(mutableSetOf()) { id ->
        installed[id.substringBefore('/')]?.let { it == id } ?: true
    })

    fun filter(installed: Map<String, String>): AlertFilter =
        if (selectedOnly) AlertFilter(installed.filterValues { it in selected }.keys) else AlertFilter.All
}

internal data class AlertFilter(private val packages: Set<String>?) {
    fun accepts(source: String) = packages == null || source in packages

    companion object { val All = AlertFilter(null) }
}

internal fun HomeActivity.alertFilter(): AlertFilter {
    val policy = store.alertPolicy
    if (!policy.selectedOnly) return AlertFilter.All
    return policy.filter(apps.orEmpty().associate { it.packageName to it.installation })
}

/** Standard notification fields only. Never infer progress from text, parse
 * RemoteViews, or advance a stopped counter on behalf of another app. */
internal sealed interface Ongoing {
    data class Progress(val value: Int, val total: Int) : Ongoing {
        val fraction get() = (value.toFloat() / total).coerceIn(0f, 1f)
        val percent get() = (100L * value / total).toInt()
    }

    data class Clock(val epoch: Long, val down: Boolean) : Ongoing {
        fun duration(now: Long) = if (down) (epoch - now).coerceAtLeast(0L)
            else (now - epoch).coerceAtLeast(0L)
        fun expired(now: Long) = down && now >= epoch
    }

    enum class State : Ongoing { Working, Navigation, Call, Live }

    companion object {
        fun from(
            ongoing: Boolean, value: Int, total: Int, indeterminate: Boolean,
            chronometer: Boolean, down: Boolean, epoch: Long, category: String?, promoted: Boolean
        ): Ongoing? {
            if (!ongoing) return null
            if (chronometer && epoch > 0) return Clock(epoch, down)
            if (indeterminate) return State.Working
            if (total > 0 && value in 0 until total) return Progress(value, total)
            if (total > 0) return null
            return when (category) {
                android.app.Notification.CATEGORY_NAVIGATION -> State.Navigation
                android.app.Notification.CATEGORY_CALL -> State.Call
                else -> if (promoted) State.Live else null
            }
        }
    }
}

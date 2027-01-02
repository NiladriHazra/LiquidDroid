package dev.liquiddroid.launcher

/** Gravity is in m/s². Keep tremor out of the lens and avoid frame work for identical readings. */
internal class TiltFilter {
    private var originX = 0f
    private var originY = 0f
    private var filteredX = 0f
    private var filteredY = 0f
    private var changedAt = Long.MIN_VALUE
    var x = 0f
        private set
    var y = 0f
        private set
    var periodUs = MOVING_US
        private set

    fun accept(gx: Float, gy: Float, timeNs: Long): Boolean {
        if (!gx.isFinite() || !gy.isFinite()) return false
        if (changedAt == Long.MIN_VALUE || timeNs < changedAt) {
            originX = gx
            originY = gy
            changedAt = timeNs
        }
        filteredX = filteredX * .72f + (gx - originX) * .07f
        filteredY = filteredY * .72f + (gy - originY) * .07f
        val nextX = filteredX.coerceIn(-1f, 1f)
        val nextY = filteredY.coerceIn(-1f, 1f)
        val dx = x - nextX
        val dy = y - nextY
        val changed = dx * dx + dy * dy > .027f * .027f
        if (changed) {
            x = nextX
            y = nextY
            changedAt = timeNs
        }
        periodUs = if (timeNs - changedAt >= 1_200_000_000L) STILL_US else MOVING_US
        return changed
    }

    companion object {
        const val MOVING_US = 33_333
        const val STILL_US = 125_000
    }
}

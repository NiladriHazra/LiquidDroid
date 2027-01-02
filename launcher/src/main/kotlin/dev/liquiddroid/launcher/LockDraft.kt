package dev.liquiddroid.launcher

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver

internal enum class LockPart(val title: String) {
    Time("Time"), Date("Date"), Position("Clock position"), Widgets("Widgets"),
    Left("Left shortcut"), Right("Right shortcut"), Alerts("Notifications"),
    Background("Wallpaper"), Looks("Looks"), Options("Home options")
}

// Button callbacks always sample this object rather than the last displayed
// frame. Android can dispatch two taps before Compose draws the first change.
@Stable
internal class LockDraft(val original: LockStyle) {
    var design by mutableStateOf(original)
        private set
    var previous by mutableStateOf<LockStyle?>(null)
        private set
    var part by mutableStateOf<LockPart?>(null)
    var preview by mutableStateOf(false)
    var wallpaper by mutableStateOf(false)
    var bedside by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var picking by mutableStateOf(false)
    var finished by mutableStateOf(false)
        private set
    val imports = mutableListOf<String>()

    private var resizing = false

    // A single slider gesture is one undo step, including reversals. The
    // current size is always committed if Done follows the very last move.
    fun resize(size: ClockSize) {
        if (finished || size == design.size) return
        if (!resizing) previous = design
        resizing = true
        design = design.copy(size = size)
    }

    fun endResize() {
        resizing = false
        if (previous == design) previous = null
    }

    fun change(block: LockStyle.() -> LockStyle) {
        if (finished) return
        val next = design.block()
        if (next == design) return
        endResize()
        previous = design
        design = next
    }

    fun undo() {
        if (finished) return
        endResize()
        design = previous ?: return
        previous = null
    }

    fun finish(save: Boolean, commit: (LockStyle) -> Unit, close: () -> Unit) {
        if (finished || save && (busy || picking)) return
        finished = true
        if (save) commit(design)
        close()
    }

    fun back(cancel: () -> Unit) {
        when {
            wallpaper -> wallpaper = false
            preview -> preview = false
            part != null -> part = null
            else -> cancel()
        }
    }

    companion object {
        val Saver = listSaver<LockDraft, String>(save = {
            listOf(it.original.encode(), it.design.encode(), it.previous?.encode().orEmpty(),
                it.part?.name.orEmpty(), it.preview.toString(), it.wallpaper.toString(),
                it.bedside.toString(), it.picking.toString()) + it.imports
        }, restore = { fields ->
            LockDraft(LockStyle.restore(fields[0])).apply {
                design = LockStyle.restore(fields[1])
                previous = fields[2].takeIf(String::isNotEmpty)?.let(LockStyle::restore)
                part = LockPart.entries.find { it.name == fields[3] }
                preview = fields[4] == "true"
                wallpaper = fields[5] == "true"
                bedside = fields[6] == "true"
                picking = fields[7] == "true"
                imports += fields.drop(8).filter(::validPhotoId)
            }
        })
    }
}

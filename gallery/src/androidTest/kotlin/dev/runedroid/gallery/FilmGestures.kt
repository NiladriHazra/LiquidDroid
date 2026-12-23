package dev.runedroid.gallery

import android.os.SystemClock

/** Real taps and drags in normalized full-window coordinates on the portrait capture device. */
internal fun controlsFilmGesture(
    id: String,
    tap: (Float, Float) -> Unit,
    swipe: (Float, Float, Float, Float, Long) -> Unit,
) {
    fun twice(x: Float, y: Float = .5f, pause: Long = 750L) {
        tap(x, y)
        SystemClock.sleep(pause)
        tap(x, y)
    }
    when (id) {
        "app", "theme", "switch" -> twice(.82f)
        "host", "wallpaper", "wallpaper-layer", "portable" -> twice(.5f, pause = 1000L)
        "pane", "icon", "icon-button", "badge" -> twice(.5f)
        "button" -> tap(.5f, .5f)
        "slider", "adaptive-slider", "volume-slider" -> {
            val y = when (id) {
                "slider" -> .512f
                "adaptive-slider" -> .49f
                else -> .5f
            }
            swipe(if (id == "adaptive-slider") .5f else .35f, y, .80f, y, 660L)
            SystemClock.sleep(300)
            swipe(.80f, y, .22f, y, 740L)
        }
        "stepper" -> {
            twice(.84f, pause = 330L)
            SystemClock.sleep(420)
            tap(.71f, .5f)
        }
        "segments" -> {
            tap(.8f, .5f)
            SystemClock.sleep(690)
            swipe(.8f, .5f, .20f, .5f, 710L)
        }
        "material" -> {
            tap(.82f, .463f)
            SystemClock.sleep(740)
            tap(.5f, .535f)
        }
        "select" -> {
            tap(.78f, .50f)
            SystemClock.sleep(840)
            tap(.72f, .61f)
        }
        "dock" -> {
            tap(.80f, .5f)
            SystemClock.sleep(580)
            tap(.20f, .5f)
            SystemClock.sleep(430)
            swipe(.20f, .5f, .80f, .5f, 580L)
        }
        "toolbar" -> twice(.855f)
        "tab-host" -> {
            tap(.82f, .528f)
            SystemClock.sleep(360)
            tap(.73f, .428f)
            SystemClock.sleep(640)
            tap(.26f, .428f)
        }
        "scaffold", "list" -> {
            swipe(.53f, .64f, .53f, .36f, 480L)
            SystemClock.sleep(450)
            swipe(.53f, .39f, .53f, .66f, 570L)
        }
        "alert" -> {
            tap(.5f, .5f)
            SystemClock.sleep(950)
            tap(.655f, .55f)
        }
        "sheet" -> {
            tap(.5f, .5f)
            SystemClock.sleep(900)
            swipe(.5f, .525f, .5f, .86f, 510L)
        }
        "menu", "menu-item", "menu-separator" -> {
            tap(.5f, .5f)
            SystemClock.sleep(880)
            tap(.5f, .56f)
        }
        else -> error("Unknown control gesture $id")
    }
}

/** Fractions of the edge-to-edge 1080 × 2340 capture viewport. No IME or clipboard actions. */
internal fun nativeFilmGesture(
    id: String,
    screenTap: (Float, Float) -> Unit,
    screenSwipe: (Float, Float, Float, Float, Long) -> Unit,
    offset: Float,
) {
    fun tap(x: Float, y: Float) = screenTap(x, y + offset)
    fun swipe(x: Float, y: Float, endX: Float, endY: Float, ms: Long) =
        screenSwipe(x, y + offset, endX, endY + offset, ms)
    when (id) {
        "native" -> {
            swipe(.32f, .42f, .76f, .42f, 720)
            SystemClock.sleep(310)
            tap(.82f, .49f)
        }
        "editor" -> tap(.17f, .28f) // Select All
        "swipe" -> swipe(.77f, .24f, .46f, .24f, 550)
        "reorder" -> swipe(.86f, .245f, .86f, .385f, 880)
        "refresh" -> swipe(.48f, .39f, .48f, .78f, 570)
        "message" -> tap(.24f, .20f)
        "page-control" -> {
            tap(.375f, .39f)
            SystemClock.sleep(500)
            tap(.49f, .39f)
            SystemClock.sleep(500)
            tap(.26f, .39f)
        }
        "popover" -> {
            tap(.50f, .20f)
            SystemClock.sleep(1280)
            tap(.50f, .62f)
        }
        "search" -> tap(.17f, .195f)
        "unavailable" -> tap(.50f, .29f)
        "actions" -> {
            tap(.48f, .20f)
            SystemClock.sleep(950)
            screenTap(.50f, .883f)
        }
        "progress" -> Unit // Driven by the frame clock after first presentation.
        else -> error("Unknown native gesture $id")
    }
}

/** Full-window controls in a 1620 × 1200, 360 dpi recording. */
internal fun wideSceneGesture(
    id: String,
    tap: (Float, Float) -> Unit,
    swipe: (Float, Float, Float, Float, Long) -> Unit,
) {
    when (id) {
        "native" -> {
            swipe(.34f, .738f, .77f, .738f, 720)
            SystemClock.sleep(310)
            tap(.82f, .861f)
        }
        "editor" -> tap(.20f, .51f)
        "swipe" -> swipe(.75f, .434f, .40f, .434f, 620)
        "reorder" -> swipe(.835f, .43f, .835f, .63f, 880)
        "refresh" -> swipe(.48f, .39f, .48f, .84f, 590)
        "message" -> tap(.22f, .37f)
        "page-control" -> {
            tap(.312f, .68f)
            SystemClock.sleep(620)
            tap(.377f, .68f)
            SystemClock.sleep(620)
            tap(.244f, .68f)
        }
        "popover" -> {
            tap(.50f, .37f)
            SystemClock.sleep(1380)
            tap(.50f, .85f)
        }
        "search" -> tap(.224f, .356f)
        "unavailable" -> tap(.50f, .535f)
        "actions" -> {
            tap(.48f, .38f)
            SystemClock.sleep(980)
            tap(.50f, .805f)
        }
        "color" -> {
            tap(.50f, .266f)
            SystemClock.sleep(550)
            swipe(.16f, .58f, .81f, .62f, 1170)
        }
        "color-well" -> {
            tap(.64f, .5f)
            SystemClock.sleep(950)
            tap(.68f, .58f)
            SystemClock.sleep(690)
            tap(.053f, .177f)
        }
        "progress" -> Unit
        else -> error("Unknown wide gesture $id")
    }
}

internal fun pickerFilmGesture(
    id: String,
    tap: (Float, Float) -> Unit,
    swipe: (Float, Float, Float, Float, Long) -> Unit,
) {
    // Normalized portrait display positions. Let each wheel coast to its natural detent.
    fun scroll(x: Float, reverse: Boolean = false) {
        val delta = if (reverse) -.043f else .043f
        swipe(x, .5f + delta, x, .5f - delta, 460L)
    }
    when (id) {
        "calendar" -> {
            swipe(.78f, .543f, .19f, .543f, 420L)
            SystemClock.sleep(550)
            tap(.5f, .543f)
        }
        "month-year" -> scroll(.34f)
        "date" -> scroll(.54f)
        "time" -> scroll(.49f, reverse = true)
        "date-time" -> scroll(.34f)
        "timer" -> scroll(.47f)
        "countdown" -> scroll(.66f, reverse = true)
        "wheel" -> scroll(.5f)
        "color-well" -> {
            tap(.745f, .5f)
            SystemClock.sleep(920)
            tap(.54f, .628f)
            SystemClock.sleep(670)
            tap(.109f, .338f)
        }
        "color" -> {
            tap(.5f, .389f)
            SystemClock.sleep(370)
            swipe(.23f, .55f, .77f, .62f, 860L)
        }
        else -> error("Unknown picker gesture $id")
    }
}

package dev.liquiddroid.liquid

/** Native examples that can be embedded directly in an Android screen. */
public enum class GalleryExample(internal val wireId: Int) {
    Materials(0), Buttons(1), Magnifier(2), Morphing(3), GlassStudy(4),
}

/** Destinations in the Rune gallery's optional Android picker catalog. */
public enum class GalleryPicker(internal val wireName: String) {
    // Keep the wire strings stable under minification and independent of declaration order.
    Color("Color"),
    Date("Date"),
    Time("Time"),
    DateTime("DateTime"),
    Countdown("Countdown"),
    Wheels("Wheels"),
    Calendar("Calendar"),
    MonthYear("MonthYear"),
    Timer("Timer"),
}

/**
 * Show the Rune gallery, or mount one example without its parent navigation.
 * Direct examples send their Back button to [onDismiss]. System Back remains
 * with the Android host. The Materials entry owns the gallery's tab stack.
 */
public fun galleryScene(
    example: GalleryExample,
    appearance: GlassAppearance = GlassAppearance.System,
    reduceTransparency: Boolean = false,
    onDismiss: () -> Unit,
): LiquidScene = galleryScene(example, appearance, reduceTransparency, null, onDismiss)

/**
 * When [onPicker] is supplied, the Pickers tab of [GalleryExample.Materials] opens
 * Android destinations through that callback. Leave it null for local Rune pickers.
 * The Android host owns the destination's presentation, state and Back handling.
 */
public fun galleryScene(
    example: GalleryExample,
    appearance: GlassAppearance = GlassAppearance.System,
    reduceTransparency: Boolean = false,
    onPicker: ((GalleryPicker) -> Unit)?,
    onDismiss: () -> Unit,
): LiquidScene {
    val scheme = when (appearance) {
        GlassAppearance.System -> 0
        GlassAppearance.Light -> 4
        GlassAppearance.Dark -> 8
    }
    val flags = scheme or (if (reduceTransparency) 0x20 else 0) or (if (onPicker != null) 0x10 else 0)
    return LiquidScene(
        byteArrayOf(0x52, 0x47, 1, example.wireId.toByte(), flags.toByte()),
        buildMap<Int, (String) -> Unit> {
            put(0) { onDismiss() }
            if (onPicker != null) {
                put(1) { name -> GalleryPicker.entries.firstOrNull { it.wireName == name }?.let(onPicker) }
            }
        },
    )
}

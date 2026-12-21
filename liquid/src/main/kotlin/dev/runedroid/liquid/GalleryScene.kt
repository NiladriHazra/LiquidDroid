package dev.runedroid.liquid

/** Native examples that can be embedded directly in an Android screen. */
public enum class GalleryExample(internal val wireId: Int) {
    Materials(0), Buttons(1), Magnifier(2), Morphing(3), GlassStudy(4),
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
): LiquidScene {
    val scheme = when (appearance) {
        GlassAppearance.System -> 0
        GlassAppearance.Light -> 4
        GlassAppearance.Dark -> 8
    }
    val flags = if (reduceTransparency) scheme or 32 else scheme
    return LiquidScene(
        byteArrayOf(0x52, 0x47, 1, example.wireId.toByte(), flags.toByte()),
        mapOf(0 to { _: String -> onDismiss() }),
    )
}

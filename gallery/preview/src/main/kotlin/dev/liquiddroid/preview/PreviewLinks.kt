package dev.liquiddroid.preview

import dev.runedroid.gallery.componentIds

/** Only exact component links can select content. Never evaluate or forward incoming URLs. */
private const val PREFIX = "liquiddroid-preview://component/"

internal fun componentFromLink(uri: String?): String? {
    if (uri == null || !uri.startsWith(PREFIX) || uri.length > PREFIX.length + 40) return null
    return uri.substring(PREFIX.length).takeIf(componentIds::contains)
}

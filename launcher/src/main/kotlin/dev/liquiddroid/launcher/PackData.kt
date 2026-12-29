package dev.liquiddroid.launcher

import java.io.ByteArrayOutputStream
import java.io.InputStream

// Limit reads even for compressed resources of unknown length.
internal fun InputStream.boundedBytes(limit: Int): ByteArray? {
    val data = ByteArrayOutputStream()
    val chunk = ByteArray(8192)
    while (true) {
        val count = read(chunk)
        if (count < 0) return data.toByteArray()
        if (count == 0 || count > limit - data.size()) return null
        data.write(chunk, 0, count)
    }
}

private val drawableEntry = Regex("[a-z][a-z0-9_]{0,127}")
internal fun safeDrawable(name: String?) = name != null && drawableEntry.matches(name)

internal fun supportedRaster(type: String?, width: Int, height: Int) =
    (type == "image/png" || type == "image/webp") && width in 1..1024 && height in 1..1024

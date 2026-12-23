// SPDX-License-Identifier: Apache-2.0
package io.github.neoruaa.glasmio.glass.render

import android.hardware.HardwareBuffer
import android.os.Build
import androidx.annotation.Keep

/** Optional CPU mapping for an exclusively leased buffer, after its render fence signals. */
@Keep
internal object LiquidDroidNativeReadback {
    private const val Side = 16

    val available: Boolean = Build.VERSION.SDK_INT >= 34 && try {
        System.loadLibrary("liquiddroid_optics")
        true
    } catch (_: LinkageError) {
        false
    } catch (_: SecurityException) {
        false
    }

    /** Called only on the readback worker. Null keeps the existing Bitmap path available. */
    fun read(buffer: HardwareBuffer, count: Int): IntArray? {
        if (!available || count !in 1..16 || buffer.isClosed) return null
        if ((buffer.usage and HardwareBuffer.USAGE_CPU_READ_OFTEN) != HardwareBuffer.USAGE_CPU_READ_OFTEN) {
            return null
        }
        val pixels = IntArray(count * Side * Side)
        return try {
            if (readNative(buffer, count, pixels)) pixels else null
        } catch (_: LinkageError) {
            null
        }
    }

    private external fun readNative(buffer: HardwareBuffer, count: Int, pixels: IntArray): Boolean
}

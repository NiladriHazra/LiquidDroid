package dev.liquiddroid.liquid

/** A bounded, big-endian scene packet. Each builder owns a single buffer. */
internal class ScenePacket {
    private var data = ByteArray(256)
    var size = 0
        private set

    private fun reserve(count: Int): Int {
        val start = size
        val end = start + count
        if (end > data.size) {
            require(end <= LIMIT) { "Scene exceeds 1 MiB" }
            data = data.copyOf(maxOf(end, data.size * 2).coerceAtMost(LIMIT))
        }
        size = end
        return start
    }

    fun writeByte(value: Int) = setByte(reserve(1), value)

    fun setByte(offset: Int, value: Int) {
        data[offset] = value.toByte()
    }

    fun writeInt(value: Int) {
        val i = reserve(4)
        data[i] = (value ushr 24).toByte()
        data[i + 1] = (value ushr 16).toByte()
        data[i + 2] = (value ushr 8).toByte()
        data[i + 3] = value.toByte()
    }

    fun writeShort(value: Int) = setShort(reserve(2), value)

    fun setShort(offset: Int, value: Int) {
        data[offset] = (value ushr 8).toByte()
        data[offset + 1] = value.toByte()
    }

    fun rollback(offset: Int) {
        require(offset in 0..size)
        size = offset
    }

    /** Flags, icon ordinals and child counts are small decimal fields on the wire. */
    fun numberString(value: Int) {
        if (value !in 0..99) return string(value.toString())
        val digits = if (value < 10) 1 else 2
        val start = reserve(2 + digits)
        setShort(start, digits)
        if (digits == 2) setByte(start + 2, '0'.code + value / 10)
        setByte(start + 1 + digits, '0'.code + value % 10)
    }

    fun string(value: String) {
        require(value.length <= 65535) { "Scene text exceeds 65535 UTF-8 bytes" }
        // Most keys, values and option codes are ASCII. For other text use
        // the platform encoder, including its handling of malformed UTF-16.
        val encoded = if (value.all { it.code < 128 }) null else value.encodeToByteArray()
        val count = encoded?.size ?: value.length
        require(count <= 65535) { "Scene text exceeds 65535 UTF-8 bytes" }
        val field = reserve(2 + count)
        setShort(field, count)
        if (encoded == null) {
            for (i in value.indices) data[field + 2 + i] = value[i].code.toByte()
        } else {
            encoded.copyInto(data, field + 2)
        }
    }

    fun snapshot(): ByteArray = data.copyOf(size)

    private companion object {
        const val LIMIT = 1_048_576
    }
}

package com.code.ide.compat

/**
 * Immutable [CharSequence] stored as 8192-char String chunks, so a huge text never needs
 * one contiguous array. Built with [Builder] or [copyOf].
 */
class ChunkedCharSequence private constructor(chunkList: List<String>, private val total: Int) : CharSequence {
    private val chunks: Array<String> = chunkList.toTypedArray()
    private val starts: IntArray = IntArray(chunks.size + 1)

    init {
        var acc = 0
        for (i in chunks.indices) {
            starts[i] = acc
            acc += chunks[i].length
        }
        starts[chunks.size] = acc
    }

    override val length: Int get() = total

    /** Index of the chunk holding [index], or -1 when the search falls out of range. */
    private fun chunkFor(index: Int): Int {
        var lo = 0
        var hi = chunks.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (index < starts[mid]) {
                hi = mid - 1
            } else if (index >= starts[mid + 1]) {
                lo = mid + 1
            } else {
                return mid
            }
        }
        return -1
    }

    override fun get(index: Int): Char {
        if (index < 0 || index >= total) throw IndexOutOfBoundsException("index=$index, length=$total")
        val c = chunkFor(index)
        if (c < 0) throw IndexOutOfBoundsException("index=$index")
        return chunks[c][index - starts[c]]
    }

    /** Copies chars `[start, end)` into [dst] at [dstOffset]. */
    fun getChars(start: Int, end: Int, dst: CharArray, dstOffset: Int) {
        if (start < 0 || end < start || end > total || dstOffset < 0 || dstOffset + end - start > dst.size) {
            throw IndexOutOfBoundsException()
        }
        var pos = start
        var out = dstOffset
        while (pos < end) {
            val c = chunkFor(pos)
            if (c < 0) throw IndexOutOfBoundsException() // unreachable for valid ranges
            val off = pos - starts[c]
            val cnt = minOf(end - pos, chunks[c].length - off)
            chunks[c].toCharArray(dst, out, off, off + cnt)
            pos += cnt
            out += cnt
        }
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
        if (startIndex < 0 || endIndex < startIndex || endIndex > total) throw IndexOutOfBoundsException()
        return Slice(this, startIndex, endIndex - startIndex)
    }

    override fun toString(): String {
        val sb = StringBuilder(total)
        for (chunk in chunks) sb.append(chunk)
        return sb.toString()
    }

    /** Appends chars into fixed-size chunks; [build] returns the finished sequence. */
    class Builder {
        private val buffer = CharArray(CHUNK_SIZE)
        private val chunks = ArrayList<String>()
        private var length = 0
        private var used = 0

        private fun flush() {
            if (used > 0) {
                chunks.add(String(buffer, 0, used))
                used = 0
            }
        }

        fun append(c: Char) {
            buffer[used++] = c
            length++
            if (used == buffer.size) flush()
        }

        /** Appends [count] chars of [src] from [off] (block copy). */
        fun append(src: CharArray, off: Int, count: Int) {
            var o = off
            var left = count
            while (left > 0) {
                val n = minOf(left, buffer.size - used)
                System.arraycopy(src, o, buffer, used, n)
                used += n; length += n; o += n; left -= n
                if (used == buffer.size) flush()
            }
        }

        fun build(): ChunkedCharSequence {
            flush()
            return ChunkedCharSequence(chunks, length)
        }

        private companion object {
            const val CHUNK_SIZE = 8192
        }
    }

    /** A view of `[start, start + length)` of [source]. */
    private class Slice(private val source: CharSequence, private val start: Int, override val length: Int) : CharSequence {
        override fun get(index: Int): Char {
            if (index < 0 || index >= length) throw IndexOutOfBoundsException()
            return source[start + index]
        }

        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
            if (startIndex < 0 || endIndex < startIndex || endIndex > length) throw IndexOutOfBoundsException()
            return Slice(source, start + startIndex, endIndex - startIndex)
        }

        override fun toString(): String {
            val sb = StringBuilder(length)
            for (i in 0 until length) sb.append(get(i))
            return sb.toString()
        }
    }

    companion object {
        /** Returns [cs] itself when already chunked, otherwise a chunked copy. */
        @JvmStatic
        fun copyOf(cs: CharSequence): ChunkedCharSequence {
            if (cs is ChunkedCharSequence) return cs
            val b = Builder()
            if (Chars.blockCopy(cs)) {   // BUF3: kopiowanie blokami 8 Ki zamiast charAt
                val buf = CharArray(8192)
                var pos = 0
                while (pos < cs.length) {
                    val end = minOf(cs.length, pos + buf.size)
                    Chars.get(cs, pos, end, buf)
                    b.append(buf, 0, end - pos)
                    pos = end
                }
                return b.build()
            }
            var i = 0
            while (i < cs.length) {
                b.append(cs[i])
                i++
            }
            return b.build()
        }
    }
}

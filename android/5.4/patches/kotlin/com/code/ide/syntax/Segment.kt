// Syntax engine (M3): Kotlin port of the app's jEdit 5.5 derived engine .
// Behaviour is kept 1:1 (tools/engine_dump.sh --diff against the previous APK must show identical tokens).
package com.code.ide.syntax

/** Line text for the token marker: either a char array window or a window over any CharSequence. */
// @JvmField: pola czyta tools/engine/AppDump.kt z gotowego APK, a silnik sięga do nich przy każdym znaku
class Segment(@JvmField var array: CharArray?, @JvmField var offset: Int, @JvmField var count: Int) : CharSequence {
    private var source: CharSequence? = null

    constructor() : this(null, 0, 0)

    fun charAtAbsolute(index: Int): Char = source?.get(index) ?: array!![index]

    fun endIndex(): Int = offset + count

    fun set(text: CharSequence?, offset: Int, count: Int) {
        if (text == null || offset < 0 || count < 0 || offset + count > text.length) {
            throw IndexOutOfBoundsException("segment $offset+$count")
        }
        source = text
        array = null
        this.offset = offset
        this.count = count
    }

    fun set(array: CharArray?, offset: Int, count: Int) {
        source = null
        this.array = array
        this.offset = offset
        this.count = count
    }

    override val length: Int get() = count

    override fun get(index: Int): Char {
        if (index < 0 || index >= count) throw StringIndexOutOfBoundsException(index)
        return charAtAbsolute(offset + index)
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
        if (startIndex < 0 || endIndex > count || startIndex > endIndex) throw StringIndexOutOfBoundsException(endIndex - startIndex)
        val s = Segment()
        val src = source
        if (src != null) s.set(src, offset + startIndex, endIndex - startIndex) else s.set(array, offset + startIndex, endIndex - startIndex)
        return s
    }

    override fun toString(): String {
        val b = StringBuilder(count)
        for (i in 0 until count) b.append(charAtAbsolute(offset + i))
        return b.toString()
    }
}

/** View of part of a [Segment] (relative to its offset) for regex matching. */
internal class SegmentCharSequence(private val seg: Segment, private val start: Int, private val len: Int) : CharSequence {
    constructor(seg: Segment) : this(seg, 0, seg.count)

    override val length: Int get() = len
    override fun get(index: Int): Char = seg.charAtAbsolute(seg.offset + start + index)
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = SegmentCharSequence(seg, start + startIndex, endIndex - startIndex)

    override fun toString(): String {
        val b = StringBuilder(len)
        for (i in 0 until len) b.append(get(i))
        return b.toString()
    }
}

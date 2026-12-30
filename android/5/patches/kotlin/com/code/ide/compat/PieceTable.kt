package com.code.ide.compat

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.Serializable

/**
 * Piece-table text buffer: the text is a list of pieces pointing into an immutable original
 * and an append-only buffer, so an edit costs O(pieces), not O(document).
 * Pieces are compacted on a background thread when there are too many.
 * Methods are synchronized; only the text is serialized (large texts may spill to a file).
 */
class PieceTable : CharSequence, Serializable {
    // Everything is transient: the stream holds only the text (see writeObject / readObject).
    @Transient private var added = StringBuilder()
    @Transient private var cache: String? = ""
    @Transient private var cacheIdx = -1
    @Transient private var cacheOff = 0
    @Transient private var compactionScheduled = false
    @Transient private var len = IntArray(16)
    @Transient private var mutationVersion = 0L

    /** Number of pieces. */
    @Transient private var n = 0
    @Transient private var original: CharSequence = ""

    /** Duże wstawki (od [BLOCK] znaków) osobno: bez kopii i bez zostawania w [added] po usunięciu. */
    @Transient private var blocks = ArrayList<String?>()

    /** Per piece: source (0 = original, 1 = added, od 2 = [blocks]). */
    @Transient private var src = IntArray(16)
    @Transient private var start = IntArray(16)
    @Transient private var total = 0

    init {
        set("")
    }

    // ---------------------------------------------------------------- pieces

    private fun addPiece(at: Int, source: Int, from: Int, length: Int) {
        if (n == src.size) {
            val cap = n * 2
            src = src.copyOf(cap)
            start = start.copyOf(cap)
            len = len.copyOf(cap)
        }
        if (at < n) {
            System.arraycopy(src, at, src, at + 1, n - at)
            System.arraycopy(start, at, start, at + 1, n - at)
            System.arraycopy(len, at, len, at + 1, n - at)
        }
        src[at] = source
        start[at] = from
        len[at] = length
        n++
    }

    private fun removePiece(at: Int) {
        if (at < n - 1) {
            System.arraycopy(src, at + 1, src, at, n - at - 1)
            System.arraycopy(start, at + 1, start, at, n - at - 1)
            System.arraycopy(len, at + 1, len, at, n - at - 1)
        }
        n--
    }

    /** Index of the piece containing [pos]; leaves its start offset in [cacheOff]. */
    private fun findPiece(pos: Int): Int {
        var i: Int
        var off: Int
        if (cacheIdx >= 0 && cacheIdx < n) {
            i = cacheIdx
            off = cacheOff
        } else {
            i = 0
            off = 0
        }
        if (pos < off) {
            while (i > 0 && pos < off) {
                i--
                off -= len[i]
            }
        } else {
            while (i < n - 1 && pos >= len[i] + off) {
                off += len[i]
                i++
            }
        }
        cacheIdx = i
        cacheOff = off
        return i
    }

    private fun delete(pos: Int, count: Int) {
        cache = null
        var idx = findPiece(pos)
        val rel = pos - cacheOff
        var rest: Int
        if (rel > 0) {
            val tail = len[idx] - rel
            if (count < tail) {
                addPiece(idx + 1, src[idx], start[idx] + rel + count, tail - count)
                len[idx] = rel
                rest = 0
            } else {
                len[idx] = rel
                rest = count - tail
                idx++
            }
        } else {
            rest = count
        }
        while (rest > 0) {
            if (len[idx] <= rest) {
                rest -= len[idx]
                removePiece(idx)
            } else {
                start[idx] += rest
                len[idx] -= rest
                rest = 0
            }
        }
        total -= count
        cacheIdx = -1
    }

    private fun insert(pos: Int, text: String) {
        val count = text.length
        cache = null
        val big = count >= BLOCK
        val source = if (big) 2 + block(text) else 1
        val from = if (big) 0 else added.length
        if (!big) added.append(text)
        val idx = if (pos == total) n else findPiece(pos)
        val rel = if (pos == total) 0 else pos - cacheOff
        val prev = idx - 1
        if (rel > 0) {
            val oldFrom = start[idx]
            val oldLen = len[idx]
            val oldSource = src[idx]
            len[idx] = rel
            addPiece(idx + 1, source, from, count)
            addPiece(idx + 2, oldSource, oldFrom + rel, oldLen - rel)
        } else if (!big && idx > 0 && src[prev] == 1 && start[prev] + len[prev] == from) {
            len[prev] += count
        } else {
            addPiece(idx, source, from, count)
        }
        total += count
        cacheIdx = -1
    }

    /** Miejsce dla dużej wstawki; ten sam napis (cofnij, ponów) zajmuje jedno. */
    private fun block(text: String): Int {
        for (i in blocks.indices) if (blocks[i] === text) return i
        val free = blocks.indexOf(null)
        if (free < 0) { blocks.add(text); return blocks.size - 1 }
        blocks[free] = text
        return free
    }

    /** Zwalnia duże wstawki i oryginał, z których nic nie zostało w tekście. */
    private fun release() {
        if (blocks.isEmpty() && original.length < BLOCK) return
        val used = BooleanArray(blocks.size + 2)
        for (i in 0 until n) used[src[i]] = true
        for (i in blocks.indices) if (!used[i + 2]) blocks[i] = null
        while (blocks.isNotEmpty() && blocks.last() == null) blocks.removeAt(blocks.size - 1)
        if (!used[0]) original = ""
        if (!used[1] && added.isNotEmpty()) added = StringBuilder()
    }

    private fun source(s: Int): CharSequence = when (s) { 0 -> original; 1 -> added; else -> blocks[s - 2]!! }

    /** Napis zajmujący dokładnie kawałek [i] (bez kopii) albo null. */
    private fun whole(i: Int): String? = (if (src[i] == 1) null else source(src[i]) as? String)?.takeIf { start[i] == 0 && len[i] == it.length }

    private fun copyOriginalChars(from: Int, to: Int, dst: CharArray, dstOff: Int) {
        when (val o = original) {
            is String -> o.toCharArray(dst, dstOff, from, to)
            is ChunkedCharSequence -> o.getChars(from, to, dst, dstOff)
            is PieceTable -> o.getChars(from, to, dst, dstOff)
            else -> for (i in from until to) dst[dstOff + i - from] = o[i]
        }
    }

    private fun regionEquals(pos: Int, s: String): Boolean = s == substring(pos, s.length + pos)

    // ------------------------------------------------------------ compaction

    /** Starts a background compaction (original + added -> one chunked original). */
    private fun scheduleCompactionLocked() {
        if (compactionScheduled || n <= MAX_PIECES) return
        compactionScheduled = true
        val version = mutationVersion
        val snapshot = ImmutableSnapshot(
            original, added.toString(), blocks.toList(), src.copyOf(n), start.copyOf(n), len.copyOf(n), total,
        )
        val thread = Thread({
            val chunked = try {
                ChunkedCharSequence.copyOf(snapshot)
            } catch (t: Throwable) {
                null
            }
            synchronized(this) {
                compactionScheduled = false
                if (chunked != null && mutationVersion == version) {
                    original = chunked
                    added.setLength(0)
                    blocks.clear()
                    n = 0
                    total = chunked.length
                    if (total > 0) addPiece(0, 0, 0, total)
                    cache = null
                    cacheIdx = -1
                    cacheOff = 0
                    mutationVersion++
                }
                if (chunked != null && mutationVersion != version && n > MAX_PIECES) {
                    scheduleCompactionLocked()
                }
            }
        }, "PieceTable-Compaction")
        thread.isDaemon = true
        try {
            thread.priority = 1
        } catch (e: SecurityException) {
            // ignored
        }
        thread.start()
    }

    // ------------------------------------------------------------- mutation

    /**
     * Applies an edit already present in [newText] (same text after the edit) at [start] with
     * [before] chars removed and [after] inserted. Returns {removed, inserted}, or null when the
     * table had to be reset to [newText] because the edit did not reproduce it.
     */
    @Synchronized
    fun applyEdit(newText: CharSequence?, start: Int, before: Int, after: Int): Array<String>? {
        if (newText != null && start >= 0 && before >= 0 && after >= 0 &&
            start + before <= total && start + after <= newText.length
        ) {
            val end = start + before
            val removed = substring(start, end)
            val inserted = newText.subSequence(start, start + after).toString()
            try {
                replace(start, before, inserted)
                if (total == newText.length && regionEquals(start, inserted)) {
                    return arrayOf(removed, inserted)
                }
            } catch (e: RuntimeException) {
                // fall through to the full reset
            }
            set(newText)
            return null
        }
        throw IndexOutOfBoundsException("edit $start, before=$before, after=$after")
    }

    @Synchronized
    fun replace(start: Int, count: Int, text: CharSequence?) {
        if (start >= 0 && count >= 0 && start + count <= total) {
            val s = text?.toString() ?: ""
            if (count > 0) { delete(start, count); if (count >= BLOCK) release() }
            if (s.isNotEmpty()) insert(start, s)
            mutationVersion++
            if (n > MAX_PIECES) scheduleCompactionLocked()
            return
        }
        throw IndexOutOfBoundsException("replace $start+$count, length $total")
    }

    /** Replaces `[start, start + count)` with `text[from, to)`. */
    @Synchronized
    fun replace(start: Int, count: Int, text: CharSequence?, from: Int, to: Int) {
        if (text != null && from >= 0 && to >= from && to <= text.length) {
            replace(start, count, if (text is String) text.substring(from, to) else StringBuilder(to - from).append(text, from, to).toString())
            return
        }
        throw IndexOutOfBoundsException("ins $from..$to")
    }

    @Synchronized
    fun set(text: CharSequence?) {
        var cs: CharSequence = text ?: ""
        if (cs !is String && cs !is ChunkedCharSequence) cs = ChunkedCharSequence.copyOf(cs)
        original = cs
        added.setLength(0)
        blocks.clear()
        n = 0
        total = original.length
        if (total > 0) addPiece(n, 0, 0, total)
        cache = original as? String
        cacheIdx = -1
        cacheOff = 0
        mutationVersion++
    }

    @Synchronized
    fun set(text: String?) {
        set(text as CharSequence?)
    }

    // ----------------------------------------------------------------- reads

    @get:Synchronized
    override val length: Int
        get() = total

    /** Licznik zmian (rośnie przy każdej mutacji); BUF3: porównanie treści bez materializacji Stringa. */
    @Synchronized
    fun version(): Long = mutationVersion

    /**
     * BUF3: niezmienna kopia treści bez jednego dużego Stringa: po otwarciu pliku (jeden kawałek z oryginału) –
     * sam oryginał (bez kopii), po edycjach – kopia w kawałkach 8 Ki ([ChunkedCharSequence]).
     */
    @Synchronized
    fun frozen(): CharSequence {
        if (n == 0) return ""
        if (n == 1 && src[0] == 0 && start[0] == 0 && len[0] == original.length &&
            (original is String || original is ChunkedCharSequence)) return original
        cache?.let { return it }
        return ChunkedCharSequence.copyOf(this)
    }

    @Synchronized
    override fun get(index: Int): Char {
        if (index >= 0 && index < total) {
            val i = findPiece(index)
            val p = start[i] + (index - cacheOff)
            return source(src[i])[p]
        }
        throw IndexOutOfBoundsException("index $index, length $total")
    }

    /** Copies chars `[start, end)` into [dst] at [dstOffset]. */
    @Synchronized
    fun getChars(start: Int, end: Int, dst: CharArray, dstOffset: Int) {
        if (start >= 0 && end <= total && start <= end && dstOffset >= 0 && dstOffset + end - start <= dst.size) {
            if (start == end) return
        } else {
            throw IndexOutOfBoundsException("range $start..$end, length $total")
        }
        var i = findPiece(start)
        var off = cacheOff
        var pos = start
        while (pos < end) {
            val rel = pos - off
            val from = this.start[i] + rel
            val cnt = minOf(len[i] - rel, end - pos)
            val out = dstOffset + pos - start
            if (src[i] == 0) {
                copyOriginalChars(from, from + cnt, dst, out)
            } else if (src[i] == 1) {
                added.toCharArray(dst, out, from, from + cnt)
            } else {
                blocks[src[i] - 2]!!.toCharArray(dst, out, from, from + cnt)
            }
            pos += cnt
            off += len[i]
            i++
        }
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = substring(startIndex, endIndex)

    @Synchronized
    fun substring(start: Int, end: Int): String {
        if (start >= 0 && end <= total && start <= end) {
            if (start == end) return ""
            if (start == 0 && end == total) return toString()
        } else {
            throw IndexOutOfBoundsException("range $start..$end, length $total")
        }
        var i = findPiece(start)
        var off = cacheOff
        if (off == start && len[i] == end - start) whole(i)?.let { return it }
        val sb = StringBuilder(end - start)
        var pos = start
        while (pos < end) {
            val rel = pos - off
            val from = this.start[i] + rel
            val cnt = minOf(len[i] - rel, end - pos)
            sb.append(source(src[i]), from, from + cnt)
            pos += cnt
            off += len[i]
            i++
        }
        return sb.toString()
    }

    @Synchronized
    override fun toString(): String {
        cache?.let { return it }
        if (n == 1) whole(0)?.let { cache = it; return it }
        val sb = StringBuilder(total)
        for (i in 0 until n) {
            sb.append(source(src[i]), start[i], start[i] + len[i])
        }
        cache = sb.toString()
        return cache!!
    }

    // ---------------------------------------------------------- serialization

    // BUF3: plik wymiany ostatniego zapisu; ten sam stan treści (mutationVersion) = ten sam plik, bez ponownego zapisu
    @Transient private var spillPath: String? = null
    @Transient private var spillVersion = -1L

    /** Odczyt stanu nie znalazł całej treści (brak pliku wymiany, inna długość): tekst jest pusty, choć nie powinien. */
    @Transient internal var lost = false
        private set

    /** Plik wymiany ostatniego zapisu stanu (null – tekst w strumieniu). */
    internal fun spillFile(): String? = spillPath

    /** BUF3: strumieniowo z kawałków (bez toString() całości i bez tablicy bajtów). */
    private fun spillTo(dir: File, text: CharSequence): File {
        dir.mkdirs()
        val f = File(dir, "spill_" + System.nanoTime() + "_" + System.identityHashCode(this) + ".txt")
        val file = FileOutputStream(f)
        java.io.BufferedWriter(java.io.OutputStreamWriter(file, Charsets.UTF_8), 65536).use { w ->
            val buf = CharArray(8192)
            var pos = 0
            while (pos < text.length) {
                val end = minOf(text.length, pos + buf.size)
                Chars.get(text, pos, end, buf)
                w.write(buf, 0, end - pos)
                pos = end
            }
            w.flush()
            file.fd.sync()   // stan wskazuje ten plik: ma być na dysku przed nim
        }
        return f
    }

    /** Duży tekst zmieniony od ostatniego zapisu stanu: zapis stanu napisałby cały plik wymiany w wątku interfejsu. */
    internal fun spillPending(): Boolean = synchronized(this) { spillDir != null && total > SPILL_LATER && spillVersion != mutationVersion }

    /** Plik wymiany z innego wątku; tekst zmieniony w trakcie zostaje do następnego razu. */
    internal fun spillNow() {
        val dir = spillDir ?: return
        var at = 0L
        val copy = synchronized(this) { at = mutationVersion; frozen() }
        val f = try { spillTo(dir, copy) } catch (e: IOException) { return }
        synchronized(this) { if (at == mutationVersion) { spillPath = f.absolutePath; spillVersion = at } else f.delete() }
    }

    @Synchronized
    @Throws(IOException::class)
    private fun writeObject(out: ObjectOutputStream) {
        out.defaultWriteObject()
        val dir = spillDir
        if (dir != null && total > SPILL_THRESHOLD) {
            try {
                val prev = spillPath
                val path = if (prev != null && spillVersion == mutationVersion && File(prev).length() > 0) {
                    File(prev).setLastModified(System.currentTimeMillis())   // pruneSpills zostawia świeże pliki
                    prev
                } else {
                    val f = spillTo(dir, this)
                    spillPath = f.absolutePath
                    spillVersion = mutationVersion
                    f.absolutePath
                }
                out.writeBoolean(true)
                out.writeObject(path)
                out.writeInt(total)
                return
            } catch (ignored: IOException) {
                // no space / permission: write the text into the stream instead
            }
        }
        out.writeBoolean(false)
        out.writeObject(toString())
    }

    @Throws(IOException::class, ClassNotFoundException::class)
    private fun readObject(inp: ObjectInputStream) {
        inp.defaultReadObject()
        added = StringBuilder()
        blocks = ArrayList()
        src = IntArray(16)
        start = IntArray(16)
        len = IntArray(16)
        cacheIdx = -1
        var spilled: String? = null
        val text: CharSequence = if (inp.readBoolean()) {
            val path = inp.readObject() as String
            val expected = inp.readInt()
            readSpill(path, expected).also { if (it.length > 0) spilled = path; lost = it.length != expected }
        } else {
            inp.readObject() as String
        }
        set(text)
        if (spilled != null) { spillPath = spilled; spillVersion = mutationVersion }   // niezmieniona karta: ten sam plik
    }

    // ----------------------------------------------------------- nested types

    /** Immutable copy of the piece list, read by the compaction thread without the lock. */
    private class ImmutableSnapshot(
        private val original: CharSequence,
        private val added: String,
        private val blocks: List<String?>,
        private val src: IntArray,
        private val start: IntArray,
        private val len: IntArray,
        private val total: Int,
    ) : CharSequence {
        private val offsets = IntArray(len.size + 1)

        init {
            for (i in len.indices) offsets[i + 1] = offsets[i] + len[i]
        }

        override val length: Int get() = total

        override fun get(index: Int): Char {
            if (index >= 0 && index < total) {
                var hi = len.size - 1
                var lo = 0
                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    if (index < offsets[mid]) {
                        hi = mid - 1
                    } else if (index >= offsets[mid + 1]) {
                        lo = mid + 1
                    } else {
                        val p = start[mid] + index - offsets[mid]
                        return when (src[mid]) { 0 -> original[p]; 1 -> added[p]; else -> blocks[src[mid] - 2]!![p] }
                    }
                }
                throw IndexOutOfBoundsException("index=$index")
            }
            throw IndexOutOfBoundsException("index=$index")
        }

        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
            if (startIndex >= 0 && endIndex >= startIndex && endIndex <= total) {
                val sb = StringBuilder(endIndex - startIndex)
                for (i in startIndex until endIndex) sb.append(get(i))
                return sb.toString()
            }
            throw IndexOutOfBoundsException()
        }
    }


    companion object {
        private const val serialVersionUID = 1L
        private const val MAX_PIECES = 2048
        private const val BLOCK = 65536

        private const val SPILL_LATER = 1_000_000
        /** Above this many chars the text is spilled to a file when serialized (needs [spillDir]). */
        const val SPILL_THRESHOLD = 65536

        /** Directory for spill files; null = always write into the stream. */
        @JvmField @Volatile var spillDir: File? = null

        /**
         * AUD-B: pliki wymiany, do których nie odwołuje się żadna otwarta karta ([live]) i starsze niż [minAgeMs]
         * (kopia zapasowa tabs.dat.bak może jeszcze wskazywać nieco starszy plik). Zwraca liczbę usuniętych.
         */
        @JvmStatic
        fun pruneSpills(live: Collection<String>, minAgeMs: Long = 3600_000L): Int {
            val dir = spillDir ?: return 0
            val keep = live.mapNotNull { try { File(it).canonicalPath } catch (e: Exception) { null } }.toSet()
            val old = System.currentTimeMillis() - minAgeMs
            var n = 0
            dir.listFiles()?.forEach { f ->
                if (f.name.startsWith("spill_") && f.lastModified() < old && f.canonicalPath !in keep && f.delete()) n++
            }
            return n
        }



        @JvmStatic
        fun of(text: CharSequence): PieceTable {
            val p = PieceTable()
            p.set(text)
            return p
        }

        @JvmStatic
        fun of(text: String): PieceTable = of(text as CharSequence)

        /** BUF3: plik wymiany → ChunkedCharSequence (bez jednego dużego Stringa); "" przy błędzie lub innej długości. */
        private fun readSpill(path: String, expectedChars: Int): CharSequence {
            try {
                // audyt 2.2.0: tylko plik spill_* z katalogu wymiany (ścieżka pochodzi z tabs.dat)
                val dir = spillDir ?: return ""
                val f = File(path).canonicalFile
                if (f.parentFile != dir.canonicalFile || !f.name.startsWith("spill_") || !f.name.endsWith(".txt")) return ""
                val b = ChunkedCharSequence.Builder()
                java.io.InputStreamReader(FileInputStream(f), Charsets.UTF_8).use { r ->
                    val buf = CharArray(8192)
                    while (true) {
                        val k = r.read(buf)
                        if (k < 0) break
                        b.append(buf, 0, k)
                    }
                }
                val t = b.build()
                return if (t.length != expectedChars) "" else t
            } catch (e: Exception) {
                return ""
            }
        }
    }
}

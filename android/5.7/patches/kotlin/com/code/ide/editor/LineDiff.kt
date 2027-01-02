package com.code.ide.editor

import com.code.ide.text.Chars

/** Różnice między dwoma tekstami co do wiersza (algorytm Myersa) i cofanie jednej z nich. Bez zależności od Androida (testy hosta). */
class LineDiff(val old: CharSequence, val new: CharSequence) {
    /** Wiersze [oldStart]–[oldEnd] tekstu [old] zastąpione wierszami [newStart]–[newEnd] tekstu [new]; koniec wyłącznie, jedna strona może być pusta. */
    data class Change(val oldStart: Int, val oldEnd: Int, val newStart: Int, val newEnd: Int)

    /** Wiersz zestawienia: [change] – numer zmiany albo -1; [line] – numer wiersza; w [GAP] liczba pominiętych. */
    data class Row(val kind: Int, val line: Int, val change: Int = -1)

    /** Początki i skróty wierszy; inaczej niż w numeracji edytora pusty tekst po ostatnim `\n` też jest wierszem, więc widać jego brak na końcu pliku. */
    class Lines(text: CharSequence) {
        private var starts = IntArray(64)
        internal var hashes = LongArray(64); private set
        private var size = 0

        init {
            val buffer = CharArray(minOf(8192, text.length)); var hash = SEED; var start = 0; var at = 0
            fun add(next: Int) {
                if (size + 1 >= starts.size) { starts = starts.copyOf(size * 2 + 2); hashes = hashes.copyOf(size * 2 + 2) }
                starts[size] = start; hashes[size++] = hash
                start = next; hash = SEED
            }
            while (at < text.length) {
                val end = minOf(text.length, at + buffer.size)
                Chars.get(text, at, end, buffer)
                for (i in at until end) { val c = buffer[i - at]; if (c == '\n') add(i + 1) else hash = hash * 1000003 xor c.code.toLong() }
                at = end
            }
            add(text.length + 1)
            starts[size] = start
            hashes = hashes.copyOf(size)
        }

        fun count() = size
        fun start(line: Int) = starts[line]
        fun length(line: Int) = starts[line + 1] - starts[line] - 1
    }

    val oldLines = Lines(old)
    val newLines = Lines(new)
    val changes: List<Change> = compare()
    val removed = changes.sumOf { it.oldEnd - it.oldStart }
    val added = changes.sumOf { it.newEnd - it.newStart }

    private fun compare(): List<Change> {
        val a = oldLines.hashes; val b = newLines.hashes
        var head = 0
        while (head < a.size && head < b.size && a[head] == b[head]) head++
        var tail = 0
        while (tail < minOf(a.size, b.size) - head && a[a.size - 1 - tail] == b[b.size - 1 - tail]) tail++
        val n = a.size - head - tail; val m = b.size - head - tail
        if (n == 0 && m == 0) return emptyList()
        if (n == 0 || m == 0) return listOf(slide(a, b, Change(head, head + n, head, head + m)))
        // krok d: najdalszy wiersz na każdej przekątnej; zapamiętane kroki prowadzą z powrotem
        val max = minOf(n + m, MAX_STEPS)
        val v = IntArray(2 * max + 3)
        val steps = ArrayList<IntArray>()
        var found = false
        var d = 0
        while (d <= max && !found) {
            for (k in -d..d step 2) {
                var x = if (k == -d || k != d && v[max + k] < v[max + k + 2]) v[max + k + 2] else v[max + k] + 1
                while (x < n && x - k < m && x - k >= 0 && a[head + x] == b[head + x - k]) x++
                v[max + k + 1] = x
                if (x >= n && x - k >= m) { found = true; break }
            }
            steps.add(v.copyOfRange(max - d + 1, max + d + 2))
            d++
        }
        if (!found) return listOf(Change(head, head + n, head, head + m))   // teksty prawie bez wspólnych wierszy
        val out = ArrayList<Change>()
        var x = n; var y = m
        for (s in steps.size - 1 downTo 1) {
            val k = x - y; val before = steps[s - 1]
            fun at(k: Int) = before.getOrElse(k + s - 1) { -1 }
            val down = k == -s || k != s && at(k - 1) < at(k + 1)
            val px = if (down) at(k + 1) else at(k - 1)
            val py = px - if (down) k + 1 else k - 1
            val last = out.lastOrNull()
            val one = Change(head + px, head + px + if (down) 0 else 1, head + py, head + py + if (down) 1 else 0)
            if (last != null && last.oldStart == one.oldEnd && last.newStart == one.newEnd) out[out.size - 1] = Change(one.oldStart, last.oldEnd, one.newStart, last.newEnd)
            else out.add(one)
            x = px; y = py
        }
        return out.reversed().let { all -> all.mapIndexed { i, c -> slide(a, b, c, all.getOrNull(i + 1)) } }
    }

    /** Sam dopisany albo usunięty blok przesunięty jak najniżej: razem ze swoim nawiasem zamykającym, a nie z poprzednim. */
    private fun slide(a: LongArray, b: LongArray, c: Change, next: Change? = null): Change {
        var by = 0
        val oldEnd = next?.let { it.oldStart - 1 } ?: a.size; val newEnd = next?.let { it.newStart - 1 } ?: b.size
        if (c.oldStart == c.oldEnd) while (c.newEnd + by < newEnd && b[c.newStart + by] == b[c.newEnd + by]) by++
        else if (c.newStart == c.newEnd) while (c.oldEnd + by < oldEnd && a[c.oldStart + by] == a[c.oldEnd + by]) by++
        return Change(c.oldStart + by, c.oldEnd + by, c.newStart + by, c.newEnd + by)
    }

    /** Zmiany z [CONTEXT] wierszami dookoła; dłuższe przerwy jako jeden wiersz. */
    fun rows(): List<Row> {
        val out = ArrayList<Row>()
        var at = 0   // pierwszy jeszcze niepokazany wiersz [new]
        for ((i, c) in changes.withIndex()) {
            val from = maxOf(at, c.newStart - CONTEXT)
            if (from - at == 1) out.add(Row(SAME, at)) else if (from > at) out.add(Row(GAP, from - at))
            for (n in from until c.newStart) out.add(Row(SAME, n))
            out.add(Row(HEAD, i, i))
            for (n in c.oldStart until c.oldEnd) out.add(Row(OLD, n, i))
            for (n in c.newStart until c.newEnd) out.add(Row(NEW, n, i))
            at = minOf(c.newEnd + CONTEXT, changes.getOrNull(i + 1)?.newStart ?: newLines.count())
            for (n in c.newEnd until at) out.add(Row(SAME, n))
        }
        val left = newLines.count() - at
        if (left == 1) out.add(Row(SAME, at)) else if (left > 1) out.add(Row(GAP, left))
        return out
    }

    /** Zmieniony fragment pary podobnych wierszy, od początku wiersza: [od, do w [old], do w [new]]; null – bez pary albo wiersze niepodobne. */
    fun inner(row: Row): IntArray? {
        val c = changes.getOrNull(row.change) ?: return null
        val n = row.line - if (row.kind == OLD) c.oldStart else c.newStart
        if (c.oldStart + n >= c.oldEnd || c.newStart + n >= c.newEnd) return null
        val x = line(old, oldLines, c.oldStart + n).trimEnd(); val y = line(new, newLines, c.newStart + n).trimEnd()
        val indent = minOf(x.length - x.trimStart().length, y.length - y.trimStart().length)
        val (from, oldEnd, newEnd) = SearchReplace.diffRange(x, y)
        val common = from - minOf(from, indent) + x.length - oldEnd
        return if (common * 3 >= maxOf(x.length, y.length) - indent) intArrayOf(from, oldEnd, newEnd) else null
    }

    private fun line(text: CharSequence, lines: Lines, n: Int) = text.subSequence(lines.start(n), lines.start(n) + lines.length(n))

    /** Zmiana tekstu [new], po której zmiana [c] wraca do postaci z [old]. */
    fun revert(c: Change): LineComments.Edit {
        fun end(lines: Lines, n: Int) = lines.start(n) + lines.length(n)
        val text = if (c.oldStart == c.oldEnd) "" else old.subSequence(oldLines.start(c.oldStart), end(oldLines, c.oldEnd - 1)).toString()
        fun edit(from: Int, to: Int, t: String) = LineComments.Edit(from, to, t, from, from)
        return when {
            c.oldStart < c.oldEnd && c.newStart < c.newEnd -> edit(newLines.start(c.newStart), end(newLines, c.newEnd - 1), text)
            c.newStart < c.newEnd ->   // dopisane wiersze znikają razem z jednym końcem wiersza
                if (c.newEnd < newLines.count()) edit(newLines.start(c.newStart), newLines.start(c.newEnd), "")
                else edit(maxOf(0, newLines.start(c.newStart) - 1), new.length, "")
            c.newStart < newLines.count() -> edit(newLines.start(c.newStart), newLines.start(c.newStart), text + "\n")
            else -> edit(new.length, new.length, "\n" + text)
        }
    }

    companion object {
        const val SAME = 0
        const val OLD = 1
        const val NEW = 2
        const val HEAD = 3
        const val GAP = 4
        private const val SEED = 1125899906842597L
        private const val CONTEXT = 3
        /** Więcej różnych wierszy to jedna duża zmiana: pamięć rośnie z kwadratem liczby kroków. */
        private const val MAX_STEPS = 1500
    }
}

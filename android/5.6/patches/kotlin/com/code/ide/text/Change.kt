// Port of com.code.ide.document (M2): undo/redo change, encodings, undo budget, highlight span.
package com.code.ide.text

import java.io.DataInput
import java.io.DataOutput
import java.util.Vector

class Change(private var start: Int, private var oldText: String, private var newText: String) {
    private var type: ChangeType = when {
        oldText.isEmpty() && newText.isNotEmpty() -> ChangeType.ADD
        oldText.isNotEmpty() && newText.isEmpty() -> ChangeType.REMOVE
        oldText.isNotEmpty() && newText.isNotEmpty() -> ChangeType.REPLACE
        else -> ChangeType.NONE
    }

    /** TAG2: zmiany jednej edycji pary tagów mają wspólny numer grupy (0 = zwykła zmiana); cofanie i ponawianie obejmuje całą grupę. */
    private var group: Long = 0L
    fun getGroup(): Long = group
    /** Krok, na którym stoi zapisana treść: następne znaki to nowy krok, więc cofanie się na nim zatrzymuje. */
    internal var closed = false
    fun setGroup(value: Long) { group = value }

    fun getStart(): Int = start
    fun getOldText(): String = oldText
    fun getNewText(): String = newText
    fun getType(): ChangeType = type

    /** Merges a following [compatible] change (typing or deleting one character at a time). */
    fun add(next: Change) {
        if (type == ChangeType.ADD && next.type == ChangeType.ADD) newText += next.newText
        if (type == ChangeType.REMOVE && next.type == ChangeType.REMOVE) {
            oldText = next.oldText + oldText
            start = next.start
        }
    }

    /** True when [next] continues this change: one non-whitespace character typed after it, or deleted before it. */
    fun compatible(next: Change): Boolean = !closed && group == next.group && oldText.length + newText.length < LONG && (
        (type == ChangeType.ADD && next.type == ChangeType.ADD && next.newText.length == 1 &&
            !Character.isWhitespace(next.newText[0]) && start + newText.length == next.start) ||
            (type == ChangeType.REMOVE && next.type == ChangeType.REMOVE && next.oldText.length == 1 &&
                !Character.isWhitespace(next.oldText[0]) && next.start + next.oldText.length == start))

    enum class ChangeType { NONE, ADD, REMOVE, REPLACE }

    internal fun save(out: DataOutput) { out.writeInt(start); out.text(oldText); out.text(newText); out.writeLong(group) }

    companion object {
        internal fun restore(inp: DataInput) = Change(inp.readInt(), inp.text(), inp.text()).also { it.group = inp.readLong() }

        private const val LONG = 4_000   // do dużej wklejki nic się nie dołącza: każdy znak kopiowałby ją całą
    }
}

/** TAG2: numer grupy dla zmian zapisywanych w historii teraz (ustawia edycja pary tagów; 0 = brak grupy). */
object UndoGroups {
    @Volatile var current = 0L

    private var last = 0L

    /** Nowy numer grupy (rosnący, niezerowy). */
    @Synchronized fun next(): Long { last = maxOf(last + 1, System.nanoTime()); return last }
}

/** Kodowanie dokumentu: zawsze UTF-8 (od 2.0.0 bez wyboru) albo rozpoznane z pliku ([DocumentIo]). */
class Encoding(private var javaName: String, private var humanName: String, private var bom: BOM) {
    constructor(javaName: String, humanName: String) : this(javaName, humanName, BOM.NONE)

    fun getBom(): BOM = bom
    fun getJavaName(): String = javaName
    fun getHumanName(): String = if (bom != BOM.NONE) "$humanName (BOM)" else humanName

    // Kolejność jest częścią zapisanych kart ([TabsFile]).
    enum class BOM { NONE, UTF_32_BE, UTF_32_LE, UTF_16_BE, UTF_16_LE, UTF_8 }

    companion object {

        fun utf8() = Encoding("UTF8", "UTF-8")
    }
}

/** Keeps undo + redo text within a character budget, dropping the oldest changes first. */
object UndoBudget {
    private fun cost(c: Change?): Long = if (c == null) 0L else (c.getOldText().length + c.getNewText().length).toLong()

    /** Budżet [base] ponad dwie największe zmiany: wycięcie i wklejenie całego dużego pliku zawsze da się cofnąć. */
    fun limit(undo: Vector<Change>, base: Int): Int {
        var a = 0L; var b = 0L
        for (c in undo) { val n = cost(c); if (n > a) { b = a; a = n } else if (n > b) b = n }
        return minOf(base + a + b, Int.MAX_VALUE.toLong()).toInt()
    }

    fun trim(undo: Vector<Change>, redo: Vector<Change>, budget: Int) {
        val limit = budget.coerceAtLeast(0)
        var total = undo.sumOf { cost(it) } + redo.sumOf { cost(it) }
        while (total > limit && (undo.isNotEmpty() || redo.isNotEmpty())) {
            total -= cost((if (undo.isNotEmpty()) undo else redo).removeAt(0))
        }
    }
}

// Port of com.code.ide.document (M2): undo/redo change, encodings, undo budget, highlight span.
// Serialized inside tabs.dat (open tabs): class names, field names/types and serialVersionUID unchanged.
package com.code.ide.document

import android.content.Context
import android.text.TextPaint
import android.text.style.CharacterStyle
import java.io.Serializable
import java.util.Vector

class Change(private var start: Int, private var oldText: String, private var newText: String) : Serializable {
    private var type: ChangeType = when {
        oldText.isEmpty() && newText.isNotEmpty() -> ChangeType.ADD
        oldText.isNotEmpty() && newText.isEmpty() -> ChangeType.REMOVE
        oldText.isNotEmpty() && newText.isNotEmpty() -> ChangeType.REPLACE
        else -> ChangeType.NONE
    }

    /** TAG2: zmiany jednej edycji pary tagów mają wspólny numer grupy (0 = zwykła zmiana); cofanie i ponawianie obejmuje całą grupę. */
    private var group: Long = 0L
    fun getGroup(): Long = group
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
    fun compatible(next: Change): Boolean = group == next.group && (
        (type == ChangeType.ADD && next.type == ChangeType.ADD && next.newText.length == 1 &&
            !Character.isWhitespace(next.newText[0]) && start + newText.length == next.start) ||
            (type == ChangeType.REMOVE && next.type == ChangeType.REMOVE && next.oldText.length == 1 &&
                !Character.isWhitespace(next.oldText[0]) && next.start + next.oldText.length == start))

    // Order matters for nothing persistent (enums serialize by name) but matches the old ordinals.
    enum class ChangeType { NONE, ADD, REMOVE, REPLACE }

    companion object {
        private const val serialVersionUID = 723213576695176167L
    }
}

/** TAG2: numer grupy dla zmian zapisywanych w historii teraz (ustawia edycja pary tagów; 0 = brak grupy). */
object UndoGroups {
    @JvmField @Volatile var current = 0L

    private var last = 0L

    /** Nowy numer grupy (rosnący, niezerowy). */
    @JvmStatic @Synchronized fun next(): Long { last = maxOf(last + 1, System.nanoTime()); return last }
}

class Encoding : CharSequence, Serializable {
    private var bom: BOM
    private var humanName: String
    private var javaName: String

    constructor(javaName: String, humanName: String) : this(javaName, humanName, BOM.NONE)

    constructor(javaName: String, humanName: String, bom: BOM) {
        this.javaName = javaName
        this.humanName = humanName
        this.bom = bom
    }

    /** [bom] by name; the old code mapped "UTF_32_LE" to UTF_32_BE and never matched "UTF_32_BE". */
    constructor(javaName: String, humanName: String, bom: String?) :
        this(javaName, humanName, BOM.values().firstOrNull { it.name == bom } ?: BOM.NONE)

    fun changeTo(index: Int) {
        val e = encodings[index]
        humanName = e.humanName
        javaName = e.javaName
        bom = e.bom
    }

    fun clone(): Encoding = Encoding(javaName, humanName, bom)
    fun getBom(): BOM = bom
    fun getJavaName(): String = javaName
    fun getHumanName(): String = if (bom != BOM.NONE) "$humanName (BOM)" else humanName

    override val length: Int get() = humanName.length
    override fun get(index: Int): Char = humanName[index]
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = humanName.subSequence(startIndex, endIndex)
    override fun toString(): String = getHumanName()

    // Order kept: ordinals are part of the saved state.
    enum class BOM { NONE, UTF_32_BE, UTF_32_LE, UTF_16_BE, UTF_16_LE, UTF_8 }

    companion object {
        private const val serialVersionUID = -1382788588721415465L

        @JvmField
        val encodings = arrayOf(   // 2.0.0: no encoding choice (list kept for the old dialogs' indexes)
            Encoding("UTF8", "UTF-8"),
            Encoding("UTF8", "UTF-8", BOM.UTF_8),
        )

        @JvmStatic
        fun getDefaultEncoding(context: Context): Encoding = encodings[0].clone()   // 2.0.0: always UTF-8

        @JvmStatic
        fun byHumanName(name: String?): Encoding = encodings.firstOrNull { it.getHumanName() == name } ?: encodings[0]

        @JvmStatic
        fun getEncodingHumanNames(): Array<CharSequence> = Array(encodings.size) { encodings[it].getHumanName() }
    }
}

/** Keeps undo + redo text within a character budget, dropping the oldest changes first. */
object UndoBudget {
    private fun cost(c: Change?): Long = if (c == null) 0L else (c.getOldText().length + c.getNewText().length).toLong()

    @JvmStatic
    fun trim(undo: Vector<Change>, redo: Vector<Change>, budget: Int) {
        val limit = budget.coerceAtLeast(0)
        var total = undo.sumOf { cost(it) } + redo.sumOf { cost(it) }
        while (total > limit && (undo.isNotEmpty() || redo.isNotEmpty())) {
            total -= cost((if (undo.isNotEmpty()) undo else redo).removeAt(0))
        }
    }
}

class SyntaxHighlightSpan(@JvmField var mColor: Int) : CharacterStyle(), Serializable {
    override fun updateDrawState(tp: TextPaint) {
        tp.color = mColor
    }

    companion object {
        private const val serialVersionUID = 218554000863866749L
    }
}

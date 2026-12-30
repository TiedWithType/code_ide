// Java-serialized in tabs.dat (open tabs): class name, field names/types (transient included) and
// serialVersionUID must stay stable between 2.x releases (tools/serial_compat.sh).
package com.code.ide.document

import com.code.ide.preview.ContentPreview
import com.code.ide.util.AppLog

import android.content.Context
import android.text.Spannable
import android.widget.EditText
import com.code.ide.document.Encoding.BOM
import com.code.ide.editor.Words
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.theme.Theme
import com.code.ide.ui.AppText
import com.code.ide.document.DocumentStreamWriter
import com.code.ide.document.LargeFileGuard
import com.code.ide.compat.LineIndex
import com.code.ide.compat.PieceTable
import com.code.ide.textops.WordCount
import com.code.ide.syntax.HighlightLines
import com.code.ide.syntax.HighlightSink
import com.code.ide.syntax.Highlighter
import com.code.ide.syntax.LineContextCache
import com.code.ide.syntax.Mode
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.ParserRuleSet
import com.code.ide.syntax.PredictContext
import com.code.ide.syntax.Segment
import com.code.ide.syntax.TokenMarker
import com.code.ide.util.Prefs
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStreamWriter
import java.io.Serializable
import java.util.Vector

class Document private constructor() : Serializable {
    // context at the start of each line (1.0.0: ArrayList<LineContext>); transient, not part of the saved state
    @Transient private var baseToken: LineContextCache? = null
    private var bom: BOM = BOM.NONE
    @JvmField protected var changed = false
    private var clearNext = false
    @JvmField protected var encodingHumanName: String? = null
    @JvmField protected var encodingJavaName: String? = null
    @Transient private var indexedText: CharSequence? = null
    private var lastSHLineEnd = 0
    private var lastSHLineStart = 0
    @Transient private var lineIndex: LineIndex? = null
    private var mFile: FSFile? = null
    @Transient private var mMode: Mode? = null
    @Transient private var mTokenMarker: TokenMarker? = null
    /** SYN2b: tryb wybrany ręcznie (z listy) – zapisywany z kartą (pole dodane; stare strumienie dają null), by po restarcie nie wracało zgadywanie. */
    private var forcedMode: String? = null
    /** EOL1: końce linii pliku ([LineBreaks]); null = karta sprzed 3.3.0, wtedy z pliku przy zapisie. Pole dodane, jak forcedMode. */
    private var lineBreak: String? = null
    private var redo: Vector<Change> = Vector()
    private var scrollPositionX = 0
    private var scrollPositionY = 0
    private var selectionEnd = 0
    private var selectionStart = 0
    @JvmField protected var text: PieceTable = PieceTable.of("")
    private var undo: Vector<Change> = Vector()

    /** Pusty dokument UTF-8. */
    constructor(context: Context) : this(null, Encoding.utf8()) {
        lineBreak = LineBreaks.LINUX   // nowy plik
    }

    constructor(file: FSFile?, encoding: Encoding) : this() {
        mFile = file
        encodingJavaName = encoding.getJavaName()
        encodingHumanName = encoding.getHumanName()
        bom = encoding.getBom()
    }

    // --- file -------------------------------------------------------------------------------------------------

    fun getFile(): FSFile? = mFile
    /** Nowy plik karty: tryb dobrany automatycznie (nazwa/treść) dobierany od nowa; ręczny wybór zostaje (np. „Zapisz jako” po wyborze HTML). */
    fun setFile(file: FSFile?) {
        val renamed = file?.getName() != mFile?.getName()
        mFile = file
        if (renamed && forcedMode == null) resetSyntax(false)
    }

    /** SYN2f: wykrywanie trybu od nowa; [manual] = także ręczny wybór (pusta karta ponownie użyta dla otwieranego pliku). */
    fun resetSyntax(manual: Boolean) {
        if (manual) forcedMode = null
        autoGenPlus1 = 0
        mMode = null; mTokenMarker = null; predictedAt = -1; predictable = true; clearNext = true
    }
    fun getName(): String = mFile?.getName() ?: AppText.untitled()
    fun getPath(): String? = mFile?.getPath()

    fun getExtension(): String? {
        val name = mFile?.getName() ?: return null
        return if (name.contains('.')) name.substring(name.lastIndexOf('.') + 1) else null
    }

    fun isLocal(): Boolean {
        val fs = mFile?.fileSystem ?: return true
        return fs is LocalFileSystem
    }

    override fun toString(): String = if (changed) getName() + " *" else getName()

    // --- encoding ---------------------------------------------------------------------------------------------

    fun getHumanEncoding(): CharSequence? = encodingHumanName

    /** Not Unicode (file that is not valid UTF-8): shown read-only, see [DocumentIo.legacyEncoding]. */
    fun isLocked(): Boolean = DocumentIo.isLegacy(encodingJavaName)

    // --- load / save ------------------------------------------------------------------------------------------

    @Throws(Exception::class)
    fun load(context: Context, unused: Boolean) = load(context, mFile!!.localPath!!)

    @Throws(IOException::class)
    fun load(context: Context, path: String) {
        val file = File(path)
        val head = ByteArray(4)
        val n = FileInputStream(file).use { it.read(head) }
        bom = DocumentIo.detectBom(head, n)
        val skip = DocumentIo.bomBytes(bom).size
        val breaks = LineBreaks()
        fun read(names: Array<String>, strict: Boolean) {
            val input = FileInputStream(file)
            if (skip > 0) input.read(ByteArray(skip))
            text = PieceTable.of(LargeFileGuard.readSequence(context, input, file.length() - skip,
                DocumentIo.charsetName(names[0]), strict, breaks))
            encodingJavaName = names[0]
            encodingHumanName = names[1]
        }
        try {   // także z BOM: błędne bajty zamienione na U+FFFD zniszczyłby zapis, więc taki plik jest tylko do odczytu
            read(DocumentIo.encodingFor(bom) ?: arrayOf("UTF8", "UTF-8"), true)   // jedno czytanie: ścisły UTF-8 (CR2)
        } catch (e: java.nio.charset.CharacterCodingException) {
            read(DocumentIo.legacyEncoding(java.util.Locale.getDefault().language), false)
        }
        lineBreak = breaks.dominant()
        lineIndex = null
        indexedText = null
        undo.clear()   // pozycje zmian dotyczą poprzedniej treści
        redo.clear()
        changed = false
    }

    /** Treść karty nie przetrwała zapisu stanu (zob. [PieceTable.lost]). */
    internal fun textLost(): Boolean = text.lost

    /** Zapis obecnej treści: tekst zmieniony po wywołaniu nie trafia do pliku, więc [run] może działać w innym wątku. */
    fun saving(): () -> Unit { val now = text.frozen(); return { write(now) } }

    @Synchronized
    private fun write(text: CharSequence) {
        val target = File(mFile!!.localPath!!)
        val charset = DocumentIo.charsetName(encodingJavaName!!)
        val breaks = lineBreak ?: LineBreaks.of(target, charset) ?: LineBreaks.LINUX
        // 2.0.0: written to a temp file next to the target and renamed (a failed save keeps the old file)
        DocumentIo.writeAtomically(target) { out ->
            out.write(DocumentIo.bomBytes(bom))
            val writer = BufferedWriter(OutputStreamWriter(out, charset))
            DocumentStreamWriter.write(text, writer, breaks)
            writer.flush()
        }
        lineBreak = breaks
    }

    // --- text, selection, undo --------------------------------------------------------------------------------

    fun getText(): String = text.toString()

    /** BUF3: treść bez jednego dużego Stringa (po otwarciu – bez kopii); do TextView.setText (PieceTableEditable ją przejmuje). */
    fun getTextSequence(): CharSequence = text.frozen()

    /** BUF3: wersja treści – porównanie „czy zmieniono” bez materializacji. */
    fun textVersion(): Long = text.version()

    /** Plik wymiany tekstu tej karty po ostatnim zapisie stanu (AUD-B: sprzątanie nieużywanych). */
    internal fun spillFile(): String? = text.spillFile()
    internal fun spillPending() = text.spillPending()
    internal fun spillNow() = text.spillNow()

    fun setText(value: CharSequence) {
        text = PieceTable.of(value)
        lineIndex = null
        indexedText = null
    }

    fun changed(): Boolean = changed
    fun setChanged(value: Boolean) { changed = value }
    fun getChangedMark(): String = if (changed) "*" else ""

    fun getNumberWords(): String = getNumberWords(0, text.length)
    fun getNumberWords(start: Int, end: Int): String = WordCount.numberWords(text, start, end)

    /** Długość tekstu bez kopiowania (getText() tworzy String). */
    fun textLength(): Int = text.length

    fun getScrollPositionX(): Int = scrollPositionX
    fun getScrollPositionY(): Int = scrollPositionY
    fun setScrollPosition(x: Int, y: Int) { scrollPositionX = x; scrollPositionY = y }
    fun getSelectionStart(): Int = selectionStart
    fun getSelectionEnd(): Int = selectionEnd
    fun setSelection(start: Int, end: Int) { selectionStart = start; selectionEnd = end }

    fun canUndo(): Boolean = undo.size > 0
    fun canRedo(): Boolean = redo.size > 0

    /**
     * Cofnięcie jednej zmiany albo całej grupy (TAG2: edycja pary tagów = zmiany obu tagów naraz). Zwraca zmiany w kolejności
     * stosowania; kursor ląduje przy najwcześniejszej zmianie grupy (tam, gdzie zaczęła się edycja).
     */
    fun undo(): List<Change> {
        val done = ArrayList<Change>()
        var caret = 0
        if (undo.isNotEmpty()) {
            val group = undo.lastElement().getGroup()
            do {
                val change = undo.lastElement()
                undo.removeElement(change)
                text.replace(change.getStart(), change.getNewText().length, change.getOldText())
                redo.insertElementAt(change, 0)
                done.add(change)
                caret = change.getStart() + change.getOldText().length
            } while (group != 0L && undo.isNotEmpty() && undo.lastElement().getGroup() == group)
            changed = true
        }
        selectionStart = caret
        selectionEnd = caret
        lineIndex = null
        indexedText = null
        return done
    }

    /** Ponowienie jednej zmiany albo grupy (jak [undo]); kursor za pierwszą zmianą grupy. */
    fun redo(): List<Change> {
        val done = ArrayList<Change>()
        var caret = 0
        if (redo.isNotEmpty()) {
            val group = redo.firstElement().getGroup()
            do {
                val change = redo.firstElement()
                redo.removeElement(change)
                text.replace(change.getStart(), change.getOldText().length, change.getNewText())
                undo.addElement(change)
                if (done.isEmpty()) caret = change.getStart() + change.getNewText().length
                done.add(change)
            } while (group != 0L && redo.isNotEmpty() && redo.firstElement().getGroup() == group)
            changed = true
        }
        selectionEnd = caret
        selectionStart = caret
        lineIndex = null
        indexedText = null
        return done
    }

    /** Zmiana treści karty, której nie ma w edytorze (jeden krok cofania). */
    fun replace(start: Int, end: Int, value: String) {
        val change = Change(start, text.subSequence(start, end).toString(), value).also { it.setGroup(UndoGroups.current) }
        text.replace(start, end - start, value)
        undo.addElement(change)
        redo.clear()
        lineIndex = null
        indexedText = null
        changed = true
    }

    /** Zmiana już zrobiona w edytorze; napisy są wspólne z historią i buforem, bo przy dużym pliku kopia to dziesiątki MB. */
    fun textChanged(start: Int, removed: String, added: String) {
        text.replace(start, removed.length, added)
        lineIndex = null
        indexedText = null
        record(Change(start, removed, added))
    }

    /** Editor text changed at [start]: [before] chars replaced by [count] chars of [s]. */
    fun textChanged(s: CharSequence, start: Int, before: Int, count: Int) {
        try {
            val edit = text.applyEdit(s, start, before, count) ?: return
            val index = lineIndex
            if (index != null) {
                val lines = index.count()
                val updated = index.updated(s, start, before, s.subSequence(start, start + count))
                lineIndex = updated
                indexedText = s
                if (lines != updated.count()) clearBaseTokens()
            }
            record(Change(start, edit[0], edit[1]))
        } catch (e: Exception) {
            lineIndex = null
            indexedText = null
        }
    }

    private fun record(change: Change) {
        change.setGroup(UndoGroups.current)
        if (undo.size > 0 && undo.lastElement().compatible(change)) undo.lastElement().add(change)
        else undo.addElement(change)
        redo.clear()   // przed budżetem: ponowienia i tak znikają, nie mogą wypychać historii
        while (true) {
            UndoBudget.trim(undo, redo, UndoBudget.limit(undo, UNDO_BUDGET))
            if (undoLevel == 0 || undo.size <= undoLevel) break
            undo.removeAt(0)
        }
        changed = true
    }

    // --- syntax -----------------------------------------------------------------------------------------------

    fun getSyntaxName(context: Context?): String? = mMode?.getName()

    /** Rodzaj podglądu bieżącej treści (wymuszona składnia → rozszerzenie → treść) albo null. */
    fun previewKind(context: Context): ContentPreview.Kind? {
        val ext = getExtension()
        val forced = forcedMode != null ||
            ext != null && mMode != null && Prefs.of(context).getString("syntax.$ext", null) == mMode?.getName()
        return ContentPreview.kind(getSyntaxName(context), forced, ext) { getTextSequence() }
    }

    fun setTokenMarker(modeName: String?, context: Context) {
        if (ModeProvider.instance.getModes().isEmpty()) Theme.loadModeCatalog(context)
        if (modeName == null) {
            // SYN2e: „Domyślna” = wykrywanie od nowa (nazwa pliku, „zawsze otwieraj”, treść), nie brak kolorowania
            resetSyntax(true)
            updateTokenMarker(context)
            return
        }
        mMode = ModeProvider.instance.getMode(modeName)
        mTokenMarker = mMode?.getTokenMarker(context)
        forcedMode = if (mMode != null) modeName else null
        autoGenPlus1 = 0
        predictable = false   // wybór użytkownika: bez zgadywania z treści
        clearNext = true
    }

    /**
     * PredictContext: tryb zgadnięty z treści (albo zwykły tekst z `*.txt`, np. nowy „bez_nazwy.txt”) nie jest ostateczny –
     * przy kolejnych kolorowaniach, po zmianie długości o ≥ [PREDICT_STEP] znaków, treść jest analizowana ponownie i tryb
     * może się zmienić. Wybór z listy składni albo preferencja `syntax.<rozszerzenie>` blokuje zgadywanie.
     */
    // Pola @Transient bez inicjalizatora w odczycie (deserializacja kart nie uruchamia inicjalizatorów): domyślne 0/false
    // muszą oznaczać „jeszcze nie zgadywano / zgadywanie dozwolone”.
    @Transient private var predictedAtPlus1 = 0
    @Transient private var predictBlocked = false
    // tryb dobrany automatycznie (nazwa pliku / zgadywanie): generacja katalogu trybów + 1; 0 = wybór ręczny albo jeszcze brak
    @Transient private var autoGenPlus1 = 0
    private var predictedAt: Int
        get() = predictedAtPlus1 - 1
        set(v) { predictedAtPlus1 = v + 1 }
    private var predictable: Boolean
        get() = !predictBlocked
        set(v) { predictBlocked = !v }

    private fun guess(): Mode? =
        PredictContext.guess(text) { ModeProvider.instance.getMode(it) != null }?.let { ModeProvider.instance.getMode(it) }

    private fun updateTokenMarker(context: Context) {
        if (autoGenPlus1 != 0 && autoGenPlus1 - 1 != ModeProvider.instance.generation) {
            // zmieniła się lista trybów (np. zaimportowano tryb własny dla *.pcss): tryb dobrany automatycznie – od nowa
            autoGenPlus1 = 0; mTokenMarker = null; mMode = null; predictedAt = -1; predictable = true; clearNext = true
        }
        val used = mMode
        if (used != null && ModeProvider.instance.getMode(used.getName()) !== used) resetSyntax(false)   // tryb z rozszerzenia usunięty, wyłączony albo zaktualizowany
        if (mTokenMarker != null && !predictable) return
        if (ModeProvider.instance.getModes().isEmpty()) Theme.loadModeCatalog(context)
        if (mTokenMarker == null && predictedAt < 0) {
            val forced = forcedMode?.let { ModeProvider.instance.getMode(it) }
            if (forced != null) {   // SYN2b: ręczny wybór przeżywa restart aplikacji
                predictable = false
                setMode(forced, context)
                return
            }
            val preferred = getExtension()?.let {
                Prefs.of(context).getString("syntax.$it", null)
            }?.takeIf { ModeProvider.instance.getMode(it) != null }   // usunięty tryb własny: wykrywanie od nowa
            if (preferred != null) {
                predictable = false
                setMode(ModeProvider.instance.getMode(preferred), context)
                return
            }
            // nazwa pliku (+ pierwsza linia: shebang, <?xml); konkretny tryb po nazwie = bez zgadywania
            val first = text.subSequence(0, minOf(text.length, 256)).toString().substringBefore('\n')
            val byName = ModeProvider.instance.getModeForFile(getName(), first)
            autoGenPlus1 = ModeProvider.instance.generation + 1
            if (byName != null && byName.getName() != PLAIN_MODE) {
                predictable = false
                setMode(byName, context)
                return
            }
            predictedAt = text.length
            setMode(guess() ?: byName, context)
            return
        }
        if (!predictable || kotlin.math.abs(text.length - predictedAt) < PREDICT_STEP) return
        predictedAt = text.length
        val g = guess() ?: return   // brak pewnego wyniku: zostaje obecny tryb
        if (g !== mMode) { setMode(g, context); clearNext = true }
    }

    private fun setMode(mode: Mode?, context: Context) {
        mMode = mode
        mTokenMarker = mode?.getTokenMarker(context)
    }

    /** Składnia karty dla [com.code.ide.editor.CodeView]; dobrana tak jak przy kolorowaniu pola. */
    fun tokenMarker(context: Context): TokenMarker? { updateTokenMarker(context); return mTokenMarker }

    /** Reguły składni w miejscu [offset] pola [text] (ta sama treść co dokument; [known] = kontekst na początku linii znany edytorowi) – słowa kluczowe do podpowiedzi. */
    fun rulesAt(offset: Int, text: CharSequence, context: Context, known: ((Int) -> TokenMarker.LineContext?)? = null): ParserRuleSet? = try {
        if (mTokenMarker == null) updateTokenMarker(context)   // kolorowanie wyłączone
        mTokenMarker?.let { marker ->
            var from = offset
            while (from > 0 && text[from - 1] != '\n') from--
            var to = offset
            while (to < text.length && text[to] != '\n') to++
            val index = lineIndex?.takeIf { it.textLength() == text.length }
            val state = if (from > 0 && known != null) known(from) else if (from == 0 || index == null) null else baseToken?.get(index.lineForOffset(from))
            Words.rulesAt(marker, state, Segment().also { it.set(text, from, to - from) }, offset - from)
        }
    } catch (e: Exception) { null } catch (e: StackOverflowError) { null }

    private fun contexts(): LineContextCache = baseToken ?: LineContextCache().also { baseToken = it }

    fun clearBaseTokens() {
        baseToken?.clear()
    }

    fun clearSyntaxHighlighting(spannable: Spannable, start: Int, end: Int) {
        for (span in spannable.getSpans(start, end, SyntaxHighlightSpan::class.java)) spannable.removeSpan(span)
    }

    fun clearSyntaxHighlighting(editor: EditText) {
        clearSyntaxHighlighting(editor.text, 0, editor.text.length)   // AUD2-6: bez kopii PieceTable
        clearBaseTokens()
    }

    /**
     * Highlights lines [lstart]..[lend] of [editor]; with [change] the edited range [start]..[end] is re-marked
     * (see Highlighter). Called on the UI thread by CodeActivity's highlighting runnable.
     */
    fun syntaxHighlight(editor: EditText, theme: Theme, start: Int, end: Int, lstart: Int, lend: Int, change: Boolean, context: Context) {
        try {
            updateTokenMarker(context)
            val marker = mTokenMarker
            if (clearNext) {   // zmiana trybu (wybór, PredictContext): stare kolory znikają z całego tekstu
                clearSyntaxHighlighting(editor)
                clearNext = false
                lastSHLineStart = -1; lastSHLineEnd = -1   // przebieg od pierwszej linii (konteksty od nowa)
            }
            if (marker == null) return
            val spannable = editor.text
            var index = lineIndex
            if (indexedText !== spannable || index == null || spannable.length != index.textLength()) {
                index = LineIndex.of(spannable)
                lineIndex = index
                indexedText = spannable
            }
            val lines = index!!
            Highlighter.run(marker, spannable, object : HighlightLines {
                override fun count() = lines.count()
                override fun start(line: Int) = lines.start(line)
                override fun length(line: Int) = lines.length(line)
                override fun lineForOffset(offset: Int) = lines.lineForOffset(offset)
            }, contexts(), object : HighlightSink {
                override fun clear(from: Int, to: Int) = clearSyntaxHighlighting(spannable, from, to)
                override fun span(color: Int, from: Int, to: Int) =
                    spannable.setSpan(SyntaxHighlightSpan(color), from, to, Spannable.SPAN_EXCLUSIVE_INCLUSIVE)
            }, { id -> theme.getStyleForToken(id)?.getForeground() },
                start, end, lstart, lend, change, lastSHLineStart, lastSHLineEnd)
        } catch (e: Error) {
            AppLog.e("CodeIDE", "", e)
        }
        lastSHLineStart = lstart
        lastSHLineEnd = lend
    }

    companion object {
        private const val PREDICT_STEP = 16
        private const val PLAIN_MODE = "text"
        private const val serialVersionUID = 5694953733319378323L
        private const val UNDO_BUDGET = 4 * 1024 * 1024
        private var undoLevel = 100

        @JvmStatic
        fun setUndoLevel(level: Int) {
            undoLevel = level
        }
    }
}

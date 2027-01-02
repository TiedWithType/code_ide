package com.code.ide.document

import android.content.Context
import com.code.ide.files.FSFile
import com.code.ide.files.FileSystem
import com.code.ide.files.FsJson
import com.code.ide.files.LocalFileSystem
import com.code.ide.syntax.Mode
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.ParserRuleSet
import com.code.ide.syntax.PredictContext
import com.code.ide.syntax.Segment
import com.code.ide.syntax.SyntaxEngine
import com.code.ide.syntax.TokenMarker
import com.code.ide.syntax.Words
import com.code.ide.text.Change
import com.code.ide.text.Encoding
import com.code.ide.text.Encoding.BOM
import com.code.ide.text.PieceTable
import com.code.ide.text.UndoBudget
import com.code.ide.text.UndoGroups
import com.code.ide.text.WordCount
import com.code.ide.text.text
import com.code.ide.ui.AppText
import com.code.ide.util.Prefs
import java.io.BufferedWriter
import java.io.DataInput
import java.io.DataOutput
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStreamWriter
import java.util.Vector
import org.json.JSONObject

class Document private constructor() {
    private var bom: BOM = BOM.NONE
    /** Miejsce w historii, w którym treść karty jest treścią pliku; null = żadne (plik zniknął, tekst spoza pliku, kroki do tego miejsca wypadły z historii). */
    private var saved: SavePoint? = SavePoint(null, 0)
    /** Ile najstarszych zmian wypadło z historii. */
    private var dropped = 0
    private var encodingHumanName: String? = null
    private var encodingJavaName: String? = null
    private var mFile: FSFile? = null
    private var mMode: Mode? = null
    private var mTokenMarker: TokenMarker? = null
    /** SYN2b: tryb wybrany ręcznie (z listy) – zapisywany z kartą, by po restarcie nie wracało zgadywanie. */
    private var forcedMode: String? = null
    /** EOL1: końce linii pliku ([LineBreaks]); nowy plik – LF. */
    private var lineBreak = LineBreaks.LINUX
    private var redo: Vector<Change> = Vector()
    private var scrollPositionX = 0
    private var scrollPositionY = 0
    /** Początki zwiniętych bloków. */
    var folds = IntArray(0)
    private var selectionEnd = 0
    private var selectionStart = 0
    private var text: PieceTable = PieceTable.of("")
    private var undo: Vector<Change> = Vector()

    /** Pusty dokument UTF-8. */
    constructor(context: Context) : this(null, Encoding.utf8())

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
        autoGen = NONE
        mMode = null; mTokenMarker = null; predictedAt = -1; predictable = true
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

    override fun toString(): String = if (changed()) getName() + " *" else getName()

    // --- encoding ---------------------------------------------------------------------------------------------

    fun getHumanEncoding(): CharSequence? = encodingHumanName

    /** Not Unicode (file that is not valid UTF-8): shown read-only, see [DocumentIo.legacyEncoding]. */
    fun isLocked(): Boolean = DocumentIo.isLegacy(encodingJavaName)

    // --- load / save ------------------------------------------------------------------------------------------

    @Throws(Exception::class)
    fun load(context: Context) = load(context, mFile!!.localPath!!)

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
        undo.clear()   // pozycje zmian dotyczą poprzedniej treści
        redo.clear()
        saved = savePoint()
    }

    /** Kodowanie i końce wierszy z [other], tej samej treści wczytanej z dysku. */
    fun takeFormat(other: Document) {
        bom = other.bom; lineBreak = other.lineBreak
        encodingJavaName = other.encodingJavaName; encodingHumanName = other.encodingHumanName
    }

    /** Treść karty nie przetrwała zapisu stanu (zob. [PieceTable.lost]). */
    internal fun textLost(): Boolean = text.lost

    @Volatile
    private var saves = 0

    /** Zapis obecnej treści: tekst zmieniony po wywołaniu nie trafia do pliku, więc zapis może działać w innym wątku. Starszy nie nadpisuje nowszego: false, gdy zapis przejął późniejszy. */
    fun saving(): () -> Boolean { val now = text.frozen(); val at = ++saves; return { write(now, at) } }

    @Synchronized
    private fun write(text: CharSequence, at: Int): Boolean {
        if (at != saves) return false
        val target = File(mFile!!.localPath!!)
        val charset = DocumentIo.charsetName(encodingJavaName!!)
        // 2.0.0: written to a temp file next to the target and renamed (a failed save keeps the old file)
        DocumentIo.writeAtomically(target) { out ->
            out.write(DocumentIo.bomBytes(bom))
            val writer = BufferedWriter(OutputStreamWriter(out, charset))
            DocumentStreamWriter.write(text, writer, lineBreak)
            writer.flush()
        }
        return true
    }

    /** Karta do pliku stanu ([TabsFile]); [restore] czyta w tej samej kolejności. */
    internal fun save(out: DataOutput) {
        out.writeUTF(encodingJavaName!!); out.writeUTF(encodingHumanName!!); out.writeByte(bom.ordinal)
        out.text(FsJson.encode(mFile)?.toString().orEmpty())
        out.writeUTF(forcedMode.orEmpty()); out.writeUTF(lineBreak)
        out.writeInt(selectionStart); out.writeInt(selectionEnd); out.writeInt(scrollPositionX); out.writeInt(scrollPositionY)
        out.writeInt(folds.size); folds.forEach(out::writeInt)
        text.save(out)
        for (list in arrayOf(undo, redo)) { out.writeInt(list.size); list.forEach { it.save(out) } }
        out.writeInt(saved?.index(undo + redo, dropped) ?: LOST)
    }

    // --- text, selection, undo --------------------------------------------------------------------------------

    fun getText(): String = text.toString()

    /** BUF3: treść bez jednego dużego Stringa (po otwarciu – bez kopii); do CodeView.setText. */
    fun getTextSequence(): CharSequence = text.frozen()

    /** BUF3: wersja treści – porównanie „czy zmieniono” bez materializacji. */
    fun textVersion(): Long = text.version()

    /** Plik wymiany tekstu tej karty po ostatnim zapisie stanu (AUD-B: sprzątanie nieużywanych). */
    internal fun spillFile(): String? = text.spillFile()
    internal fun spillPending() = text.spillPending()
    internal fun spillNow() = text.spillNow()

    fun setText(value: CharSequence) {
        text = PieceTable.of(value)
        undo.clear(); redo.clear()
        saved = null
    }

    /** [last] = ostatnia zmiana w historii; jej początek (null) liczy się, dopóki nic z niej nie wypadło ([dropped]). */
    class SavePoint internal constructor(private val last: Change?, private val dropped: Int) {
        init { last?.closed = true }
        internal fun at(change: Change?, droppedNow: Int) = change === last && (change != null || dropped == droppedNow)
        /** Liczba kroków [all] do tego miejsca. */
        internal fun index(all: List<Change>, droppedNow: Int) = (listOf(null) + all).indexOfFirst { at(it, droppedNow) }
    }

    /** Obecne miejsce w historii – do [saved] po zapisie, w trakcie którego tekst mógł się zmienić. */
    fun savePoint() = SavePoint(undo.lastOrNull(), dropped)
    fun saved(at: SavePoint) { saved = at }

    fun changed(): Boolean = saved?.at(undo.lastOrNull(), dropped) != true
    fun getChangedMark(): String = if (changed()) "*" else ""

    /** Karta bez pliku (usunięty, przejęty przez inną kartę): niezapisana, także po cofnięciu zmian. */
    fun detach() { setFile(null); saved = null }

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
        }
        selectionStart = caret
        selectionEnd = caret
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
        }
        selectionEnd = caret
        selectionStart = caret
        return done
    }

    /** Zmiana treści karty, której nie ma w edytorze (jeden krok cofania). */
    fun replace(start: Int, end: Int, value: String) {
        val change = Change(start, text.subSequence(start, end).toString(), value).also { it.setGroup(UndoGroups.current) }
        text.replace(start, end - start, value)
        undo.addElement(change)
        redo.clear()
    }

    /** Zmiana już zrobiona w edytorze; napisy są wspólne z historią i buforem, bo przy dużym pliku kopia to dziesiątki MB. */
    fun textChanged(start: Int, removed: String, added: String) {
        text.replace(start, removed.length, added)
        record(Change(start, removed, added))
    }

    private fun record(change: Change) {
        change.setGroup(UndoGroups.current)
        if (undo.size > 0 && undo.lastElement().compatible(change)) undo.lastElement().add(change)
        else undo.addElement(change)
        redo.clear()   // przed budżetem: ponowienia i tak znikają, nie mogą wypychać historii
        val all = undo.size
        while (true) {
            UndoBudget.trim(undo, redo, UndoBudget.limit(undo, UNDO_BUDGET))
            if (undoLevel == 0 || undo.size <= undoLevel) break
            undo.removeAt(0)
        }
        dropped += all - undo.size
    }

    // --- syntax -----------------------------------------------------------------------------------------------

    fun getSyntaxName(): String? = mMode?.getName()

    /** Składnia wybrana przez użytkownika: z listy albo „zawsze otwieraj” dla rozszerzenia pliku. */
    fun syntaxForced(context: Context): Boolean = forcedMode != null || getExtension()?.let { ext ->
        mMode != null && Prefs.of(context).getString("syntax.$ext", null) == mMode?.getName() } == true

    fun setTokenMarker(modeName: String?, context: Context) {
        SyntaxEngine.ready(context)
        if (modeName == null) {
            // SYN2e: „Domyślna” = wykrywanie od nowa (nazwa pliku, „zawsze otwieraj”, treść), nie brak kolorowania
            resetSyntax(true)
            updateTokenMarker(context)
            return
        }
        mMode = ModeProvider.instance.getMode(modeName)
        mTokenMarker = mMode?.getTokenMarker(context)
        forcedMode = if (mMode != null) modeName else null
        autoGen = NONE
        predictable = false   // wybór użytkownika: bez zgadywania z treści
    }

    /**
     * PredictContext: tryb zgadnięty z treści (albo zwykły tekst z `*.txt`, np. nowy „bez_nazwy.txt”) nie jest ostateczny –
     * przy kolejnych kolorowaniach, po zmianie długości o ≥ [PREDICT_STEP] znaków, treść jest analizowana ponownie i tryb
     * może się zmienić. Wybór z listy składni albo preferencja `syntax.<rozszerzenie>` blokuje zgadywanie.
     */
    private var predictedAt = -1   // długość treści przy zgadywaniu; −1 = jeszcze nie zgadywano
    private var predictable = true
    /** Tryb dobrany automatycznie (nazwa pliku / zgadywanie): generacja katalogu trybów; [NONE] = wybór ręczny albo jeszcze brak. */
    private var autoGen = NONE

    private fun guess(): Mode? =
        PredictContext.guess(text) { ModeProvider.instance.getMode(it) != null }?.let { ModeProvider.instance.getMode(it) }

    private fun updateTokenMarker(context: Context) {
        if (autoGen != NONE && autoGen != ModeProvider.instance.generation) {
            // zmieniła się lista trybów (np. zaimportowano tryb własny dla *.pcss): tryb dobrany automatycznie – od nowa
            autoGen = NONE; mTokenMarker = null; mMode = null; predictedAt = -1; predictable = true
        }
        val used = mMode
        if (used != null && ModeProvider.instance.getMode(used.getName()) !== used) resetSyntax(false)   // tryb z rozszerzenia usunięty, wyłączony albo zaktualizowany
        if (mTokenMarker != null && !predictable) return
        SyntaxEngine.ready(context)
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
            autoGen = ModeProvider.instance.generation
            if (byName != null && byName.getName() != PLAIN_MODE) {
                predictable = false
                setMode(byName, context)
                return
            }
            predictedAt = text.length
            setMode(guess() ?: byName, context)
            return
        }
        val shrunk = text.length * 2 < predictedAt   // większość treści zniknęła (cofnięcie, usunięcie)
        if (!predictable || !shrunk && kotlin.math.abs(text.length - predictedAt) < PREDICT_STEP) return
        predictedAt = text.length
        val g = guess()
        if (g == null) {   // brak pewnego wyniku: zostaje obecny tryb, chyba że treści, z której go zgadnięto, już nie ma
            if (shrunk) { resetSyntax(false); updateTokenMarker(context) }
            return
        }
        if (g !== mMode) { setMode(g, context) }
    }

    private fun setMode(mode: Mode?, context: Context) {
        mMode = mode
        mTokenMarker = mode?.getTokenMarker(context)
    }

    /** Składnia karty dla [com.code.ide.editor.CodeView]; dobrana tak jak przy kolorowaniu pola. */
    fun tokenMarker(context: Context): TokenMarker? { updateTokenMarker(context); return mTokenMarker }

    /** Reguły składni w miejscu [offset] pola [text] (ta sama treść co dokument; [known] = kontekst na początku linii znany edytorowi) – słowa kluczowe do podpowiedzi. */
    fun rulesAt(offset: Int, text: CharSequence, context: Context, known: (Int) -> TokenMarker.LineContext?): ParserRuleSet? = try {
        if (mTokenMarker == null) updateTokenMarker(context)   // kolorowanie wyłączone
        mTokenMarker?.let { marker ->
            var from = offset
            while (from > 0 && text[from - 1] != '\n') from--
            var to = offset
            while (to < text.length && text[to] != '\n') to++
            val state = if (from > 0) known(from) else null
            Words.rulesAt(marker, state, Segment().also { it.set(text, from, to - from) }, offset - from)
        }
    } catch (e: Exception) { null } catch (e: StackOverflowError) { null }

    companion object {
        /** Karta zapisana przez [save]; [fileSystem] jak w [FsJson.decode]. */
        internal fun restore(inp: DataInput, fileSystem: (String) -> FileSystem?) = Document().apply {
            encodingJavaName = inp.readUTF(); encodingHumanName = inp.readUTF(); bom = BOM.entries[inp.readUnsignedByte()]
            mFile = inp.text().ifEmpty { null }?.let { FsJson.decode(JSONObject(it), fileSystem) as? FSFile ?: throw IOException("plik karty") }
            forcedMode = inp.readUTF().ifEmpty { null }; lineBreak = inp.readUTF()
            selectionStart = inp.readInt(); selectionEnd = inp.readInt(); scrollPositionX = inp.readInt(); scrollPositionY = inp.readInt()
            folds = IntArray(inp.readInt()) { inp.readInt() }
            text = PieceTable.restore(inp)
            for (list in arrayOf(undo, redo)) repeat(inp.readInt()) { list.add(Change.restore(inp)) }
            val at = inp.readInt()
            saved = if (at == LOST) null else SavePoint(if (at == 0) null else (undo + redo)[at - 1], 0)
        }

        private const val NONE = -1
        private const val LOST = -1
        private const val PREDICT_STEP = 16
        private const val PLAIN_MODE = "text"
        private const val UNDO_BUDGET = 4 * 1024 * 1024
        private var undoLevel = 100

        fun setUndoLevel(level: Int) {
            undoLevel = level
        }
    }
}

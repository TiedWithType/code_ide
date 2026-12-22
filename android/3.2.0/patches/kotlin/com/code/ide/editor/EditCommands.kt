package com.code.ide.editor

import com.code.ide.preview.ContentPreview
import com.code.ide.preview.PreviewActivity
import com.code.ide.storage.FileShare
import com.code.ide.util.AppLog
import com.code.ide.CodeActivity

import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.text.InputFilter
import android.text.InputType
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.code.ide.document.Document
import com.code.ide.settings.Preferences
import com.code.ide.util.ColorPickerDialog
import com.code.ide.ui.AppUi
import com.code.ide.textops.LineText
import com.code.ide.storage.StorageAccess
import java.io.File
import java.util.Locale

/**
 * Polecenia edytora: wcięcia, Enter z wcięciem,
 * przejdź do linii, wstaw kolor, podgląd w przeglądarce, skrót na ekranie głównym, ustawienia.
 * Wołane z rejestru [EditorActions], skrótów [EditorKeys] i wiersza klawiszy [ExtraKeys].
 */
object EditCommands {
    private fun editor(a: CodeActivity) = a.textEditor
    private fun lo(e: EditText) = minOf(e.selectionStart, e.selectionEnd)
    private fun hi(e: EditText) = maxOf(e.selectionStart, e.selectionEnd)
    private fun hasLineBreak(e: EditText, lo: Int, hi: Int) = hi > lo && e.text.subSequence(lo, hi).indexOf('\n') >= 0

    /** Tab: zaznaczenie wielolinijkowe (albo [force]) → wcięcie linii, inaczej wstawia [tab] w miejsce zaznaczenia. */
    @JvmStatic
    fun indent(a: CodeActivity, tab: String, force: Boolean) {
        val e = editor(a)
        val lo = lo(e); val hi = hi(e)
        if (!force && !hasLineBreak(e, lo, hi)) {
            e.text.replace(lo, hi, tab)
            return
        }
        replaceLines(e, LineText.lineStart(e.text, lo), hi, force) { LineText.indentBlock(it, tab) }
    }

    /** Shift+Tab: zaznaczenie wielolinijkowe (albo [force]) → cofnięcie wcięcia linii, inaczej usuwa [tab] przed kursorem. */
    @JvmStatic
    fun unindent(a: CodeActivity, tab: String, force: Boolean) {
        val e = editor(a)
        val lo = lo(e); val hi = hi(e)
        if (!force && !hasLineBreak(e, lo, hi)) {
            if (lo >= tab.length && e.text.subSequence(lo - tab.length, lo).toString() == tab) e.text.replace(lo - tab.length, lo, "")
            return
        }
        replaceLines(e, LineText.lineStart(e.text, lo), hi, force) { LineText.unindentBlock(it, tab) }
    }

    private inline fun replaceLines(e: EditText, start: Int, end: Int, force: Boolean, change: (String) -> String) {
        val s = change(e.text.subSequence(start, end).toString())
        e.text.replace(start, end, s)
        e.requestLayout()
        if (force) e.setSelection(start + s.length) else e.setSelection(start, start + s.length)
    }

    /** Enter z wcięciem bieżącej linii. */
    @JvmStatic
    fun enter(a: CodeActivity) {
        val e = editor(a)
        val lo = lo(e)
        e.text.replace(lo, hi(e), "\n" + LineText.indentPrefix(e.text, lo))
    }

    // --- przejdź do linii ---------------------------------------------------------------------------------------

    /** Przesunięcie początku linii [line] (numerowanej od 1, poza zakresem → najbliższa istniejąca). */
    @JvmStatic
    fun lineOffset(text: CharSequence, line: Int): Int {
        var offset = 0
        var n = 1
        while (n < line) {
            val next = text.indexOf('\n', offset)
            if (next < 0) break
            offset = next + 1
            n++
        }
        return offset
    }

    /** Numer wiersza (od 1) dla pozycji [offset]. */
    @JvmStatic
    fun lineAt(text: CharSequence, offset: Int): Int {
        var n = 1
        for (k in 0 until minOf(offset, text.length)) if (text[k] == '\n') n++
        return n
    }

    /** Okno w stylu reszty aplikacji: puste pole liczbowe w ramce z zakresem w podpowiedzi,
     *  klawiatura numeryczna od razu, Enter/„Idź” przechodzi; liczba spoza zakresu zostawia okno z błędem przy polu. */
    @JvmStatic
    fun gotoLineDialog(a: CodeActivity) {
        val e = editor(a)
        val lines = lineAt(e.text, e.text.length)
        val input = EditText(a).apply {
            setSingleLine()
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = arrayOf(InputFilter.LengthFilter(lines.toString().length))
            hint = AppUi.text(a, "goto_line_range", lines)
        }
        val box = AppUi.fieldBox(a, listOf(input))
        val dialog = AppUi.show(AlertDialog.Builder(a)
            .setTitle(AppUi.text(a, "goto_line"))
            .setView(box)
            .setPositiveButton(AppUi.text(a, "goto_line_go"), null)
            .setNegativeButton(AppUi.text(a, "generic_cancel"), null))
        fun go() {
            val n = input.text.toString().toIntOrNull()
            if (n == null || n < 1 || n > lines) { input.error = AppUi.text(a, "goto_line_bad", lines); return }
            dialog.dismiss()
            e.requestFocus()
            e.setSelection(lineOffset(e.text, n))
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener { go() }
        // Enter z klawiatury fizycznej przychodzi dwa razy (KEY_DOWN i KEY_UP) – przejście raz, przy puszczeniu
        input.setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == KeyEvent.ACTION_UP) go()
            true
        }
        AppUi.showKeyboard(dialog, input)
    }

    // --- kolor --------------------------------------------------------------------------------------------------

    /**
     * Wybór koloru: kolor pod kursorem (#hex, rgb()/rgba(), hsl()/hsla()) albo zaznaczenie otwiera okno z tą wartością
     * i zostaje zastąpiony wynikiem; bez koloru pod kursorem wynik trafia w miejsce zaznaczenia/kursora.
     * Format wyniku wybiera się w oknie (domyślnie format zastanego koloru, inaczej ostatnio użyty).
     */
    @JvmStatic
    fun insertColor(a: CodeActivity) {
        val e = editor(a)
        val range = colorAt(e.text, e.selectionStart, e.selectionEnd)
        val dialog = ColorPickerDialog(a)
        dialog.setShowOldColor(false)
        if (range[0] < range[1]) dialog.setText(e.text.subSequence(range[0], range[1]).toString())
        dialog.setOnTextListener { css ->
            val t = e.text
            val s = range[0].coerceIn(0, t.length); val f = range[1].coerceIn(s, t.length)
            t.replace(s, f, css)
            e.setSelection(s + css.length)
        }
        dialog.show()
    }

    private val COLOR = Regex("#(?:[0-9A-Fa-f]{8}|[0-9A-Fa-f]{6}|[0-9A-Fa-f]{3,4})(?![0-9A-Za-z_-])|(?<![\\w-])(?:rgba?|hsla?)\\([^()\\n]{0,60}\\)", RegexOption.IGNORE_CASE)

    /** Zakres do zastąpienia: zaznaczenie, a bez niego kolor CSS obejmujący kursor; brak koloru = pusty zakres w kursorze. */
    @JvmStatic
    fun colorAt(text: CharSequence, selStart: Int, selEnd: Int): IntArray {
        val lo = minOf(selStart, selEnd).coerceIn(0, text.length); val hi = maxOf(selStart, selEnd).coerceIn(0, text.length)
        if (lo < hi) return intArrayOf(lo, hi)
        val from = maxOf(0, lo - 80); val to = minOf(text.length, lo + 80)
        val m = COLOR.findAll(text.subSequence(from, to)).firstOrNull { from + it.range.first <= lo && lo <= from + it.range.last + 1 }
        return if (m == null) intArrayOf(lo, lo) else intArrayOf(from + m.range.first, from + m.range.last + 1)
    }

    @JvmStatic
    fun colorText(color: Int): String = String.format(Locale.US, "#%06X", color and 0xFFFFFF)

    /** Odwrotność koloru tła z przezroczystością 0x80 (podświetlenie pary nawiasów). */
    @JvmStatic
    fun inverseColor(color: Int): Int = (0x80 shl 24) or (color.inv() and 0xFFFFFF)

    // --- podgląd ------------------------------------------------------------------------------------------------

    /** „Podgląd”: Markdown, SVG, JSON i CSV w aplikacji (z niezapisanymi zmianami), zapisany HTML w przeglądarce. */
    @JvmStatic
    fun preview(a: CodeActivity) {
        val doc = a.compatDocument() as? Document ?: return
        val kind = doc.previewKind(a)
        val error = when {
            kind == null -> "preview_unsupported"
            kind == ContentPreview.Kind.HTML -> if (doc.getPath() == null || doc.changed()) "external_save_file_first" else return openInBrowser(a)
            doc.textLength() > ContentPreview.MAX_CHARS -> "preview_too_big"
            else -> null
        }
        if (error != null) return Toast.makeText(a.applicationContext, AppUi.text(a, error), Toast.LENGTH_SHORT).show()
        val dir = doc.getPath()?.let { File(it).parentFile }?.takeIf { it.isDirectory }
        PreviewActivity.show(a, PreviewActivity.Source(kind!!, doc.getName(), doc.getTextSequence(), dir))
    }

    /** Zapisany plik HTML w przeglądarce: jedna przeglądarka → od razu, kilka → lista do wyboru. */
    @JvmStatic
    fun openInBrowser(a: CodeActivity) {
        try {
            val doc = a.compatDocument() as Document
            val uri = StorageAccess.shareUri(a, File(doc.getPath()!!)).buildUpon().encodedQuery(FileShare.AS_HTML).build()
            val view = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).setDataAndType(uri, "text/html")
            val browsers = Browsers(a, view)
            if (browsers.count == 1) {
                a.startActivity(browsers.intent(0))
                return
            }
            val list = ListView(a.applicationContext)
            list.adapter = browsers
            val dialog = AppUi.show(AlertDialog.Builder(a).setTitle(AppUi.text(a, "external_preview_broser")).setView(list))
            list.setOnItemClickListener { _, _, position, _ ->
                a.startActivity(browsers.intent(position))
                dialog.dismiss()
            }
        } catch (e: Exception) {
            Toast.makeText(a.applicationContext, AppUi.text(a, "error_failed_open_browser"), Toast.LENGTH_SHORT).show()
            AppLog.e("CodeIDE", "", e)
        }
    }

    /** Przeglądarki (aktywności otwierające http://) z intencją [view] skierowaną do każdej z nich. */
    private class Browsers(private val context: Context, view: Intent) : BaseAdapter() {
        private val items: List<Pair<ResolveInfo, Intent>> =
            context.packageManager.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com")), 0).map {
                it to Intent(view).setComponent(ComponentName(it.activityInfo.packageName, it.activityInfo.name))
            }

        fun intent(position: Int) = items[position].second
        override fun getCount() = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int) = 0L

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v = convertView ?: LayoutInflater.from(context).inflate(AppUi.id(context, "activity_chooser", "layout"), parent, false)
            val info = items[position].first
            val pm = context.packageManager
            v.findViewById<ImageView>(AppUi.id(context, "icon", "id")).setImageDrawable(info.loadIcon(pm))
            v.findViewById<TextView>(AppUi.id(context, "title", "id")).text = info.loadLabel(pm)
            return v
        }
    }

    // --- skrót na ekranie głównym -------------------------------------------------------------------------------

    /**
     * Skrót do bieżącego pliku: przypięty skrót (ShortcutManager), intencja z [HomeShortcuts].
     */
    @JvmStatic
    fun createShortcut(a: CodeActivity) {
        try {
            val doc = a.compatDocument() as Document
            val intent = HomeShortcuts.intent(a, doc.getFile() ?: throw IllegalStateException("dokument bez pliku"))
            val sm = a.getSystemService(ShortcutManager::class.java)
            if (sm == null || !sm.isRequestPinShortcutSupported) throw IllegalStateException("pin shortcuts unsupported")
            val info = ShortcutInfo.Builder(a, "file:" + (doc.getPath() ?: doc.getName()))
                .setShortLabel(doc.getName())
                .setIcon(Icon.createWithResource(a, AppUi.id(a, "ic_file", "drawable")))
                .setIntent(intent)
                .build()
            sm.requestPinShortcut(info, null)
        } catch (e: Exception) {
            Toast.makeText(a.applicationContext, AppUi.text(a, "error_creating_shortcut"), Toast.LENGTH_SHORT).show()
            AppLog.e("CodeIDE", "", e)
        }
    }

    @JvmStatic
    fun openPreferences(a: CodeActivity) = a.startActivity(Intent(a, Preferences::class.java))
}

package com.aor.droidedit

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.text.InputType
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.aor.droidedit.document.Document
import com.aor.droidedit.preferences.Preferences
import com.aor.droidedit.util.ColorPickerDialog
import com.code.ide.compat.AppUi
import com.code.ide.compat.B64
import com.code.ide.compat.LineText
import com.code.ide.compat.StorageAccess
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.ObjectOutputStream
import java.util.Locale

/**
 * Polecenia edytora (M5, dawniej metody DroidEditActivity w smali): wcięcia, Enter z wcięciem, schowek,
 * przejdź do linii, wstaw kolor, podgląd w przeglądarce, skrót na ekranie głównym, ustawienia.
 * Wołane z rejestru [EditorActions], skrótów [EditorKeys] i wiersza klawiszy [ExtraKeys].
 */
object EditCommands {
    private fun editor(a: DroidEditActivity) = a.textEditor
    private fun lo(e: EditText) = minOf(e.selectionStart, e.selectionEnd)
    private fun hi(e: EditText) = maxOf(e.selectionStart, e.selectionEnd)
    private fun hasLineBreak(e: EditText, lo: Int, hi: Int) = hi > lo && e.text.subSequence(lo, hi).indexOf('\n') >= 0

    /** Tab: zaznaczenie wielolinijkowe (albo [force]) → wcięcie linii, inaczej wstawia [tab] w miejsce zaznaczenia. */
    @JvmStatic
    fun indent(a: DroidEditActivity, tab: String, force: Boolean) {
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
    fun unindent(a: DroidEditActivity, tab: String, force: Boolean) {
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
    fun enter(a: DroidEditActivity) {
        val e = editor(a)
        val lo = lo(e)
        e.text.replace(lo, hi(e), "\n" + LineText.indentPrefix(e.text, lo))
    }

    // --- schowek ------------------------------------------------------------------------------------------------

    private fun clipboard(a: DroidEditActivity) = a.getSystemService(ClipboardManager::class.java)

    @JvmStatic
    fun copy(a: DroidEditActivity): Boolean = toClipboard(a, false)

    @JvmStatic
    fun cut(a: DroidEditActivity): Boolean = toClipboard(a, true)

    private fun toClipboard(a: DroidEditActivity, delete: Boolean): Boolean {
        val e = editor(a)
        if (e.selectionStart == e.selectionEnd) return true
        val lo = lo(e); val hi = hi(e)
        val cm = clipboard(a) ?: return false
        cm.setPrimaryClip(ClipData.newPlainText(null, e.text.subSequence(lo, hi).toString()))
        if (delete) e.text.delete(lo, hi)
        return true
    }

    @JvmStatic
    fun paste(a: DroidEditActivity): Boolean {
        val e = editor(a)
        val text = clipboard(a)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(a) ?: return false
        val lo = lo(e)
        e.text.replace(lo, hi(e), text)
        e.setSelection(lo + text.length)
        return true
    }

    @JvmStatic
    fun selectAll(a: DroidEditActivity) = editor(a).setSelectionNoHack(0, editor(a).text.length)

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

    @JvmStatic
    fun gotoLineDialog(a: DroidEditActivity) {
        val input = EditText(a).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val builder = AlertDialog.Builder(a)
            .setTitle(AppUi.text(a, "goto_line"))
            .setMessage(AppUi.text(a, "goto_line_number"))
            .setView(input)
            .setPositiveButton(AppUi.text(a, "goto_line_go")) { d, _ ->
                input.text.toString().toIntOrNull()?.let { editor(a).setSelection(lineOffset(editor(a).text, it)) }
                d.dismiss()
            }
            .setNegativeButton(AppUi.text(a, "generic_cancel")) { d, _ -> d.dismiss() }
        AppUi.show(builder)
    }

    // --- kolor --------------------------------------------------------------------------------------------------

    /** Kolor wybrany w oknie → „#RRGGBB” (wielkie litery) w miejsce zaznaczenia. */
    @JvmStatic
    fun insertColor(a: DroidEditActivity) {
        val dialog = ColorPickerDialog(a)
        dialog.setShowOldColor(false)
        dialog.setOnColorListener { color ->
            val e = editor(a)
            e.text.replace(lo(e), hi(e), colorText(color))
        }
        dialog.show()
    }

    @JvmStatic
    fun colorText(color: Int): String = String.format(Locale.US, "#%06X", color and 0xFFFFFF)

    /** Odwrotność koloru tła z przezroczystością 0x80 (podświetlenie pary nawiasów). */
    @JvmStatic
    fun inverseColor(color: Int): Int = (0x80 shl 24) or (color.inv() and 0xFFFFFF)

    // --- podgląd w przeglądarce ---------------------------------------------------------------------------------

    /** Zapisany plik HTML w przeglądarce: jedna przeglądarka → od razu, kilka → lista do wyboru. */
    @JvmStatic
    fun openInBrowser(a: DroidEditActivity) {
        try {
            val doc = a.compatDocument() as Document
            val uri = StorageAccess.shareUri(a, File(doc.getPath()!!))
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
            Log.e("DroidEdit", "", e)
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
     * Skrót do bieżącego pliku: przypięty skrót (ShortcutManager) – dawny broadcast INSTALL_SHORTCUT od Androida 8
     * nic nie robił. Intencja jak w 1.0.0 (akcja „shortcut”, plik i kodowanie zserializowane w Base64).
     */
    @JvmStatic
    fun createShortcut(a: DroidEditActivity) {
        try {
            val doc = a.compatDocument() as Document
            val intent = Intent("shortcut")
                .setComponent(ComponentName(a.packageName, a.javaClass.name))
                .putExtra("file", serialized(doc.getFile()))
                .putExtra("encoding", serialized(doc.getEncoding()))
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
            Log.e("DroidEdit", "", e)
        }
    }

    private fun serialized(o: Any?): String {
        val bytes = ByteArrayOutputStream()
        ObjectOutputStream(bytes).use { it.writeObject(o) }
        return B64.encodeBytes(bytes.toByteArray())
    }

    @JvmStatic
    fun openPreferences(a: DroidEditActivity) = a.startActivity(Intent(a, Preferences::class.java))
}

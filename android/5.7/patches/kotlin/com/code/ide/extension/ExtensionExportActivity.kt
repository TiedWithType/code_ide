package com.code.ide.extension

import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.InputFilter
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import com.code.ide.files.FileTransferActivity
import com.code.ide.files.UriBridge
import com.code.ide.fonts.CustomFonts
import com.code.ide.snippets.SnippetData
import com.code.ide.snippets.SnippetsEngine
import com.code.ide.syntax.CustomModes
import com.code.ide.syntax.ModeProvider
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeEngine
import com.code.ide.ui.AppUi
import com.code.ide.ui.Buttons
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Fields
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.Prefs
import java.io.File
import java.io.IOException

/**
 * „Eksportuj jako rozszerzenie”: dane rozszerzenia i wybór własnych elementów. ZIP powstaje i jest sprawdzany w pamięci podręcznej, dopiero potem
 * system pyta o miejsce zapisu – odrzucony eksport nie zostawia pustego pliku. Extra [EXTRA_ONLY] = zaznaczony tylko ten motyw.
 */
class ExtensionExportActivity : FileTransferActivity() {
    private lateinit var name: EditText
    private lateinit var author: EditText
    private lateinit var version: EditText
    private lateinit var description: EditText
    private var button: Button? = null
    private val checked = LinkedHashSet<String>()
    /** Pominięte czcionki przygotowanego ZIP-a – komunikat dopiero po zapisie. */
    private var missing = ArrayList<String>()

    private lateinit var themes: List<Theme>
    private lateinit var snippets: SnippetData

    override val prefix = "extension_export_"
    /** Osobny plik każdego eksportu: poprzedni eksport może się jeszcze zapisywać. */
    private lateinit var zip: File

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        zip = state?.getString(STATE_ZIP)?.let { File(cacheDir, it) } ?: fresh()
        if (state == null) cacheDir.listFiles { f -> f.name.startsWith(ZIP) && f.lastModified() < System.currentTimeMillis() - 86_400_000L }?.forEach { it.delete() }
        themes = ThemeEngine.own(this)
        snippets = SnippetsEngine.load(this)

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8)) }
        val sections = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val all = LinkedHashSet<String>()
        fun section(title: String, rows: List<Triple<String, String, String?>>) {
            if (rows.isEmpty()) return
            sections.addView(ListRows.header(this, title))
            for ((key, label, sub) in rows) { all.add(key); sections.addView(row(key, label, sub)) }
        }
        // zaznaczenia przed wierszami: wiersz pokazuje stan z [checked]
        val only = intent.getStringExtra(EXTRA_ONLY)
        val saved = state?.getStringArrayList(STATE_CHECKED)
        val preset = saved ?: only?.let { listOf(THEME + it) }
        preset?.let { checked.addAll(it) }
        everything = preset == null
        section(t("themes"), themes.map { Triple(THEME + it.ref, it.name, it.author) })
        section(t("snippets"), listOfNotNull(count(SNIPPETS, "snip_section_emmet", SnippetData.KIND_EMMET), count(BLOCKS, "snip_section_blocks", SnippetData.KIND_TEXT)))
        checked.retainAll(all)   // element mógł zniknąć przed odtworzeniem ekranu

        val root = page(ScrollView(this).apply { addView(content) })
        ListRows.cards(sections)
        if (all.isEmpty()) { content.addView(ListRows.note(this, t("empty"))); ListRows.cards(content) }
        else {
            val theme = themes.firstOrNull { it.ref == only }
            fun value(key: String, initial: String?) = state?.getString(key) ?: initial.orEmpty()
            name = field(content, "name", ExtensionExport.MAX_NAME, value(STATE_NAME, theme?.name))
            author = field(content, "author", ExtensionExport.MAX_NAME, value(STATE_AUTHOR, prefs().getString(PREF_AUTHOR, null) ?: theme?.author))
            version = field(content, "version", ExtensionExport.MAX_VERSION, value(STATE_VERSION, "1.0"))
            description = field(content, "description", ExtensionExport.MAX_DESCRIPTION, value(STATE_DESCRIPTION, null), lines = 4)
            content.addView(sections)
            missing = state?.getStringArrayList(STATE_MISSING) ?: missing
            button = Ui.button(this, t("action"), AppUi.BTN_PRIMARY) { export() }.also { root.addView(Buttons.bottomBar(this, it)) }
        }
        setContentView(root)
        AppUi.applyFont(root)
    }

    /** Pierwsze otwarcie bez [EXTRA_ONLY]: każdy dodany wiersz jest zaznaczony. */
    private var everything = false

    private fun count(key: String, label: String, kind: String): Triple<String, String, String?>? =
        snippets.countKind(kind).takeIf { it > 0 }?.let { Triple(key, AppUi.text(this, label) + " · " + it, null) }

    private fun row(key: String, label: String, sub: String?): LinearLayout {
        if (everything) checked.add(key)
        val box = CheckBox(this).apply {
            buttonTintList = AppUi.tint(context)
            isChecked = key in checked
            isClickable = false   // przełącza cały wiersz
            isFocusable = false
        }
        return ListRows.row(this, null, label, sub, box) {
            box.toggle()
            if (box.isChecked) checked.add(key) else checked.remove(key)
        }.view
    }

    private fun field(parent: LinearLayout, key: String, max: Int, value: String, lines: Int = 1): EditText {
        val edit = EditText(this).apply {
            hint = t(key)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or (if (lines > 1) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
            if (lines > 1) maxLines = lines else setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(max))
            setText(value)
        }
        parent.addView(Fields.labeled(edit), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(16), dp(8), dp(16), 0) })
        return edit
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString(STATE_ZIP, zip.name)
        if (button == null) return
        for ((key, edit) in listOf(STATE_NAME to name, STATE_AUTHOR to author, STATE_VERSION to version, STATE_DESCRIPTION to description))
            out.putString(key, edit.text.toString())
        out.putStringArrayList(STATE_CHECKED, ArrayList(checked))
        out.putStringArrayList(STATE_MISSING, missing)
    }

    // --- eksport ------------------------------------------------------------------------------------------------

    private fun prefs() = Prefs.of(this)

    private fun fresh() = File(cacheDir, ZIP + System.nanoTime() + ".zip")

    private fun export() {
        val fields = mapOf("name" to name, "author" to author, "version" to version, "description" to description)
        val head = try {
            ExtensionExport.header(name.text.toString(), author.text.toString(), version.text.toString(), description.text.toString())
        } catch (e: ExtensionError) {
            val edit = fields[e.detail] ?: return show(message(e))
            edit.error = t("err_field")
            edit.requestFocus()
            return
        }
        if (checked.isEmpty()) { toast(t("none")); return }
        prefs().edit().putString(PREF_AUTHOR, head.author).apply()
        val items = ExtensionExport.Items(
            themes.filter { THEME + it.ref in checked }.map { it.data(it.name, it.author) },
            snippets.takeIf { SNIPPETS in checked }, snippets.takeIf { BLOCKS in checked })
        busy(true)
        val app = applicationContext
        val target = fresh().also { zip = it }
        Thread({
            val result: Any = try {
                val built = ExtensionExport.build(head, items) { entry ->
                    ExtensionExport.fontSource(entry) { n ->
                        (if (n.startsWith(ExtensionsEngine.PREFIX)) n else ExtensionsEngine.fontNamed(app, n))?.let { ExtensionsEngine.fontSource(app, it) }
                    }
                }
                ExtensionExport.write(built, target, ExtensionEnv(ModeProvider.instance.names(false), { emptyMap() },
                    ExtensionsEngine.store(app).list().filter { it.flags.builtin }.mapTo(HashSet()) { it.id },
                    { CustomFonts.valid(app, it) }, { CustomModes.trial(app) }))
                built
            } catch (e: ExtensionError) {
                e
            } catch (e: IOException) {
                AppLog.e("CodeIDE", "eksport rozszerzenia", e)
                e
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) { target.delete(); return@runOnUiThread }
                busy(false)
                when (result) {
                    is ExtensionExport.Built -> {
                        missing = ArrayList(result.missing)
                        if (!createFile(REQUEST, fileName(head.name), "application/zip")) { target.delete(); show(t("err_save")) }
                    }
                    is ExtensionError -> show(message(result))
                    else -> show(t("err_save"))
                }
            }
        }, "ExtensionExport").start()
    }

    private fun busy(on: Boolean) { button?.let { it.isEnabled = !on; it.alpha = if (on) 0.5f else 1f } }

    private fun fileName(name: String) = name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim(' ', '.').ifEmpty { "extension" } + ".zip"

    override fun onTransferCancelled(request: Int) { zip.delete() }

    override fun onCreated(request: Int, uri: Uri) {
        val app = applicationContext
        val source = zip
        Thread({
            var opened = false
            val ok = try {
                source.inputStream().use { from -> UriBridge.openForWrite(app.contentResolver, uri)?.use { opened = true; from.copyTo(it) } } != null
            } catch (e: Exception) { AppLog.e("CodeIDE", "zapis rozszerzenia", e); false }   // też RuntimeException obcego dostawcy plików
            source.delete()
            // urwany plik wyglądałby jak gotowe rozszerzenie
            if (!ok && opened) try { DocumentsContract.deleteDocument(app.contentResolver, uri) } catch (e: Exception) { AppLog.w("CodeIDE", "usunięcie pliku", e) }
            runOnUiThread {
                when {
                    !ok -> toast(t("err_save"))
                    missing.isEmpty() || isFinishing || isDestroyed -> toast(t("done"))
                    else -> show(t("done") + "\n" + t("missing", missing.joinToString(", ")))
                }
            }
        }, "ExtensionExportWrite").start()
    }

    /** Powód odrzucenia po ludzku; nieprzewidziany – klucz z plikiem i szczegółem. */
    private fun message(e: ExtensionError): String = when (e.key) {
        "reserved" -> t("err_reserved")
        "limit" -> when (e.detail) {
            "themes" -> t("limit_themes", ExtensionCheck.MAX_THEMES)
            "fonts" -> t("limit_fonts", ExtensionCheck.MAX_FONTS)
            "font_size" -> t("limit_font_size", e.file.substringAfter('/'), ExtensionCheck.MAX_FONT_BYTES shr 20)
            "snippets", "snippets_size", "snippets_total" -> t("limit_snippets", SnippetData.MAX_SNIPPETS)
            else -> t("limit_size", ExtensionArchive.MAX_ZIP shr 20)
        }
        "font_bad" -> t("err_font", e.file.substringAfter('/'))
        "manifest_empty" -> t("none")
        else -> t("err_other", listOf(e.key, e.file, e.detail).filter { it.isNotEmpty() }.joinToString(" · "))
    }

    private fun show(text: String) {
        Dialogs.show(AlertDialog.Builder(this).setMessage(text).setPositiveButton(t("generic_ok"), null))
    }

    companion object {
        /** Odwołanie do motywu własnego (`own:<id>`): tylko on jest zaznaczony. */
        const val EXTRA_ONLY = "only"
        private const val PREF_AUTHOR = "extensionAuthor"
        private const val REQUEST = 0x7e02
        private const val THEME = "theme:"
        private const val SNIPPETS = "snippets"
        private const val BLOCKS = "blocks"
        private const val STATE_NAME = "name"
        private const val STATE_AUTHOR = "author"
        private const val STATE_VERSION = "version"
        private const val STATE_DESCRIPTION = "description"
        private const val STATE_CHECKED = "checked"
        private const val STATE_ZIP = "zip"
        private const val ZIP = "extension-export"
        private const val STATE_MISSING = "missing"
    }
}

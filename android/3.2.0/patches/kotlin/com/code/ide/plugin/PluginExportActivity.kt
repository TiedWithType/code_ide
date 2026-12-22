package com.code.ide.plugin

import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.MenuItem
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.emmet.SnippetData
import com.code.ide.storage.FileTransferActivity
import com.code.ide.storage.UriBridge
import com.code.ide.syntax.CustomModes
import com.code.ide.syntax.ModeProvider
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeFonts
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.CustomFonts
import com.code.ide.util.FontUtils
import java.io.File
import java.io.IOException

/**
 * „Eksportuj jako plugin”: dane pluginu i wybór własnych elementów. ZIP powstaje i jest sprawdzany w pamięci podręcznej, dopiero potem
 * system pyta o miejsce zapisu – odrzucony eksport nie zostawia pustego pliku. Extra [EXTRA_ONLY] = zaznaczony tylko ten motyw.
 */
class PluginExportActivity : FileTransferActivity() {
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
    private lateinit var fonts: List<File>
    private lateinit var modes: List<Pair<CustomModes.Entry, File>>

    private fun t(key: String, vararg args: Any?) = AppUi.text(this, "plugin_export_$key", *args)
    private fun dp(v: Int) = Ui.dp(this, v)
    private val zip get() = File(cacheDir, "plugin-export.zip")

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        AppUi.homeBar(this)
        AppUi.applyNavigationBar(this, AppUi.screenBackground(this))
        themes = Theme.own(this)
        snippets = EmmetSnippets.load(this)
        val owned = ThemeFonts.allOwned(this)   // czcionki z paczek motywów idą razem z motywem
        fonts = CustomFonts.list(this).filter { it !in owned }.map { File(CustomFonts.dir(this), it) }
        modes = CustomModes.list(this).distinctBy { it.name }.map { it to File(CustomModes.dir(this), "${it.name}.xml") }.filter { it.second.isFile }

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
        section(AppUi.text(this, "plugin_legacy"), fonts.map { Triple(FONT + it.name, CustomFonts.label(it.name), t("font")) } +
            modes.map { (e, _) -> Triple(MODE + e.name, e.label, listOf(t("syntax"), e.glob, e.firstLine).filter { it.isNotEmpty() }.joinToString(" · ")) })
        checked.retainAll(all)   // element mógł zniknąć przed odtworzeniem ekranu

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        ListRows.cards(sections)
        if (all.isEmpty()) { content.addView(ListRows.note(this, t("empty"))); ListRows.cards(content) }
        else {
            val theme = themes.firstOrNull { it.ref == only }
            fun value(key: String, initial: String?) = state?.getString(key) ?: initial.orEmpty()
            name = field(content, "name", PluginExport.MAX_NAME, value(STATE_NAME, theme?.name))
            author = field(content, "author", PluginExport.MAX_NAME, value(STATE_AUTHOR, prefs().getString(PREF_AUTHOR, null) ?: theme?.author))
            version = field(content, "version", PluginExport.MAX_VERSION, value(STATE_VERSION, "1.0"))
            description = field(content, "description", PluginExport.MAX_DESCRIPTION, value(STATE_DESCRIPTION, null), lines = 4)
            content.addView(sections)
            missing = state?.getStringArrayList(STATE_MISSING) ?: missing
            val bar = LinearLayout(this).apply { gravity = Gravity.END; setPadding(dp(12), dp(8), dp(12), dp(12)) }
            button = Ui.button(this, t("action"), AppUi.BTN_PRIMARY) { export() }.also { bar.addView(it, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)) }
            root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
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
        parent.addView(AppUi.labeled(edit), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(16), dp(8), dp(16), 0) })
        return edit
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        if (button == null) return
        for ((key, edit) in listOf(STATE_NAME to name, STATE_AUTHOR to author, STATE_VERSION to version, STATE_DESCRIPTION to description))
            out.putString(key, edit.text.toString())
        out.putStringArrayList(STATE_CHECKED, ArrayList(checked))
        out.putStringArrayList(STATE_MISSING, missing)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != android.R.id.home) return super.onOptionsItemSelected(item)
        finish()
        return true
    }

    // --- eksport ------------------------------------------------------------------------------------------------

    private fun prefs() = @Suppress("DEPRECATION") android.preference.PreferenceManager.getDefaultSharedPreferences(this)

    private fun export() {
        val fields = mapOf("name" to name, "author" to author, "version" to version, "description" to description)
        val head = try {
            PluginExport.header(name.text.toString(), author.text.toString(), version.text.toString(), description.text.toString())
        } catch (e: PluginError) {
            val edit = fields[e.detail] ?: return show(message(e))
            edit.error = t("err_field")
            edit.requestFocus()
            return
        }
        if (checked.isEmpty()) { toast(t("none")); return }
        prefs().edit().putString(PREF_AUTHOR, head.author).apply()
        val items = PluginExport.Items(
            themes.filter { THEME + it.ref in checked }.map { it.data(it.name, it.author) },
            snippets.takeIf { SNIPPETS in checked }, snippets.takeIf { BLOCKS in checked },
            fonts.filter { FONT + it.name in checked }, modes.filter { MODE + it.first.name in checked })
        busy(true)
        val app = applicationContext
        val target = zip
        Thread({
            val result: Any = try {
                val builtin = FontUtils.builtinNames(app)
                val user = CustomFonts.dir(app).listFiles { f -> f.isFile && !f.name.startsWith(".") }.orEmpty().sortedBy { it.name.lowercase() }
                val built = PluginExport.build(head, items, builtin) { entry ->
                    PluginExport.fontSource(entry, builtin, user) { n ->
                        (if (n.startsWith(Plugins.PREFIX)) n else Plugins.fontNamed(app, n))?.let { Plugins.fontSource(app, it) }
                    }
                }
                PluginExport.write(built, target, PluginEnv(ModeProvider.instance.names(false), { emptyMap() }, builtin.toSet(),
                    Plugins.store(app).list().filter { it.manifest.integrated }.mapTo(HashSet()) { it.id },
                    { CustomFonts.valid(app, it) }, { CustomModes.trialLoad(app, it) }))
                built
            } catch (e: PluginError) {
                e
            } catch (e: IOException) {
                AppLog.e("CodeIDE", "eksport pluginu", e)
                e
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) { target.delete(); return@runOnUiThread }
                busy(false)
                when (result) {
                    is PluginExport.Built -> {
                        missing = ArrayList(result.missing)
                        if (!createFile(REQUEST, fileName(head.name), "application/zip")) { target.delete(); show(t("err_save")) }
                    }
                    is PluginError -> show(message(result))
                    else -> show(t("err_save"))
                }
            }
        }, "PluginExport").start()
    }

    private fun busy(on: Boolean) { button?.let { it.isEnabled = !on; it.alpha = if (on) 0.5f else 1f } }

    private fun fileName(name: String) = name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim(' ', '.').ifEmpty { "plugin" } + ".zip"

    override fun onTransferCancelled(request: Int) { zip.delete() }

    override fun onCreated(request: Int, uri: Uri) {
        val app = applicationContext
        val source = zip
        Thread({
            var opened = false
            val ok = try {
                source.inputStream().use { from -> UriBridge.openForWrite(app.contentResolver, uri)?.use { opened = true; from.copyTo(it) } } != null
            } catch (e: Exception) { AppLog.e("CodeIDE", "zapis pluginu", e); false }   // też RuntimeException obcego dostawcy plików
            source.delete()
            // urwany plik wyglądałby jak gotowy plugin
            if (!ok && opened) try { DocumentsContract.deleteDocument(app.contentResolver, uri) } catch (e: Exception) { AppLog.w("CodeIDE", "usunięcie pliku", e) }
            runOnUiThread {
                when {
                    !ok -> toast(t("err_save"))
                    missing.isEmpty() || isFinishing || isDestroyed -> toast(t("done"))
                    else -> show(t("done") + "\n\n" + t("missing", missing.joinToString(", ")))
                }
            }
        }, "PluginExportWrite").start()
    }

    /** Powód odrzucenia po ludzku; nieprzewidziany – klucz z plikiem i szczegółem. */
    private fun message(e: PluginError): String = when (e.key) {
        "reserved" -> t("err_reserved")
        "limit" -> when (e.detail) {
            "themes" -> t("limit_themes", PluginArchive.MAX_THEMES)
            "fonts" -> t("limit_fonts", PluginArchive.MAX_FONTS)
            "font_size" -> t("limit_font_size", e.file.substringAfter('/'), PluginArchive.MAX_FONT_BYTES shr 20)
            "syntax" -> t("limit_syntax", CustomModes.MAX_MODES)
            "syntax_size" -> t("limit_syntax_size", e.file.substringAfter('/'), CustomModes.MAX_BYTES / 1024)
            "snippets", "snippets_size", "snippets_total" -> t("limit_snippets", SnippetData.MAX_SNIPPETS)
            else -> t("limit_size", PluginArchive.MAX_ZIP shr 20)
        }
        "font_bad" -> t("err_font", e.file.substringAfter('/'))
        "mode_builtin" -> t("err_mode_builtin", e.detail)
        "mode_bad", "name_bad" -> t("err_mode", e.file.substringAfter('/'), e.detail.ifEmpty { t("err_mode_name") })
        "manifest_empty" -> t("none")
        else -> t("err_other", listOf(e.key, e.file, e.detail).filter { it.isNotEmpty() }.joinToString(" · "))
    }

    private fun show(text: String) {
        AppUi.show(AlertDialog.Builder(this).setMessage(text).setPositiveButton(android.R.string.ok, null))
    }

    private fun toast(text: String) = Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()

    companion object {
        /** Odwołanie do motywu własnego (`own:<id>`): tylko on jest zaznaczony. */
        const val EXTRA_ONLY = "only"
        private const val PREF_AUTHOR = "pluginAuthor"
        private const val REQUEST = 0x7e02
        private const val THEME = "theme:"
        private const val SNIPPETS = "snippets"
        private const val BLOCKS = "blocks"
        private const val FONT = "font:"
        private const val MODE = "mode:"
        private const val STATE_NAME = "name"
        private const val STATE_AUTHOR = "author"
        private const val STATE_VERSION = "version"
        private const val STATE_DESCRIPTION = "description"
        private const val STATE_CHECKED = "checked"
        private const val STATE_MISSING = "missing"
    }
}

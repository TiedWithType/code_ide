package com.aor.droidedit.preferences

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.aor.droidedit.theme.EditTheme
import com.aor.droidedit.theme.Theme
import com.aor.droidedit.theme.ThemeIO
import com.code.ide.compat.AppUi

/**
 * Motywy własne (M4d): jeden ekran – lista motywów z podglądem i akcjami (nowy, kopia wbudowanego,
 * import), a po wybraniu motywu jego edytor w tym samym oknie (podgląd, tokeny, kolor w panelu pod tokenem,
 * eksport, przywracanie, Usuń / Anuluj / Zapisz). Wstecz w edytorze wraca do listy (pyta o niezapisane zmiany).
 */
open class ThemePreferences : Activity() {
    private lateinit var scroll: ScrollView
    private lateinit var root: LinearLayout
    private var editing: String? = null
    private var theme: Theme? = null
    private var dirty = false
    private var pendingExport: String? = null

    private fun str(name: String, fallback: String): String {
        val id = resources.getIdentifier(name, "string", packageName)
        return if (id != 0) getString(id) else fallback
    }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingExport = savedInstanceState?.getString(STATE_EXPORT)
        actionBar?.setDisplayHomeAsUpEnabled(true)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        val id = savedInstanceState?.getString(STATE_EDIT)
        if (id != null) openCustom(id) else showList()
    }

    // JSON czekający na wybór pliku eksportu i otwarty motyw przetrwają odtworzenie aktywności
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingExport?.let { outState.putString(STATE_EXPORT, it) }
        editing?.let { outState.putString(STATE_EDIT, it) }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { @Suppress("DEPRECATION") onBackPressed(); return true }
        return super.onOptionsItemSelected(item)
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        if (editing == null) { @Suppress("DEPRECATION") super.onBackPressed(); return }
        if (!dirty) { discard(); return }
        AppUi.show(AppUi.destructive(AlertDialog.Builder(this), DialogInterface.BUTTON_POSITIVE)
            .setMessage(str("theme_discard", "Discard changes?"))
            .setNegativeButton(str("generic_cancel", "Cancel"), null)
            .setPositiveButton(str("theme_discard_yes", "Discard")) { _, _ -> discard() })
    }

    // --- lista -----------------------------------------------------------------------------------------------

    private fun showList() {
        editing = null; theme = null; dirty = false
        title = str("pref_custom_theme", "Custom themes")
        while (root.childCount > 1) root.removeViewAt(1)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4f), 0, dp(8f)) }
        list.addView(action(str("theme_create", "Create Theme"), null) { create() })
        list.addView(action(str("theme_copy_builtin", "Copy built-in theme…"), str("theme_copy_builtin_summary", "")) { copyBuiltin() })
        list.addView(action(str("theme_import", "Import theme…"), str("theme_import_summary", "")) { import() })
        val custom = Theme.getCustomThemes(applicationContext)
        list.addView(TextView(this).apply {
            text = str("theme_edit", "Edit Theme") + " · " + custom.size + " " + str("theme_custom", "custom themes")
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(color("accent_primary", android.R.attr.colorAccent))   // jak nagłówki w Ustawieniach
            setPadding(dp(16f), dp(20f), dp(16f), dp(6f))
        })
        for (value in custom) {
            val t = Theme.getTheme(value.toString().toInt(), applicationContext)
            val id = t.getId()
            list.addView(themeRow(ThemeIO.name(this, id) ?: id, t) { openCustom(id) })
        }
        scroll.removeAllViews()
        scroll.addView(list)
        scroll.scrollTo(0, 0)
        AppUi.applyFont(list)
    }

    /** Kolory jak w Ustawieniach (kolory aplikacji, a nie domyślne z motywu systemowego). */
    private fun color(name: String, attr: Int): Int {
        val id = AppUi.id(this, name, "color")
        if (id != 0) return getColor(id)
        val a = obtainStyledAttributes(intArrayOf(attr))
        return try { a.getColor(0, 0xFF888888.toInt()) } finally { a.recycle() }
    }

    private fun primary() = color("text_primary", android.R.attr.textColorPrimary)
    private fun secondary() = color("text_secondary", android.R.attr.textColorSecondary)

    private fun selectable(v: View) {
        val a = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        v.background = a.getDrawable(0); a.recycle()
        v.isClickable = true
    }

    private fun action(title: String, summary: String?, run: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        minimumHeight = dp(56f)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
        selectable(this)
        setOnClickListener { run() }
        addView(TextView(context).apply { text = title; setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); setTextColor(primary()) })
        if (!summary.isNullOrEmpty()) addView(TextView(context).apply {
            text = summary; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setTextColor(secondary())
        })
    }

    private fun themeRow(name: String, t: Theme, click: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
        selectable(this)
        setOnClickListener { click() }
        addView(TextView(context).apply { text = name; setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); setTextColor(primary()) })
        addView(TextView(context).apply {
            text = EditTheme.sample(t, short = true)
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 2
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            background = GradientDrawable().apply { cornerRadius = dp(8f).toFloat(); setColor(t.getBackground()) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(4f) })
    }

    private fun create() {
        val id = ThemeIO.nextId(this)
        val e = ThemeIO.prefs(this).edit()
        val colors = IntArray(ThemeIO.SLOTS) { 0xFFFFFFFF.toInt() }
        colors[7] = 0xFFFF0000.toInt() // INVALID
        ThemeIO.write(e, id, 0xFF000000.toInt(), colors)
        e.commit()
        Theme.reloadCustomThemes()
        openCustom(id)
    }

    private fun copyBuiltin() {
        val names = ThemeIO.builtinNames(this).toTypedArray<CharSequence>()
        AppUi.show(AlertDialog.Builder(this)
            .setTitle(str("theme_copy_builtin", "Copy built-in theme…"))
            .setItems(names) { _, which -> openCustom(ThemeIO.copyBuiltin(this, which, str("theme_copy_suffix", " (copy)"))) })
    }

    private fun import() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "application/octet-stream"))
        @Suppress("DEPRECATION") startActivityForResult(intent, REQUEST_IMPORT)
    }

    // --- edytor ----------------------------------------------------------------------------------------------

    /** Otwiera edytor motywu własnego o danym id (brak motywu = lista). */
    private fun openCustom(id: String) {
        for (value in Theme.getCustomThemes(applicationContext)) {
            val t = Theme.getTheme(value.toString().toInt(), applicationContext)
            if (t.getId() == id) { edit(t, id); return }
        }
        showList()
    }

    private fun edit(t: Theme, id: String) {
        editing = id; theme = t; dirty = false
        title = ThemeIO.name(this, id) ?: str("theme_edit", "Edit Theme")
        val editor = EditTheme(this, t, object : EditTheme.Actions {
            override fun changed() { dirty = true }
            override fun exportTheme(theme: Theme) = export(theme, id)
            override fun builtinBase(): Int = ThemeIO.base(this@ThemePreferences, id)
        })
        scroll.removeAllViews()
        scroll.addView(editor.view)
        scroll.scrollTo(0, 0)
        while (root.childCount > 1) root.removeViewAt(1)
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8f), 0, dp(8f), dp(4f)) }
        fun button(label: String, action: () -> Unit) = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = label
            setOnClickListener { action() }
        }
        buttons.addView(button(str("generic_delete", "Delete")) { confirmDelete(id) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(button(str("generic_cancel", "Cancel")) { discard() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(button(str("generic_save", "Save")) { save(t, id) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        AppUi.applyFont(root)
    }

    private fun discard() {
        Theme.reloadCustomThemes()   // zmiany w obiekcie motywu nie trafiają do ustawień
        showList()
    }

    private fun save(t: Theme, id: String) {
        val e = ThemeIO.prefs(this).edit()
        Theme.saveTo(t, e, id)
        e.commit()
        Theme.reloadCustomThemes()
        showList()
    }

    // usunięcie motywu wymaga potwierdzenia
    private fun confirmDelete(id: String) {
        AppUi.show(AppUi.destructive(AlertDialog.Builder(this), DialogInterface.BUTTON_POSITIVE)
            .setMessage(str("theme_delete_confirm", "Delete this theme?"))
            .setNegativeButton(str("generic_cancel", "Cancel"), null)
            .setPositiveButton(str("generic_delete", "Delete")) { _, _ ->
                ThemeIO.remove(this, id)
                Theme.reloadCustomThemes()
                showList()
            })
    }

    private fun export(t: Theme, id: String) {
        pendingExport = ThemeIO.toJson(this, t, id)
        val name = (ThemeIO.name(this, id) ?: "theme-$id")
            .replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifEmpty { "theme-$id" }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, "$name.json")
        @Suppress("DEPRECATION") startActivityForResult(intent, REQUEST_EXPORT)
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) { pendingExport = null; return }
        try {
            when (requestCode) {
                REQUEST_EXPORT -> {
                    val json = pendingExport ?: return
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    toast(str("theme_exported", "Theme exported"))
                }
                REQUEST_IMPORT -> {
                    // czytane najwyżej MAX_IMPORT + 1 bajtów
                    val text = contentResolver.openInputStream(uri)?.use { s ->
                        val buf = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(8192)
                        while (buf.size() <= MAX_IMPORT) {
                            val n = s.read(chunk, 0, minOf(chunk.size, MAX_IMPORT + 1 - buf.size()))
                            if (n < 0) break
                            buf.write(chunk, 0, n)
                        }
                        if (buf.size() > MAX_IMPORT) null else buf.toString("UTF-8")
                    }
                    val id = text?.let { ThemeIO.importJson(this, it) }
                    if (id == null) toast(str("theme_import_error", "This file is not a Code IDE theme"))
                    else { toast(str("theme_imported", "Theme imported")); openCustom(id) }
                }
            }
        } catch (e: Exception) {
            toast(e.message ?: e.toString())
        } finally {
            if (requestCode == REQUEST_EXPORT) pendingExport = null
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private companion object {
        const val REQUEST_EXPORT = 0x7e01
        const val REQUEST_IMPORT = 0x7e02
        const val MAX_IMPORT = 64 * 1024
        const val STATE_EXPORT = "pending_export"
        const val STATE_EDIT = "editing_theme"
    }
}

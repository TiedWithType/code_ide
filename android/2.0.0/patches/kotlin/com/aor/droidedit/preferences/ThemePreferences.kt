package com.aor.droidedit.preferences

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.preference.Preference
import android.preference.PreferenceActivity
import android.preference.PreferenceScreen
import android.widget.Toast
import com.aor.droidedit.theme.EditTheme
import com.aor.droidedit.theme.Theme
import com.aor.droidedit.theme.ThemeIO
import com.aor.droidedit.theme.ThemeSelector
import com.code.ide.compat.AppUi

/**
 * Motywy własne (2026.12.12): tworzenie, kopia motywu wbudowanego, import/eksport JSON, edycja.
 * 2026.12.13: ograniczony odczyt importu, eksport odporny na odtworzenie aktywności.
 */
open class ThemePreferences : PreferenceActivity() {

    private var editor: EditTheme? = null
    private var pendingExport: String? = null

    private fun str(name: String, fallback: String): String {
        val id = resources.getIdentifier(name, "string", packageName)
        return if (id != 0) getString(id) else fallback
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingExport = savedInstanceState?.getString(STATE_EXPORT)
        preferenceScreen = createPreferenceHierarchy()
    }

    // 2026.12.13: JSON czekający na wybór pliku eksportu przetrwa odtworzenie aktywności (obrót, brak pamięci)
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingExport?.let { outState.putString(STATE_EXPORT, it) }
    }

    override fun onDestroy() {
        editor?.dismiss()
        super.onDestroy()
    }

    protected open fun createPreferenceHierarchy(): PreferenceScreen {
        val screen = preferenceManager.createPreferenceScreen(this)

        screen.addPreference(action(str("theme_create", "Create Theme"), null) {
            val id = ThemeIO.nextId(this)
            val e = ThemeIO.prefs(this).edit()
            val colors = IntArray(ThemeIO.SLOTS) { 0xFFFFFFFF.toInt() }
            colors[7] = 0xFFFF0000.toInt() // INVALID
            ThemeIO.write(e, id, 0xFF000000.toInt(), colors)
            e.commit()
            Theme.reloadCustomThemes()
            refresh()
            openCustom(id)
        })
        screen.addPreference(action(str("theme_copy_builtin", "Copy built-in theme…"), str("theme_copy_builtin_summary", "")) {
            val names = ThemeIO.builtinNames(this).toTypedArray<CharSequence>()
            AppUi.show(AlertDialog.Builder(this)
                .setTitle(str("theme_copy_builtin", "Copy built-in theme…"))
                .setItems(names) { _, which ->
                    val id = ThemeIO.copyBuiltin(this, which, str("theme_copy_suffix", " (copy)"))
                    refresh()
                    openCustom(id)
                })
        })
        screen.addPreference(action(str("theme_import", "Import theme…"), str("theme_import_summary", "")) {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "application/octet-stream"))
            startActivityForResult(intent, REQUEST_IMPORT)
        })

        val custom = Theme.getCustomThemes(applicationContext)
        val selector = ThemeSelector(this, true)
        selector.setDialogTitle(getString(resources.getIdentifier("pref_select_theme", "string", packageName)))
        selector.entries = custom
        selector.entryValues = custom
        selector.setTitle(str("theme_edit", "Edit Theme"))
        selector.summary = custom.size.toString() + " " + str("theme_custom", "custom themes")
        selector.onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, value ->
            val theme = Theme.getTheme(value.toString().toInt(), applicationContext)
            edit(theme, theme.getId())
            false
        }
        screen.addPreference(selector)
        return screen
    }

    private fun action(title: String, summary: String?, run: () -> Unit) = Preference(this).apply {
        this.title = title
        if (!summary.isNullOrEmpty()) this.summary = summary
        onPreferenceClickListener = Preference.OnPreferenceClickListener { run(); true }
    }

    private fun refresh() { preferenceScreen = createPreferenceHierarchy() }

    /** Otwiera edytor motywu własnego o danym id. */
    private fun openCustom(id: String) {
        for (value in Theme.getCustomThemes(applicationContext)) {
            val theme = Theme.getTheme(value.toString().toInt(), applicationContext)
            if (theme.getId() == id) { edit(theme, id); return }
        }
    }

    private fun edit(theme: Theme, id: String) {
        val dialog = EditTheme(this, theme)
        dialog.extra = object : EditTheme.ExtraActions {
            override fun exportTheme(theme: Theme) {
                pendingExport = ThemeIO.toJson(this@ThemePreferences, theme, id)
                val name = (ThemeIO.name(this@ThemePreferences, id) ?: "theme-$id")
                    .replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifEmpty { "theme-$id" }
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "$name.json")
                startActivityForResult(intent, REQUEST_EXPORT)
            }
            override fun builtinBase(): Int = ThemeIO.base(this@ThemePreferences, id)
            override fun builtinName(index: Int): String? = ThemeIO.builtinNames(this@ThemePreferences).getOrNull(index)
        }
        dialog.setOnEditThemeListener(object : EditTheme.ActionListener {
            override fun cancel() { Theme.reloadCustomThemes() }
            override fun deleteTheme() {
                ThemeIO.remove(this@ThemePreferences, id)
                Theme.reloadCustomThemes()
                refresh()
            }
            override fun saveTheme(theme: Theme) {
                val e = ThemeIO.prefs(this@ThemePreferences).edit()
                Theme.saveTo(theme, e, id)
                e.commit()
                Theme.reloadCustomThemes()
                refresh()
            }
        })
        editor = dialog
        dialog.show()
    }

    @Deprecated("PreferenceActivity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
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
                    // 2026.12.13: czytane najwyżej MAX_IMPORT + 1 bajtów (wcześniej cały plik trafiał do pamięci przed sprawdzeniem)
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
                    else { toast(str("theme_imported", "Theme imported")); refresh(); openCustom(id) }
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
    }
}

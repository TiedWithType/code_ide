package com.code.ide.settings

import com.code.ide.ui.Ui
import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.content.Intent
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
import com.code.ide.theme.EditTheme
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeCard
import com.code.ide.theme.ThemeIO
import com.code.ide.theme.ThemeJson
import com.code.ide.theme.ThemeFonts
import com.code.ide.util.CustomFonts
import com.code.ide.ui.AppUi
import android.net.Uri

/**
 * Motywy własne (M4d): jeden ekran – lista motywów z podglądem i akcjami (nowy, kopia wbudowanego,
 * import), a po wybraniu motywu jego edytor w tym samym oknie (podgląd, tokeny, kolor w panelu pod tokenem,
 * eksport, przywracanie, Usuń / Anuluj / Zapisz). Wstecz w edytorze wraca do listy (pyta o niezapisane zmiany).
 */
open class ThemePreferences : com.code.ide.storage.FileTransferActivity() {
    private lateinit var scroll: ScrollView
    private lateinit var root: LinearLayout
    private var editing: String? = null
    private var theme: Theme? = null
    private var dirty = false
    /** Otwarty edytor motywu: podgląd odświeżany od razu po zmianie czcionki. */
    private var themeEditor: EditTheme? = null
    private var copying = false
    private var pendingExport: String? = null

    private fun str(name: String, fallback: String): String {
        val id = resources.getIdentifier(name, "string", packageName)
        return if (id != 0) getString(id) else fallback
    }

    private fun dp(v: Float) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingExport = savedInstanceState?.getString(STATE_EXPORT)
        actionBar?.setDisplayHomeAsUpEnabled(true)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        AppUi.applyNavigationBar(this, AppUi.screenBackground(this))
        val id = savedInstanceState?.getString(STATE_EDIT)
        if (intent?.getBooleanExtra(EXTRA_PICK, false) == true) showThemes(false)
        else if (id != null) openCustom(id) else showList()
    }

    /**
     * Lista kart motywów tylko do wyboru. [copy] = false: wybór motywu aplikacji (wbudowane i własne), klik zapisuje i zamyka;
     * [copy] = true: tylko wbudowane, klik robi z wybranego kopię i otwiera ją w edytorze (Wstecz wraca do listy motywów).
     */
    private fun showThemes(copy: Boolean) {
        copying = copy; editing = null; theme = null; dirty = false
        back.set(copy)
        title = if (copy) str("theme_copy_builtin", "Copy built-in theme…") else str("pref_theme", "Theme")
        while (root.childCount > 1) root.removeViewAt(1)
        val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(this)
        val current = prefs.getString("themePrefId", "0")?.toIntOrNull() ?: 0
        val names = if (copy) ThemeIO.builtinNames(this) else Theme.getThemeNames(this)
        val authors = if (copy) null else Theme.getThemeAuthors(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8f), 0, dp(8f)) }
        for (i in names.indices) {
            val author = if (copy) Theme.BUILTIN_AUTHOR else authors?.getOrNull(i)
            val card = ThemeCard(this).bind(Theme.getTheme(i, this), names[i], i == current, author = author)
            card.setOnClickListener {
                if (!copy) { prefs.edit().putString("themePrefId", i.toString()).apply(); finish() }
                else ThemeIO.copyBuiltin(this, i, str("theme_copy_suffix", " (copy)"))?.let { id -> copying = false; openCustom(id) }
            }
            list.addView(LinearLayout(this).apply {
                setPadding(dp(16f), dp(6f), dp(16f), dp(6f))
                addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            })
        }
        scroll.removeAllViews()
        scroll.addView(list)
        AppUi.applyFont(list)
        scroll.post { list.getChildAt(current.coerceIn(0, maxOf(list.childCount - 1, 0)))?.let { scroll.scrollTo(0, (it.top - dp(8f)).coerceAtLeast(0)) } }
    }

    // JSON czekający na wybór pliku eksportu i otwarty motyw przetrwają odtworzenie aktywności
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingExport?.let { outState.putString(STATE_EXPORT, it) }
        editing?.let { outState.putString(STATE_EDIT, it) }
    }

    /** Wstecz z edytora motywu wraca do listy (z pytaniem o niezapisane zmiany). */
    private val back = com.code.ide.ui.BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { @Suppress("DEPRECATION") onBackPressed(); return true }
        return super.onOptionsItemSelected(item)
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        if (copying) { showList(); return }
        if (editing == null) { @Suppress("DEPRECATION") super.onBackPressed(); return }
        if (!dirty) { discard(); return }
        AppUi.show(AppUi.destructive(AlertDialog.Builder(this), DialogInterface.BUTTON_POSITIVE)
            .setMessage(str("theme_discard", "Discard changes?"))
            .setNegativeButton(str("generic_cancel", "Cancel"), null)
            .setPositiveButton(str("theme_discard_yes", "Discard")) { _, _ -> discard() })
    }

    // --- lista -----------------------------------------------------------------------------------------------

    private fun showList() {
        editing = null; theme = null; dirty = false; copying = false; themeEditor = null
        back.set(false)
        title = str("pref_custom_theme", "Custom themes")
        while (root.childCount > 1) root.removeViewAt(1)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4f), 0, dp(8f)) }
        list.addView(action(str("theme_create", "Create Theme"), null) { create() })
        list.addView(action(str("theme_copy_builtin", "Copy built-in theme…"), str("theme_copy_builtin_summary", "")) { copyBuiltin() })
        list.addView(action(str("theme_import", "Import theme…"), str("theme_import_summary", "")) { import() })
        val custom = Theme.getCustomThemes(applicationContext)
        list.addView(TextView(this).apply {
            val id = AppUi.id(context, "theme_your_n", "plurals")
            text = if (id != 0) resources.getQuantityString(id, custom.size, custom.size) else "Your themes · " + custom.size
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(color("accent_primary", android.R.attr.colorAccent))   // jak nagłówki w Ustawieniach
            setPadding(dp(16f), dp(20f), dp(16f), dp(6f))
        })
        for (value in custom) {
            val t = Theme.getTheme(value.toString().toInt(), applicationContext)
            val id = t.getId()
            list.addView(themeRow(ThemeIO.name(this, id) ?: id, t, ThemeIO.author(this, id)) { openCustom(id) })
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

    /** Wiersz listy: ta sama karta co w wyborze motywu i w edytorze. */
    private fun themeRow(name: String, t: Theme, author: String?, click: () -> Unit) = LinearLayout(this).apply {
        setPadding(dp(16f), dp(6f), dp(16f), dp(6f))
        addView(ThemeCard(context).bind(t, name, author = author).apply {
            setOnClickListener { click() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun create() {
        val colors = IntArray(ThemeIO.SLOTS) { 0xFFFFFFFF.toInt() }
        colors[7] = 0xFFFF0000.toInt() // INVALID
        ThemeIO.create(this, str("theme_new", "My theme"), -1, 0xFF000000.toInt(), colors)?.let { openCustom(it) }
    }

    /** Kopia motywu wbudowanego: ta sama lista kart co wybór motywu, tylko wbudowane; klik kopiuje i otwiera edytor. */
    private fun copyBuiltin() = showThemes(true)

    private fun import() {
        pickFile(REQUEST_IMPORT, arrayOf("application/json", "text/plain", "application/zip", "application/octet-stream"))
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
        com.code.ide.util.GoogleFonts.prefetchSpecs(this, t.getFonts().mapNotNull { com.code.ide.util.GoogleFonts.parse(it) })   // lista czcionek w oknie wyboru: tylko pobrane
        back.set(true)
        title = ThemeIO.name(this, id) ?: str("theme_edit", "Edit Theme")
        lateinit var editor: EditTheme
        editor = EditTheme(this, t, object : EditTheme.Actions {
            override fun changed() { dirty = true }
            override fun exportTheme(theme: Theme) = export(theme, id, editor.name(), editor.author())
            override fun builtinBase(): Int = ThemeIO.base(this@ThemePreferences, id)
            override fun name(): CharSequence = ThemeIO.name(this@ThemePreferences, id) ?: ""
            override fun author(): CharSequence? = ThemeIO.author(this@ThemePreferences, id)
            override fun renamed(name: CharSequence) { title = name.ifEmpty { str("theme_edit", "Edit Theme") } }
        })
        themeEditor = editor
        scroll.removeAllViews()
        scroll.addView(editor.view)
        scroll.scrollTo(0, 0)
        while (root.childCount > 1) root.removeViewAt(1)
        // TFONT1: pasek w stylu Material 3 – po lewej czcionka i usunięcie (kolor błędu), po prawej Anuluj i wypełnione Zapisz
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            setPadding(dp(12f), dp(8f), dp(12f), dp(12f))
        }
        fun button(label: String, kind: Int, action: () -> Unit) = Ui.button(this, label, kind, action).apply { setPadding(dp(16f), 0, dp(16f), 0) }
        fun lp() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8f) }
        buttons.addView(button(str("theme_font", "Font"), AppUi.BTN_OUTLINED) { chooseFont(t) }, lp())
        buttons.addView(button(str("generic_delete", "Delete"), AppUi.BTN_DESTRUCTIVE) { confirmDelete(id) }, lp())
        buttons.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        buttons.addView(button(str("generic_cancel", "Cancel"), AppUi.BTN_OUTLINED) { discard() }, lp())
        buttons.addView(button(str("generic_save", "Save"), AppUi.BTN_PRIMARY) { save(t, id, editor.name(), editor.author()) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        AppUi.applyFont(root)
    }

    private fun discard() {
        Theme.reloadCustomThemes()   // zmiany w obiekcie motywu nie trafiają do pliku
        showList()
    }

    private fun save(t: Theme, id: String, name: String?, author: String?) {
        ThemeIO.save(this, id, t, name, author)
        showList()
    }

    /**
     * TFONT1: wybór czcionki motywu wg hierarchii – czcionki motywu „(motyw)”, czcionki z „Własnych czcionek”,
     * „Przywróć domyślną” (czcionka edytora). Dodawanie plików czcionek tylko przez JSON/ZIP motywu.
     */
    private fun chooseFont(theme: Theme) {
        val fonts = theme.getFonts()
        val declared = ThemeFonts.entries(fonts)
        // na liście tylko czcionki, których można użyć: niepobrane (Google) i nieistniejące wpisy są ukryte
        val own = declared.filter { entry ->
            com.code.ide.util.GoogleFonts.parse(entry)?.let { com.code.ide.util.GoogleFonts.typeface(this, it) != null }
                ?: (com.code.ide.util.FontUtils.themeTypeface(this, listOf(entry)) != null)
        }
        val owned = ThemeFonts.allOwned(this)
        val user = CustomFonts.list(this).filter { it !in owned }.map { CustomFonts.PREFIX + it }.filter { it !in own }
        val suffix = str("theme_font_theme_suffix", "(theme)")
        com.code.ide.util.GoogleFonts.prefetchSpecs(this, declared.mapNotNull { com.code.ide.util.GoogleFonts.parse(it) })   // dociągnięcie brakujących (pojawią się po ponownym otwarciu okna)
        // stała kolejność w oknie (wybór przesuwa wpis na początek listy motywu, ale nie w oknie): wg etykiety
        val ownSorted = own.sortedBy { ThemeFonts.label(it).lowercase() }
        val userSorted = user.sortedBy { ThemeFonts.label(it).lowercase() }
        val labels = ownSorted.map { ThemeFonts.label(it) + " " + suffix } + userSorted.map { ThemeFonts.label(it) } + str("theme_font_default", "Restore default (editor font)")
        val values: List<String?> = ownSorted + userSorted + listOf(null)
        val checked = if (ThemeFonts.usesEditorFont(fonts) || own.isEmpty()) values.size - 1 else values.indexOf(own.first()).coerceAtLeast(0)
        AppUi.show(AlertDialog.Builder(this)
            .setTitle(str("theme_font", "Font"))
            .setSingleChoiceItems(labels.toTypedArray<CharSequence>(), checked) { d, which ->
                theme.setFonts(if (values[which] == null && declared.isEmpty()) emptyList() else ThemeFonts.choose(fonts, values[which]))
                dirty = true
                themeEditor?.refresh()
                d.dismiss()
            }.setNegativeButton(android.R.string.cancel, null))
    }

    // usunięcie motywu wymaga potwierdzenia
    private fun confirmDelete(id: String) {
        AppUi.show(AppUi.destructive(AlertDialog.Builder(this), DialogInterface.BUTTON_POSITIVE)
            .setMessage(str("theme_delete_confirm", "Delete this theme?"))
            .setNegativeButton(str("generic_cancel", "Cancel"), null)
            .setPositiveButton(str("generic_delete", "Delete")) { _, _ ->
                ThemeIO.remove(this, id)
                showList()
            })
    }

    /** Eksport z nazwą i autorem z pól edytora; nazwa pliku = nazwa motywu. */
    private fun export(t: Theme, id: String, themeName: String?, author: String?) {
        pendingExport = ThemeIO.toJson(t, themeName, author)
        val name = (themeName ?: "theme-$id")
            .replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifEmpty { "theme-$id" }
        createFile(REQUEST_EXPORT, "$name.json")
    }

    override fun onTransferCancelled(request: Int) { pendingExport = null }

    override fun onCreated(request: Int, uri: android.net.Uri) {
        val json = pendingExport ?: return
        pendingExport = null
        writeAsync(uri, json.toByteArray(Charsets.UTF_8)) { ok ->
            toast(if (ok) str("theme_exported", "Theme exported") else str("theme_export_error", "Could not save the theme file"))
        }
    }

    override fun onPicked(request: Int, uri: android.net.Uri) {
        // plik motywu (JSON ≤ MAX_IMPORT) albo paczka ZIP: motyw .json + czcionka .ttf/.otf (trafia do czcionek użytkownika)
        readThen(uri, MAX_BUNDLE, false, { r -> r.bytes?.let { importBytes(it) } }) { id ->   // dekompresja ZIP i zapis czcionki poza wątkiem UI
            if (id == null) toast(str("theme_import_error", "This file is not a Code IDE theme"))
            else { toast(str("theme_imported", "Theme imported")); showList() }
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun importBytes(b: ByteArray): String? {
        if (b.size >= 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()) return importBundle(b)
        if (b.size > MAX_IMPORT) return null
        return ThemeIO.importJson(this, String(b, Charsets.UTF_8))
    }

    /**
     * Paczka ZIP motywu: pierwszy .json = motyw, pliki .ttf/.otf = czcionki. Ładowane są tylko czcionki wymienione w polu
     * `fonts` motywu (nazwa pliku, wielkość liter bez znaczenia); pozostałe są pomijane. Wpisy listy zamienione na
     * `custom:<plik>` czcionek użytkownika; wpisy bez pliku w paczce zostają (czcionka wbudowana/zainstalowana później).
     */
    private fun importBundle(b: ByteArray): String? {
        var json: String? = null
        val fontData = LinkedHashMap<String, ByteArray>()
        var total = 0
        try {
            java.util.zip.ZipInputStream(b.inputStream()).use { z ->
                var count = 0
                while (count++ < 32) {
                    val e = z.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name.substringAfterLast('/')
                    val low = name.lowercase()
                    val isJson = low.endsWith(".json")
                    val isFont = low.endsWith(".ttf") || low.endsWith(".otf")
                    // każdy wpis (także pomijany) czytany z limitem: bomba dekompresyjna przerywa import
                    val data = com.code.ide.storage.FileTransferActivity.readLimited(z, if (isJson) MAX_IMPORT else CustomFonts.MAX_BYTES.toInt()) ?: return null
                    total += data.size
                    if (total > MAX_BUNDLE) return null
                    if (isJson && json == null) json = String(data, Charsets.UTF_8)
                    else if (isFont && fontData.size < ThemeJson.MAX_FONTS) fontData.putIfAbsent(name, data)
                }
            }
        } catch (e: java.io.IOException) {
            return null
        }
        val text = json ?: return null
        val d = ThemeJson.parse(text) ?: return null   // czcionki dopiero po akceptacji motywu (bez osieroconych plików)
        val before = CustomFonts.list(this).map { CustomFonts.label(it).lowercase() }.toSet()
        val added = ArrayList<String>()
        val fonts = d.fonts.map { wanted ->
            val entry = fontData.keys.firstOrNull { it.equals(wanted, ignoreCase = true) } ?: return@map wanted
            val file = CustomFonts.importBytes(this, entry, fontData.getValue(entry)).file ?: return@map wanted
            if (CustomFonts.label(file).lowercase() !in before) added.add(file)   // TFONT1: nowa czcionka należy do motywu
            CustomFonts.PREFIX + file
        }
        val id = ThemeIO.importJson(this, text, fonts)
        if (id != null) ThemeFonts.setOwned(this, id, added) else added.forEach { CustomFonts.remove(this, it) }
        return id
    }

    companion object {
        /** Intencja do wyboru motywu (lista kart bez edycji): [Preferences] → Motyw. */
        const val EXTRA_PICK = "pick_theme"
        private const val REQUEST_EXPORT = 0x7e01
        private const val REQUEST_IMPORT = 0x7e02
        private const val MAX_IMPORT = 64 * 1024
        private const val MAX_BUNDLE = 3 * CustomFonts.MAX_BYTES.toInt() + MAX_IMPORT + 4096   // do 3 czcionek o maks. rozmiarze
        private const val STATE_EXPORT = "pending_export"
        private const val STATE_EDIT = "editing_theme"
    }
}

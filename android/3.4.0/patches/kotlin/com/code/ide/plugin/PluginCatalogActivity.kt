package com.code.ide.plugin

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import java.io.File

/**
 * Pluginy → Przeglądaj: pluginy ze wszystkich repozytoriów ([PluginRepos]) z wyszukiwaniem i filtrem rodzaju, w grupach aktualizacje /
 * do zainstalowania / zainstalowane. Z [EXTRA_REPOS] – lista repozytoriów. Spisy są pobierane przy otwarciu przeglądarki i na żądanie.
 */
class PluginCatalogActivity : PluginInstallActivity() {
    private val repos: Boolean by lazy { intent.getBooleanExtra(EXTRA_REPOS, false) }
    override val installs get() = !repos

    private lateinit var search: EditText
    private lateinit var scroll: ScrollView
    private val chips = LinkedHashMap<String?, TextView>()
    private var type: String? = null
    private var refreshing = false
    /** Adres → klucz napisu z powodem ostatniego nieudanego pobrania. */
    private var errors: Map<String, String> = emptyMap()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = t(if (repos) "catalog_repos" else "catalog_title")
        scroll = ScrollView(this).apply { addView(list) }
        setContentView(if (repos) scroll else browser(state))
        if (!repos && (state == null || PluginRepos.refreshing)) refresh()
    }

    private fun browser(state: Bundle?): View {
        type = state?.getString(STATE_TYPE)
        search = AppUi.search(this, t("catalog_search"), if (state == null) intent.getStringExtra(EXTRA_QUERY) else state.getString(STATE_QUERY)) { rebuild(); scroll.scrollTo(0, 0) }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(16), 0, dp(8), 0) }
        for (k in listOf(null) + PluginCatalog.TYPES) chips[k] = TextView(this).apply {
            text = t(if (k == null) "catalog_all" else "plugins_$k")
            textSize = 14f; gravity = Gravity.CENTER; minHeight = dp(40); maxLines = 1
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener { type = k; paintChips(); rebuild(); scroll.scrollTo(0, 0) }
            row.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
        }
        paintChips()
        val filters = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(row)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) }
        }
        return page(scroll, searchBar(search), filters).also { AppUi.applyFont(it) }
    }

    private fun paintChips() {
        for ((k, v) in chips) {
            AppUi.styleChip(v, k == type)
            v.isSelected = k == type
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString(STATE_TYPE, type)
        if (!repos) out.putString(STATE_QUERY, search.text.toString())
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, M_REFRESH, 0, t("catalog_refresh")).setIcon(Ui.drawable(this, "ic_set_refresh")).setIconTintList(AppUi.tint(this))
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == M_REFRESH) { refresh(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun refresh() {
        if (refreshing) return
        refreshing = true; errors = emptyMap()
        rebuild()
        PluginRepos.refresh(this, PluginRepos.enabled(this)) {
            refreshing = false; errors = it
            if (!isFinishing && !isDestroyed) rebuild()
        }
    }

    override fun rebuild() {
        if (!catalogsReady()) return
        list.removeAllViews()
        if (repos) repositories() else entries()
        styleList()
    }

    // --- przeglądarka -----------------------------------------------------------------------------------------

    private fun entries() {
        val addresses = PluginRepos.enabled(this)   // wyłączone można było przed chwilą, na ekranie repozytoriów
        val errors = errors.filterKeys { it in addresses }
        row("ic_set_cloud", t("catalog_repos"), when {
            refreshing -> t("catalog_refreshing")
            addresses.isEmpty() -> t("catalog_all_off")
            errors.isNotEmpty() -> t("catalog_failed", errors.size, addresses.size)
            else -> addresses.joinToString(" · ") { PluginRepos.cached(this, it)?.name ?: PluginCatalog.label(it) }
        }) { startActivity(Intent(this, PluginCatalogActivity::class.java).putExtra(EXTRA_REPOS, true)) }
        val all = PluginRepos.entries(this, addresses)
        val installed = Plugins.store(this).list().associate { it.id to it.manifest.version }
        val shown = all.filter { (r, e) -> (type == null || type in e.types) && e.matches(search.text.toString(), r.name) }.sortedBy { it.second.name.lowercase() }
        val groups = shown.groupBy { (_, e) -> when { e.updates(installed[e.id]) -> 0; e.id !in installed -> 1; else -> 2 } }
        var left = MAX_SHOWN
        for ((i, key) in listOf("catalog_group_updates", "catalog_group_available", "plugins_installed").withIndex()) {
            val items = groups[i].orEmpty().take(left)
            if (items.isEmpty()) continue
            left -= items.size
            header(key)
            for ((r, e) in items) row(icon(e.types), e.name, summary(r, e)) { details(r, e) }
        }
        if (shown.size > MAX_SHOWN) { list.addView(ListRows.gap(this)); note(t("catalog_more", MAX_SHOWN, shown.size)) }
        else if (shown.isEmpty()) {
            list.addView(ListRows.gap(this))
            note(t(if (all.isNotEmpty()) "catalog_nothing" else if (refreshing) "catalog_refreshing" else if (addresses.isEmpty()) "catalog_all_off" else errors.values.firstOrNull() ?: "catalog_empty"))
        }
    }

    private fun summary(r: PluginCatalog, e: PluginCatalog.Entry): String {
        // repozytorium tylko obce; nazwa równa autorowi nic nie mówi (i mogłaby udawać Code IDE) – wtedy adres
        val from = if (r.address == PluginCatalog.DEFAULT) null else if (r.name.equals(e.author, true)) PluginCatalog.label(r.address) else r.name
        val facts = listOfNotNull(e.author, from) + types(e)
        val about = if (e.description.length > MAX_ABOUT) e.description.take(MAX_ABOUT).trimEnd() + "…" else e.description
        return listOf(facts.joinToString(" · "), about).filter { it.isNotEmpty() }.joinToString("\n")
    }

    private fun types(e: PluginCatalog.Entry) = PluginCatalog.TYPES.filter { it in e.types }.map { t("plugins_$it") }

    private fun details(r: PluginCatalog, e: PluginCatalog.Entry) {
        val installed = Plugins.store(this).find(e.id)?.manifest?.version
        // nazwa jest w tytule; liczby elementów, konflikty i sama instalacja – w oknie po pobraniu
        val view = ListRows.dialog(this) {
            addView(ListRows.row(context, icon(e.types), e.version.ifEmpty { null }?.let { t("plugins_version", it) } ?: e.author,
                listOfNotNull(e.author.takeIf { e.version.isNotEmpty() }, installed?.let { t("plugins_installed_version", it) }).joinToString("\n")).view)
            if (e.description.isNotEmpty()) addView(ListRows.note(context, e.description))
            if (e.types.isNotEmpty()) addView(ListRows.header(context, t("plugins_contents")))
            for (k in PluginCatalog.TYPES) if (k in e.types) addView(ListRows.row(context, typeIcon(k), t("plugins_$k"), null).view)
            addView(ListRows.header(context, t("catalog_from")))
            addView(ListRows.row(context, "ic_set_cloud", r.name, PluginCatalog.label(r.address)).view)
            if (r.address != PluginCatalog.DEFAULT) addView(ListRows.note(context, t("catalog_foreign")))
        }
        val b = AppUi.title(AlertDialog.Builder(this), e.name).setView(view).setNegativeButton(t("generic_cancel"), null)
        // bez wersji w spisie nie wiadomo, czy jest nowsza – można pobrać ponownie
        if (installed == null || e.version.isEmpty() || e.updates(installed))
            b.setPositiveButton(t(if (e.updates(installed)) "catalog_download_update" else "catalog_download")) { _, _ -> download(e) }
        ask(b)
    }

    private fun download(e: PluginCatalog.Entry) {
        if (busy) return
        stage(e.name) { app, job ->
            val zip = File.createTempFile("plugin", ".zip", app.cacheDir)
            try {
                PluginRepos.download(e, zip) { job.cancelled }
                val s = zip.inputStream().use { Plugins.store(app).stage(it, EmmetSnippets.load(app)) }
                val m = s.content.manifest
                // plik musi być tym pluginem i tą wersją, które pokazała lista
                if (m.id != e.id || e.version.isNotEmpty() && PluginManifest.compareVersions(m.version, e.version) != 0) {
                    s.dir.deleteRecursively()
                    throw PluginError("mismatch", detail = m.name + "  " + m.version + " · " + m.author)
                }
                s
            } finally { zip.delete() }
        }
    }

    // --- repozytoria ------------------------------------------------------------------------------------------

    private fun repositories() {
        row("ic_menu_add_snippet", t("catalog_repo_add"), t("catalog_repo_add_summary")) { add() }
        row("ic_help", t("catalog_repo_help"), t("catalog_repo_help_summary")) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DOCS)).addCategory(Intent.CATEGORY_BROWSABLE)) }
            catch (e: android.content.ActivityNotFoundException) { toast(DOCS) }
        }
        header("catalog_repos")
        for (address in PluginRepos.all(this)) {
            val c = PluginRepos.cached(this, address)
            val locked = PluginRepos.trusted(this, address) == null
            val sub = listOfNotNull(PluginCatalog.label(address), if (locked) t(if (PluginRepos.changed(this, address)) "catalog_cert_changed" else "catalog_cert_needed") else if (c == null) t("catalog_not_loaded") else t("catalog_count", c.entries.size),
                c?.skipped?.takeIf { it > 0 }?.let { t("catalog_skipped", it) }).joinToString(" · ") + c?.description?.takeIf { it.isNotEmpty() }?.let { "\n" + it }.orEmpty()
            row("ic_set_cloud", c?.name ?: PluginCatalog.label(address), sub, if (locked) removeButton(address) else toggle(address, c?.name ?: PluginCatalog.label(address)),
                click = { if (locked) review(address) else about(address, c) })
        }
        list.addView(ListRows.gap(this))
        note(t("catalog_foreign"))
    }

    /** Opis i podpis od autora, a pod nimi to, co da się sprawdzić: adres i odcisk zaakceptowanego certyfikatu. */
    private fun about(address: String, c: PluginCatalog?) {
        val print = PluginCert.display(PluginRepos.trusted(this, address) ?: return)
        val b = AppUi.title(AlertDialog.Builder(this), c?.name ?: PluginCatalog.label(address)).setView(ListRows.dialog(this) {
            c?.description?.ifEmpty { null }?.let { addView(ListRows.note(context, it)) }
            addView(ListRows.row(context, "ic_set_cloud", PluginCatalog.label(address), c?.signature?.ifEmpty { null }?.let { t("catalog_signature", it) }).view)
            addView(fingerprint(print))
        })
        if (address == PluginCatalog.DEFAULT) b.setPositiveButton(android.R.string.ok, null)
        else AppUi.destructive(b.setNegativeButton(android.R.string.ok, null).setPositiveButton(t("plugins_remove_yes")) { _, _ -> confirmRemove(address) }, AlertDialog.BUTTON_POSITIVE)
        ask(b)
    }

    private fun fingerprint(print: String) =
        ListRows.row(this, "ic_set_info", t("catalog_cert_print"), print).apply { sub.typeface = android.graphics.Typeface.MONOSPACE; sub.tag = AppUi.KEEP_FONT }.view

    /** Repozytorium bez zgody na certyfikat i tak nic nie daje – zamiast przełącznika ma usuwanie. */
    private fun removeButton(address: String) =
        ListRows.iconButton(this, "ic_assist_close", t("plugins_item_remove_title", PluginCatalog.label(address))) { confirmRemove(address) }

    private fun confirmRemove(address: String) {
        dialog = AppUi.confirm(this, t("plugins_item_remove_title", PluginRepos.cached(this, address)?.name ?: PluginCatalog.label(address)), t("catalog_repo_remove"), t("plugins_remove_yes")) {
            PluginRepos.remove(this, address); rebuild()
        }
    }

    private fun toggle(address: String, name: String) = AppUi.switch(this).apply {
        isChecked = PluginRepos.isEnabled(context, address)
        contentDescription = name
        setOnCheckedChangeListener { _, on ->
            PluginRepos.setEnabled(context, address, on)
            if (on && PluginRepos.cached(context, address) == null) post { if (!isFinishing && !isDestroyed) refresh() }
        }
    }

    /** Praca w tle, wynik na wątku interfejsu, o ile okno [d] jest nadal otwarte (zamknięte = anulowane). */
    private fun check(d: AlertDialog, work: () -> Any, done: (Any) -> Unit) = Thread({
        val r = work()
        Ui.main.post { if (d.isShowing) done(r) }
    }, "PluginCatalogs").start()

    private fun problem(key: String) =
        ask(AppUi.title(AlertDialog.Builder(this), t("catalog_err_title")).setMessage(t(key)).setPositiveButton(android.R.string.ok, null))

    /** Repozytorium bez zgody albo z innym certyfikatem niż zaakceptowany. */
    private fun review(address: String) {
        ask(AppUi.title(AlertDialog.Builder(this), PluginCatalog.label(address)).setMessage(t("catalog_checking")).setNegativeButton(android.R.string.cancel, null))
        val d = dialog ?: return
        check(d, { PluginRepos.certificate(address) }) { r -> d.dismiss(); if (r is PluginCert) accept(address, r) else problem(r as String) }
    }

    /** Zgoda na certyfikat; dopiero po niej pobierany jest spis, a repozytorium zapisywane po sprawdzeniu podpisu. */
    private fun accept(address: String, cert: PluginCert) {
        val until = android.text.format.DateFormat.getMediumDateFormat(this).format(cert.expires)
        ask(AppUi.title(AlertDialog.Builder(this), t("catalog_cert_title")).setView(ListRows.dialog(this) {
            addView(ListRows.row(context, "ic_set_cloud", PluginCatalog.label(address), t("catalog_cert_until", until)).view)
            addView(fingerprint(cert.display()))
            if (PluginRepos.changed(context, address)) addView(ListRows.note(context, t("catalog_cert_changed_note")))
            addView(ListRows.note(context, t("catalog_cert_note")))
        })
            .setPositiveButton(t("catalog_cert_accept"), null).setNegativeButton(android.R.string.cancel, null))
        val d = dialog ?: return
        val ok = d.getButton(AlertDialog.BUTTON_POSITIVE)
        ok.setOnClickListener {
            ok.isEnabled = false; ok.text = t("catalog_checking")
            check(d, { PluginRepos.catalog(address, cert) }) { r ->
                d.dismiss()
                if (r is String) return@check problem(r)
                val (catalog, body) = r as Pair<*, *>
                PluginRepos.add(this, cert, catalog as PluginCatalog, body as String)
                rebuild()
            }
        }
    }

    /** Adres → certyfikat ([accept]); przy błędzie okno zostaje otwarte. */
    private fun add() {
        val input = EditText(this).apply {
            hint = t("catalog_repo_address")
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        }
        val hint = TextView(this).apply { text = t("catalog_repo_hint"); textSize = 13f; setPadding(0, 0, 0, dp(12)) }
        dialog = AppUi.input(this, t("catalog_repo_add"), input, t("catalog_repo_add_yes"), note = hint) { d ->
            val ok = d.getButton(AlertDialog.BUTTON_POSITIVE)
            if (!ok.isEnabled) return@input
            val address = PluginCatalog.address(input.text.toString())
            val known = PluginRepos.all(this)
            val problem = when {
                address == null -> "catalog_err_address"
                known.any { it.equals(address, true) } -> "catalog_err_known"
                known.size > PluginRepos.MAX -> "catalog_err_many"
                else -> null
            }
            if (problem != null) { input.error = t(problem, PluginRepos.MAX); return@input }
            ok.isEnabled = false; ok.text = t("catalog_checking")
            check(d, { PluginRepos.certificate(address!!) }) { r ->
                if (r is PluginCert) { d.dismiss(); accept(address!!, r) }
                else { ok.isEnabled = true; ok.text = t("catalog_repo_add_yes"); input.error = t(r as String) }
            }
        }
    }

    private fun note(text: String) = list.addView(ListRows.note(this, text))

    companion object {
        private const val EXTRA_REPOS = "com.code.ide.plugin.repos"
        private const val EXTRA_QUERY = "com.code.ide.plugin.query"
        private const val STATE_TYPE = "type"
        private const val STATE_QUERY = "query"
        private const val DOCS = "https://github.com/TiedWithType/code_ide/blob/main/plugins/README.md"
        private const val M_REFRESH = 1
        private const val MAX_SHOWN = 100
        private const val MAX_ABOUT = 120

        fun open(a: Activity, query: String? = null) = a.startActivity(Intent(a, PluginCatalogActivity::class.java).putExtra(EXTRA_QUERY, query))
    }
}

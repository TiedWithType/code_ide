package com.code.ide.extension

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.drawable.RotateDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.format.Formatter
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.ui.AppUi
import com.code.ide.ui.Icons
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import com.code.ide.util.Config
import java.io.File

/**
 * Rozszerzenia → Przeglądaj: rozszerzenia ze wszystkich repozytoriów ([ExtensionRepos]) z wyszukiwaniem i filtrem rodzaju, w grupach aktualizacje /
 * do zainstalowania / zainstalowane. Z [EXTRA_REPOS] – lista repozytoriów. Spisy są pobierane przy otwarciu przeglądarki i na żądanie.
 */
class ExtensionCatalogActivity : ExtensionInstallActivity() {
    private val repos: Boolean by lazy { intent.getBooleanExtra(EXTRA_REPOS, false) }
    override val installs get() = !repos

    private lateinit var search: EditText
    private lateinit var scroll: ScrollView
    private var type: String? = null
    /** Rozszerzenie, którego okno otworzy się, gdy spis będzie gotowy ([open]). */
    private var wanted: String? = null
    private var refreshing = false
    private val sync by lazy { RotateDrawable().apply { drawable = Icons.get(this@ExtensionCatalogActivity, "refresh") } }
    /** Obrót ikony odświeżania; po pobraniu kończy bieżący obrót, więc ikona nie przeskakuje. */
    private val spin by lazy {
        ObjectAnimator.ofInt(sync, "level", 0, 10000).apply {
            duration = 900; interpolator = LinearInterpolator(); repeatCount = ValueAnimator.INFINITE
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationRepeat(a: android.animation.Animator) { if (!refreshing) a.end() }
            })
        }
    }
    /** Adres → klucz napisu z powodem ostatniego nieudanego pobrania. */
    private var errors: Map<String, String> = emptyMap()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = t(if (repos) "catalog_repos" else "catalog_title")
        scroll = ScrollView(this).apply { addView(list) }
        wanted = if (state == null) intent.getStringExtra(EXTRA_ID) else state.getString(EXTRA_ID)
        setContentView(if (repos) scroll else browser(state))
        if (!repos) Extensions.watch(this, ::rebuild)
        if (!repos && (state == null || ExtensionRepos.refreshing)) refresh()
    }

    private fun browser(state: Bundle?): View {
        type = state?.getString(STATE_TYPE)
        search = AppUi.search(this, t("catalog_search"), if (state == null) intent.getStringExtra(EXTRA_QUERY) else state.getString(STATE_QUERY)) { rebuild(); scroll.scrollTo(0, 0) }
        return page(scroll, searchBar(search)).also { AppUi.applyFont(it) }
    }

    override fun onDestroy() {
        spin.cancel()
        super.onDestroy()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString(STATE_TYPE, type)
        out.putString(EXTRA_ID, wanted)
        if (!repos) out.putString(STATE_QUERY, search.text.toString())
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, M_REFRESH, 0, t("catalog_refresh")).setIcon(sync).setIconTintList(AppUi.tint(this))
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
        if (!spin.isStarted) spin.start()
        rebuild()
        ExtensionRepos.refresh(this, ExtensionRepos.enabled(this)) {
            refreshing = false; errors = it
            if (!isFinishing && !isDestroyed) rebuild()
        }
    }

    override fun rebuild() {
        if (!catalogsReady()) return
        list.removeAllViews()
        if (repos) repositories() else entries()
        styleList()
        val id = wanted ?: return
        if (refreshing) return   // spis z pamięci może mieć starszą wersję
        val found = ExtensionRepos.entries(this, ExtensionRepos.enabled(this)).firstOrNull { it.second.id == id }
        if (found != null && !busy) details(found.first, found.second)   // bez sieci albo z wyłączonym repozytorium: okno po następnym odświeżeniu
    }

    // --- przeglądarka -----------------------------------------------------------------------------------------

    private fun entries() {
        val addresses = ExtensionRepos.enabled(this)   // wyłączone można było przed chwilą, na ekranie repozytoriów
        val errors = errors.filterKeys { it in addresses }
        header("catalog_scope")
        row("cloud", t("catalog_repos"), when {
            refreshing -> t("catalog_refreshing")
            addresses.isEmpty() -> t("catalog_all_off")
            errors.isNotEmpty() -> t("catalog_failed", errors.size, addresses.size)
            else -> t("catalog_added", ExtensionRepos.all(this).size)
        }) { startActivity(Intent(this, ExtensionCatalogActivity::class.java).putExtra(EXTRA_REPOS, true)) }
        fun name(k: String?) = t(if (k == null) "catalog_all" else "extensions_$k")
        fun again() { rebuild(); scroll.scrollTo(0, 0) }
        choiceRow("outline", "catalog_show", listOf(null) + ExtensionCatalog.TYPES, type, ::name) { type = it; again() }
        val sort = sortRow("catalogSort", ExtensionSort.CATALOG, ::again)
        val all = ExtensionRepos.entries(this, addresses)
        val installed = Extensions.store(this).list().associate { it.id to it.newer }
        if (wanted != null && ExtensionCatalog.DEFAULT !in addresses) note(t("catalog_official_off"))
        val shown = all.filter { (r, e) -> (type == null || type in e.types) && e.matches(search.text.toString(), r.name) }
            .let { list -> sort.sort(list) { (_, e) -> ExtensionSort.Fields(e.name, e.author, e.types, size = e.size) } }
        val groups = shown.groupBy { (_, e) -> when { e.updates(installed[e.id]) -> 0; e.id !in installed -> 1; else -> 2 } }
        var left = MAX_SHOWN
        for ((i, key) in listOf("catalog_group_updates", "catalog_group_available", "extensions_installed").withIndex()) {
            val items = groups[i].orEmpty().take(left)
            if (items.isEmpty()) continue
            left -= items.size
            header(key)
            for ((r, e) in items) row(icon(e.types), e.name, summary(e)) { details(r, e) }
        }
        if (shown.size > MAX_SHOWN) { list.addView(ListRows.gap(this)); note(t("catalog_more", MAX_SHOWN, shown.size)) }
        else if (shown.isEmpty()) {
            list.addView(ListRows.gap(this))
            note(t(if (all.isNotEmpty()) "catalog_nothing" else if (refreshing) "catalog_refreshing" else if (addresses.isEmpty()) "catalog_all_off" else errors.values.firstOrNull() ?: "catalog_empty"))
        }
    }

    /** Karta to nazwa i opis; autor, wersja, rozmiar, rodzaje i repozytorium – w [details]. */
    private fun summary(e: ExtensionCatalog.Entry): String? =
        (if (e.description.length > MAX_ABOUT) e.description.take(MAX_ABOUT).trimEnd() + "…" else e.description).ifEmpty { null }

    private fun details(r: ExtensionCatalog, e: ExtensionCatalog.Entry) {
        wanted = null
        val own = Extensions.store(this).find(e.id)
        val installed = own?.manifest?.version
        val lacking = Extensions.store(this).lacking(e.needs)
        val here = Extensions.store(this).list().mapTo(HashSet()) { it.id }   // zainstalowane, więc wystarczy włączyć
        // nazwa jest w tytule; liczby elementów, konflikty i sama instalacja – w oknie po pobraniu
        val view = ListRows.dialog(this) {
            addView(ListRows.row(context, icon(e.types), e.version.ifEmpty { null }?.let { t("extensions_version", it) } ?: e.author,
                listOfNotNull(e.author.takeIf { e.version.isNotEmpty() }, installed?.let { t("extensions_installed_version", it) },
                    e.size.takeIf { it > 0 }?.let { t("catalog_size", Formatter.formatShortFileSize(context, it)) }).joinToString("\n")).view)
            if (e.description.isNotEmpty()) addView(ListRows.note(context, e.description))
            if (e.types.isNotEmpty()) addView(ListRows.header(context, t("extensions_contents")))
            for (k in ExtensionCatalog.TYPES) if (k in e.types) addView(ListRows.row(context, typeIcon(k), t("extensions_$k"), null).view)
            if (e.needs.isNotEmpty()) addView(ListRows.header(context, t("extensions_requires")))
            for (n in e.needs) addView(ListRows.row(context, "extension", n.name, if (n in lacking) t(if (n.id in here) "catalog_need_off" else "catalog_need_missing") else null).view)
            addView(ListRows.header(context, t("catalog_from")))
            addView(ListRows.row(context, "cloud", r.title(r.address == ExtensionCatalog.DEFAULT), ExtensionCatalog.label(r.address)).view)
            if (r.address != ExtensionCatalog.DEFAULT) addView(ListRows.note(context, t("catalog_foreign")))
        }
        val b = AppUi.title(AlertDialog.Builder(this), e.name).setView(view).setNegativeButton(t("generic_cancel"), null)
        // bez wersji w spisie nie wiadomo, czy jest nowsza – można pobrać ponownie
        if (own == null || e.version.isEmpty() || e.updates(own.newer)) when (val n = lacking.firstOrNull()) {
            null -> b.setPositiveButton(t(if (e.updates(own?.newer)) "catalog_download_update" else "catalog_download")) { _, _ -> download(r, e) }
            // EXT-ID: najpierw zależność – ze spisu tego samego repozytorium, a gdy jej tam nie ma, z dowolnego włączonego
            else -> if (n.id in here) b.setPositiveButton(t("catalog_need_open", n.name)) { _, _ -> startActivity(Intent(this, ExtensionsActivity::class.java)) }   // lista z przełącznikami
                else ExtensionRepos.entries(this, listOf(r.address) + ExtensionRepos.enabled(this)).firstOrNull { it.second.id == n.id }
                    ?.let { (from, need) -> b.setPositiveButton(t("catalog_need_open", n.name)) { _, _ -> details(from, need) } }
        }
        ask(b)
    }

    private fun download(r: ExtensionCatalog, e: ExtensionCatalog.Entry) {
        if (busy) return
        stage(e.name) { app, job ->
            val zip = File.createTempFile("extension", ".zip", app.cacheDir)
            try {
                ExtensionRepos.download(e, zip) { job.cancelled }
                val s = zip.inputStream().use { Extensions.store(app).stage(it, EmmetSnippets.load(app), trusted = e.official && ExtensionRepos.trusted(app, r.address) == ExtensionCert.OFFICIAL) }
                val m = s.content.manifest
                // plik musi być tym rozszerzeniem i tą wersją, które pokazała lista
                if (m.id != e.id || e.version.isNotEmpty() && ExtensionManifest.compareVersions(m.version, e.version) != 0) {
                    s.dir.deleteRecursively()
                    throw ExtensionError("mismatch", detail = m.name + "  " + m.version + " · " + m.author)
                }
                s
            } finally { zip.delete() }
        }
    }

    // --- repozytoria ------------------------------------------------------------------------------------------

    private fun repositories() {
        row("add", t("catalog_repo_add"), t("catalog_repo_add_summary")) { add() }
        row("help", t("catalog_repo_help"), t("catalog_repo_help_summary")) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DOCS)).addCategory(Intent.CATEGORY_BROWSABLE)) }
            catch (e: android.content.ActivityNotFoundException) { toast(DOCS) }
        }
        header("catalog_repos")
        for (address in ExtensionRepos.all(this)) {
            val c = ExtensionRepos.cached(this, address)
            val locked = ExtensionRepos.trusted(this, address) == null
            val name = c?.title(address == ExtensionCatalog.DEFAULT) ?: ExtensionCatalog.label(address)
            val sub = when {
                locked -> t(if (ExtensionRepos.changed(this, address)) "catalog_cert_changed" else "catalog_cert_needed")
                c == null -> t("catalog_not_loaded")
                else -> c.description.ifEmpty { null }
            }
            row("cloud", name, sub, if (locked) removeButton(address) else toggle(address, name),
                click = { if (locked) review(address) else about(address, c) })
        }
        list.addView(ListRows.gap(this))
        note(t("catalog_foreign"))
    }

    /** Opis i podpis od autora, liczba rozszerzeń, a przy nich to, co da się sprawdzić: adres i odcisk zaakceptowanego certyfikatu. */
    private fun about(address: String, c: ExtensionCatalog?) {
        val print = ExtensionCert.display(ExtensionRepos.trusted(this, address) ?: return)
        val b = AppUi.title(AlertDialog.Builder(this), c?.title(address == ExtensionCatalog.DEFAULT) ?: ExtensionCatalog.label(address)).setView(ListRows.dialog(this) {
            c?.description?.ifEmpty { null }?.let { addView(ListRows.note(context, it)) }
            addView(ListRows.row(context, "cloud", ExtensionCatalog.label(address), c?.signature?.ifEmpty { null }?.let { t("catalog_signature", it) }).view)
            if (c != null) addView(ListRows.row(context, "extension", t("catalog_count", c.entries.size), c.skipped.takeIf { it > 0 }?.let { t("catalog_skipped", it) }).view)
            addView(fingerprint(print))
        })
        if (address == ExtensionCatalog.DEFAULT) b.setPositiveButton(android.R.string.ok, null)
        else AppUi.destructive(b.setNegativeButton(android.R.string.ok, null).setPositiveButton(t("extensions_remove_yes")) { _, _ -> confirmRemove(address) }, AlertDialog.BUTTON_POSITIVE)
        ask(b)
    }

    private fun fingerprint(print: String) =
        ListRows.row(this, "info", t("catalog_cert_print"), print).apply { sub.typeface = android.graphics.Typeface.MONOSPACE; sub.tag = AppUi.KEEP_FONT }.view

    /** Repozytorium bez zgody na certyfikat i tak nic nie daje – zamiast przełącznika ma usuwanie. */
    private fun removeButton(address: String) =
        ListRows.iconButton(this, "close", t("extensions_item_remove_title", ExtensionCatalog.label(address))) { confirmRemove(address) }

    private fun confirmRemove(address: String) {
        dialog = AppUi.confirmDelete(this, t("catalog_repo_remove_title")) {
            ExtensionRepos.remove(this, address); rebuild()
        }
    }

    private fun toggle(address: String, name: String) = AppUi.switch(this).apply {
        isChecked = ExtensionRepos.isEnabled(context, address)
        contentDescription = name
        setOnCheckedChangeListener { _, on ->
            ExtensionRepos.setEnabled(context, address, on)
            if (on && ExtensionRepos.cached(context, address) == null) post { if (!isFinishing && !isDestroyed) refresh() }
        }
    }

    /** Praca w tle, wynik na wątku interfejsu, o ile okno [d] jest nadal otwarte (zamknięte = anulowane). */
    private fun check(d: AlertDialog, work: () -> Any, done: (Any) -> Unit) = Thread({
        val r = work()
        Ui.main.post { if (d.isShowing) done(r) }
    }, "ExtensionCatalogs").start()

    private fun problem(key: String) =
        ask(AppUi.title(AlertDialog.Builder(this), t("catalog_err_title")).setMessage(t(key)).setPositiveButton(android.R.string.ok, null))

    /** Repozytorium bez zgody albo z innym certyfikatem niż zaakceptowany. */
    private fun review(address: String) {
        ask(AppUi.title(AlertDialog.Builder(this), ExtensionCatalog.label(address)).setMessage(t("catalog_checking")).setNegativeButton(android.R.string.cancel, null))
        val d = dialog ?: return
        check(d, { ExtensionRepos.certificate(address) }) { r -> d.dismiss(); if (r is ExtensionCert) accept(address, r) else problem(r as String) }
    }

    /** Zgoda na certyfikat; dopiero po niej pobierany jest spis, a repozytorium zapisywane po sprawdzeniu podpisu. */
    private fun accept(address: String, cert: ExtensionCert) {
        val until = android.text.format.DateFormat.getMediumDateFormat(this).format(cert.expires)
        ask(AppUi.title(AlertDialog.Builder(this), t("catalog_cert_title")).setView(ListRows.dialog(this) {
            addView(ListRows.row(context, "cloud", ExtensionCatalog.label(address), t("catalog_cert_until", until)).view)
            addView(fingerprint(cert.display()))
            if (ExtensionRepos.changed(context, address)) addView(ListRows.note(context, t("catalog_cert_changed_note")))
            addView(ListRows.note(context, t("catalog_cert_note")))
        })
            .setPositiveButton(t("catalog_cert_accept"), null).setNegativeButton(android.R.string.cancel, null))
        val d = dialog ?: return
        val ok = d.getButton(AlertDialog.BUTTON_POSITIVE)
        ok.setOnClickListener {
            ok.isEnabled = false; ok.text = t("catalog_checking")
            check(d, { ExtensionRepos.catalog(address, cert) }) { r ->
                d.dismiss()
                if (r is String) return@check problem(r)
                val (catalog, body) = r as Pair<*, *>
                ExtensionRepos.add(this, cert, catalog as ExtensionCatalog, body as String)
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
            val address = ExtensionCatalog.address(input.text.toString())
            val known = ExtensionRepos.all(this)
            val problem = when {
                address == null -> "catalog_err_address"
                known.any { it.equals(address, true) } -> "catalog_err_known"
                known.size > ExtensionRepos.MAX -> "catalog_err_many"
                else -> null
            }
            if (problem != null) { input.error = t(problem, ExtensionRepos.MAX); return@input }
            ok.isEnabled = false; ok.text = t("catalog_checking")
            check(d, { ExtensionRepos.certificate(address!!) }) { r ->
                if (r is ExtensionCert) { d.dismiss(); accept(address!!, r) }
                else { ok.isEnabled = true; ok.text = t("catalog_repo_add_yes"); input.error = t(r as String) }
            }
        }
    }

    private fun note(text: String) = list.addView(ListRows.note(this, text))

    companion object {
        private const val EXTRA_REPOS = "com.code.ide.extension.repos"
        private const val EXTRA_QUERY = "com.code.ide.extension.query"
        private const val EXTRA_ID = "com.code.ide.extension.id"
        private const val STATE_TYPE = "type"
        private const val STATE_QUERY = "query"
        private const val DOCS = "https://github.com/${Config.REPOSITORY}/blob/HEAD/${Config.Extensions.FOLDER}/${Config.Extensions.GUIDE}"
        private const val M_REFRESH = 1
        private const val MAX_SHOWN = 100
        private const val MAX_ABOUT = 120

        /** [id] – od razu okno tego rozszerzenia, z przyciskiem pobierania. */
        fun open(a: Activity, query: String? = null, id: String? = null) =
            a.startActivity(Intent(a, ExtensionCatalogActivity::class.java).putExtra(EXTRA_QUERY, query).putExtra(EXTRA_ID, id))
    }
}

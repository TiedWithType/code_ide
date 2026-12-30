package com.code.ide.extension

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.view.Menu
import android.view.View
import android.widget.EditText
import android.widget.ScrollView
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.update.Updater

/**
 * Rozszerzenia → Przeglądaj: rozszerzenia ze wszystkich repozytoriów ([ExtensionRepos]) z wyszukiwaniem i filtrem rodzaju, w grupach aktualizacje /
 * do zainstalowania / zainstalowane. Spisy są pobierane przy otwarciu przeglądarki i na żądanie.
 */
class ExtensionCatalogActivity : ExtensionInstallActivity() {
    private lateinit var search: EditText
    private lateinit var scroll: ScrollView
    private var type: String? = null
    /** Rozszerzenie, którego okno otworzy się, gdy spis będzie gotowy ([open]). */
    private var wanted: String? = null
    private val refresh = CatalogRefresh(this, ::rebuild)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = t("catalog_title")
        scroll = ScrollView(this).apply { addView(list) }
        wanted = if (state == null) intent.getStringExtra(EXTRA_ID) else state.getString(EXTRA_ID)
        setContentView(browser(state))
        Extensions.watch(this, ::rebuild)
        if (state == null || ExtensionRepos.refreshing) refresh.start()
    }

    private fun browser(state: Bundle?): View {
        type = state?.getString(STATE_TYPE)
        search = AppUi.search(this, t("catalog_search"), if (state == null) intent.getStringExtra(EXTRA_QUERY) else state.getString(STATE_QUERY)) { rebuild(); scroll.scrollTo(0, 0) }
        return page(scroll, searchBar(search)).also { AppUi.applyFont(it) }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString(STATE_TYPE, type)
        out.putString(EXTRA_ID, wanted)
        out.putString(STATE_QUERY, search.text.toString())
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean { refresh.add(menu); return true }
    override fun onDestroy() { refresh.stop(); super.onDestroy() }

    override fun rebuild() {
        if (!catalogsReady()) return
        list.removeAllViews()
        entries()
        styleList()
        val id = wanted ?: return
        if (refresh.running) return   // spis z pamięci może mieć starszą wersję
        val found = ExtensionRepos.entries(this, ExtensionRepos.enabled(this)).firstOrNull { it.second.id == id }
        if (found != null && !busy) details(found.first, found.second)   // bez sieci albo z wyłączonym repozytorium: okno po następnym odświeżeniu
    }

    // --- przeglądarka -----------------------------------------------------------------------------------------

    private fun entries() {
        val addresses = ExtensionRepos.enabled(this)   // wyłączone można było przed chwilą, na ekranie repozytoriów
        val errors = refresh.errors.filterKeys { it in addresses }
        header("catalog_scope")
        row("cloud", t("catalog_repos"), when {
            refresh.running -> t("catalog_refreshing")
            addresses.isEmpty() -> t("catalog_all_off")
            errors.isNotEmpty() -> t("catalog_failed", errors.size, addresses.size)
            else -> t("catalog_added", ExtensionRepos.all(this).size)
        }) { startActivity(Intent(this, ExtensionReposActivity::class.java)) }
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
            note(t(if (all.isNotEmpty()) "catalog_nothing" else if (refresh.running) "catalog_refreshing" else if (addresses.isEmpty()) "catalog_all_off" else errors.values.firstOrNull() ?: "catalog_empty"))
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
        val old = ExtensionManifest.tooOld(e.minApp)
        val here = Extensions.store(this).list().mapTo(HashSet()) { it.id }   // zainstalowane, więc wystarczy włączyć
        // nazwa jest w tytule; liczby elementów, konflikty i sama instalacja – w oknie po pobraniu
        val view = ListRows.dialog(this) {
            addView(ListRows.row(context, icon(e.types), e.version.ifEmpty { null }?.let { t("extensions_version", it) } ?: e.author,
                listOfNotNull(e.author.takeIf { e.version.isNotEmpty() }, installed?.let { t("extensions_installed_version", it) },
                    e.size.takeIf { it > 0 }?.let { t("catalog_size", Formatter.formatShortFileSize(context, it)) }).joinToString("\n")).view)
            if (e.description.isNotEmpty()) addView(ListRows.note(context, e.description))
            if (e.types.isNotEmpty()) addView(ListRows.header(context, t("extensions_contents")))
            for (k in ExtensionCatalog.TYPES) if (k in e.types) addView(ListRows.row(context, typeIcon(k), t("extensions_$k"), null).view)
            if (old) addView(ListRows.note(context, t("extension_err_app", e.minApp)))
            if (e.needs.isNotEmpty()) addView(ListRows.header(context, t("extensions_requires")))
            for (n in e.needs) addView(ListRows.row(context, "extension", n.name, if (n in lacking) t(if (n.id in here) "catalog_need_off" else "catalog_need_missing") else null).view)
            addView(ListRows.header(context, t("catalog_from")))
            addView(ListRows.row(context, "cloud", r.title(r.address == ExtensionCatalog.DEFAULT), ExtensionCatalog.label(r.address)).view)
            if (r.address != ExtensionCatalog.DEFAULT) addView(ListRows.note(context, t("catalog_foreign")))
        }
        val b = AppUi.title(AlertDialog.Builder(this), e.name).setView(view).setNegativeButton(t("generic_cancel"), null)
        // bez wersji w spisie nie wiadomo, czy jest nowsza – można pobrać ponownie
        if (old) b.setPositiveButton(t("update_check_now")) { _, _ -> updateApp() }
        else if (own == null || e.version.isEmpty() || e.updates(own.newer)) when (val n = lacking.firstOrNull()) {
            null -> b.setPositiveButton(t(if (e.updates(own?.newer)) "catalog_download_update" else "catalog_download")) { _, _ -> download(r, e) }
            // EXT-ID: najpierw zależność – ze spisu tego samego repozytorium, a gdy jej tam nie ma, z dowolnego włączonego
            else -> if (n.id in here) b.setPositiveButton(t("catalog_need_open", n.name)) { _, _ -> startActivity(Intent(this, ExtensionsActivity::class.java)) }   // lista z przełącznikami
                else ExtensionRepos.entries(this, listOf(r.address) + ExtensionRepos.enabled(this)).firstOrNull { it.second.id == n.id }
                    ?.let { (from, need) -> b.setPositiveButton(t("catalog_need_open", n.name)) { _, _ -> details(from, need) } }
        }
        ask(b)
    }

    /** EXT-MINAPP: rozszerzenie dla nowszej aplikacji – od razu sprawdzenie, czy ona już jest. */
    private fun updateApp() {
        toast(t("update_checking"))
        Updater.check(this) { r ->
            if (isFinishing || isDestroyed) return@check
            when (r) {
                is Updater.Result.Available -> Updater.offer(this, r.release)
                is Updater.Result.UpToDate -> toast(t("update_up_to_date", r.name))
                is Updater.Result.Failed -> toast(r.message)
            }
        }
    }

    private fun download(r: ExtensionCatalog, e: ExtensionCatalog.Entry) {
        if (busy) return
        stage(e.name) { app, job ->
            val s = Extensions.store(app).stage(ExtensionRepos.download(e) { job.cancelled }, EmmetSnippets.load(app), trusted = e.official && ExtensionRepos.trusted(app, r.address) == ExtensionCert.OFFICIAL)
            val m = s.content.manifest
            // plik musi być tym rozszerzeniem i tą wersją, które pokazała lista
            if (m.id != e.id || e.version.isNotEmpty() && ExtensionManifest.compareVersions(m.version, e.version) != 0) {
                s.dir.deleteRecursively()
                throw ExtensionError("mismatch", detail = m.name + "  " + m.version + " · " + m.author)
            }
            s
        }
    }

    private fun note(text: String) = list.addView(ListRows.note(this, text))

    companion object {
        private const val EXTRA_QUERY = "com.code.ide.extension.query"
        private const val EXTRA_ID = "com.code.ide.extension.id"
        private const val STATE_TYPE = "type"
        private const val STATE_QUERY = "query"
        private const val MAX_SHOWN = 100
        private const val MAX_ABOUT = 120

        /** [id] – od razu okno tego rozszerzenia, z przyciskiem pobierania. */
        fun open(a: Activity, query: String? = null, id: String? = null) =
            a.startActivity(Intent(a, ExtensionCatalogActivity::class.java).putExtra(EXTRA_QUERY, query).putExtra(EXTRA_ID, id))
    }
}

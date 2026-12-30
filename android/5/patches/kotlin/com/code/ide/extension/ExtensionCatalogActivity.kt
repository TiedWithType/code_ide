package com.code.ide.extension

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.View
import android.widget.EditText
import android.widget.ScrollView
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows

/**
 * Rozszerzenia → Przeglądaj: niezainstalowane rozszerzenia ze wszystkich repozytoriów ([ExtensionRepos]) z wyszukiwaniem i filtrem
 * rodzaju, w grupach według rodzaju; zainstalowane i ich aktualizacje są w [ExtensionsActivity]. Spisy są pobierane przy otwarciu przeglądarki i na żądanie.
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
        if (found != null && !busy) { wanted = null; offer(found.first, found.second) }   // bez sieci albo z wyłączonym repozytorium: okno po następnym odświeżeniu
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
        val installed = Extensions.store(this).list().mapTo(HashSet()) { it.id }
        if (wanted != null && ExtensionCatalog.DEFAULT !in addresses) note(t("catalog_official_off"))
        val found = all.filter { (r, e) -> (type == null || type in e.types) && e.matches(search.text.toString(), r.name) }
        val shown = sort.sort(found.filter { it.second.id !in installed }) { (_, e) -> ExtensionSort.Fields(e.name, e.author, size = e.size) }
        val groups = shown.groupBy { (_, e) -> ExtensionSort.category(e.types) }
        var left = MAX_SHOWN
        for (key in ExtensionSort.CATEGORIES) {
            val items = groups[key].orEmpty().take(left)
            if (items.isEmpty()) continue
            left -= items.size
            header("extensions_$key")
            for ((r, e) in items) row(icon(e.types), e.name, summary(e)) { offer(r, e) }
        }
        if (shown.size > MAX_SHOWN) { list.addView(ListRows.gap(this)); note(t("catalog_more", MAX_SHOWN, shown.size)) }
        else if (shown.isEmpty()) {
            list.addView(ListRows.gap(this))
            note(t(if (found.isNotEmpty()) "catalog_installed" else if (all.isNotEmpty()) "catalog_nothing" else if (refresh.running) "catalog_refreshing" else if (addresses.isEmpty()) "catalog_all_off" else errors.values.firstOrNull() ?: "catalog_empty"))
        }
    }

    /** Karta to nazwa i opis; autor, wersja, rozmiar, rodzaje i repozytorium – w oknie [offer]. */
    private fun summary(e: ExtensionCatalog.Entry): String? =
        (if (e.description.length > MAX_ABOUT) e.description.take(MAX_ABOUT).trimEnd() + "…" else e.description).ifEmpty { null }

    private fun note(text: String) = list.addView(ListRows.note(this, text))

    companion object {
        private const val EXTRA_QUERY = "com.code.ide.extension.query"
        private const val EXTRA_ID = "com.code.ide.extension.id"
        private const val STATE_TYPE = "type"
        private const val STATE_QUERY = "query"
        private const val MAX_SHOWN = 100
        private const val MAX_ABOUT = 120

        /** [id] – od razu okno tego rozszerzenia z przyciskiem pobierania, a zainstalowanego – szczegóły z aktualizacją. */
        fun open(a: Activity, query: String? = null, id: String? = null) =
            if (id != null && Extensions.store(a).find(id) != null) ExtensionsActivity.details(a, id) else a.startActivity(Intent(a, ExtensionCatalogActivity::class.java).putExtra(EXTRA_QUERY, query).putExtra(EXTRA_ID, id))
    }
}

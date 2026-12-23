package com.code.ide.emmet

import com.code.ide.ui.Screen
import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import java.io.IOException
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui

/**
 * Lista wpisów jednego rodzaju, własnych i z włączonych pluginów ([EmmetSnippetsActivity] – skróty Emmet, [CodeBlocksActivity] – bloki kodu).
 * Jeden przewijany ekran w stylu akordeonu: języki z wpisami → grupy → wpisy, każdy poziom rozwijany dotknięciem.
 * Na start pusto: języki i grupy pojawiają się z pierwszym wpisem; jedyny język (i jego jedyna grupa) jest otwarty,
 * nowo powstały język lub grupa (po dodaniu wpisu) otwiera się sama. Otwarta grupa ma zamiast strzałki przycisk dzielony: usuń | lista akcji. Wpis z pluginu ma przy skrócie nazwę
 * pluginu, a tylko do odczytu otwiera podgląd i nie daje się zmienić.
 */
abstract class SnippetListActivity : Screen() {
    /** Rodzaj wpisów na liście ([SnippetData.KIND_EMMET] / [SnippetData.KIND_TEXT]). */
    protected abstract val kind: String
    /** Formularz wpisu tego rodzaju. */
    protected abstract val editor: Class<out Activity>
    /** Tytuł listy i etykieta „Dodaj…” (klucze snip_*). */
    protected abstract val titleKey: String
    protected abstract val addKey: String
    /** Język nowego wpisu dodawanego z poziomu języków. */
    protected abstract val defaultMode: String

    private class Row(val type: Int, val title: CharSequence, val sub: String?) {
        var level = 0
        /** Wiersz rozwijany: null – zwykły, true/false – otwarty/zamknięty (strzałka). */
        var open: Boolean? = null
        /** Klucz wiersza rozwijanego – po nim animuje się strzałka. */
        var id = ""
        /** Otwarta grupa: usunięcie i pozostałe akcje (przycisk dzielony zamiast strzałki). */
        var delete: (() -> Unit)? = null
        var actions: List<AppUi.Choice> = emptyList()
        var click: (() -> Unit)? = null
        var longClick: (() -> Unit)? = null
    }

    private val openLangs = HashSet<String>()
    private val openGroups = HashSet<String>()
    /** Sekcje (języki i grupy) widziane przy poprzednim budowaniu – nowe otwierają się same. */
    private var known: HashSet<String>? = null
    /** Język i grupa ostatnio otwarte – kontekst „Dodaj”. */
    private var focusMode: String? = null
    private var focusGroup = ""
    /** Widok złożony z ostatniego [rebuild]; tylko do odczytu – zmiany przez [EmmetSnippets.edit]. */
    private lateinit var layers: SnippetLayers
    private val data get() = layers.effective
    /** Wpisy na liście: wszystkie albo pasujące do [query]. */
    private lateinit var shown: SnippetData
    private var query = ""
    /** Języki i grupy zwinięte w wynikach szukania (na start wszystko rozwinięte); nowe zapytanie rozwija je znowu. */
    private val folded = HashSet<String>()
    private lateinit var search: View
    /** Właśnie dotknięty wiersz: jego strzałka obraca się przy najbliższym rysowaniu (lista tworzy widoki od nowa). */
    private var flipped = ""
    private var flippedAt = 0L
    private val rows = ArrayList<Row>()
    private lateinit var adapter: Adapter
    private lateinit var undoBar: LinearLayout
    private lateinit var undoText: TextView
    private var undo: EmmetSnippets.Edit? = null
    private val ui = Ui.main
    private val hideUndo = Runnable { undoBar.visibility = View.GONE; undo = null }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        state?.getStringArrayList("openLangs")?.let { openLangs.addAll(it) }
        state?.getStringArrayList("openGroups")?.let { openGroups.addAll(it) }
        query = state?.getString("query").orEmpty()
        buildLayout()
        title = t(titleKey)
    }

    /** Także po powrocie z ekranu Pluginy albo z formularza; „Cofnij” znika, gdy od zmiany zapisano coś innego. */
    override fun onResume() {
        super.onResume()
        if (undo?.let { EmmetSnippets.canUndo(this, it) } == false) { ui.removeCallbacks(hideUndo); hideUndo.run() }
        rebuild()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putStringArrayList("openLangs", ArrayList(openLangs))
        out.putStringArrayList("openGroups", ArrayList(openGroups))
        out.putString("query", query)
    }

    override fun onDestroy() {
        ui.removeCallbacks(hideUndo)
        super.onDestroy()
    }

    override val prefix = "snip_"
    private val primary get() = Ui.appColor(this, "text_primary", Ui.primary(this))

    // ---------------------------------------------------------------- układ

    private fun buildLayout() {
        val p = dp(12)
        val list = ListView(this)
        ListRows.cardList(list)
        adapter = Adapter()
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ -> rows[position].click?.invoke() }
        list.setOnItemLongClickListener { _, _, position, _ ->
            val r = rows[position].longClick ?: return@setOnItemLongClickListener false
            r(); true
        }
        search = searchBar(AppUi.search(this, AppUi.text(this, "catalog_search"), query) {
            query = it; folded.clear()
            show()
            list.setSelection(0)
        })
        val root = page(list, search)

        undoBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), p / 2, p, p / 2)
            background = GradientDrawable().apply {
                cornerRadius = AppUi.radius(this@SnippetListActivity)
                setColor(Ui.attrColor(this@SnippetListActivity, android.R.attr.colorBackgroundFloating, -0xcdcdce))
            }
            elevation = dp(6).toFloat()
            visibility = View.GONE
        }
        undoText = Ui.text(this, "", 15f, false, primary)
        undoBar.addView(undoText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        undoBar.addView(Ui.button(this, t("undo"), AppUi.BTN_OUTLINED) { doUndo() })
        root.addView(undoBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(8), dp(4), dp(8), dp(8)) })

        setContentView(root)
        AppUi.applyFont(root)
    }

    // ---------------------------------------------------------------- wiersze

    private fun rebuild() {
        layers = EmmetSnippets.layers(this)
        show()
    }

    private fun show() {
        shown = if (query.isBlank()) data else data.matching(kind, query) { SnippetText.language(this, it) }
        rows.clear()
        buildTree()
        adapter.notifyDataSetChanged()
    }

    private fun row(type: Int, title: CharSequence, sub: String? = null) = Row(type, title, sub).also { rows.add(it) }

    private fun groupId(m: String, g: String) = m + "\u0001" + g

    private fun summary(m: String) =
        SnippetText.summary(this, shown.count(m, kind, null), shown.sections(m, kind).size)

    private fun sections(m: String, d: SnippetData = data): List<String> = d.sections(m, kind)

    private fun toggled(id: String) { flipped = id; flippedAt = android.os.SystemClock.uptimeMillis(); show() }

    /** Szukanie: rozwinięte, dopóki nie zwinięte dotknięciem; bez zapytania – zapamiętany stan [opened]. */
    private fun isOpen(id: String, opened: Set<String>) = if (query.isBlank()) id in opened else id !in folded
    private fun fold(id: String) { if (!folded.remove(id)) folded.add(id) }

    private fun buildTree() {
        val langs = data.languages(kind)
        search.visibility = if (langs.isEmpty() && query.isEmpty()) View.GONE else View.VISIBLE
        if (langs.isEmpty()) { row(R_NOTE, t("empty")); return }
        // otwieranie: jedyny język i jego jedyna grupa; nowe sekcje po dodaniu wpisu
        val seen = HashSet<String>()
        for (m in langs) { seen.add(m); sections(m).forEach { seen.add(groupId(m, it)) } }
        val before = known
        if (before == null) {
            if (langs.size == 1 && openLangs.isEmpty()) openLang(langs[0])
        } else for (id in seen) if (id !in before) {
            val cut = id.indexOf('\u0001')
            if (cut < 0) openLangs.add(id) else { openLangs.add(id.substring(0, cut)); openGroups.add(id) }
        }
        known = seen
        val found = shown.languages(kind)
        if (found.isEmpty()) row(R_NOTE, t("nothing"))
        for ((m, label) in SnippetText.languages(this, found)) {
            val langOpen = isOpen(m, openLangs)
            row(R_ITEM, label, summary(m)).apply {
                open = langOpen
                id = m
                click = {
                    if (query.isNotBlank()) fold(m) else if (!openLangs.remove(m)) { openLang(m); focusMode = m; focusGroup = "" }
                    toggled(m)
                }
            }
            if (!langOpen) continue
            for (g in sections(m, shown)) addGroup(m, g)
        }
    }

    /** Otwiera język; jego jedyną grupę też (bez zbędnego dotknięcia). */
    private fun openLang(m: String) {
        openLangs.add(m)
        sections(m).singleOrNull()?.let { openGroups.add(groupId(m, it)) }
    }

    private fun addGroup(m: String, g: String) {
        val id = groupId(m, g)
        val groupOpen = isOpen(id, openGroups)
        row(R_ITEM, SnippetText.groupLabel(this, g), SnippetText.snippets(this, shown.count(m, kind, g))).apply {
            level = 1
            open = groupOpen
            this.id = id
            click = {
                if (query.isNotBlank()) fold(id) else if (!openGroups.remove(id)) { openGroups.add(id); focusMode = m; focusGroup = g }
                toggled(id)
            }
            // grupa samych wpisów readonly nie ma czego zmienić ani usunąć; w wynikach szukania widać tylko część grupy
            if (groupOpen && query.isBlank() && data.countGroup(m, g, kind).let { it[0] > it[1] }) {
                val remove = { confirmDeleteGroup(m, g) }
                delete = remove
                actions = listOf(AppUi.Choice(t("delete_group"), danger = true, click = remove),
                    AppUi.Choice(t("rename_group")) { renameGroup(m, g) },
                    AppUi.Choice(t(addKey)) { openEditor(m, null, g) })
            }
        }
        if (!groupOpen) return
        for (k in shown.shortcuts(m, kind, g)) {
            val e = data[m, k] ?: continue
            val nl = e.body.indexOf('\n')
            var line = if (nl >= 0) e.body.substring(0, nl) + " …" else e.body
            if (line.length > 90) line = line.substring(0, 90) + "…"
            row(R_ITEM, entryTitle(m, k, e), line).apply {
                level = 2
                click = { openEditor(m, k, g) }
                longClick = {
                    if (e.readonly) toast(t("readonly_kept"))
                    else mutate({ SnippetText.deleted(this@SnippetListActivity, m, k) }) { it.remove(m, k) }
                }
            }
        }
    }

    /** Skrót, a po nim mniejszym, drugorzędnym tekstem nazwa pluginu i „tylko do odczytu”. */
    private fun entryTitle(m: String, k: String, e: SnippetData.Entry): CharSequence {
        val note = listOfNotNull(layers.origin(m, k)?.name, if (e.readonly) t("readonly") else null)
        if (note.isEmpty()) return CodeBlocks.label(k)
        val out = SpannableStringBuilder(CodeBlocks.label(k))
        val from = out.length
        out.append("  ").append(note.joinToString(" · "))
        out.setSpan(RelativeSizeSpan(13f / 16f), from, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        out.setSpan(ForegroundColorSpan(ListRows.color(this, "text_secondary", android.R.attr.textColorSecondary)), from, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return out
    }

    /** Grupa znika razem z wpisami tego ekranu (snippety albo bloki); „Cofnij” przywraca całość. */
    private fun confirmDeleteGroup(m: String, g: String) {
        AppUi.confirmDelete(this, t("delete_group"), undo = true) { mutate({ t("group_deleted") }) { it.deleteGroup(m, g, true, kind) } }
    }

    private fun renameGroup(m: String, g: String) {
        val input = EditText(this).apply {
            setSingleLine()
            filters = arrayOf(android.text.InputFilter.LengthFilter(SnippetData.MAX_GROUP_INPUT))
            hint = t("group_name")
            setText(SnippetText.groupLabel(this@SnippetListActivity, g))
            setSelection(text.length)
        }
        AppUi.input(this, t("rename_group"), input) { dialog ->
            val error = rename(m, g, input.text.toString())
            if (error != null) input.error = t(error) else { dialog.dismiss(); rebuild() }
        }
    }

    /** Klucz błędu albo null. */
    private fun rename(m: String, g: String, typed: String): String? = rename(m, g, typed, SnippetText.groupValue(this, typed))

    private fun rename(m: String, g: String, typed: String, name: String): String? = when {
        typed.isBlank() -> "err_required"
        name == g -> null
        name.length > SnippetData.MAX_GROUP_INPUT -> "err_group_long"
        !name.equals(g, true) && sections(m).any { it.equals(name, true) } -> "err_group_exists"
        else -> try {
            val readonly = data.countGroup(m, g, kind)[1]
            EmmetSnippets.edit(this) { it.renameGroup(m, g, name, kind) }
            if (groupId(m, g) in openGroups) openGroups.add(groupId(m, name))
            if (readonly == 0) openGroups.remove(groupId(m, g)) else toast(t("readonly_kept"))
            known?.add(groupId(m, name))
            if (focusMode == m && focusGroup == g) focusGroup = name
            null
        } catch (e: IOException) { e.message ?: "err_save" }
    }

    // ---------------------------------------------------------------- nawigacja i akcje

    private fun openEditor(m: String, shortcut: String?, g: String) {
        val i = Intent(this, editor).putExtra("mode", m).putExtra("group", g)
        if (shortcut != null) i.putExtra("shortcut", shortcut)
        startActivity(i)
    }

    /** Zmiana z możliwością cofnięcia (zamiast okien potwierdzenia); [message] liczony po zapisie. */
    private fun mutate(message: () -> String, change: (SnippetData) -> Unit) {
        try {
            val e = EmmetSnippets.edit(this, change = change)
            if (e.rejected.isNotEmpty()) toast(t("readonly_kept")) else showUndo(message(), e)
        } catch (e: IOException) { toast(t(e.message ?: "err_save")) }
        rebuild()
    }

    private fun showUndo(message: String, e: EmmetSnippets.Edit) {
        undo = e
        undoText.text = message
        undoBar.visibility = View.VISIBLE
        ui.removeCallbacks(hideUndo)
        ui.postDelayed(hideUndo, 6000)
    }

    private fun doUndo() {
        try {
            if (undo?.let { EmmetSnippets.undo(this, it) } == false) toast(t("undo_stale"))
        } catch (e: IOException) { toast(t(e.message ?: "err_save")) }
        ui.removeCallbacks(hideUndo)
        hideUndo.run()
        rebuild()
    }

    // ---------------------------------------------------------------- menu

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val add = Ui.drawable(this, "ic_menu_add_snippet").takeIf { it != 0 } ?: android.R.drawable.ic_menu_add
        menu.add(0, M_ADD, 0, t(addKey)).setIcon(add).setIconTintList(AppUi.tint(this)).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            M_ADD -> {   // w języku i grupie ostatnio otwartych (jeśli nadal są otwarte)
                val m = focusMode?.takeIf { it in openLangs && data.languages(kind).contains(it) }
                openEditor(m ?: defaultMode, null, if (m != null && groupId(m, focusGroup) in openGroups) focusGroup else "")
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    // ---------------------------------------------------------------- adapter

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(i: Int): Any = rows[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun isEnabled(i: Int): Boolean = rows[i].let { it.type != R_NOTE || it.click != null }

        override fun getView(i: Int, convert: View?, parent: ViewGroup?): View {
            val r = rows[i]
            val view = if (r.type == R_NOTE) ListRows.note(this@SnippetListActivity, r.title) else rowView(r)
            AppUi.applyFont(view)
            return ListRows.cardItem(view, first = starts(i), last = i == rows.lastIndex || starts(i + 1), top = i == 0)
        }
    }

    /** Początek grupy kart: rozwinięty język ma własną grupę, zwinięte obok siebie są w jednej. */
    private fun starts(i: Int): Boolean =
        i == 0 || rows[i].level == 0 && (rows[i].open == true || rows[i - 1].level > 0 || rows[i - 1].open == true)

    /** Wiersz drzewa: jak wiersze Ustawień (16/13 sp, 64 dp), wcięty o poziom, ze strzałką; otwarta grupa ma zamiast niej przycisk dzielony. */
    private fun rowView(r: Row): View {
        val c = this
        val widgets = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val animate = r.id == flipped && r.open != null && android.os.SystemClock.uptimeMillis() - flippedAt < 400
        val delete = r.delete
        if (delete != null) widgets.addView(AppUi.iconSplit(c, "ic_delete", t("delete_group"), delete) { r.actions }.apply {
            if (animate) { alpha = 0f; scaleX = 0.8f; scaleY = 0.8f; post { animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start() } }
        }) else r.open?.let { open ->
            val to = if (open) 180f else 0f
            widgets.addView(ImageView(c).apply {
                setImageResource(AppUi.id(c, "ic_fs_expand", "drawable"))
                imageTintList = AppUi.tint(c)
                rotation = if (animate) 180f - to else to
                if (animate) post { animate().rotation(to).setDuration(200).start() }   // post: dopiero po dołączeniu do listy
            }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(8) })
        }
        val row = ListRows.row(c, null, r.title, r.sub, widgets.takeIf { it.childCount > 0 })
        row.view.setPaddingRelative(dp(16 + 20 * r.level), row.view.paddingTop, row.view.paddingEnd, row.view.paddingBottom)
        if (r.level == 0 && r.open != null) row.title.paint.isFakeBoldText = true
        if (r.level == 2) row.sub.apply { typeface = android.graphics.Typeface.MONOSPACE; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        return row.view
    }

    companion object {
        private const val R_ITEM = 1
        private const val R_NOTE = 4
        private const val M_ADD = 1
    }
}

package com.code.ide.browser

import android.view.View
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import com.code.ide.files.FSElement
import com.code.ide.ui.AppUi
import com.code.ide.ui.Buttons
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Ui

/**
 * Zaznaczone pozycje listy plików (szuflada, okno plików): dotknięcie dodaje albo odznacza, pod listą pasek Kopiuj | Przenieś z liczbą.
 * Lista stoi w pionowym LinearLayout. [ops] – operacje na zaznaczonych; [changed] po każdej zmianie: czy coś jest zaznaczone. Nowa zawartość listy czyści wybór.
 */
class FileSelection(private val list: ListView, private val ops: (List<FSElement>) -> FileOps?, private val changed: (Boolean) -> Unit = {}) {
    private val chosen = LinkedHashSet<FSElement>()
    private var bar: View? = null

    val active: Boolean get() = chosen.isNotEmpty()
    operator fun contains(item: FSElement) = item in chosen

    /** false = tej pozycji („..”) nie da się zaznaczyć. */
    fun toggle(item: FSElement): Boolean {
        if (item.getName() == "..") return false
        if (!chosen.remove(item)) chosen.add(item)
        update()
        return true
    }

    /** true, gdy było co odznaczyć. */
    fun clear(): Boolean {
        if (!active) return false
        chosen.clear()
        update()
        return true
    }

    private fun update() {
        (list.adapter as? BaseAdapter)?.notifyDataSetChanged()
        val page = list.parent as LinearLayout
        bar?.let(page::removeView)
        bar = null
        if (active) {
            val c = list.context
            fun label(key: String) = AppUi.text(c, key) + " (${chosen.size})"
            fun pick(move: Boolean) { ops(chosen.toList())?.pick(move) }
            bar = Buttons.bottomBar(c, Ui.button(c, label("file_move")) { pick(true) }, Dialogs.Choice(label("shortcut_copy")) { pick(false) })
                .also { page.addView(it, page.indexOfChild(list) + 1, LinearLayout.LayoutParams(-1, -2)) }
        }
        changed(active)
    }
}

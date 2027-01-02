package com.code.ide.editor

import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo as Node

/** CODEVIEW: czytnik ekranu (TalkBack). Dostaje okno tekstu wokół kursora, bo cały duży plik nie przejdzie między procesami; pozycje są liczone od początku okna. */
class CodeAccess(private val v: CodeView) {
    private val manager = v.context.getSystemService(AccessibilityManager::class.java)
    private val on get() = manager?.isEnabled == true
    /** Okno opisane ostatnio: do niego odnoszą się pozycje w poleceniach czytnika. */
    private var from = 0

    private fun window(): String {
        val t = v.text
        from = if (t.length <= MAX) 0 else (minOf(v.selectionStart, v.selectionEnd) / STEP * STEP - STEP).coerceIn(0, t.length - 1)
        return t.substring(from, minOf(t.length, from + MAX))
    }

    fun describe(i: AccessibilityNodeInfo) {
        val t = window()
        i.text = t; i.isEditable = v.writable; i.isMultiLine = true; i.isScrollable = v.thumb() != null; i.inputType = v.inputType
        i.setTextSelection(at(v.selectionStart, t.length), at(v.selectionEnd, t.length))
        i.movementGranularities = Node.MOVEMENT_GRANULARITY_CHARACTER or Node.MOVEMENT_GRANULARITY_WORD or Node.MOVEMENT_GRANULARITY_LINE or
            Node.MOVEMENT_GRANULARITY_PARAGRAPH or Node.MOVEMENT_GRANULARITY_PAGE
        for (a in arrayOf(Node.AccessibilityAction.ACTION_NEXT_AT_MOVEMENT_GRANULARITY, Node.AccessibilityAction.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY,
            Node.AccessibilityAction.ACTION_SET_SELECTION, Node.AccessibilityAction.ACTION_CLICK)) i.addAction(a)
        for ((id, a) in v.extraActions) i.addAction(Node.AccessibilityAction(id, a.first))
        if (v.scrollable(1)) i.addAction(Node.AccessibilityAction.ACTION_SCROLL_FORWARD)
        if (v.scrollable(-1)) i.addAction(Node.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        if (v.selectionStart != v.selectionEnd) { i.addAction(Node.AccessibilityAction.ACTION_COPY); if (v.writable) i.addAction(Node.AccessibilityAction.ACTION_CUT) }
        if (v.writable) { i.addAction(Node.AccessibilityAction.ACTION_SET_TEXT); if (v.canPaste()) i.addAction(Node.AccessibilityAction.ACTION_PASTE) }
    }

    fun perform(action: Int, args: Bundle?): Boolean {
        when (action) {
            Node.ACTION_NEXT_AT_MOVEMENT_GRANULARITY, Node.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY -> {
                val by = args?.getInt(Node.ACTION_ARGUMENT_MOVEMENT_GRANULARITY_INT) ?: return false
                return move(by, action == Node.ACTION_NEXT_AT_MOVEMENT_GRANULARITY, args.getBoolean(Node.ACTION_ARGUMENT_EXTEND_SELECTION_BOOLEAN), action)
            }
            Node.ACTION_SET_SELECTION -> {
                val a = args?.getInt(Node.ACTION_ARGUMENT_SELECTION_START_INT, -1) ?: -1; val b = args?.getInt(Node.ACTION_ARGUMENT_SELECTION_END_INT, -1) ?: -1
                if (a < 0 || b < 0) v.select(v.selectionEnd, v.selectionEnd) else v.select(from + a, from + b)
            }
            Node.ACTION_CLICK -> { v.requestFocus(); v.keyboard() }
            Node.ACTION_SCROLL_FORWARD -> return v.scrollBy(0, v.page().toLong() * v.rowHeight)
            Node.ACTION_SCROLL_BACKWARD -> return v.scrollBy(0, -v.page().toLong() * v.rowHeight)
            Node.ACTION_COPY -> return v.command(android.R.id.copy)
            Node.ACTION_CUT -> return v.command(android.R.id.cut)
            Node.ACTION_PASTE -> return v.command(android.R.id.paste)
            Node.ACTION_SET_TEXT -> {   // zastępuje okno, które zna czytnik
                if (!v.writable) return false
                val s = args?.getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE)?.toString().orEmpty()
                v.text.replace(from.coerceAtMost(v.length()), minOf(v.length(), from + MAX), s); v.setSelection(from + s.length)
            }
            else -> (v.extraActions[action] ?: return false).second()
        }
        return true
    }

    /** Następny albo poprzedni fragment: kursor za nim (przed nim), a czytnik dostaje jego zakres. */
    private fun move(by: Int, forward: Boolean, extend: Boolean, action: Int): Boolean {
        val o = v.selectionEnd; val end = v.length()
        if (o == if (forward) end else 0) return false
        val n = v.lineOf(o)
        val to = when (by) {
            Node.MOVEMENT_GRANULARITY_CHARACTER -> v.keys.step(o, forward)
            Node.MOVEMENT_GRANULARITY_WORD -> v.keys.word(o, forward)
            Node.MOVEMENT_GRANULARITY_LINE -> v.at(o).let { p -> if (forward) minOf(end, v.rowEnd(p) + 1) else if (o > v.rowStart(p)) v.rowStart(p) else v.rowStart(v.at(o - 1)) }
            Node.MOVEMENT_GRANULARITY_PARAGRAPH -> if (forward) minOf(end, v.lineEnd(n) + 1) else if (o > v.start(n)) v.start(n) else v.start(n - 1)
            Node.MOVEMENT_GRANULARITY_PAGE -> v.moved(v.at(o), if (forward) v.page() else -v.page(), 0f)
            else -> return false
        }
        if (to == o) return false
        v.select(if (extend) v.selectionStart else to, to)
        send(AccessibilityEvent.TYPE_VIEW_TEXT_TRAVERSED_AT_MOVEMENT_GRANULARITY) {
            it.fromIndex = at(minOf(o, to), it.itemCount); it.toIndex = at(maxOf(o, to), it.itemCount); it.movementGranularity = by; it.action = action
        }
        return true
    }

    private inline fun send(type: Int, fill: (AccessibilityEvent) -> Unit) {
        if (!on) return
        @Suppress("DEPRECATION") val e = AccessibilityEvent.obtain(type)
        v.onInitializeAccessibilityEvent(e)
        val t = window()
        e.text.add(t); e.itemCount = t.length
        fill(e)
        v.parent?.requestSendAccessibilityEvent(v, e)
    }

    /** Czytnik porównuje całe okno sprzed zmiany z obecnym. */
    fun changed(start: Int, new: Int) = send(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
        val t = it.text[0]; val at = at(start, t.length); val to = at(start + new, t.length); val removed = v.removed.take(MAX)
        it.fromIndex = at; it.removedCount = removed.length; it.addedCount = to - at
        it.beforeText = t.substring(0, at) + removed + t.substring(to)
    }

    fun selected() = send(AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) { it.fromIndex = at(v.selectionStart, it.itemCount); it.toIndex = at(v.selectionEnd, it.itemCount) }

    private fun at(offset: Int, size: Int) = (offset - from).coerceIn(0, size)

    private companion object { const val MAX = 16_384; const val STEP = 4_096 }
}

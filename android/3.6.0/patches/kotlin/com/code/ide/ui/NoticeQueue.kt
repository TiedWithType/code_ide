package com.code.ide.ui

/**
 * NOTICE-QUEUE: co i jak długo pokazuje [Notice]. Komunikat tej samej grupy co widoczny (albo czekający) łączy się z nim – „Zamknięto 3 pliki” –
 * zamiast go zastępować; inny czeka na swoją kolej, a widoczny ustępuje mu szybciej. Czas podaje wołający (testy hosta).
 */
internal class NoticeQueue {
    /** [group] – podobne komunikaty (domyślnie ten sam napis); [many] – napis dla kilku naraz, bez niego zostaje najnowszy. */
    class Message(val text: CharSequence, val title: CharSequence? = null, val action: CharSequence? = null, ms: Long = 0, group: String? = null,
                  val many: ((Int) -> CharSequence)? = null, val click: () -> Unit = {}) {
        val ms = if (ms > 0) ms else (2500L + 40 * text.length).coerceAtMost(6000)
        val group = group ?: "$title\n$text\n$action"
        var count = 1
            private set
        val shown: CharSequence get() = if (count > 1 && many != null) many.invoke(count) else text

        fun after(previous: Message) = apply { count += previous.count }
    }

    var shown: Message? = null
        private set
    private var since = 0L
    private var until = 0L
    private val waiting = ArrayList<Message>()
    val busy: Boolean get() = waiting.isNotEmpty()

    /** true = widoczny komunikat ma nową treść; false = [m] czeka na [next]. */
    fun add(m: Message, now: Long): Boolean {
        val s = shown
        if (s != null && s.group == m.group) {
            shown = m.after(s)
            until = now + m.ms
            if (m.action != null) since = now   // nowe „Cofnij” dostaje cały swój czas
            return true
        }
        val i = waiting.indexOfFirst { it.group == m.group }
        if (i >= 0) waiting[i] = m.after(waiting[i])
        else {
            waiting.add(m)
            if (waiting.size > MAX) waiting.remove(waiting.firstOrNull { it.action == null } ?: waiting[0])
        }
        return false
    }

    /** Ile jeszcze pokazywać widoczny: gdy inne czekają, najwyżej [SHARED], z przyciskiem [SHARED_ACTION]. */
    fun left(now: Long): Long = shown?.let { s ->
        ((if (busy) minOf(until, since + if (s.action == null) SHARED else SHARED_ACTION) else until) - now).coerceAtLeast(0)
    } ?: 0

    /** Kolejny komunikat staje się widoczny; null = nic nie czeka. */
    fun next(now: Long): Message? {
        shown = waiting.removeFirstOrNull()
        shown?.let { since = now; until = now + it.ms }
        return shown
    }

    /** Widoczny zniknął; [again] = jego ekran się zamknął, pokaże go następny. */
    fun done(again: Boolean = false) {
        if (again) shown?.let { waiting.add(0, it) }
        shown = null
    }

    fun drop(group: String) { waiting.removeAll { it.group == group } }

    companion object {
        const val MAX = 4
        const val SHARED = 1500L
        const val SHARED_ACTION = 6000L
    }
}

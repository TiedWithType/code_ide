package com.code.ide.ui

/**
 * NOTICE-QUEUE: co i jak długo pokazuje [Notice]. Komunikat tej samej grupy co widoczny (albo czekający) łączy się z nim – „Zamknięto 3 pliki” –
 * zamiast go zastępować; inny czeka na swoją kolej, a widoczny ustępuje mu szybciej. Czas podaje wołający (testy hosta).
 */
internal class NoticeQueue {
    /** [group] – podobne komunikaty (domyślnie ten sam napis); [many] – napis dla kilku naraz, bez niego zostaje najnowszy. */
    class Message(val text: CharSequence, val title: CharSequence? = null, val action: CharSequence? = null, ms: Long = 0, group: String? = null,
                  val many: ((Int) -> CharSequence)? = null, val click: () -> Unit = {}) {
        val ms = if (ms > 0) ms else (1500L + 40 * text.length).coerceIn(if (action == null) 0 else ACTION, 6000)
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
    /** Początek paska czasu: pokazanie albo ostatnie połączenie z podobnym. */
    private var from = 0L
    /** Komunikat z zamkniętego ekranu: na następnym trwa dalej, zamiast zaczynać od nowa. */
    private var kept: Message? = null
    /** Ostatni [next] oddał [kept]. */
    var resumed = false
        private set
    private val waiting = ArrayList<Message>()
    val busy: Boolean get() = waiting.isNotEmpty()

    /** true = widoczny komunikat ma nową treść; false = [m] czeka na [next]. */
    fun add(m: Message, now: Long): Boolean {
        val s = shown
        if (s != null && s.group == m.group) {
            shown = m.after(s)
            until = now + m.ms; from = now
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

    /** Ile jeszcze pokazywać widoczny: gdy inne czekają, najwyżej [SHARED], z przyciskiem [SHARED_ACTION] albo jego własny dłuższy czas. */
    fun left(now: Long): Long = shown?.let { s ->
        ((if (busy) minOf(until, since + if (s.action == null) SHARED else maxOf(SHARED_ACTION, s.ms)) else until) - now).coerceAtLeast(0)
    } ?: 0

    /** Pozostała część czasu widocznego komunikatu, 1 → 0 (pasek na karcie). */
    fun fraction(now: Long): Float {
        val left = left(now)
        return if (left == 0L) 0f else (left.toFloat() / (now + left - from).coerceAtLeast(1)).coerceAtMost(1f)
    }

    /** Kolejny komunikat staje się widoczny; null = nic nie czeka. */
    fun next(now: Long): Message? {
        if (kept != null && until - now < REST) waiting.remove(kept)   // końcówka nie jest warta przenoszenia
        shown = waiting.removeFirstOrNull()
        resumed = shown != null && shown === kept
        kept = null
        if (!resumed) shown?.let { since = now; from = now; until = now + it.ms }
        return shown
    }

    /** Widoczny zniknął; [again] = jego ekran się zamknął, pokaże go następny; [seen] = był już na ekranie, więc tylko przez resztę czasu. */
    fun done(again: Boolean = false, seen: Boolean = false) {
        if (again) shown?.let { waiting.add(0, it); if (seen) kept = it }
        shown = null
    }

    fun drop(group: String) { waiting.removeAll { it.group == group } }

    companion object {
        const val MAX = 4
        const val SHARED = 1500L
        const val SHARED_ACTION = 6000L
        /** Najkrócej z przyciskiem. */
        const val ACTION = 4000L
        /** Udana akcja na pliku: wynik widać i bez komunikatu. */
        const val SHORT = 1500L
        /** Cofnięcie zmiany, której nie ma skąd przywrócić (grupa, snippet, blok). */
        const val LONG = 10_000L
        const val REST = 500L
    }
}

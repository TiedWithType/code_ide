package com.code.ide.tools

import com.code.ide.extension.ExtensionManifest
import org.json.JSONArray
import org.json.JSONObject

/** Błąd albo ostrzeżenie narzędzia: zakres w tekście (przesuwa się razem z nim), opis i nazwa reguły. */
class Problem(var start: Int, var end: Int, val error: Boolean, val message: String, val rule: String?, fixes: List<Fix> = emptyList()) {
    /** Zmiana podana przez regułę; pusty [title] – bez opisu. [safe] – nie zmienia działania kodu, więc nadaje się do poprawienia wszystkiego naraz. */
    class Fix(val title: String, val start: Int, val end: Int, val text: String, val safe: Boolean) {
        fun json(): JSONObject = JSONObject().put("title", title).put("start", start).put("end", end).put("text", text).put("safe", safe)
    }

    var fixes = fixes
        private set
    /** Silnik kodu umie to poprawić ([CodeEngine]). */
    var engine = false
    val fix get() = engine || fixes.isNotEmpty()

    companion object {
        const val MAX = 500
        private const val MAX_MESSAGE = 300
        private const val MAX_RULE = 60
        private const val MAX_FIXES = 5

        fun message(text: String?): String = ExtensionManifest.visible(text.orEmpty()).let { if (it.length > MAX_MESSAGE) it.take(MAX_MESSAGE - 1).trimEnd() + "…" else it }

        /** Odpowiedź `check` dla tekstu długości [length]; wpisy bez opisu odpadają, zakresy są przycinane do tekstu. */
        fun parse(json: JSONArray, length: Int): List<Problem> = (0 until minOf(json.length(), MAX)).mapNotNull { i ->
            val o = json.optJSONObject(i) ?: return@mapNotNull null
            val text = message(o.opt("message") as? String)
            if (text.isEmpty()) return@mapNotNull null
            val start = o.optInt("start").coerceIn(0, length)
            Problem(start, o.optInt("end").coerceIn(start, length), o.optString("severity") != "warning", text,
                (o.opt("rule") as? String)?.let { ExtensionManifest.visible(it).take(MAX_RULE) }?.takeIf { it.isNotEmpty() }, fixes(o.optJSONArray("fixes"), length))
        }

        private fun fixes(json: JSONArray?, length: Int): List<Fix> = (0 until minOf(json?.length() ?: 0, MAX_FIXES)).mapNotNull { i ->
            val o = json!!.optJSONObject(i) ?: return@mapNotNull null
            val start = o.optInt("start", -1); val end = o.optInt("end", -1)
            val text = o.opt("text") as? String
            if (text == null || start < 0 || end < start || end > length) null else Fix(message(o.opt("title") as? String), start, end, text, o.optBoolean("safe"))
        }

        /**
         * Wyniki kilku narzędzi razem, od początku pliku. Błąd składni (bez reguły) zgłasza zwykle każde z nich: w jednej linii zostaje pierwszy;
         * ta sama reguła w tym samym miejscu z dwóch narzędzi – raz.
         * [line] – numer linii dla miejsca w tekście.
         */
        fun merge(all: List<List<Problem>>, line: (Int) -> Int): List<Problem> {
            val syntax = HashSet<Int>()
            return all.flatMap { list ->
                val own = list.filter { it.rule != null || !it.error || line(it.start) !in syntax }
                own.filter { it.rule == null && it.error }.mapTo(syntax) { line(it.start) }
                own
            }.sortedWith(compareBy({ it.start }, { !it.error })).distinctBy { if (it.rule == null) it else it.start to it.rule }.take(MAX)
        }

        /** Zakresy po zmianie [before] znaków od [at] na [after] innych; zmieniony na granicy albo szerzej niż w środku – odpada. */
        fun shift(list: List<Problem>, at: Int, before: Int, after: Int): List<Problem> = list.filter { p ->
            val d = after - before
            // zmiana obok albo wewnątrz poprawki: jej tekst już nie pasuje, nowe sprawdzenie poda właściwy
            if (p.fixes.isNotEmpty()) p.fixes = p.fixes.mapNotNull { f -> when {
                f.end < at -> f
                f.start > at + before -> Fix(f.title, f.start + d, f.end + d, f.text, f.safe)
                else -> null
            } }
            when {
                p.end < at || p.end == at && p.start < at -> true
                p.start >= at + before -> { p.start += d; p.end += d; true }
                p.start <= at && at + before <= p.end -> { p.end += d; p.end > p.start }
                else -> false
            }
        }

        /** Który pokazać przy kursorze: pod nim, potem w jego linii (błąd przed ostrzeżeniem, najbliższy za kursorem), poza nią pierwszy błąd, bez błędów pierwszy. */
        fun shown(list: List<Problem>, cursor: Int, line: (Int) -> Int): Problem? {
            val here = line(cursor)
            val own = list.filter { line(it.start) == here }
            own.filter { cursor in it.start..it.end }.minByOrNull { !it.error }?.let { return it }
            val first = own.filter { it.error }.ifEmpty { own }
            return first.firstOrNull { it.end >= cursor } ?: first.lastOrNull() ?: list.firstOrNull { it.error } ?: list.firstOrNull()
        }
    }
}

/** Odpowiedź `format`: nowy tekst albo błąd z miejscem w tekście (-1 = nieznane). */
class Formatted(val text: String?, val code: String, val message: String, val start: Int) {
    /** Wynik różny od tekstu, wstawiony do edytora. */
    var changed = false

    companion object {
        fun parse(json: JSONObject, length: Int): Formatted {
            (json.opt("text") as? String)?.let { return Formatted(it, "", "", -1) }
            val e = json.optJSONObject("error") ?: JSONObject()
            return Formatted(null, e.optString("code"), Problem.message(e.opt("message") as? String), if (e.has("start")) e.optInt("start").coerceIn(0, length) else -1)
        }

        /**
         * To samo miejsce [at] w tekście po formatowaniu: tyle samo liter i cyfr przed nim. Między nimi idzie za znakami, które stały przed kursorem
         * (`foo(|)`; cudzysłowy mogą się zmienić, a średniki, przecinki i nawiasy zniknąć), a przed samą literą zostaje przed nią. Za ostatnim znakiem
         * tekstu zostaje za nim.
         */
        fun caret(old: CharSequence, new: CharSequence, at: Int): Int {
            if ((at until old.length).all { old[it].isWhitespace() })
                return if (at > 0 && old[at - 1] == '\n') new.length else new.indexOfLast { !it.isWhitespace() } + 1
            var count = 0; var last = 0
            for (i in 0 until at) if (old[i].isLetterOrDigit()) { count++; last = i + 1 }
            var p = 0; var left = count
            while (p < new.length && left > 0) if (new[p++].isLetterOrDigit()) left--
            if (last == at) return p
            if (at < old.length && old[at].isLetterOrDigit()) {
                while (p < new.length && !new[p].isLetterOrDigit()) p++
                return p
            }
            for (i in last until at) {
                if (old[i].isWhitespace()) continue
                var q = p
                while (q < new.length && new[q].isWhitespace()) q++
                if (q >= new.length || new[q] != old[i] && !(new[q] in QUOTES && old[i] in QUOTES)) { if (old[i] in DROPPED) continue else break }
                p = q + 1
            }
            return p
        }

        private const val QUOTES = "\"'`"
        private const val DROPPED = ";,()"

        /** Najmniejsza podmiana, która zmienia [old] w [new]: [początek, koniec w old, koniec w new]; null = bez zmian. */
        fun difference(old: CharSequence, new: CharSequence): IntArray? {
            val most = minOf(old.length, new.length)
            var a = 0
            while (a < most && old[a] == new[a]) a++
            if (a == old.length && a == new.length) return null
            var b = 0
            while (b < most - a && old[old.length - 1 - b] == new[new.length - 1 - b]) b++
            return intArrayOf(a, old.length - b, new.length - b)
        }
    }
}

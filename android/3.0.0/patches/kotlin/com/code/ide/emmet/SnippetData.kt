package com.code.ide.emmet

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale
import java.util.TreeMap
import java.util.TreeSet

/**
 * Snippety: język -> (skrót -> wpis{treść, grupa, rodzaj, readonly}). Czysta logika (org.json), testowalna na JVM.
 *
 * Rodzaje:
 *  - emmet – treść to skrót Emmet (alias), tylko w trybach Emmet ([MODES]);
 *  - text  – blok kodu: dosłowny tekst z polami ${1:pole}, ${0}; dowolny język lub „*” (wszystkie).
 *
 * Formaty JSON przy imporcie:
 *  v1     {"html":{"card":"article.card"}}
 *  emmet  {"html":{"snippets":{"card":"article.card"}}}            (konfiguracja Emmet)
 *  pełny  {"groups":{…},"snippets":{"html":{"card":{"body":…,"group":…,"kind":"text","readonly":true}}}}
 *         dowolne języki i "*"; "readonly" także na górze (wszystkie wpisy). Pola "format"/"version" z 2.x są ignorowane.
 * Zapis zawsze w formacie pełnym.
 */
class SnippetData {
    class Entry(@JvmField val body: String, group: String?, @JvmField val kind: String = KIND_EMMET, @JvmField val readonly: Boolean = false) {
        @JvmField val group: String = group ?: ""
        val isText: Boolean get() = kind == KIND_TEXT
    }

    /** Błąd formatu; message to klucz tekstu (T). */
    class FormatException(key: String) : Exception(key)

    class Parsed {
        var data = SnippetData()
        var skipped = 0
        val problems = ArrayList<String>()
    }

    val snippets = LinkedHashMap<String, TreeMap<String, Entry>>()
    val groups = LinkedHashMap<String, TreeSet<String>>()

    // ---------------------------------------------------------------- zapytania

    fun count(): Int = snippets.values.sumOf { it.size }
    fun count(mode: String): Int = snippets[mode]?.size ?: 0
    fun count(mode: String, group: String): Int = snippets[mode]?.values?.count { it.group == group } ?: 0
    fun count(mode: String, kind: String?, group: String?): Int =
        snippets[mode]?.values?.count { (kind == null || it.kind == kind) && (group == null || it.group == group) } ?: 0

    operator fun get(mode: String, shortcut: String): Entry? = snippets[mode]?.get(shortcut)

    fun groupNames(mode: String): List<String> {
        val all = TreeSet(String.CASE_INSENSITIVE_ORDER)
        groups[mode]?.let { all.addAll(it) }
        snippets[mode]?.values?.forEach { if (it.group.isNotEmpty()) all.add(it.group) }
        return ArrayList(all)
    }

    /** Grupy z co najmniej jednym wpisem danego rodzaju (listy Emmet i bloków pokazują tylko swoje). */
    fun groupNames(mode: String, kind: String): List<String> {
        val all = TreeSet(String.CASE_INSENSITIVE_ORDER)
        snippets[mode]?.values?.forEach { if (it.kind == kind && it.group.isNotEmpty()) all.add(it.group) }
        return ArrayList(all)
    }

    /** Języki z co najmniej jednym wpisem danego rodzaju: „*”, tryby Emmet, potem pozostałe A–Z. */
    fun languages(kind: String): List<String> = snippets.keys.filter { m -> snippets[m]?.values?.any { it.kind == kind } == true }
        .sortedWith(compareBy({ it != ALL }, { !isMode(it) }, { if (isMode(it)) MODES.indexOf(it).toString().padStart(2, '0') else it }))

    fun shortcuts(mode: String, kind: String, group: String): List<String> =
        (snippets[mode]?.filterValues { it.kind == kind && it.group == group }?.keys ?: emptySet()).sortedWith(String.CASE_INSENSITIVE_ORDER)

    fun shortcuts(mode: String, group: String): List<String> =
        (snippets[mode]?.filterValues { it.group == group }?.keys ?: emptySet()).sortedWith(String.CASE_INSENSITIVE_ORDER)

    // ---------------------------------------------------------------- zmiany

    fun put(mode: String, shortcut: String, body: String, group: String?, kind: String = defaultKind(mode), readonly: Boolean = false) {
        snippets.getOrPut(mode) { TreeMap() }[shortcut] = Entry(body, group, kind, readonly)
    }

    fun remove(mode: String, shortcut: String): Boolean {
        val m = snippets[mode] ?: return false
        val removed = m.remove(shortcut) != null
        if (m.isEmpty()) snippets.remove(mode)
        return removed
    }

    fun addGroup(mode: String, name: String) {
        groups.getOrPut(mode) { TreeSet() }.add(name)
    }

    /** Zmiana nazwy grupy; z [kind] – tylko we wpisach tego rodzaju (lista Emmet nie rusza bloków i odwrotnie). */
    fun renameGroup(mode: String, oldName: String, newName: String, kind: String? = null) {
        snippets[mode]?.let { m ->
            for ((k, e) in ArrayList(m.entries)) if (e.group == oldName && (kind == null || e.kind == kind)) m[k] = Entry(e.body, newName, e.kind, e.readonly)
        }
        groups[mode]?.let { if (!stillUsed(mode, oldName) && it.remove(oldName)) it.add(newName) }
    }

    /**
     * Usunięcie grupy (wpisy do „bez grupy” albo usunięte); z [kind] – tylko wpisy tego rodzaju. Wpisy readonly zostają
     * razem z grupą. Zwraca liczbę usuniętych wpisów.
     */
    fun deleteGroup(mode: String, name: String, deleteSnippets: Boolean, kind: String? = null): Int {
        var removed = 0
        snippets[mode]?.let { m ->
            for ((k, e) in ArrayList(m.entries)) if (e.group == name && !e.readonly && (kind == null || e.kind == kind)) {
                if (deleteSnippets) { m.remove(k); removed++ } else m[k] = Entry(e.body, "", e.kind)
            }
            if (m.isEmpty()) snippets.remove(mode)
        }
        if (!stillUsed(mode, name)) groups[mode]?.remove(name)
        return removed
    }

    /** [wszystkie, readonly] wpisy grupy – do pytania przed usunięciem. */
    fun countGroup(mode: String, name: String, kind: String?): IntArray {
        val m = snippets[mode]?.values?.filter { it.group == name && (kind == null || it.kind == kind) }.orEmpty()
        return intArrayOf(m.size, m.count { it.readonly })
    }

    private fun stillUsed(mode: String, group: String) = snippets[mode]?.values?.any { it.group == group } == true

    fun copy(): SnippetData {
        val d = SnippetData()
        for ((k, v) in snippets) d.snippets[k] = TreeMap(v)
        for ((k, v) in groups) d.groups[k] = TreeSet(v)
        return d
    }

    /** Liczba wpisów danego rodzaju. */
    fun countKind(kind: String): Int = snippets.values.sumOf { m -> m.values.count { it.kind == kind } }

    /** [0]=nowe, [1]=kolidujące po stronie other względem this; z [kind] – tylko wpisy tego rodzaju (import Emmet nie dotyka bloków). */
    fun diff(other: SnippetData, kind: String? = null): IntArray {
        var added = 0
        var existing = 0
        for ((mode, m) in other.snippets) for ((k, e) in m) {
            if (kind != null && e.kind != kind) continue
            if (get(mode, k) == null) added++ else existing++
        }
        return intArrayOf(added, existing)
    }

    /**
     * Scala other do this; zwraca [dodane, zaktualizowane, pominięte]. Z [kind] import dotyczy tylko wpisów tego rodzaju:
     * „zastąp wszystko” usuwa tylko wpisy tego rodzaju (bloki przeżywają import skrótów Emmet i odwrotnie), a wpis o tym
     * samym skrócie, ale innego rodzaju, nie jest nadpisywany (skrót jest kluczem w języku) – liczy się jako pominięty.
     */
    fun merge(other: SnippetData, how: Int, kind: String? = null): IntArray {
        var added = 0
        var updated = 0
        var skipped = 0
        if (how == REPLACE_ALL) {
            if (kind == null) { snippets.clear(); groups.clear() }
            else for (mode in ArrayList(snippets.keys)) {
                val m = snippets[mode] ?: continue
                m.entries.removeAll { it.value.kind == kind }
                if (m.isEmpty()) snippets.remove(mode)
                groups[mode]?.removeAll { !stillUsed(mode, it) }
            }
        }
        for ((mode, m) in other.snippets) for ((k, e) in m) {
            if (kind != null && e.kind != kind) continue
            val have = get(mode, k)
            when {
                have == null -> { put(mode, k, e.body, e.group, e.kind, e.readonly); added++ }
                kind != null && have.kind != kind -> skipped++
                how == MERGE_OVERWRITE -> { put(mode, k, e.body, e.group, e.kind, e.readonly); updated++ }
                else -> skipped++
            }
        }
        for ((mode, names) in other.groups) names.forEach { addGroup(mode, it) }
        return intArrayOf(added, updated, skipped)
    }

    /** Mapa dla silnika Emmet: {tryb:{skrót:treść}} – tylko skróty Emmet w trybach Emmet. */
    fun toEngine(): JSONObject {
        val root = JSONObject()
        try {
            for ((mode, m) in snippets) {
                if (!isMode(mode)) continue
                val o = JSONObject()
                for ((k, e) in m) if (e.kind == KIND_EMMET) o.put(k, e.body)
                if (o.length() > 0) root.put(mode, o)
            }
        } catch (ignored: JSONException) {
        }
        return root
    }

    fun totalChars(): Int = snippets.values.sumOf { m -> m.entries.sumOf { it.key.length + it.value.body.length + it.value.group.length } }

    /** Bloki kodu dla podanych języków (pierwszy wygrywa przy tym samym skrócie). */
    fun textBlocks(languages: List<String>): Map<String, Entry> {
        val out = LinkedHashMap<String, Entry>()
        for (lang in languages) snippets[lang]?.forEach { (k, e) -> if (e.kind == KIND_TEXT && k !in out) out[k] = e }
        return out
    }

    /** Zapis i eksport: czytelny, posortowany, bez ucieczki „\/”. */
    fun toJson(only: String? = null): String {
        val sb = StringBuilder()
        sb.append("{\n  \"groups\": {")
        var first = true
        for (mode in orderedLanguages(groups.keys + snippets.keys)) {
            val names = if (only == null) groupNames(mode) else groupNames(mode, only)
            if (names.isEmpty()) continue
            sb.append(if (first) "\n" else ",\n"); first = false
            sb.append("    ").append(q(mode)).append(": [").append(names.joinToString(", ") { q(it) }).append("]")
        }
        sb.append(if (first) "},\n" else "\n  },\n")
        sb.append("  \"snippets\": {")
        first = true
        for (mode in orderedLanguages(snippets.keys)) {
            val m = snippets[mode]
            if (m.isNullOrEmpty() || only != null && m.values.none { it.kind == only }) continue
            sb.append(if (first) "\n" else ",\n"); first = false
            sb.append("    ").append(q(mode)).append(": {")
            var firstEntry = true
            for ((k, e) in m) {
                if (only != null && e.kind != only) continue
                sb.append(if (firstEntry) "\n" else ",\n"); firstEntry = false
                sb.append("      ").append(q(k)).append(": {\"body\": ").append(q(e.body))
                if (e.kind != KIND_EMMET) sb.append(", \"kind\": ").append(q(e.kind))
                if (e.group.isNotEmpty()) sb.append(", \"group\": ").append(q(e.group))
                if (e.readonly) sb.append(", \"readonly\": true")
                sb.append("}")
            }
            sb.append("\n    }")
        }
        sb.append(if (first) "}\n}\n" else "\n  }\n}\n")
        return sb.toString()
    }

    companion object {
        @JvmField val MODES = arrayOf("html", "xhtml", "xml", "jsx", "css", "scss", "sass", "less", "stylus")
        const val ALL = "*"
        const val KIND_EMMET = "emmet"
        const val KIND_TEXT = "text"
        const val MAX_SNIPPETS = 300
        const val MAX_KEY = 64
        const val MAX_BODY = 4096
        const val MAX_BODY_TEXT = 16384
        const val MAX_GROUP = 40
        /** Nowa / zmieniana nazwa grupy w formularzu i na liście (import przyjmuje do [MAX_GROUP]). */
        const val MAX_GROUP_INPUT = 10
        const val MAX_TOTAL_CHARS = 262144
        const val MAX_FILE_BYTES = 1048576
        /** Dawny nagłówek eksportu bloków: wpisy bez pola kind to bloki. */
        const val FORMAT_BLOCKS = "code-blocks"
        const val MERGE_KEEP = 0
        const val MERGE_OVERWRITE = 1
        const val REPLACE_ALL = 2
        private val LANGUAGE = Regex("[a-z0-9+#/_.\\-]{1,40}")

        /** Tryb silnika Emmet. */
        @JvmStatic fun isMode(m: String?): Boolean = m != null && m in MODES

        /** Dowolny język bloków kodu: nazwa trybu składni małymi literami albo „*”. */
        @JvmStatic fun isLanguage(m: String?): Boolean = m != null && (m == ALL || LANGUAGE.matches(m))

        @JvmStatic fun defaultKind(mode: String?): String = if (isMode(mode)) KIND_EMMET else KIND_TEXT

        @JvmStatic fun isMarkup(mode: String?): Boolean = mode == "html" || mode == "xhtml" || mode == "xml" || mode == "jsx"

        /** „*”, tryby Emmet w stałej kolejności, potem pozostałe alfabetycznie. */
        fun orderedLanguages(keys: Collection<String>): List<String> {
            val set = LinkedHashSet(keys)
            val out = ArrayList<String>()
            if (ALL in set) out.add(ALL)
            for (m in MODES) if (m in set) out.add(m)
            out.addAll(set.filter { it != ALL && !isMode(it) }.sorted())
            return out
        }

        /**
         * W składni znaczników Emmet pole ${1:x} / ${0} działa tylko w {tekst} lub [atrybut];
         * poza nimi powstaje błędny znacznik (np. <1>). Dotyczy tylko skrótów Emmet.
         */
        @JvmStatic
        fun hasFieldOutsideBraces(mode: String?, body: String?): Boolean {
            if (!isMarkup(mode) || body == null) return false
            var braces = 0
            var brackets = 0
            var i = 0
            while (i < body.length) {
                val c = body[i]
                when {
                    c == '\\' -> i++
                    c == '$' && i + 1 < body.length && body[i + 1] == '{' -> {
                        if (braces == 0 && brackets == 0) return true
                        braces++; i++
                    }
                    c == '{' -> braces++
                    c == '}' -> if (braces > 0) braces--
                    c == '[' -> brackets++
                    c == ']' -> if (brackets > 0) brackets--
                }
                i++
            }
            return false
        }

        @JvmStatic
        fun validateShortcut(s: String?): String? = when {
            s.isNullOrEmpty() -> "err_required"
            s.length > MAX_KEY -> "err_key_long"
            s.any { Character.isWhitespace(it) } -> "err_space"
            else -> null
        }

        @JvmStatic
        fun validateBody(b: String?, kind: String = KIND_EMMET): String? = when {
            b.isNullOrEmpty() -> "err_body_empty"
            kind == KIND_TEXT && b.length > MAX_BODY_TEXT -> "err_body_long_text"
            kind != KIND_TEXT && b.length > MAX_BODY -> "err_body_long"
            else -> null
        }

        @JvmStatic fun validateGroup(g: String?): String? = if (g != null && g.length > MAX_GROUP) "err_group_long" else null

        @JvmStatic fun cleanGroup(g: String?): String = g?.replace(Regex("\\s+"), " ")?.trim() ?: ""

        @JvmStatic
        fun q(s: String): String {
            val sb = StringBuilder(s.length + 2).append('"')
            for (c in s) when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000c' -> sb.append("\\f")
                else -> if (c < ' ' || c == ' ' || c == ' ') sb.append(String.format(Locale.ROOT, "\\u%04x", c.code)) else sb.append(c)
            }
            return sb.append('"').toString()
        }

        /** Zapisane dane (format pełny, także z nagłówkiem z 2.x); brak lub niepoprawne = puste. */
        @JvmStatic
        fun fromStored(current: String?): SnippetData {
            if (!current.isNullOrEmpty()) try { return parse(current).data } catch (ignored: FormatException) {}
            return SnippetData()
        }

        /** [kind] – rodzaj wszystkich wpisów (w pluginie decyduje folder); null – z pola wpisu albo domyślny dla języka. */
        @JvmStatic
        @JvmOverloads
        @Throws(FormatException::class)
        fun parse(input: String?, kind: String? = null): Parsed {
            var text = input ?: throw FormatException("import_fail_json")
            if (text.isNotEmpty() && text[0] == '﻿') text = text.substring(1)
            text = text.trim()
            if (text.isEmpty()) throw FormatException("import_fail_json")
            val root = try {
                JSONTokener(text).nextValue() as? JSONObject ?: throw FormatException("import_fail_json")
            } catch (e: JSONException) {
                throw FormatException("import_fail_json")
            }
            val out = Parsed()
            val structured = root.optJSONObject("snippets") != null
            val readonly = root.opt("readonly") == true
            val body = if (structured) root.optJSONObject("snippets") ?: root else root
            for (mode in body.keys()) {
                val accepted = if (structured) isLanguage(mode) else isMode(mode)
                if (!accepted) {
                    if (!structured && isMetaKey(mode)) continue
                    out.skipped++
                    addProblem(out, "problem_mode", mode)
                    continue
                }
                val outer = body.opt(mode) as? JSONObject
                if (outer == null) { out.skipped++; addProblem(out, "problem_type", mode); continue }
                val mo = outer.opt("snippets") as? JSONObject ?: outer // konfiguracja Emmet
                for (key in mo.keys()) {
                    val v = mo.opt(key)
                    var b: String? = null
                    var g = ""
                    var k = if (root.optString("format") == FORMAT_BLOCKS) KIND_TEXT else defaultKind(mode)
                    var ro = readonly
                    if (v is String) b = v
                    else if (v is JSONObject) {
                        b = if (v.has("body") && !v.isNull("body")) v.optString("body") else null
                        g = cleanGroup(v.optString("group", ""))
                        k = v.optString("kind", k)
                        ro = ro || v.opt("readonly") == true
                    }
                    if (kind != null) k = kind
                    var err = validateShortcut(key)
                    if (err == null && (k != KIND_EMMET && k != KIND_TEXT || k == KIND_EMMET && !isMode(mode))) err = "kind"
                    if (err == null) {
                        if (b != null) {
                            b = b.replace("\r\n", "\n").replace('\r', '\n')
                            err = validateBody(b, k)
                        } else err = "err_body_empty"
                    }
                    if (err == null) err = validateGroup(g)
                    if (err != null || b == null) { out.skipped++; addProblem(out, "problem_entry", "$mode · $key"); continue }
                    out.data.put(mode, key, b, g, k, ro)
                    if (out.data.count() > MAX_SNIPPETS) throw FormatException("import_fail_many")
                }
            }
            val gr = if (structured) root.optJSONObject("groups") else null
            if (gr != null) for (mode in gr.keys()) {
                val arr: JSONArray = gr.optJSONArray(mode) ?: continue
                if (!isLanguage(mode)) continue
                for (i in 0 until arr.length()) {
                    val name = cleanGroup(arr.optString(i, ""))
                    if (name.isNotEmpty() && validateGroup(name) == null) out.data.addGroup(mode, name)
                }
            }
            if (out.data.toEngine().toString().length > MAX_TOTAL_CHARS || out.data.totalChars() > MAX_TOTAL_CHARS) {
                throw FormatException("import_fail_big")
            }
            return out
        }

        private fun isMetaKey(k: String) = k == "format" || k == "version" || k == "groups" || k == "readonly" || k == "\$schema"

        private fun addProblem(p: Parsed, key: String, arg: String) {
            if (p.problems.size < 5) p.problems.add("$key|$arg")
        }
    }
}

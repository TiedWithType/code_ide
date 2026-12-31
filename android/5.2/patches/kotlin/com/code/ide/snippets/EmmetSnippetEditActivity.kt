package com.code.ide.snippets

import com.code.ide.extension.AppParts
import org.json.JSONObject

/**
 * Edycja skrótu Emmet: języki to tryby Emmet, podgląd rozwinięcia pochodzi z silnika (niezapisana treść z formularza).
 * Brak rozwinięcia = ostrzeżenie przed zapisem. Formularz, zapis i kolorowanie: [SnippetEditActivity].
 */
class EmmetSnippetEditActivity : SnippetEditActivity() {
    override val isBlock = false
    override val addTitleKey = "add_emmet"
    override val engineIssue get() = emmetIssue

    private val previewRun = Runnable { runEmmetPreview() }
    private var firstPreview = true
    private var emmetIssue: String? = null
    private var previewSeq = 0

    override fun languageList(current: String): List<String> = SnippetData.MODES.toList()

    override val help = "emmet-body"

    override fun refreshPreview(mode: String) {
        handler.removeCallbacks(previewRun)
        handler.postDelayed(previewRun, if (firstPreview) 0L else 120L)   // pierwszy podgląd od razu, kolejne z krótkim debounce
        firstPreview = false
    }

    /**
     * Podgląd skrótu Emmet: silnik rozwija nazwę skrótu (zmienne `<x>` jako ich nazwy) z treścią z formularza, jeszcze
     * niezapisaną. Brak rozwinięcia = ostrzeżenie przed zapisem (skrót nie zadziała albo treść jest niepoprawna).
     */
    private fun runEmmetPreview() {
        val mode = selectedMode()
        val key = keyEdit.text.toString().trim()
        val body = bodyEdit.text.toString().replace("\r\n", "\n").replace('\r', '\n')
        if (key.isEmpty() || body.isEmpty() || body.length > SnippetData.MAX_BODY || SnippetData.validateShortcut(key) != null) {
            previewSeq++
            hidePreview()
            setEmmetFail(false)
            return
        }
        val seq = ++previewSeq
        val next = data.copy()
        origKey?.let { next.remove(origMode, it) }
        next.put(mode, key, body, groupValue(), SnippetData.KIND_EMMET)
        // Skrót ze zmiennymi: podgląd rozwija treść z oznaczonymi zmiennymi pod osobną nazwą, nie przez dopasowanie
        // skrótu (znacznik zawiera litery, które mogą być separatorem w skrócie, np. „x” w `tbl:<cols>x<rows>`).
        // Liczba powtórzeń (`*<n>`) dostaje 2.
        // Z przykładem użycia rozwija się on sam, tak jak w edytorze plików.
        val p = CodeBlocks.pattern(key, !SnippetData.isMarkup(mode))
        val example = exampleText()
        example(p, heads = SnippetData.isMarkup(mode))
        val abbr = if (example.isNotEmpty()) example else if (p == null) key else {
            val marked = BlockSyntax.VAR.replace(body) { m ->
                val n = p.names.indexOf(m.groupValues[1].ifEmpty { m.groupValues[2] })
                when {
                    n < 0 -> m.value
                    m.range.first > 0 && body[m.range.first - 1] == '*' -> p.defaults[n].takeIf { it.all(Char::isDigit) } ?: "2"
                    else -> BlockSyntax.VAR_OPEN + p.defaults[n] + BlockSyntax.VAR_CLOSE
                }
            }
            next.put(mode, PREVIEW_KEY, marked, "", SnippetData.KIND_EMMET)
            PREVIEW_KEY
        }
        EmmetEngine.preview(this, mode, abbr, next.toEngine(), indent) { result ->
            if (seq != previewSeq || isFinishing || isDestroyed) return@preview
            val v = try { JSONObject(result ?: "null") } catch (e: Exception) { null }
            when {
                v == null -> { hidePreview(); setEmmetFail(null) }
                // EMM-PREV: treść nie jest poprawnym skrótem Emmet (np. HTML ze spacjami) – silnik rozwija nazwę robocza jak tag;
                // zamiast „<cideqpreview></cideqpreview>” ostrzeżenie „brak rozwinięcia”
                v.optBoolean("ok") && v.optString("text").contains(PREVIEW_KEY) -> { hidePreview(); setEmmetFail(true) }
                v.optBoolean("ok") -> {
                    val fields = ArrayList<IntArray>()
                    v.optJSONArray("fields")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { fields.add(intArrayOf(it.optInt("start"), it.optInt("end"))) } }
                    showPreview(v.optString("text"), mode, fields)
                    setEmmetFail(false)
                }
                else -> { hidePreview(); setEmmetFail(example.isEmpty()) }   // przykład w trakcie wpisywania to nie błąd snippetu
            }
        }
    }

    /** [fail] null = silnik niedostępny; bez rozszerzenia Emmet podgląd zastępuje wyjaśnienie. */
    private fun setEmmetFail(fail: Boolean?) {
        val issue = when {
            fail == true -> "lint_emmet_fail"
            fail == false || AppParts.dir(this, AppParts.EMMET) != null -> null
            else -> if (AppParts.off(this, AppParts.EMMET)) "lint_emmet_off" else "lint_emmet_missing"
        }
        if (issue == emmetIssue) return
        emmetIssue = issue
        resetConfirm()
        updateIssues()
        scheduleHighlight()
    }

    override fun onDestroy() {
        previewSeq++
        super.onDestroy()
    }

    private companion object {
        const val PREVIEW_KEY = "cideqpreview"
    }
}

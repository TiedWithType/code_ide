package com.code.ide.syntax

/**
 * Kolorowanie krótkiego tekstu w całości (podgląd motywu): ten sam [TokenMarker] co w edytorze.
 * Wynik: trójki [id tokenu, od, do] dla tokenów innych niż NULL (kolor nadaje wywołujący, np. z motywu).
 */
object SyntaxPreview {
    @JvmStatic
    fun spans(marker: TokenMarker, text: CharSequence): List<IntArray> {
        val out = ArrayList<IntArray>(); val segment = Segment()
        var context: TokenMarker.LineContext? = null
        var from = 0
        for (line in text.split('\n')) {
            val handler = DefaultTokenHandler()
            segment.set(text, from, line.length)
            context = try { marker.markTokens(context, handler, segment) } catch (e: Exception) { context } catch (e: StackOverflowError) { context }
            var token = handler.getTokens()
            while (token != null) {
                val id = token.id.toInt(); val a = from + token.offset; val last = out.lastOrNull()
                if (id != 0 && token.length > 0) {
                    if (last != null && last[0] == id && last[2] == a) last[2] = a + token.length   // sąsiednie tokeny tego typu razem
                    else out.add(intArrayOf(id, a, a + token.length))
                }
                token = token.next
            }
            from += line.length + 1
        }
        return out
    }
}

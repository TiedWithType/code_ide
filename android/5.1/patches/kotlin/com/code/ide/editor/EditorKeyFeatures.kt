package com.code.ide.editor

import java.util.ArrayDeque

/** Czyste operacje klawiaturowe i formatowanie JSON, testowane również na JVM. */
object EditorKeyFeatures {
    const val MAX_JSON_BYTES = 4 * 1024 * 1024

    /** Zwraca zakres kolejnego wystąpienia zaznaczenia albo słowa pod kursorem; wyszukiwanie zawija na początek. */
    @JvmStatic
    fun nextOccurrence(text: CharSequence, selectionStart: Int, selectionEnd: Int): IntArray? {
        val value = com.code.ide.compat.Chars.Reader(text)   // AUD-E: okno zamiast toString() całości
        if (value.length == 0) return null
        var start = minOf(selectionStart, selectionEnd).coerceIn(0, value.length)
        var end = maxOf(selectionStart, selectionEnd).coerceIn(0, value.length)
        if (start == end) {
            var p = start
            if (p == value.length || !wordChar(value[p])) {
                if (p == 0 || !wordChar(value[p - 1])) return null
                p--
            }
            start = p
            while (start > 0 && wordChar(value[start - 1])) start--
            end = p + 1
            while (end < value.length && wordChar(value[end])) end++
        }
        val needle = value.substring(start, end)
        if (needle.isEmpty()) return null
        val after = value.indexOf(needle, end)
        if (after >= 0) return intArrayOf(after, after + needle.length)
        val before = value.indexOf(needle, 0)
        if (before >= 0 && before + needle.length <= start) return intArrayOf(before, before + needle.length)
        return null
    }

    private fun wordChar(c: Char) = Character.isLetterOrDigit(c) || c == '_' || c == '$'
    private data class OpenBracket(val char: Char, val index: Int)

    /** Dopasowuje nawias pod kursorem (lub bezpośrednio przed nim), ignorując komentarze i napisy. */
    @JvmStatic
    fun matchingBracket(text: CharSequence, cursor: Int): Int? {
        val value = com.code.ide.compat.Chars.Reader(text)   // AUD-E: okno zamiast toString() całości
        if (value.length == 0) return null
        val target = when {
            cursor in 0 until value.length && isBracket(value[cursor]) -> cursor
            cursor - 1 in 0 until value.length && isBracket(value[cursor - 1]) -> cursor - 1
            else -> return null
        }
        val stack = ArrayDeque<OpenBracket>()
        var quote: Char? = null
        var escaped = false
        var lineComment = false
        var blockComment = false
        var i = 0
        while (i < value.length) {
            val c = value[i]
            val next = if (i + 1 < value.length) value[i + 1] else '\u0000'
            if (quote != null) {
                if (escaped) escaped = false
                else when {
                    c == '\\' -> escaped = true
                    c == quote -> quote = null
                    (c == '\n' || c == '\r') && quote != '\u0060' -> quote = null
                }
                i++
                continue
            }
            if (lineComment) {
                if (c == '\n' || c == '\r') lineComment = false
                i++
                continue
            }
            if (blockComment) {
                if (c == '*' && next == '/') { blockComment = false; i += 2 } else i++
                continue
            }
            if (value.startsWith("<!--", i)) {
                val end = value.indexOf("-->", i + 4)
                i = if (end < 0) value.length else end + 3
                continue
            }
            if (value.startsWith("<![CDATA[", i)) {
                val end = value.indexOf("]]>", i + 9)
                i = if (end < 0) value.length else end + 3
                continue
            }
            if (c == '/' && next == '/') { lineComment = true; i += 2; continue }
            if (c == '/' && next == '*') { blockComment = true; i += 2; continue }
            if ((c == '\'' || c == '"') && i + 2 < value.length &&
                value[i + 1] == c && value[i + 2] == c) {
                val delimiter = "$c$c$c"
                val end = value.indexOf(delimiter, i + 3)
                i = if (end < 0) value.length else end + 3
                continue
            }
            if (c == '\'' || c == '"' || c == '\u0060') { quote = c; i++; continue }
            when (c) {
                '(', '[', '{' -> stack.addLast(OpenBracket(c, i))
                ')', ']', '}' -> {
                    val top = stack.peekLast()
                    if (top != null && closes(top.char) == c) {
                        val opening = stack.removeLast()
                        if (i == target) return opening.index
                        if (opening.index == target) return i
                    }
                }
            }
            i++
        }
        return null
    }

    private fun isBracket(c: Char) = c == '(' || c == ')' || c == '[' || c == ']' || c == '{' || c == '}'
    private fun closes(c: Char) = when (c) { '(' -> ')'; '[' -> ']'; '{' -> '}'; else -> '\u0000' }

    private class JsonFormatter(private val source: String, private val unit: String) {
        private var index = 0
        private val out = StringBuilder(source.length + source.length / 2)

        fun format(): String {
            whitespace()
            value(0)
            whitespace()
            if (index != source.length) invalid()
            return out.toString()
        }

        private fun value(depth: Int) {
            checkCancelled()
            whitespace()
            if (depth > 256 || index >= source.length) invalid()
            when (source[index]) {
                '{' -> objectValue(depth)
                '[' -> arrayValue(depth)
                '"' -> out.append(stringToken())
                't' -> literal("true")
                'f' -> literal("false")
                'n' -> literal("null")
                else -> out.append(numberToken())
            }
        }

        private fun objectValue(depth: Int) {
            expect('{')
            whitespace()
            if (take('}')) { out.append("{}"); return }
            out.append("{\n")
            var first = true
            while (true) {
                whitespace()
                if (index >= source.length || source[index] != '"') invalid()
                if (!first) out.append(",\n")
                out.append(indent(depth + 1)).append(stringToken())
                whitespace()
                expect(':')
                out.append(": ")
                value(depth + 1)
                whitespace()
                if (take('}')) break
                expect(',')
                first = false
            }
            out.append('\n').append(indent(depth)).append('}')
        }

        private fun arrayValue(depth: Int) {
            expect('[')
            whitespace()
            if (take(']')) { out.append("[]"); return }
            out.append("[\n")
            var first = true
            while (true) {
                if (!first) out.append(",\n")
                out.append(indent(depth + 1))
                value(depth + 1)
                whitespace()
                if (take(']')) break
                expect(',')
                first = false
            }
            out.append('\n').append(indent(depth)).append(']')
        }

        /** Zwraca oryginalny token napisu, nie zmieniając sekwencji escape. */
        private fun stringToken(): String {
            val start = index
            expect('"')
            while (index < source.length) {
                checkCancelled()
                val c = source[index++]
                when {
                    c == '"' -> return source.substring(start, index)
                    c < ' ' -> invalid()
                    c == '\\' -> {
                        if (index >= source.length) invalid()
                        when (source[index++]) {
                            '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> Unit
                            'u' -> repeat(4) {
                                if (index >= source.length || !source[index].isHexDigit()) invalid()
                                index++
                            }
                            else -> invalid()
                        }
                    }
                }
            }
            invalid()
        }

        /** Zachowuje zapis liczby 1:1, także duże liczby całkowite i notację wykładniczą. */
        private fun numberToken(): String {
            val start = index
            take('-')
            if (take('0')) {
                if (index < source.length && digit(source[index])) invalid()
            } else {
                if (index >= source.length || source[index] !in '1'..'9') invalid()
                index++
                while (index < source.length && digit(source[index])) { checkCancelled(); index++ }
            }
            if (take('.')) {
                if (index >= source.length || !digit(source[index])) invalid()
                while (index < source.length && digit(source[index])) { checkCancelled(); index++ }
            }
            if (take('e') || take('E')) {
                if (!take('+')) take('-')
                if (index >= source.length || !digit(source[index])) invalid()
                while (index < source.length && digit(source[index])) { checkCancelled(); index++ }
            }
            return source.substring(start, index)
        }

        private fun literal(word: String) {
            if (!source.startsWith(word, index)) invalid()
            index += word.length
            out.append(word)
        }

        private fun whitespace() {
            while (index < source.length) {
                checkCancelled()
                val c = source[index]
                if (c != ' ' && c != '\t' && c != '\r' && c != '\n') return
                index++
            }
        }

        private fun take(c: Char): Boolean {
            if (index < source.length && source[index] == c) { index++; return true }
            return false
        }

        private fun expect(c: Char) {
            if (!take(c)) invalid()
        }

        private fun checkCancelled() {
            if (Thread.currentThread().isInterrupted) throw InterruptedException("JSON formatting cancelled")
        }

        private fun indent(depth: Int) = unit.repeat(depth)
        private fun digit(c: Char) = c in '0'..'9'
        private fun Char.isHexDigit() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
        private fun invalid(): Nothing = throw IllegalArgumentException("Invalid JSON at offset $index")
    }

    /** Formatuje ścisły JSON bez przebudowy wartości; zachowuje BOM i zakończenie linii pliku; [unit] = jedno wcięcie. */
    @JvmStatic
    fun formatJson(source: String, unit: String = "  "): String {
        val bom = source.startsWith("\uFEFF")
        val input = if (bom) source.substring(1) else source
        val pretty = JsonFormatter(input, unit).format()
        val lineEnding = when {
            source.contains("\r\n") -> "\r\n"
            source.contains('\r') && !source.contains('\n') -> "\r"
            else -> "\n"
        }
        val normalized = pretty.replace("\r\n", "\n").replace("\n", lineEnding)
        val trailingNewline = source.endsWith("\n") || source.endsWith("\r")
        return (if (bom) "\uFEFF" else "") + normalized + if (trailingNewline) lineEnding else ""
    }
}

package com.code.ide.editor

import org.json.JSONArray
import org.json.JSONTokener
import org.json.JSONObject
import java.util.ArrayDeque

/** Czyste operacje klawiaturowe i formatowanie JSON, testowane również na JVM. */
object EditorKeyFeatures {
    const val MAX_JSON_BYTES = 256 * 1024

    /** Zwraca zakres kolejnego wystąpienia zaznaczenia albo słowa pod kursorem; wyszukiwanie zawija na początek. */
    @JvmStatic
    fun nextOccurrence(text: CharSequence, selectionStart: Int, selectionEnd: Int): IntArray? {
        val value = text.toString()
        if (value.isEmpty()) return null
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
        var before = value.indexOf(needle)
        while (before >= 0) {
            if (before + needle.length <= start) return intArrayOf(before, before + needle.length)
            before = value.indexOf(needle, before + 1)
        }
        return null
    }

    private fun wordChar(c: Char) = Character.isLetterOrDigit(c) || c == '_' || c == '$'
    private data class OpenBracket(val char: Char, val index: Int)

    /** Dopasowuje nawias pod kursorem (lub bezpośrednio przed nim), ignorując komentarze i napisy. */
    @JvmStatic
    fun matchingBracket(text: CharSequence, cursor: Int): Int? {
        val value = text.toString()
        if (value.isEmpty()) return null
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
                    c == '\n' && quote != '`' -> quote = null
                }
                i++
                continue
            }
            if (lineComment) {
                if (c == '\n') lineComment = false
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
            if (c == '\'' || c == '"' || c == '`') { quote = c; i++; continue }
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

    /** Formatuje JSON, zachowując BOM, rodzaj i obecność końcowego znaku nowej linii. */
    @JvmStatic
    fun formatJson(source: String): String {
        val bom = source.startsWith("\uFEFF")
        val input = if (bom) source.substring(1) else source
        val tokener = JSONTokener(input)
        val value = tokener.nextValue()
        if (tokener.nextClean() != '\u0000') throw IllegalArgumentException("Trailing data after JSON value")
        val pretty = when (value) {
            is JSONObject -> value.toString(2)
            is JSONArray -> value.toString(2)
            is String -> JSONObject.quote(value)
            else -> value.toString()
        }
        val lineEnding = if (source.contains("\r\n")) "\r\n" else "\n"
        val normalized = pretty.replace("\r\n", "\n").replace("\n", lineEnding)
        val trailingNewline = source.endsWith("\n") || source.endsWith("\r")
        return (if (bom) "\uFEFF" else "") + normalized + if (trailingNewline) lineEnding else ""
    }
}

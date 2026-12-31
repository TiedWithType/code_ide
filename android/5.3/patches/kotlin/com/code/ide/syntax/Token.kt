package com.code.ide.syntax

/** One token of a line; tokens form a list through [next]. */
class Token(@JvmField var id: Byte, @JvmField var offset: Int, @JvmField var length: Int, @JvmField var rules: ParserRuleSet?) {
    @JvmField var next: Token? = null

    override fun toString(): String = "[id=$id,offset=$offset,length=$length]"

    companion object {
        const val NULL: Byte = 0
        const val COMMENT1: Byte = 1
        const val COMMENT2: Byte = 2
        const val COMMENT3: Byte = 3
        const val COMMENT4: Byte = 4
        const val DIGIT: Byte = 5
        const val FUNCTION: Byte = 6
        const val INVALID: Byte = 7
        const val KEYWORD1: Byte = 8
        const val KEYWORD2: Byte = 9
        const val KEYWORD3: Byte = 10
        const val KEYWORD4: Byte = 11
        const val LABEL: Byte = 12
        const val LITERAL1: Byte = 13
        const val LITERAL2: Byte = 14
        const val LITERAL3: Byte = 15
        const val LITERAL4: Byte = 16
        const val MARKUP: Byte = 17
        const val OPERATOR: Byte = 18
        const val ID_COUNT: Byte = 19
        const val END: Byte = 127

        @JvmField
        val TOKEN_TYPES = arrayOf(
            "NULL", "COMMENT1", "COMMENT2", "COMMENT3", "COMMENT4", "DIGIT", "FUNCTION", "INVALID", "KEYWORD1", "KEYWORD2",
            "KEYWORD3", "KEYWORD4", "LABEL", "LITERAL1", "LITERAL2", "LITERAL3", "LITERAL4", "MARKUP", "OPERATOR",
        )

        /** Token id by name, -1 if unknown (the old code looked up the byte constant by reflection: also END, ID_COUNT). */
        @JvmStatic
        fun stringToToken(name: String?): Byte = when (name) {
            "END" -> END
            "ID_COUNT" -> ID_COUNT
            else -> TOKEN_TYPES.indexOf(name).toByte()
        }

    }
}

interface TokenHandler {
    fun handleToken(seg: Segment, id: Byte, offset: Int, length: Int, context: TokenMarker.LineContext)
    fun setLineContext(lineContext: TokenMarker.LineContext)
}

/** Collects the tokens of one line into a list ([getTokens]); call [init] before each line. */
open class DefaultTokenHandler : TokenHandler {
    protected var firstToken: Token? = null
    protected var lastToken: Token? = null
    /** Context at the end of the last marked line. */
    var endContext: TokenMarker.LineContext? = null
        private set

    fun init() {
        firstToken = null
        lastToken = null
    }

    fun getTokens(): Token? = firstToken

    override fun handleToken(seg: Segment, id: Byte, offset: Int, length: Int, context: TokenMarker.LineContext) {
        val token = Token(id, offset, length, ruleSetOf(context))
        val last = lastToken
        if (last == null) firstToken = token else last.next = token
        lastToken = token
    }

    override fun setLineContext(lineContext: TokenMarker.LineContext) {
        endContext = lineContext
    }

    private fun ruleSetOf(context: TokenMarker.LineContext?): ParserRuleSet? {
        var c = context
        while (c != null) {
            val rules = c.rules!!
            if (!rules.isBuiltIn()) return rules
            c = c.parent
        }
        return null
    }
}

/** Keywords hashed by first + last character (upper case) – lookup without creating strings. */
class KeywordMap(private var ignoreCase: Boolean, private val mapLength: Int = 52) {
    private val map = arrayOfNulls<Keyword>(mapLength)
    private val noWordSep = StringBuilder()

    private class Keyword(@JvmField val keyword: CharArray, @JvmField val id: Byte, @JvmField val next: Keyword?)

    private fun key(chars: CharArray): Int = (chars[0].uppercaseChar().code + chars[chars.size - 1].uppercaseChar().code) % mapLength

    fun add(keyword: String, id: Byte) = add(keyword.toCharArray(), id)

    fun add(keyword: CharArray, id: Byte) {
        val k = key(keyword)
        for (c in keyword) if (!Character.isLetterOrDigit(c) && noWordSep.indexOf(c.toString()) < 0) noWordSep.append(c)
        map[k] = Keyword(keyword, id, map[k])
    }

    fun add(other: KeywordMap) {
        for (head in other.map) {
            var k = head
            while (k != null) {
                add(k.keyword, k.id)
                k = k.next
            }
        }
    }

    fun getIgnoreCase(): Boolean = ignoreCase
    fun setIgnoreCase(value: Boolean) { ignoreCase = value }
    fun getNonAlphaNumericChars(): String = noWordSep.toString()

    /** Słowa zaczynające się od [prefix]; bez rozróżniania wielkości liter wynik przyjmuje wielkość wpisanych (sel → select, SEL → SELECT). */
    fun startingWith(prefix: String): List<String> {
        val out = ArrayList<String>()
        for (head in map) {
            var k = head
            while (k != null) {
                val w = String(k.keyword)
                if (w.startsWith(prefix, ignoreCase)) out.add(when {
                    !ignoreCase || prefix.isEmpty() -> w
                    prefix == prefix.lowercase() -> w.lowercase()
                    prefix == prefix.uppercase() -> w.uppercase()
                    else -> w
                })
                k = k.next
            }
        }
        return out
    }

    fun lookup(text: Segment, offset: Int, length: Int): Byte {
        if (length == 0) return Token.NULL
        val k = (text.charAtAbsolute(offset).uppercaseChar().code + text.charAtAbsolute(offset + length - 1).uppercaseChar().code) % mapLength
        var kw = map[k]
        while (kw != null) {
            if (length == kw.keyword.size && regionMatches(ignoreCase, text, offset, kw.keyword)) return kw.id
            kw = kw.next
        }
        return Token.NULL
    }

    companion object {
        @JvmStatic
        fun regionMatches(ignoreCase: Boolean, text: Segment, offset: Int, match: CharArray): Boolean {
            val end = offset + match.size
            if (end > text.offset + text.count) return false
            var i = offset
            var j = 0
            while (i < end) {
                var a = text.charAtAbsolute(i)
                var b = match[j]
                if (ignoreCase) {
                    a = Character.toUpperCase(a)
                    b = Character.toUpperCase(b)
                }
                if (a != b) return false
                i++
                j++
            }
            return true
        }
    }
}

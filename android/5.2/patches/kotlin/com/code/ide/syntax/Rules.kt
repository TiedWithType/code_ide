package com.code.ide.syntax

import java.util.regex.Pattern

/** One rule of a rule set (SEQ, SPAN, EOL_SPAN, MARK_PREVIOUS, MARK_FOLLOWING, escape; plain or regexp). */
class ParserRule private constructor(
    @JvmField val action: Int,
    @JvmField val upHashChar: CharArray?,
    @JvmField val upHashChars: CharArray?,
    @JvmField val startPosMatch: Int,
    @JvmField val start: CharArray?,
    @JvmField val startRegexp: Pattern?,
    @JvmField val endPosMatch: Int,
    @JvmField val end: CharArray?,
    @JvmField val endRegexp: Pattern?,
    delegate: ParserRuleSet?,
    @JvmField val token: Byte,
    @JvmField val matchType: Byte,
    escape: String?,
) {
    @JvmField val escapeRule: ParserRule? = if (escape != null && escape.isNotEmpty()) createEscapeRule(escape) else null
    @JvmField var delegate: ParserRuleSet? = delegate ?: if (action and MAJOR_ACTIONS != 0) ParserRuleSet.getStandardRuleSet(token) else null

    companion object {
        const val MAJOR_ACTIONS = 0xFF
        const val SEQ = 0
        const val SPAN = 2
        const val MARK_PREVIOUS = 4
        const val MARK_FOLLOWING = 8
        const val EOL_SPAN = 16
        const val NO_LINE_BREAK = 512
        const val NO_WORD_BREAK = 1024
        const val IS_ESCAPE = 2048
        const val REGEXP = 8192
        const val END_REGEXP = 16384
        const val AT_LINE_START = 2
        const val AT_WHITESPACE_END = 4
        const val AT_WORD_START = 8
        const val MATCH_TYPE_CONTEXT: Byte = -1
        const val MATCH_TYPE_RULE: Byte = -2

        /** First-character hash: one char (upper case) of [hashChar]. */
        private fun of(action: Int, hashChar: String?, startPosMatch: Int, start: CharArray?, startRegexp: Pattern?, endPosMatch: Int,
                       end: CharArray?, endRegexp: Pattern?, delegate: ParserRuleSet?, token: Byte, matchType: Byte, escape: String?) =
            ParserRule(action, hashChar?.uppercase()?.toCharArray(), null, startPosMatch, start, startRegexp, endPosMatch, end, endRegexp,
                delegate, token, matchType, escape)

        /** Set of possible first characters (HASH_CHARS), upper case, sorted for binary search. */
        private fun ofChars(hashChars: CharArray, action: Int, startPosMatch: Int, start: CharArray?, startRegexp: Pattern?, endPosMatch: Int,
                            end: CharArray?, endRegexp: Pattern?, delegate: ParserRuleSet?, token: Byte, matchType: Byte, escape: String?): ParserRule {
            val up = hashChars.map { Character.toUpperCase(it) }.toSortedSet().toCharArray()
            return ParserRule(action, null, up, startPosMatch, start, startRegexp, endPosMatch, end, endRegexp, delegate, token, matchType, escape)
        }

        private fun flags(ignoreCase: Boolean) = if (ignoreCase) Pattern.CASE_INSENSITIVE else 0

        @JvmStatic
        fun createSequenceRule(posMatch: Int, seq: String, delegate: ParserRuleSet?, id: Byte) =
            of(SEQ, seq.substring(0, 1), posMatch, seq.toCharArray(), null, 0, null, null, delegate, id, MATCH_TYPE_CONTEXT, null)

        @JvmStatic
        fun createRegexpSequenceRule(hashChar: String?, posMatch: Int, seq: String, delegate: ParserRuleSet?, id: Byte, ignoreCase: Boolean) =
            of(REGEXP, hashChar, posMatch, null, Pattern.compile(seq, flags(ignoreCase)), 0, null, null, delegate, id, MATCH_TYPE_CONTEXT, null)

        @JvmStatic
        fun createRegexpSequenceRule(posMatch: Int, hashChars: CharArray, seq: String, delegate: ParserRuleSet?, id: Byte, ignoreCase: Boolean) =
            ofChars(hashChars, REGEXP, posMatch, null, Pattern.compile(seq, flags(ignoreCase)), 0, null, null, delegate, id, MATCH_TYPE_CONTEXT, null)

        @JvmStatic
        fun createSpanRule(startPosMatch: Int, start: String, endPosMatch: Int, end: String, delegate: ParserRuleSet?, id: Byte,
                           matchType: Byte, noLineBreak: Boolean, noWordBreak: Boolean, escape: String?) =
            of((if (noLineBreak) NO_LINE_BREAK else 0) or SPAN or (if (noWordBreak) NO_WORD_BREAK else 0), start.substring(0, 1),
                startPosMatch, start.toCharArray(), null, endPosMatch, end.toCharArray(), null, delegate, id, matchType, escape)

        private fun regexpSpanAction(noLineBreak: Boolean, noWordBreak: Boolean, endRegexp: Boolean) =
            (if (noLineBreak) NO_LINE_BREAK else 0) or SPAN or REGEXP or (if (noWordBreak) NO_WORD_BREAK else 0) or (if (endRegexp) END_REGEXP else 0)

        @JvmStatic
        fun createRegexpSpanRule(hashChar: String?, startPosMatch: Int, start: String, endPosMatch: Int, end: String, delegate: ParserRuleSet?,
                                 id: Byte, matchType: Byte, noLineBreak: Boolean, noWordBreak: Boolean, ignoreCase: Boolean, escape: String?,
                                 endRegexp: Boolean) =
            of(regexpSpanAction(noLineBreak, noWordBreak, endRegexp), hashChar, startPosMatch, null, Pattern.compile(start, flags(ignoreCase)),
                endPosMatch, if (endRegexp) null else end.toCharArray(), if (endRegexp) Pattern.compile(end, flags(ignoreCase)) else null,
                delegate, id, matchType, escape)

        @JvmStatic
        fun createRegexpSpanRule(startPosMatch: Int, hashChars: CharArray, start: String, endPosMatch: Int, end: String, delegate: ParserRuleSet?,
                                 id: Byte, matchType: Byte, noLineBreak: Boolean, noWordBreak: Boolean, ignoreCase: Boolean, escape: String?,
                                 endRegexp: Boolean) =
            ofChars(hashChars, regexpSpanAction(noLineBreak, noWordBreak, endRegexp), startPosMatch, null, Pattern.compile(start, flags(ignoreCase)),
                endPosMatch, if (endRegexp) null else end.toCharArray(), if (endRegexp) Pattern.compile(end, flags(ignoreCase)) else null,
                delegate, id, matchType, escape)

        @JvmStatic
        fun createEOLSpanRule(posMatch: Int, seq: String, delegate: ParserRuleSet?, id: Byte, matchType: Byte) =
            of(EOL_SPAN or NO_LINE_BREAK, seq.substring(0, 1), posMatch, seq.toCharArray(), null, 0, null, null, delegate, id, matchType, null)

        @JvmStatic
        fun createRegexpEOLSpanRule(hashChar: String?, posMatch: Int, seq: String, delegate: ParserRuleSet?, id: Byte, matchType: Byte, ignoreCase: Boolean) =
            of(EOL_SPAN or REGEXP or NO_LINE_BREAK, hashChar, posMatch, null, Pattern.compile(seq, flags(ignoreCase)), 0, null, null, delegate, id, matchType, null)

        @JvmStatic
        fun createRegexpEOLSpanRule(posMatch: Int, hashChars: CharArray, seq: String, delegate: ParserRuleSet?, id: Byte, matchType: Byte, ignoreCase: Boolean) =
            ofChars(hashChars, EOL_SPAN or REGEXP or NO_LINE_BREAK, posMatch, null, Pattern.compile(seq, flags(ignoreCase)), 0, null, null, delegate, id, matchType, null)

        @JvmStatic
        fun createMarkFollowingRule(posMatch: Int, seq: String, id: Byte, matchType: Byte) =
            of(MARK_FOLLOWING, seq.substring(0, 1), posMatch, seq.toCharArray(), null, 0, null, null, null, id, matchType, null)

        @JvmStatic
        fun createMarkPreviousRule(posMatch: Int, seq: String, id: Byte, matchType: Byte) =
            of(MARK_PREVIOUS, seq.substring(0, 1), posMatch, seq.toCharArray(), null, 0, null, null, null, id, matchType, null)

        @JvmStatic
        fun createEscapeRule(seq: String) =
            of(IS_ESCAPE, seq.substring(0, 1), 0, seq.toCharArray(), null, 0, null, null, null, Token.NULL, MATCH_TYPE_CONTEXT, null)
    }
}

/** Rules of one RULES set, indexed by the upper-case first character (null key = rules without a hash char). */
class ParserRuleSet(private val modeName: String?, private val setName: String?) {
    private val ruleMap = HashMap<Char?, MutableList<ParserRule>>()
    private val imports = ArrayList<ParserRuleSet?>()
    private var ruleCount = 0
    private var keywords: KeywordMap? = null
    private var props: java.util.Hashtable<String, String>? = null
    private var escapeRule: ParserRule? = null
    private var highlightDigits = false
    private var digitRE: Pattern? = null
    private var defaultToken: Byte = 0
    private var ignoreCase = true
    private var terminateChar = -1
    private var noWordSep: String? = null
    private var cachedNoWordSep: String? = null
    private var builtIn = false

    fun getModeName(): String? = modeName
    fun getSetName(): String? = setName
    fun getName(): String = "$modeName::$setName"

    /** IMPORT; a null (mode not installed) is skipped in [resolveImports]. */
    fun addRuleSet(set: ParserRuleSet?) {
        imports.add(set)
    }

    fun addRule(r: ParserRule) {
        ruleCount++
        val keys: List<Char?> = r.upHashChars?.toList() ?: listOf(r.upHashChar?.takeIf { it.isNotEmpty() }?.get(0))
        for (k in keys) ruleMap.getOrPut(k) { ArrayList() }.add(r)
    }

    /** Rules for this character first, then rules without a hash char. */
    fun getRules(ch: Char?): List<ParserRule> {
        val any = ruleMap[null]
        val noAny = any == null || any.isEmpty()
        val byChar = if (ch == null) null else ruleMap[Character.toUpperCase(ch)]
        val noChar = byChar == null || byChar.isEmpty()
        return when {
            noAny && noChar -> java.util.Collections.emptyList()
            noChar -> any!!
            noAny -> byChar!!
            else -> ArrayList<ParserRule>(any!!.size + byChar!!.size).apply { addAll(byChar); addAll(any) }
        }
    }

    fun getRuleCount(): Int = ruleCount

    /** Copies imported rule sets in (rule order follows the imported HashMap, as before). */
    fun resolveImports() {
        for (s in imports) {
            val set = s ?: continue   // tryb z rozszerzenia, którego nie ma (np. Python w <script> HTML)
            if (set.imports.isNotEmpty()) {
                set.imports.remove(this)
                set.resolveImports()
            }
            for (list in set.ruleMap.values) for (r in list) addRule(r)
            val kw = set.keywords
            if (kw != null) {
                val own = keywords ?: KeywordMap(ignoreCase).also { keywords = it }
                own.add(kw)
            }
        }
        imports.clear()
    }

    fun getKeywords(): KeywordMap? = keywords
    fun setKeywords(km: KeywordMap?) {
        keywords = km
        cachedNoWordSep = null
    }

    fun setProperties(props: java.util.Hashtable<String, String>?) {
        this.props = props
        cachedNoWordSep = null
    }

    fun getEscapeRule(): ParserRule? = escapeRule
    fun setEscapeRule(r: ParserRule?) { escapeRule = r }
    fun getHighlightDigits(): Boolean = highlightDigits
    fun setHighlightDigits(v: Boolean) { highlightDigits = v }
    fun getDigitRegexp(): Pattern? = digitRE
    fun setDigitRegexp(p: Pattern?) { digitRE = p }
    fun getDefault(): Byte = defaultToken
    fun setDefault(id: Byte) { defaultToken = id }
    fun getIgnoreCase(): Boolean = ignoreCase
    fun setIgnoreCase(v: Boolean) { ignoreCase = v }
    fun getTerminateChar(): Int = terminateChar
    fun setTerminateChar(at: Int) { terminateChar = if (at < 0) -1 else at }
    fun isBuiltIn(): Boolean = builtIn

    fun setNoWordSep(s: String?) {
        noWordSep = s
        cachedNoWordSep = null
    }

    /** NO_WORD_SEP plus the non-alphanumeric characters of the keywords (jEdit semantics, appended once per reset). */
    fun getNoWordSep(): String {
        if (cachedNoWordSep == null) {
            cachedNoWordSep = noWordSep
            var s = noWordSep ?: ""
            keywords?.let { s += it.getNonAlphaNumericChars() }
            noWordSep = s
        }
        return noWordSep!!
    }

    override fun toString(): String = javaClass.name + "[" + modeName + "::" + setName + "]"

    companion object {
        private val standard = Array(Token.ID_COUNT.toInt()) { i ->
            ParserRuleSet(null, null).apply {
                setDefault(i.toByte())
                builtIn = true
            }
        }

        /** Built-in set used for spans without a delegate: everything gets the token [id]. */
        @JvmStatic
        fun getStandardRuleSet(id: Byte): ParserRuleSet = standard[id.toInt()]
    }
}

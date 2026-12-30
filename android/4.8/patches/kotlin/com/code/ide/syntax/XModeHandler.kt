package com.code.ide.syntax

import android.content.Context
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.util.Hashtable
import java.util.Stack
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/** Błąd [XModeHandler.error]: tryb z DELEGATE nie jest zainstalowany (np. Python w HTML bez Base Syntax). */
internal const val MODE_MISSING = "mode-missing"

/** SAX handler for one jEdit xmode file: builds the rule sets of [getTokenMarker]. */
abstract class XModeHandler(private val modeName: String, private val context: Context) : DefaultHandler() {
    private val marker = TokenMarker().apply { addRuleSet(ParserRuleSet(modeName, "MAIN")) }
    private val stateStack = Stack<TagDecl?>()
    private var keywords: KeywordMap? = null
    private var rules: ParserRuleSet? = null
    private var props = Hashtable<String, String>()
    private var modeProps: Hashtable<String, String>? = null
    private var propName: String? = null
    private var propValue: String? = null
    private var reloadModes = ArrayList<Mode?>()

    protected abstract fun error(what: String, subst: Any?)
    protected abstract fun getTokenMarker(modeName: String): TokenMarker?

    fun getTokenMarker(): TokenMarker = marker
    fun getModeProperties(): Hashtable<String, String>? = modeProps

    override fun resolveEntity(publicId: String?, systemId: String?): InputSource? = XMLUtilities.findEntity(systemId, "xmode.dtd")

    override fun startDocument() {
        props = Hashtable()
        stateStack.push(null)
        reloadModes = ArrayList()
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        stateStack.peek()!!.setText(ch, start, length)
    }

    override fun startElement(uri: String?, localName: String?, qName: String, attrs: Attributes) {
        val tag = TagDecl(qName, attrs)
        stateStack.push(tag)
        when (qName) {
            "KEYWORDS" -> keywords = KeywordMap(rules!!.getIgnoreCase())
            "RULES" -> {
                if (tag.lastSetName == null) tag.lastSetName = "MAIN"
                val r = marker.getRuleSet(tag.lastSetName) ?: ParserRuleSet(modeName, tag.lastSetName).also { marker.addRuleSet(it) }
                rules = r
                r.setIgnoreCase(tag.lastIgnoreCase)
                r.setHighlightDigits(tag.lastHighlightDigits)
                tag.lastDigitRE?.let {
                    try {
                        r.setDigitRegexp(Pattern.compile(it, if (tag.lastIgnoreCase) Pattern.CASE_INSENSITIVE else 0))
                    } catch (e: PatternSyntaxException) {
                        error("regexp", e)
                    }
                }
                tag.lastEscape?.let { r.setEscapeRule(ParserRule.createEscapeRule(it)) }
                r.setDefault(tag.lastDefaultID)
                r.setNoWordSep(tag.lastNoWordSep)
            }
        }
    }

    override fun endElement(uri: String?, localName: String?, qName: String) {
        val tag = stateStack.pop()!!
        if (qName != tag.tagName) throw InternalError()
        val delegate = tag.lastDelegateSet
        if (delegate != null && tag.tagName != "IMPORT" && delegate.getModeName() != modeName) {
            val m = ModeProvider.instance.getMode(delegate.getModeName())
            if (m != null && !reloadModes.contains(m)) reloadModes.add(m)   // próba przed instalacją: trybu nie ma jeszcze w katalogu
        }
        val r = rules
        when (tag.tagName) {
            "PROPERTY" -> props.put(propName!!, propValue!!)
            "PROPS" -> {
                if (stateStack.peek()!!.tagName == "RULES") r!!.setProperties(props) else modeProps = props
                props = Hashtable()
            }
            "RULES" -> {
                r!!.setKeywords(keywords)
                keywords = null
                rules = null
            }
            "IMPORT" -> if (r != delegate) r!!.addRuleSet(delegate)
            "TERMINATE" -> r!!.setTerminateChar(tag.termChar)
            "SEQ" -> {
                val start = tag.lastStart
                if (start == null) error("empty-tag", "SEQ")
                else r!!.addRule(ParserRule.createSequenceRule(tag.lastStartPosMatch, start.toString(), delegate, tag.lastTokenID))
            }
            "SEQ_REGEXP" -> {
                val start = tag.lastStart
                if (start == null) error("empty-tag", "SEQ_REGEXP")
                else try {
                    val ic = findParent("RULES")!!.lastIgnoreCase
                    val chars = tag.lastHashChars
                    r!!.addRule(
                        if (chars != null) ParserRule.createRegexpSequenceRule(tag.lastStartPosMatch, chars.toCharArray(), start.toString(), delegate, tag.lastTokenID, ic)
                        else ParserRule.createRegexpSequenceRule(tag.lastHashChar, tag.lastStartPosMatch, start.toString(), delegate, tag.lastTokenID, ic))
                } catch (e: PatternSyntaxException) {
                    error("regexp", e)
                }
            }
            "SPAN" -> {
                val start = tag.lastStart
                val end = tag.lastEnd
                if (start == null) error("empty-tag", "BEGIN")
                else if (end == null) error("empty-tag", "END")
                else r!!.addRule(ParserRule.createSpanRule(tag.lastStartPosMatch, start.toString(), tag.lastEndPosMatch, end.toString(), delegate,
                    tag.lastTokenID, tag.lastMatchType, tag.lastNoLineBreak, tag.lastNoWordBreak, tag.lastEscape))
            }
            "SPAN_REGEXP" -> {
                val start = tag.lastStart
                val end = tag.lastEnd
                if (start == null) error("empty-tag", "BEGIN")
                else if (end == null) error("empty-tag", "END")
                else try {
                    val ic = findParent("RULES")!!.lastIgnoreCase
                    val chars = tag.lastHashChars
                    r!!.addRule(
                        if (chars != null) ParserRule.createRegexpSpanRule(tag.lastStartPosMatch, chars.toCharArray(), start.toString(), tag.lastEndPosMatch,
                            end.toString(), delegate, tag.lastTokenID, tag.lastMatchType, tag.lastNoLineBreak, tag.lastNoWordBreak, ic, tag.lastEscape,
                            tag.lastEndRegexp)
                        else ParserRule.createRegexpSpanRule(tag.lastHashChar, tag.lastStartPosMatch, start.toString(), tag.lastEndPosMatch,
                            end.toString(), delegate, tag.lastTokenID, tag.lastMatchType, tag.lastNoLineBreak, tag.lastNoWordBreak, ic, tag.lastEscape,
                            tag.lastEndRegexp))
                } catch (e: PatternSyntaxException) {
                    error("regexp", e)
                }
            }
            "EOL_SPAN" -> {
                val start = tag.lastStart
                if (start == null) error("empty-tag", "EOL_SPAN")
                else r!!.addRule(ParserRule.createEOLSpanRule(tag.lastStartPosMatch, start.toString(), delegate, tag.lastTokenID, tag.lastMatchType))
            }
            "EOL_SPAN_REGEXP" -> {
                val start = tag.lastStart
                if (start == null) error("empty-tag", "EOL_SPAN_REGEXP")
                else try {
                    val ic = findParent("RULES")!!.lastIgnoreCase
                    val chars = tag.lastHashChars
                    r!!.addRule(
                        if (chars != null) ParserRule.createRegexpEOLSpanRule(tag.lastStartPosMatch, chars.toCharArray(), start.toString(), delegate,
                            tag.lastTokenID, tag.lastMatchType, ic)
                        else ParserRule.createRegexpEOLSpanRule(tag.lastHashChar, tag.lastStartPosMatch, start.toString(), delegate, tag.lastTokenID,
                            tag.lastMatchType, ic))
                } catch (e: PatternSyntaxException) {
                    error("regexp", e)
                }
            }
            "MARK_FOLLOWING" -> {
                val start = tag.lastStart
                if (start == null) error("empty-tag", "MARK_FOLLOWING")
                else r!!.addRule(ParserRule.createMarkFollowingRule(tag.lastStartPosMatch, start.toString(), tag.lastTokenID, tag.lastMatchType))
            }
            "MARK_PREVIOUS" -> {
                val start = tag.lastStart
                if (start == null) error("empty-tag", "MARK_PREVIOUS")
                else r!!.addRule(ParserRule.createMarkPreviousRule(tag.lastStartPosMatch, start.toString(), tag.lastTokenID, tag.lastMatchType))
            }
            "END", "BEGIN", "KEYWORDS", "MODE" -> {}
            else -> {
                val id = Token.stringToToken(tag.tagName)
                if (id.toInt() != -1) {
                    val kw = tag.lastKeyword
                    if (kw != null && kw.isNotEmpty()) keywords?.add(kw.toString(), id) else error("empty-keyword", null)
                }
            }
        }
    }

    override fun endDocument() {
        for (set in marker.getRuleSets()) set.resolveImports()
        for (m in reloadModes) {
            m!!.setTokenMarker(null)
            m.loadIfNecessary(context)
        }
    }

    private fun findParent(tagName: String): TagDecl? {
        for (i in stateStack.size - 1 downTo 0) {
            val t = stateStack[i]
            if (t!!.tagName == tagName) return t
        }
        return null
    }

    private inner class TagDecl(@JvmField val tagName: String, attrs: Attributes) {
        var lastStart: StringBuilder? = null
        var lastEnd: StringBuilder? = null
        var lastKeyword: StringBuilder? = null
        var lastSetName: String? = attrs.getValue("SET")
        var lastEscape: String? = attrs.getValue("ESCAPE")
        var lastDelegateSet: ParserRuleSet? = null
        var lastNoWordSep: String = attrs.getValue("NO_WORD_SEP") ?: "_"
        var lastIgnoreCase = attrs.getValue("IGNORE_CASE").let { it == null || it == "TRUE" }
        var lastHighlightDigits = attrs.getValue("HIGHLIGHT_DIGITS") == "TRUE"
        var lastRegexp = attrs.getValue("REGEXP") == "TRUE"
        var lastDigitRE: String? = attrs.getValue("DIGIT_RE")
        var lastHashChar: String? = attrs.getValue("HASH_CHAR")
        var lastHashChars: String? = attrs.getValue("HASH_CHARS")
        var lastTokenID: Byte = 0
        var lastMatchType: Byte = ParserRule.MATCH_TYPE_RULE
        var lastDefaultID: Byte = 0
        var lastAtLineStart = attrs.getValue("AT_LINE_START") == "TRUE"
        var lastAtWhitespaceEnd = attrs.getValue("AT_WHITESPACE_END") == "TRUE"
        var lastAtWordStart = attrs.getValue("AT_WORD_START") == "TRUE"
        var lastNoLineBreak = attrs.getValue("NO_LINE_BREAK") == "TRUE"
        var lastNoWordBreak = attrs.getValue("NO_WORD_BREAK") == "TRUE"
        var lastStartPosMatch = 0
        var lastEndPosMatch = 0
        var lastEndRegexp = false
        var termChar = -1

        init {
            propName = attrs.getValue("NAME")
            propValue = attrs.getValue("VALUE")
            attrs.getValue("TYPE")?.let {
                lastTokenID = Token.stringToToken(it)
                if (lastTokenID.toInt() == -1) error("token-invalid", it)
            }
            if ("TRUE".equals(attrs.getValue("EXCLUDE_MATCH"), ignoreCase = true)) lastMatchType = ParserRule.MATCH_TYPE_CONTEXT
            attrs.getValue("MATCH_TYPE")?.let {
                lastMatchType = when (it) {
                    "CONTEXT" -> ParserRule.MATCH_TYPE_CONTEXT
                    "RULE" -> ParserRule.MATCH_TYPE_RULE
                    else -> Token.stringToToken(it).also { id -> if (id.toInt() == -1) error("token-invalid", it) }
                }
            }
            attrs.getValue("AT_CHAR")?.let {
                termChar = try {
                    it.toInt()
                } catch (e: NumberFormatException) {
                    error("termchar-invalid", it)
                    -1
                }
            }
            attrs.getValue("DELEGATE")?.let { d ->
                val sep = d.indexOf("::")
                val dMode = if (sep != -1) d.substring(0, sep) else modeName
                val dSet = if (sep != -1) d.substring(sep + 2) else d
                val m = if (dMode == modeName) marker else this@XModeHandler.getTokenMarker(dMode)   // własny zestaw: tryb własny jeszcze nie jest w katalogu (SYN2)
                if (m == null) {
                    error(MODE_MISSING, d)
                } else {
                    lastDelegateSet = m.getRuleSet(dSet)
                    if (m === marker && lastDelegateSet == null) {
                        lastDelegateSet = ParserRuleSet(dMode, dSet).also {
                            it.setDefault(Token.INVALID)
                            marker.addRuleSet(it)
                        }
                    } else if (lastDelegateSet == null) {
                        error("delegate-invalid", d)
                    }
                }
            }
            attrs.getValue("DEFAULT")?.let {
                lastDefaultID = Token.stringToToken(it)
                if (lastDefaultID.toInt() == -1) {
                    error("token-invalid", it)
                    lastDefaultID = 0
                }
            }
            if (lastHashChar != null && lastHashChars != null) {
                error("hash-char-and-hash-chars-mutually-exclusive", null)
                lastHashChars = null
            }
        }

        private fun posMatch(lineStart: Boolean, whitespaceEnd: Boolean, wordStart: Boolean) =
            (if (wordStart) ParserRule.AT_WORD_START else 0) or (if (whitespaceEnd) ParserRule.AT_WHITESPACE_END else 0) or
                (if (lineStart) ParserRule.AT_LINE_START else 0)

        /** Text of SEQ/BEGIN/… goes to the rule's start, END to its end, anything else is a keyword. */
        fun setText(ch: CharArray, start: Int, length: Int) {
            when (tagName) {
                "EOL_SPAN", "EOL_SPAN_REGEXP", "MARK_PREVIOUS", "MARK_FOLLOWING", "SEQ", "SEQ_REGEXP", "BEGIN" -> {
                    val target = if (tagName == "BEGIN") stateStack[stateStack.size - 2]!! else this
                    val s = target.lastStart
                    if (s == null) {
                        target.lastStart = StringBuilder().append(ch, start, length)
                        target.lastStartPosMatch = posMatch(target.lastAtLineStart, target.lastAtWhitespaceEnd, target.lastAtWordStart)
                        target.lastAtLineStart = false
                        target.lastAtWordStart = false
                        target.lastAtWhitespaceEnd = false
                    } else {
                        s.append(ch, start, length)
                    }
                }
                "END" -> {
                    val target = stateStack[stateStack.size - 2]!!
                    val e = target.lastEnd
                    if (e == null) {
                        target.lastEnd = StringBuilder().append(ch, start, length)
                        target.lastEndPosMatch = posMatch(lastAtLineStart, lastAtWhitespaceEnd, lastAtWordStart)
                        target.lastEndRegexp = lastRegexp
                        target.lastAtLineStart = false
                        target.lastAtWordStart = false
                        target.lastAtWhitespaceEnd = false
                    } else {
                        e.append(ch, start, length)
                    }
                }
                else -> (lastKeyword ?: StringBuilder().also { lastKeyword = it }).append(ch, start, length)
            }
        }
    }
}

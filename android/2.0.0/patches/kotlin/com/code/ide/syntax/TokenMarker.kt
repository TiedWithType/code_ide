package com.code.ide.syntax

import java.lang.ref.WeakReference
import java.util.Arrays
import java.util.Hashtable
import java.util.WeakHashMap
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Splits one line into tokens using the rule sets of a mode; the returned [LineContext] carries open spans and
 * delegates to the next line. Same algorithm as jEdit 5.5 (TokenMarker.markTokens), on [Segment.charAtAbsolute].
 */
class TokenMarker {
    private val ruleSets = Hashtable<String?, ParserRuleSet>(64)
    private var mainRuleSet: ParserRuleSet? = null

    // state of the line being marked
    private var tokenHandler: TokenHandler? = null
    private var line: Segment? = null
    private var context: LineContext? = null
    private var keywords: KeywordMap? = null
    private val pattern = Segment()
    private var lastOffset = 0
    private var lineLength = 0
    private var pos = 0
    private var whitespaceEnd = 0
    private var seenWhitespaceEnd = false

    fun addRuleSet(rules: ParserRuleSet) {
        ruleSets[rules.getSetName()] = rules
        if ("MAIN" == rules.getSetName()) mainRuleSet = rules
    }

    fun getMainRuleSet(): ParserRuleSet? = mainRuleSet
    fun getRuleSet(name: String?): ParserRuleSet? = ruleSets[name]
    fun getRuleSets(): Array<ParserRuleSet> = ruleSets.values.toTypedArray()

    @Synchronized
    fun markTokens(prev: LineContext?, handler: TokenHandler, seg: Segment): LineContext {
        tokenHandler = handler
        line = seg
        lastOffset = seg.offset
        lineLength = seg.count + seg.offset
        var ctx = LineContext()
        context = ctx
        if (prev == null) {
            ctx.rules = getMainRuleSet()
            ctx.escapeRule = ctx.rules!!.getEscapeRule()
        } else {
            ctx.parent = prev.parent
            ctx.setInRule(prev.inRule)
            ctx.rules = prev.rules
            ctx.spanEndSubst = prev.spanEndSubst
            ctx.spanEndSubstRegex = prev.spanEndSubstRegex
        }
        keywords = ctx.rules!!.getKeywords()
        seenWhitespaceEnd = false
        whitespaceEnd = seg.offset
        val terminateChar = ctx.rules!!.getTerminateChar()
        var terminated = false

        pos = seg.offset
        outer@ while (pos < lineLength) {
            if (terminateChar >= 0 && pos - seg.offset >= terminateChar && !terminated) {
                terminated = true
                context = LineContext(ParserRuleSet.getStandardRuleSet(context!!.rules!!.getDefault()), context)
                keywords = context!!.rules!!.getKeywords()
            }
            val c = context!!
            val escape = c.escapeRule
            if (escape == null || !handleRuleStart(escape)) {
                val parentRule = c.parent?.inRule
                if (parentRule != null && checkDelegateEnd(parentRule)) {
                    seenWhitespaceEnd = true
                } else {
                    val ch = seg.charAtAbsolute(pos)
                    for (rule in context!!.rules!!.getRules(ch)) {
                        if (handleRuleStart(rule)) {
                            seenWhitespaceEnd = true
                            pos++
                            continue@outer
                        }
                    }
                    if (Character.isWhitespace(ch)) {
                        if (!seenWhitespaceEnd) whitespaceEnd = pos + 1
                        context!!.inRule?.let { handleRuleEnd(it) }
                        handleNoWordBreak()
                        markKeyword(false)
                        if (lastOffset != pos) {
                            handler.handleToken(seg, context!!.rules!!.getDefault(), lastOffset - seg.offset, pos - lastOffset, context!!)
                        }
                        handler.handleToken(seg, context!!.rules!!.getDefault(), pos - seg.offset, 1, context!!)
                        lastOffset = pos + 1
                    } else {
                        if (keywords != null || context!!.rules!!.getRuleCount() != 0) {
                            val noWordSep = context!!.rules!!.getNoWordSep()
                            if (!Character.isLetterOrDigit(ch) && noWordSep.indexOf(ch) == -1) {
                                context!!.inRule?.let { handleRuleEnd(it) }
                                handleNoWordBreak()
                                markKeyword(true)
                                handler.handleToken(seg, context!!.rules!!.getDefault(), lastOffset - seg.offset, 1, context!!)
                                lastOffset = pos + 1
                            }
                        }
                        seenWhitespaceEnd = true
                    }
                }
            }
            pos++
        }

        pos = lineLength
        context!!.inRule?.let { handleRuleEnd(it) }
        handleNoWordBreak()
        markKeyword(true)

        while (context!!.parent != null) {
            val rule = context!!.parent!!.inRule
            if ((rule == null || rule.action and ParserRule.NO_LINE_BREAK != ParserRule.NO_LINE_BREAK) && !terminated) break
            context = context!!.parent
            keywords = context!!.rules!!.getKeywords()
            context!!.setInRule(null)
        }

        handler.handleToken(seg, Token.END, pos - seg.offset, 0, context!!)
        ctx = context!!.intern()
        context = ctx
        handler.setLineContext(ctx)
        tokenHandler = null
        line = null
        return ctx
    }

    private fun checkDelegateEnd(rule: ParserRule): Boolean {
        if (rule.end == null && rule.endRegexp == null) return false
        val tmp = context!!
        context = tmp.parent
        keywords = context!!.rules!!.getKeywords()
        val handled = handleRuleEnd(rule)
        context = tmp
        keywords = context!!.rules!!.getKeywords()
        if (!handled) return false
        context!!.inRule?.let { handleRuleEnd(it) }
        markKeyword(true)
        context = context!!.parent!!.copy()
        val c = context!!
        tokenHandler!!.handleToken(line!!, matchToken(c.inRule!!, c.inRule!!), pos - line!!.offset, pattern.count, c)
        keywords = c.rules!!.getKeywords()
        c.setInRule(null)
        lastOffset = pos + pattern.count
        pos += pattern.count - 1
        return true
    }

    private fun handleRuleStart(rule: ParserRule): Boolean {
        val seg = line!!
        val upChars = rule.upHashChars
        if (upChars == null) {
            val up = rule.upHashChar
            if (up != null && pos + up.size < seg.endIndex() && !checkHashString(rule)) return false
        } else if (Arrays.binarySearch(upChars, Character.toUpperCase(seg.charAtAbsolute(pos))) < 0) {
            return false
        }
        if (!offsetMatches(if (rule.action and ParserRule.MARK_PREVIOUS != 0) lastOffset else pos, rule.startPosMatch)) return false

        val matchedChars: Int
        var match: Matcher? = null
        if (rule.action and ParserRule.REGEXP == 0) {
            pattern.array = rule.start
            pattern.offset = 0
            pattern.count = pattern.array!!.size
            matchedChars = pattern.count
            if (!KeywordMap.regionMatches(context!!.rules!!.getIgnoreCase(), seg, pos, pattern.array!!)) return false
        } else {
            val m = rule.startRegexp!!.matcher(SegmentCharSequence(seg, pos - seg.offset, seg.count - (pos - seg.offset)))
            if (!m.lookingAt()) return false
            if (m.start() != 0) throw InternalError("Can't happen")
            matchedChars = if (m.end() == 0) 1 else m.end()
            match = m
        }

        if (rule.action and ParserRule.IS_ESCAPE == ParserRule.IS_ESCAPE) {
            pos += pattern.count
        } else {
            context!!.inRule?.let { handleRuleEnd(it) }
            markKeyword(rule.action and ParserRule.MARK_PREVIOUS != ParserRule.MARK_PREVIOUS)
            val c = context!!
            when (rule.action and ParserRule.MAJOR_ACTIONS) {
                ParserRule.SEQ -> {
                    c.spanEndSubst = null
                    c.spanEndSubstRegex = null
                    if (rule.action and ParserRule.REGEXP != 0) handleTokenWithSpaces(tokenHandler!!, rule.token, pos - seg.offset, matchedChars, c)
                    else tokenHandler!!.handleToken(seg, rule.token, pos - seg.offset, matchedChars, c)
                    if (rule.delegate != null) {
                        context = LineContext(rule.delegate!!, c.parent)
                        keywords = context!!.rules!!.getKeywords()
                    }
                }
                ParserRule.SPAN, ParserRule.EOL_SPAN -> {
                    c.setInRule(rule)
                    val id = matchToken(rule, c.inRule!!)
                    if (rule.action and ParserRule.REGEXP != 0) handleTokenWithSpaces(tokenHandler!!, id, pos - seg.offset, matchedChars, c)
                    else tokenHandler!!.handleToken(seg, id, pos - seg.offset, matchedChars, c)
                    var subst: CharArray? = null
                    var substRegex: Pattern? = null
                    if (match != null && match.groupCount() > 0) {
                        if (rule.end != null) subst = substitute(match, rule.end, false)
                        else if (rule.endRegexp != null) substRegex = Pattern.compile(String(substitute(match, rule.endRegexp.pattern().toCharArray(), true)))
                    }
                    c.spanEndSubst = subst
                    c.spanEndSubstRegex = substRegex
                    context = LineContext(rule.delegate!!, c)
                    keywords = context!!.rules!!.getKeywords()
                }
                ParserRule.MARK_PREVIOUS -> {
                    c.spanEndSubst = null
                    c.spanEndSubstRegex = null
                    if (pos != lastOffset) tokenHandler!!.handleToken(seg, rule.token, lastOffset - seg.offset, pos - lastOffset, c)
                    tokenHandler!!.handleToken(seg, matchToken(rule, rule), pos - seg.offset, pattern.count, c)
                }
                ParserRule.MARK_FOLLOWING -> {
                    tokenHandler!!.handleToken(seg, matchToken(rule, rule), pos - seg.offset, pattern.count, c)
                    c.spanEndSubst = null
                    c.spanEndSubstRegex = null
                    c.setInRule(rule)
                }
                else -> throw InternalError("Unhandled major action")
            }
            pos += matchedChars - 1
            lastOffset = pos + 1
        }
        return true
    }

    private fun handleRuleEnd(rule: ParserRule): Boolean {
        val seg = line!!
        if (!offsetMatches(if (rule.action and ParserRule.MARK_PREVIOUS != 0) lastOffset else pos, rule.endPosMatch)) return false
        if (rule.action and ParserRule.MARK_FOLLOWING == 0) {
            val c = context!!
            if (rule.action and ParserRule.END_REGEXP == 0) {
                pattern.array = c.spanEndSubst ?: rule.end
                pattern.offset = 0
                pattern.count = pattern.array!!.size
                if (!KeywordMap.regionMatches(c.rules!!.getIgnoreCase(), seg, pos, pattern.array!!)) return false
            } else {
                val m = (c.spanEndSubstRegex ?: rule.endRegexp!!).matcher(SegmentCharSequence(seg, pos - seg.offset, seg.count - (pos - seg.offset)))
                if (!m.lookingAt()) return false
                pattern.count = m.end()
            }
        }
        val c = context!!
        val inRule = c.inRule!!
        if (inRule.action and ParserRule.MARK_FOLLOWING != 0) {
            if (pos != lastOffset) tokenHandler!!.handleToken(seg, inRule.token, lastOffset - seg.offset, pos - lastOffset, c)
            lastOffset = pos
            c.setInRule(null)
        }
        return true
    }

    private fun handleNoWordBreak() {
        val parent = context!!.parent ?: return
        val rule = parent.inRule
        if (rule != null && rule.action and ParserRule.NO_WORD_BREAK != 0) {
            val seg = line!!
            if (pos != lastOffset) tokenHandler!!.handleToken(seg, rule.token, lastOffset - seg.offset, pos - lastOffset, context!!)
            lastOffset = pos
            context = parent
            keywords = parent.rules!!.getKeywords()
            parent.setInRule(null)
        }
    }

    private fun handleTokenWithSpaces(handler: TokenHandler, id: Byte, start: Int, len: Int, ctx: LineContext) {
        val seg = line!!
        val end = start + len
        var last = start
        for (i in start until end) {
            if (Character.isWhitespace(seg.charAtAbsolute(seg.offset + i))) {
                if (last != i) handler.handleToken(seg, id, last, i - last, ctx)
                handler.handleToken(seg, id, i, 1, ctx)
                last = i + 1
            }
        }
        if (last != end) handler.handleToken(seg, id, last, end - last, ctx)
    }

    private fun markKeyword(addRemaining: Boolean) {
        val len = pos - lastOffset
        if (len == 0) return
        val seg = line!!
        val c = context!!
        if (c.rules!!.getHighlightDigits()) {
            var digit = false
            var mixed = false
            for (i in lastOffset until pos) {
                if (Character.isDigit(seg.charAtAbsolute(i))) digit = true else mixed = true
            }
            if (mixed) {
                val digitRE = c.rules!!.getDigitRegexp()
                if (digit) {
                    if (digitRE == null) {
                        digit = false
                    } else {
                        val oldCount = seg.count
                        val oldOffset = seg.offset
                        seg.offset = lastOffset
                        seg.count = len
                        digit = digitRE.matcher(SegmentCharSequence(seg)).matches()
                        seg.offset = oldOffset
                        seg.count = oldCount
                    }
                }
            }
            if (digit) {
                tokenHandler!!.handleToken(seg, Token.DIGIT, lastOffset - seg.offset, len, c)
                lastOffset = pos
                return
            }
        }
        val kw = keywords
        if (kw != null) {
            val id = kw.lookup(seg, lastOffset, len)
            if (id != Token.NULL) {
                tokenHandler!!.handleToken(seg, id, lastOffset - seg.offset, len, c)
                lastOffset = pos
                return
            }
        }
        if (addRemaining) {
            tokenHandler!!.handleToken(seg, c.rules!!.getDefault(), lastOffset - seg.offset, len, c)
            lastOffset = pos
        }
    }

    private fun matchToken(rule: ParserRule, base: ParserRule): Byte = when (rule.matchType) {
        ParserRule.MATCH_TYPE_RULE -> base.token
        ParserRule.MATCH_TYPE_CONTEXT -> context!!.rules!!.getDefault()
        else -> rule.matchType
    }

    private fun checkHashString(rule: ParserRule): Boolean {
        val up = rule.upHashChar!!
        for (i in up.indices) if (Character.toUpperCase(line!!.charAtAbsolute(pos + i)) != up[i]) return false
        return true
    }

    private fun offsetMatches(offset: Int, posMatch: Int): Boolean = when {
        posMatch and ParserRule.AT_LINE_START == ParserRule.AT_LINE_START -> offset == line!!.offset
        posMatch and ParserRule.AT_WHITESPACE_END == ParserRule.AT_WHITESPACE_END -> offset == whitespaceEnd
        posMatch and ParserRule.AT_WORD_START == ParserRule.AT_WORD_START -> offset == lastOffset
        else -> true
    }

    /** State at the end of a line: current rule set, open span, delegate parents, substituted span end. */
    class LineContext() {
        @JvmField var parent: LineContext? = null
        @JvmField var inRule: ParserRule? = null
        @JvmField var rules: ParserRuleSet? = null
        @JvmField var escapeRule: ParserRule? = null
        @JvmField var spanEndSubst: CharArray? = null
        @JvmField var spanEndSubstRegex: Pattern? = null

        constructor(rs: ParserRuleSet, parent: LineContext?) : this() {
            rules = rs
            this.parent = parent?.copy()
            escapeRule = if (rs.getModeName() != null) rs.getEscapeRule() else parent!!.escapeRule
        }

        fun copy(): LineContext {
            val lc = LineContext()
            lc.inRule = inRule
            lc.rules = rules
            lc.parent = parent?.copy()
            lc.spanEndSubst = spanEndSubst
            lc.spanEndSubstRegex = spanEndSubstRegex
            lc.escapeRule = escapeRule
            return lc
        }

        fun setInRule(rule: ParserRule?) {
            inRule = rule
            escapeRule = when {
                rule?.escapeRule != null -> rule.escapeRule
                rules?.getModeName() != null -> rules!!.getEscapeRule()
                parent != null -> parent!!.escapeRule
                else -> null
            }
        }

        override fun equals(other: Any?): Boolean =
            other is LineContext && other.inRule === inRule && other.rules === rules && parent == other.parent &&
                Arrays.equals(spanEndSubst, other.spanEndSubst) && spanEndSubstRegex == other.spanEndSubstRegex

        override fun hashCode(): Int =
            (parent?.hashCode() ?: 0) + (inRule?.hashCode() ?: 0) + (rules?.hashCode() ?: 0) +
                (spanEndSubst?.hashCode() ?: 0) + (spanEndSubstRegex?.hashCode() ?: 0)

        /** Shared instance for equal contexts (lines compare contexts by identity to stop re-highlighting). */
        fun intern(): LineContext = synchronized(INTERN) {
            INTERN[this]?.get()?.let { return it }
            INTERN[this] = WeakReference(this)
            this
        }

        companion object {
            private val INTERN = WeakHashMap<LineContext, WeakReference<LineContext>>()
        }
    }

    companion object {
        /** "$n" → group n (regex-escaped when [escape]); "~n" → complementary bracket of a one-char group n. */
        private fun substitute(m: Matcher, text: CharArray, escape: Boolean): CharArray {
            val b = StringBuilder()
            var i = 0
            while (i < text.size) {
                val c = text[i]
                if ((c != '$' && c != '~') || i == text.size - 1 || !Character.isDigit(text[i + 1])) {
                    b.append(c)
                } else {
                    val group = m.group(text[i + 1] - '0') ?: ""   // grupa, która nie wzięła udziału w dopasowaniu = pusty tekst (bez NPE)
                    if (c == '$') {
                        b.append(if (escape) "\\Q" + group.replace("\\E", "\\\\E") + "\\E" else group)
                    } else if (group.length == 1) {
                        val br = complementaryBracket(group[0])
                        b.append(if (br == 0.toChar()) group[0] else br)
                    } else {
                        b.append(c)
                    }
                    i++
                }
                i++
            }
            return b.toString().toCharArray()
        }

        private fun complementaryBracket(c: Char): Char = when (c) {
            '(' -> ')'; ')' -> '('; '<' -> '>'; '>' -> '<'; '[' -> ']'; ']' -> '['; '{' -> '}'; '}' -> '{'
            else -> 0.toChar()
        }
    }
}

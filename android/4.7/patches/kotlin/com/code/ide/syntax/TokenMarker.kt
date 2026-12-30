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
    internal val regex = LineRegex()
    /** Własny tryb (import użytkownika): budżet czasu regexów na każdej linii, nie tylko dłuższej niż okno. */
    @JvmField var budgetAll = false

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
        regex.reset(seg, budgetAll)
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
        regex.release()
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
            val m = regex.lookingAt(rule.startRegexp!!, pos - seg.offset) ?: return false
            if (m.start() != m.regionStart()) throw InternalError("Can't happen")
            val n = m.end() - m.regionStart()
            matchedChars = if (n == 0) 1 else n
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
                val m = regex.lookingAt(c.spanEndSubstRegex ?: rule.endRegexp!!, pos - seg.offset) ?: return false
                pattern.count = m.end() - m.regionStart()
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

/**
 * PERF1: regex rules of one line. On Android every new Matcher (and every reset/region) turns its input into a String
 * and copies it into ICU, so a fresh matcher over "the rest of the line" at each position cost O(n²) on long lines
 * (20k chars: 1–4.7 s). Now one String per line (≤ [CHUNK] chars from the position on long lines) with one matcher per
 * pattern, moved with region(): with the default opaque, anchoring bounds this matches exactly like the old
 * subsequence (^, $, \b, lookbehind see only [pos, end)). If the engine reached the end of a window shorter than the
 * line (hitEnd), the match is repeated on the whole line, so the result does not depend on the window.
 * Lines longer than the window also get a time budget ([BUDGET_MS]): some modes have regexes that scan to the end of the
 * line from every position (O(n²) even on the JVM, e.g. coffeescript, less/scss, yaml); after the budget the rest of the
 * line is marked without regex rules instead of freezing the UI thread. Shorter lines are marked exactly as before.
 */
internal class LineRegex {
    private var seg: Segment? = null
    private var base = 0
    private var len = 0
    private var full: String? = null
    private var chunk: String? = null
    private var chunkStart = 0
    private val fullMatchers = HashMap<Pattern, Matcher>()
    private val chunkMatchers = HashMap<Pattern, Matcher>()
    /** Chars copied into Strings for regex input (host tests). */
    @JvmField var copied = 0L
    /** Retries on the whole line after hitEnd in a window (host tests). */
    @JvmField var retries = 0
    /** Chars the old code turned into Strings (rest of the line per attempt; host tests). */
    @JvmField var naive = 0L
    /** Regex attempts skipped after the budget ran out (host tests). */
    @JvmField var skipped = 0
    private var deadline = 0L

    fun reset(s: Segment, always: Boolean = false) {
        release(); seg = s; base = s.offset; len = s.count
        // własny tryb (always): budżet tylko dla dłuższych linii i z zapasem – krótka linia nie traci kolorów przez pauzę GC/zimny start
        deadline = if (len > CHUNK) System.nanoTime() + BUDGET_MS * 1_000_000L
            else if (always && len > CUSTOM_MIN) System.nanoTime() + CUSTOM_BUDGET_MS * 1_000_000L else 0L
    }

    fun release() {
        seg = null; full = null; chunk = null; fullMatchers.clear(); chunkMatchers.clear()
    }

    private fun text(from: Int, to: Int): String {
        val s = seg!!
        val b = StringBuilder(to - from)
        for (i in from until to) b.append(s.charAtAbsolute(base + i))
        copied += to - from
        return b.toString()
    }

    /** Pattern.lookingAt at [rel] (from the line start); match coordinates are relative to [Matcher.regionStart]. */
    fun lookingAt(p: Pattern, rel: Int): Matcher? {
        naive += len - rel
        if (deadline != 0L && System.nanoTime() > deadline) { skipped++; return null }
        if (len - rel > CHUNK) {
            var c = chunk
            if (c == null || rel < chunkStart || rel + WINDOW > chunkStart + c.length) {
                c = text(rel, rel + CHUNK); chunk = c; chunkStart = rel; chunkMatchers.clear()
            }
            val m = chunkMatchers.getOrPut(p) { p.matcher(c) }
            m.region(rel - chunkStart, c.length)
            val found = m.lookingAt()
            if (!m.hitEnd()) return if (found) m else null
            retries++
        }
        val f = full ?: text(0, len).also { full = it }
        val m = fullMatchers.getOrPut(p) { p.matcher(f) }
        m.region(rel, len)
        return if (m.lookingAt()) m else null
    }

    companion object {
        /** Window length on long lines; a match starting at a position sees at least [WINDOW] chars ahead (var: host tests). */
        @JvmField internal var CHUNK = 2048
        @JvmField internal var WINDOW = 1024
        @JvmField internal var BUDGET_MS = 100L
        private const val CUSTOM_MIN = 200
        private const val CUSTOM_BUDGET_MS = 300L
    }
}

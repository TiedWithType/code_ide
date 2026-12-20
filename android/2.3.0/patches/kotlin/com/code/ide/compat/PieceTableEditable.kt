package com.code.ide.compat

import android.text.Editable
import android.text.GetChars
import android.text.InputFilter
import android.text.NoCopySpan
import android.text.Selection
import android.text.SpanWatcher
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import java.lang.reflect.Array as JArray
import java.util.IdentityHashMap

/**
 * Editable text buffer: a fork of AOSP `SpannableStringBuilder` whose characters live in a [PieceTable]
 * instead of a char gap array. The span interval tree still uses a virtual gap (`mGapStart`/`mGapLength`)
 * for span offsets, exactly like the AOSP implementation.
 */
open class PieceTableEditable : CharSequence, GetChars, Spannable, Editable, Appendable {

    private val mPT: PieceTable
    private var mFilters: Array<InputFilter> = NO_FILTERS
    private var mCap: Int = 0
    private var mGapStart: Int = 0
    private var mGapLength: Int = 0
    private var mIndexOfSpan: IdentityHashMap<Any?, Int>? = null
    private var mLowWaterMark: Int = 0
    private var mSpanCount: Int = 0
    private var mSpanEnds: IntArray = IntArray(0)
    private var mSpanFlags: IntArray = IntArray(0)
    private var mSpanInsertCount: Int = 0
    private var mSpanMax: IntArray = IntArray(0)
    private var mSpanOrder: IntArray = IntArray(0)
    private var mSpanStarts: IntArray = IntArray(0)
    private var mSpans: Array<Any?> = arrayOfNulls<Any>(0)
    private var mTextWatcherDepth: Int = 0

    constructor() : this("")

    constructor(text: CharSequence) : this(text, 0, text.length)

    constructor(text: CharSequence, start: Int, end: Int) {
        var srcLen = end - start
        if (srcLen < 0) throw StringIndexOutOfBoundsException()
        mPT = PieceTable()
        val whole = start == 0 && end == text.length
        // BUF3: niezmienny tekst w kawałkach (Document.getTextSequence) przejmowany bez kopii
        val s: CharSequence =
            if (whole && (text is String || text is ChunkedCharSequence)) text
            else if (Chars.blockCopy(text)) sub(text, start, end)
            else TextUtils.substring(text, start, end)
        mPT.set(s)
        mCap = Grow.growSize(srcLen)
        mGapStart = srcLen
        mGapLength = mCap - srcLen
        mSpanCount = 0
        mSpanInsertCount = 0
        mSpans = arrayOfNulls<Any>(0)
        mSpanStarts = IntArray(0)
        mSpanEnds = IntArray(0)
        mSpanFlags = IntArray(0)
        mSpanMax = IntArray(0)
        mSpanOrder = IntArray(0)
        if (text is Spanned) {
            val sp: Spanned = text
            val spans = sp.getSpans(start, end, Any::class.java)
            for (i in spans.indices) {
                if (spans[i] is NoCopySpan) continue
                var st = sp.getSpanStart(spans[i]) - start
                var en = sp.getSpanEnd(spans[i]) - start
                val fl = sp.getSpanFlags(spans[i])
                if (st < 0) st = 0
                if (st > end - start) st = end - start
                if (en < 0) en = 0
                if (en > end - start) en = end - start
                setSpan(false, spans[i], st, en, fl, false)
            }
            restoreInvariants()
        }
    }

    // ---- interval tree ----

    private fun calcMax(i: Int): Int {
        var max = 0
        if ((i and 1) != 0) max = calcMax(leftChild(i))
        if (i < mSpanCount) {
            max = Math.max(max, mSpanEnds[i])
            if ((i and 1) != 0) max = Math.max(max, calcMax(rightChild(i)))
        }
        mSpanMax[i] = max
        return max
    }

    private fun treeRoot(): Int = Integer.highestOneBit(mSpanCount) - 1

    private fun resolveGap(i: Int): Int = if (i > mGapStart) i - mGapLength else i

    private fun invalidateIndex(i: Int) {
        mLowWaterMark = Math.min(i, mLowWaterMark)
    }

    private fun restoreInvariants() {
        if (mSpanCount == 0) return
        for (i in 1 until mSpanCount) {
            if (mSpanStarts[i] < mSpanStarts[i - 1]) {
                val span = mSpans[i]
                val start = mSpanStarts[i]
                val end = mSpanEnds[i]
                val flags = mSpanFlags[i]
                val insertionOrder = mSpanOrder[i]
                var j = i
                do {
                    mSpans[j] = mSpans[j - 1]
                    mSpanStarts[j] = mSpanStarts[j - 1]
                    mSpanEnds[j] = mSpanEnds[j - 1]
                    mSpanFlags[j] = mSpanFlags[j - 1]
                    mSpanOrder[j] = mSpanOrder[j - 1]
                    j--
                } while (j > 0 && start < mSpanStarts[j - 1])
                mSpans[j] = span
                mSpanStarts[j] = start
                mSpanEnds[j] = end
                mSpanFlags[j] = flags
                mSpanOrder[j] = insertionOrder
                invalidateIndex(j)
            }
        }
        calcMax(treeRoot())
        if (mIndexOfSpan == null) mIndexOfSpan = IdentityHashMap()
        val map = mIndexOfSpan!!
        for (i in mLowWaterMark until mSpanCount) {
            val existing = map[mSpans[i]]
            if (existing == null || existing != i) map[mSpans[i]] = i
        }
        mLowWaterMark = Int.MAX_VALUE
    }

    // ---- gap handling ----

    private fun resizeFor(size: Int) {
        val oldLength = mCap
        if (size + 1 <= oldLength) return
        val newLength = Grow.growSize(size)
        val delta = newLength - oldLength
        mCap = newLength
        mGapLength += delta
        if (mGapLength < 1) Exception("mGapLength < 1").printStackTrace()
        if (mSpanCount != 0) {
            for (i in 0 until mSpanCount) {
                if (mSpanStarts[i] > mGapStart) mSpanStarts[i] += delta
                if (mSpanEnds[i] > mGapStart) mSpanEnds[i] += delta
            }
            calcMax(treeRoot())
        }
    }

    private fun moveGapTo(where: Int) {
        if (where == mGapStart) return
        val atEnd = where == length
        if (mSpanCount != 0) {
            for (i in 0 until mSpanCount) {
                var start = mSpanStarts[i]
                var end = mSpanEnds[i]
                if (start > mGapStart) start -= mGapLength
                if (start > where) {
                    start += mGapLength
                } else if (start == where) {
                    val flag = (mSpanFlags[i] and START_MASK) shr START_SHIFT
                    if (flag == POINT || (atEnd && flag == PARAGRAPH)) start += mGapLength
                }
                if (end > mGapStart) end -= mGapLength
                if (end > where) {
                    end += mGapLength
                } else if (end == where) {
                    val flag = mSpanFlags[i] and END_MASK
                    if (flag == POINT || (atEnd && flag == PARAGRAPH)) end += mGapLength
                }
                mSpanStarts[i] = start
                mSpanEnds[i] = end
            }
            calcMax(treeRoot())
        }
        mGapStart = where
    }

    // ---- text change ----

    private fun change(start: Int, end: Int, cs: CharSequence, csStart: Int, csEnd: Int) {
        val replacedLength = end - start
        val replacementLength = csEnd - csStart
        val nbNewChars = replacementLength - replacedLength

        var changed = false
        for (i in mSpanCount - 1 downTo 0) {
            var spanStart = mSpanStarts[i]
            if (spanStart > mGapStart) spanStart -= mGapLength
            var spanEnd = mSpanEnds[i]
            if (spanEnd > mGapStart) spanEnd -= mGapLength

            if ((mSpanFlags[i] and SPAN_PARAGRAPH) == SPAN_PARAGRAPH) {
                val ost = spanStart
                val oen = spanEnd
                val clen = length
                if (spanStart > start && spanStart <= end) {
                    spanStart = end
                    while (spanStart < clen) {
                        if (spanStart > end && get(spanStart - 1) == '\n') break
                        spanStart++
                    }
                }
                if (spanEnd > start && spanEnd <= end) {
                    spanEnd = end
                    while (spanEnd < clen) {
                        if (spanEnd > end && get(spanEnd - 1) == '\n') break
                        spanEnd++
                    }
                }
                if (spanStart != ost || spanEnd != oen) {
                    setSpan(false, mSpans[i], spanStart, spanEnd, mSpanFlags[i], true)
                    changed = true
                }
            }

            var flags = 0
            if (spanStart == start) flags = flags or SPAN_START_AT_START
            else if (spanStart == end + nbNewChars) flags = flags or SPAN_START_AT_END
            if (spanEnd == start) flags = flags or SPAN_END_AT_START
            else if (spanEnd == end + nbNewChars) flags = flags or SPAN_END_AT_END
            mSpanFlags[i] = mSpanFlags[i] or flags
        }
        if (changed) restoreInvariants()

        moveGapTo(end)
        if (nbNewChars >= mGapLength) resizeFor(mCap + nbNewChars - mGapLength)

        val textIsRemoved = replacementLength == 0
        if (replacedLength > 0) {
            while (mSpanCount > 0 && removeSpansForChange(start, end, textIsRemoved, treeRoot())) {
                // restart from the root after each removal
            }
        }

        mGapStart += nbNewChars
        mGapLength -= nbNewChars
        if (mGapLength < 1) Exception("mGapLength < 1").printStackTrace()

        mPT.replace(start, replacedLength, cs, csStart, csEnd)

        if (replacedLength > 0) {
            val atEnd = mGapStart + mGapLength == mCap
            for (i in 0 until mSpanCount) {
                val startFlag = (mSpanFlags[i] and START_MASK) shr START_SHIFT
                mSpanStarts[i] = updatedIntervalBound(mSpanStarts[i], start, nbNewChars, startFlag, atEnd, textIsRemoved)
                val endFlag = mSpanFlags[i] and END_MASK
                mSpanEnds[i] = updatedIntervalBound(mSpanEnds[i], start, nbNewChars, endFlag, atEnd, textIsRemoved)
            }
            restoreInvariants()
        }

        if (cs is Spanned) {
            val sp: Spanned = cs
            val spans = sp.getSpans(csStart, csEnd, Any::class.java)
            for (i in spans.indices) {
                var st = sp.getSpanStart(spans[i])
                var en = sp.getSpanEnd(spans[i])
                if (st < csStart) st = csStart
                if (en > csEnd) en = csEnd
                if (getSpanStart(spans[i]) < 0) {
                    val copySpanStart = st - csStart + start
                    val copySpanEnd = en - csStart + start
                    val copySpanFlags = sp.getSpanFlags(spans[i]) or SPAN_ADDED
                    setSpan(false, spans[i], copySpanStart, copySpanEnd, copySpanFlags, false)
                }
            }
            restoreInvariants()
        }
    }

    private fun updatedIntervalBound(
        offset: Int, start: Int, nbNewChars: Int, flag: Int, atEnd: Boolean, textIsRemoved: Boolean
    ): Int {
        if (offset >= start && offset < mGapStart + mGapLength) {
            if (flag == POINT) {
                if (textIsRemoved || offset > start) return mGapStart + mGapLength
            } else if (flag == PARAGRAPH) {
                if (atEnd) return mGapStart + mGapLength
            } else { // MARK
                return if (textIsRemoved || offset < mGapStart - nbNewChars) start else mGapStart
            }
        }
        return offset
    }

    private fun removeSpansForChange(start: Int, end: Int, textIsRemoved: Boolean, i: Int): Boolean {
        if ((i and 1) != 0) {
            if (resolveGap(mSpanMax[i]) >= start && removeSpansForChange(start, end, textIsRemoved, leftChild(i))) {
                return true
            }
        }
        if (i >= mSpanCount) return false
        if ((mSpanFlags[i] and Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) == Spanned.SPAN_EXCLUSIVE_EXCLUSIVE &&
            mSpanStarts[i] >= start && mSpanStarts[i] < mGapStart + mGapLength &&
            mSpanEnds[i] >= start && mSpanEnds[i] < mGapStart + mGapLength &&
            (textIsRemoved || mSpanStarts[i] > start || mSpanEnds[i] < mGapStart)
        ) {
            mIndexOfSpan!!.remove(mSpans[i])
            removeSpanAt(i, 0)
            return true
        }
        return resolveGap(mSpanStarts[i]) <= end && (i and 1) != 0 &&
            removeSpansForChange(start, end, textIsRemoved, rightChild(i))
    }

    private fun removeSpanAt(i: Int, flags: Int) {
        val what = mSpans[i]
        val ostart = resolveGap(mSpanStarts[i])
        val oend = resolveGap(mSpanEnds[i])
        val count = mSpanCount - (i + 1)
        System.arraycopy(mSpans, i + 1, mSpans, i, count)
        System.arraycopy(mSpanStarts, i + 1, mSpanStarts, i, count)
        System.arraycopy(mSpanEnds, i + 1, mSpanEnds, i, count)
        System.arraycopy(mSpanFlags, i + 1, mSpanFlags, i, count)
        System.arraycopy(mSpanOrder, i + 1, mSpanOrder, i, count)
        mSpanCount--
        invalidateIndex(i)
        mSpans[mSpanCount] = null
        restoreInvariants()
        if ((flags and Spanned.SPAN_INTERMEDIATE) == 0) sendSpanRemoved(what, ostart, oend)
    }

    // ---- validation ----

    private fun checkRange(operation: String, start: Int, end: Int) {
        if (end < start) {
            throw IndexOutOfBoundsException(operation + " " + region(start, end) + " has end before start")
        }
        val len = length
        if (start > len || end > len) {
            throw IndexOutOfBoundsException(operation + " " + region(start, end) + " ends beyond length " + len)
        }
        if (start < 0 || end < 0) {
            throw IndexOutOfBoundsException(operation + " " + region(start, end) + " starts before 0")
        }
    }

    private fun isInvalidParagraph(index: Int, flag: Int): Boolean =
        flag == PARAGRAPH && index != 0 && index != length && get(index - 1) != '\n'

    // ---- span queries ----

    private fun countSpans(queryStart: Int, queryEnd: Int, kind: Class<*>, i: Int): Int {
        var count = 0
        if ((i and 1) != 0) {
            val left = leftChild(i)
            val spanMax = resolveGap(mSpanMax[left])
            if (spanMax >= queryStart) count = countSpans(queryStart, queryEnd, kind, left)
        }
        if (i >= mSpanCount) return count
        val spanStart = resolveGap(mSpanStarts[i])
        if (spanStart <= queryEnd) {
            val spanEnd = resolveGap(mSpanEnds[i])
            if (spanEnd >= queryStart &&
                (spanStart == spanEnd || queryStart == queryEnd || (spanStart != queryEnd && spanEnd != queryStart)) &&
                (Any::class.java == kind || kind.isInstance(mSpans[i]))
            ) {
                count++
            }
            if ((i and 1) != 0) count += countSpans(queryStart, queryEnd, kind, rightChild(i))
        }
        return count
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> getSpansRec(
        queryStart: Int, queryEnd: Int, kind: Class<T>, i: Int, ret: Array<T>,
        priority: IntArray, insertionOrder: IntArray, count0: Int, sort: Boolean
    ): Int {
        var count = count0
        if ((i and 1) != 0) {
            val left = leftChild(i)
            val spanMax = resolveGap(mSpanMax[left])
            if (spanMax >= queryStart) {
                count = getSpansRec(queryStart, queryEnd, kind, left, ret, priority, insertionOrder, count, sort)
            }
        }
        if (i >= mSpanCount) return count
        val spanStart = resolveGap(mSpanStarts[i])
        if (spanStart <= queryEnd) {
            val spanEnd = resolveGap(mSpanEnds[i])
            if (spanEnd >= queryStart &&
                (spanStart == spanEnd || queryStart == queryEnd || (spanStart != queryEnd && spanEnd != queryStart)) &&
                (Any::class.java == kind || kind.isInstance(mSpans[i]))
            ) {
                val spanPriority = mSpanFlags[i] and Spanned.SPAN_PRIORITY
                var target = count
                if (sort) {
                    priority[target] = spanPriority
                    insertionOrder[target] = mSpanOrder[i]
                } else if (spanPriority != 0) {
                    // insertion sort for elements with priority
                    var j = 0
                    while (j < count) {
                        val p = getSpanFlags(ret[j]) and Spanned.SPAN_PRIORITY
                        if (spanPriority > p) break
                        j++
                    }
                    System.arraycopy(ret, j, ret, j + 1, count - j)
                    target = j
                }
                ret[target] = mSpans[i] as T
                count++
            }
            if (count < ret.size && (i and 1) != 0) {
                count = getSpansRec(queryStart, queryEnd, kind, rightChild(i), ret, priority, insertionOrder, count, sort)
            }
        }
        return count
    }

    private fun nextSpanTransitionRec(start: Int, limit0: Int, kind: Class<*>, i: Int): Int {
        var limit = limit0
        if ((i and 1) != 0) {
            val left = leftChild(i)
            if (resolveGap(mSpanMax[left]) > start) limit = nextSpanTransitionRec(start, limit, kind, left)
        }
        if (i < mSpanCount) {
            val st = resolveGap(mSpanStarts[i])
            val en = resolveGap(mSpanEnds[i])
            if (st > start && st < limit && kind.isInstance(mSpans[i])) limit = st
            if (en > start && en < limit && kind.isInstance(mSpans[i])) limit = en
            if (st < limit && (i and 1) != 0) limit = nextSpanTransitionRec(start, limit, kind, rightChild(i))
        }
        return limit
    }

    // ---- sorting of query results ----

    private fun compareSpans(i: Int, j: Int, priority: IntArray, insertionOrder: IntArray): Int {
        val p1 = priority[i]
        val p2 = priority[j]
        if (p1 != p2) return Integer.compare(p2, p1)
        return Integer.compare(insertionOrder[i], insertionOrder[j])
    }

    private fun <T> siftDown(index0: Int, array: Array<T>, size: Int, priority: IntArray, insertionOrder: IntArray) {
        var index = index0
        var left = index * 2 + 1
        while (left < size) {
            if (left < size - 1 && compareSpans(left, left + 1, priority, insertionOrder) < 0) left++
            if (compareSpans(index, left, priority, insertionOrder) >= 0) break
            val tmpSpan = array[index]
            array[index] = array[left]
            array[left] = tmpSpan
            var tmp = priority[index]
            priority[index] = priority[left]
            priority[left] = tmp
            tmp = insertionOrder[index]
            insertionOrder[index] = insertionOrder[left]
            insertionOrder[left] = tmp
            index = left
            left = index * 2 + 1
        }
    }

    private fun <T> sort(array: Array<T>, priority: IntArray, insertionOrder: IntArray) {
        var size = array.size
        for (i in size / 2 - 1 downTo 0) siftDown(i, array, size, priority, insertionOrder)
        for (i in size - 1 downTo 1) {
            val tmpSpan = array[0]
            array[0] = array[i]
            array[i] = tmpSpan
            var tmp = priority[0]
            priority[0] = priority[i]
            priority[i] = tmp
            tmp = insertionOrder[0]
            insertionOrder[0] = insertionOrder[i]
            insertionOrder[i] = tmp
            siftDown(0, array, i, priority, insertionOrder)
        }
    }

    // ---- watchers ----

    private fun sendBeforeTextChanged(watchers: Array<TextWatcher>, start: Int, before: Int, after: Int) {
        val n = watchers.size
        mTextWatcherDepth++
        for (i in 0 until n) watchers[i].beforeTextChanged(this, start, before, after)
        mTextWatcherDepth--
    }

    private fun sendTextChanged(watchers: Array<TextWatcher>, start: Int, before: Int, after: Int) {
        val n = watchers.size
        mTextWatcherDepth++
        for (i in 0 until n) watchers[i].onTextChanged(this, start, before, after)
        mTextWatcherDepth--
    }

    private fun sendAfterTextChanged(watchers: Array<TextWatcher>) {
        val n = watchers.size
        mTextWatcherDepth++
        for (i in 0 until n) watchers[i].afterTextChanged(this)
        mTextWatcherDepth--
    }

    private fun sendSpanAdded(what: Any?, start: Int, end: Int) {
        val recip = getSpans(start, end, SpanWatcher::class.java)
        for (i in recip.indices) recip[i].onSpanAdded(this, what, start, end)
    }

    private fun sendSpanRemoved(what: Any?, start: Int, end: Int) {
        val recip = getSpans(start, end, SpanWatcher::class.java)
        for (i in recip.indices) recip[i].onSpanRemoved(this, what, start, end)
    }

    private fun sendSpanChanged(what: Any?, oldStart: Int, oldEnd: Int, start: Int, end: Int) {
        val recip = getSpans(
            Math.min(oldStart, start), Math.min(Math.max(oldEnd, end), length), SpanWatcher::class.java
        )
        for (i in recip.indices) recip[i].onSpanChanged(this, what, oldStart, oldEnd, start, end)
    }

    private fun sendToSpanWatchers(replaceStart: Int, replaceEnd: Int, nbNewChars: Int) {
        for (i in 0 until mSpanCount) {
            val spanFlags = mSpanFlags[i]
            // This loop handles only modified (not added) spans.
            if ((spanFlags and SPAN_ADDED) != 0) continue
            var spanStart = mSpanStarts[i]
            var spanEnd = mSpanEnds[i]
            if (spanStart > mGapStart) spanStart -= mGapLength
            if (spanEnd > mGapStart) spanEnd -= mGapLength

            val newReplaceEnd = replaceEnd + nbNewChars
            var spanChanged = false

            var previousSpanStart = spanStart
            if (spanStart > newReplaceEnd) {
                if (nbNewChars != 0) {
                    previousSpanStart -= nbNewChars
                    spanChanged = true
                }
            } else if (spanStart >= replaceStart) {
                // No change if the span start was already at the replace interval boundaries
                if ((spanStart != replaceStart || (spanFlags and SPAN_START_AT_START) != SPAN_START_AT_START) &&
                    (spanStart != newReplaceEnd || (spanFlags and SPAN_START_AT_END) != SPAN_START_AT_END)
                ) {
                    spanChanged = true
                }
            }

            var previousSpanEnd = spanEnd
            if (spanEnd > newReplaceEnd) {
                if (nbNewChars != 0) {
                    previousSpanEnd -= nbNewChars
                    spanChanged = true
                }
            } else if (spanEnd >= replaceStart) {
                if ((spanEnd != replaceStart || (spanFlags and SPAN_END_AT_START) != SPAN_END_AT_START) &&
                    (spanEnd != newReplaceEnd || (spanFlags and SPAN_END_AT_END) != SPAN_END_AT_END)
                ) {
                    spanChanged = true
                }
            }

            if (spanChanged) {
                sendSpanChanged(mSpans[i], previousSpanStart, previousSpanEnd, spanStart, spanEnd)
            }
            mSpanFlags[i] = mSpanFlags[i] and SPAN_START_END_MASK.inv()
        }

        // Handle added spans
        for (i in 0 until mSpanCount) {
            if ((mSpanFlags[i] and SPAN_ADDED) != 0) {
                mSpanFlags[i] = mSpanFlags[i] and SPAN_ADDED.inv()
                val spanStart = resolveGap(mSpanStarts[i])
                val spanEnd = resolveGap(mSpanEnds[i])
                sendSpanAdded(mSpans[i], spanStart, spanEnd)
            }
        }
    }

    // ---- spans ----

    private fun setSpan(send: Boolean, what: Any?, start: Int, end: Int, flags: Int, enforceParagraph: Boolean) {
        checkRange("setSpan", start, end)

        var flagsStart = (flags and START_MASK) shr START_SHIFT
        if (isInvalidParagraph(start, flagsStart)) {
            if (!enforceParagraph) return
            throw RuntimeException("PARAGRAPH span must start at paragraph boundary (" + start + " follows " + get(start - 1) + ")")
        }
        var flagsEnd = flags and END_MASK
        if (isInvalidParagraph(end, flagsEnd)) {
            if (!enforceParagraph) return
            throw RuntimeException("PARAGRAPH span must end at paragraph boundary (" + end + " follows " + get(end - 1) + ")")
        }

        // 0-length Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        if (flagsStart == POINT && flagsEnd == MARK && start == end) {
            if (send) Log.e(TAG, "SPAN_EXCLUSIVE_EXCLUSIVE spans cannot have a zero length")
            return
        }

        var nstart = start
        var nend = end
        if (start > mGapStart) {
            nstart += mGapLength
        } else if (start == mGapStart) {
            if (flagsStart == POINT || (flagsStart == PARAGRAPH && start == length)) nstart += mGapLength
        }
        if (end > mGapStart) {
            nend += mGapLength
        } else if (end == mGapStart) {
            if (flagsEnd == POINT || (flagsEnd == PARAGRAPH && end == length)) nend += mGapLength
        }

        val map = mIndexOfSpan
        if (map != null) {
            val index = map[what]
            if (index != null) {
                val ostart = resolveGap(mSpanStarts[index])
                val oend = resolveGap(mSpanEnds[index])
                mSpanStarts[index] = nstart
                mSpanEnds[index] = nend
                mSpanFlags[index] = flags
                if (send) {
                    restoreInvariants()
                    sendSpanChanged(what, ostart, oend, start, end)
                }
                return
            }
        }

        mSpans = Grow.append(mSpans, mSpanCount, what)
        mSpanStarts = Grow.append(mSpanStarts, mSpanCount, nstart)
        mSpanEnds = Grow.append(mSpanEnds, mSpanCount, nend)
        mSpanFlags = Grow.append(mSpanFlags, mSpanCount, flags)
        mSpanOrder = Grow.append(mSpanOrder, mSpanCount, mSpanInsertCount)
        invalidateIndex(mSpanCount)
        mSpanCount++
        mSpanInsertCount++
        // Make sure there is enough room for empty interior nodes.
        val sizeOfMax = 2 * treeRoot() + 1
        if (mSpanMax.size < sizeOfMax) mSpanMax = IntArray(sizeOfMax)

        if (send) {
            restoreInvariants()
            sendSpanAdded(what, start, end)
        }
    }

    // ---- public API ----

    /** Appends [text] and sets [what] over the appended range with [flags]. */
    open fun append(text: CharSequence, what: Any?, flags: Int): PieceTableEditable {
        val start = length
        append(text)
        setSpan(what, start, length, flags)
        return this
    }

    override fun append(text: CharSequence): PieceTableEditable {
        val len = length
        return replace(len, len, text, 0, text.length)
    }

    override fun append(text: CharSequence, start: Int, end: Int): PieceTableEditable {
        val len = length
        return replace(len, len, text, start, end)
    }

    override fun append(c: Char): PieceTableEditable = append(c.toString())

    override fun get(index: Int): Char {
        val len = length
        if (index < 0) throw IndexOutOfBoundsException("charAt: $index < 0")
        if (index >= len) throw IndexOutOfBoundsException("charAt: $index >= length $len")
        return mPT[index]
    }

    override fun clear() {
        replace(0, length, "", 0, 0)
        mSpanInsertCount = 0
    }

    override fun clearSpans() {
        for (i in mSpanCount - 1 downTo 0) {
            val what = mSpans[i]
            val ostart = resolveGap(mSpanStarts[i])
            val oend = resolveGap(mSpanEnds[i])
            mSpanCount = i
            mSpans[i] = null
            sendSpanRemoved(what, ostart, oend)
        }
        mIndexOfSpan?.clear()
        mSpanInsertCount = 0
    }

    override fun delete(start: Int, end: Int): PieceTableEditable {
        val ret = replace(start, end, "", 0, 0)
        if (mGapLength > length * 2) resizeFor(length)
        return ret
    }

    override fun equals(other: Any?): Boolean {
        if (other !is Spanned) return false
        if (toString() != other.toString()) return false
        val otherSpans = other.getSpans(0, other.length, Any::class.java)
        val thisSpans = getSpans(0, length, Any::class.java)
        if (mSpanCount != otherSpans.size) return false
        for (i in 0 until mSpanCount) {
            val thisSpan = thisSpans[i]!!
            val otherSpan = otherSpans[i]
            if (thisSpan === this) {
                if (other !== otherSpan ||
                    getSpanStart(thisSpan) != other.getSpanStart(otherSpan) ||
                    getSpanEnd(thisSpan) != other.getSpanEnd(otherSpan) ||
                    getSpanFlags(thisSpan) != other.getSpanFlags(otherSpan)
                ) return false
            } else {
                if (thisSpan != otherSpan ||
                    getSpanStart(thisSpan) != other.getSpanStart(otherSpan) ||
                    getSpanEnd(thisSpan) != other.getSpanEnd(otherSpan) ||
                    getSpanFlags(thisSpan) != other.getSpanFlags(otherSpan)
                ) return false
            }
        }
        return true
    }

    override fun getChars(start: Int, end: Int, dest: CharArray, destoff: Int) {
        checkRange("getChars", start, end)
        mPT.getChars(start, end, dest, destoff)
    }

    override fun getFilters(): Array<InputFilter> = mFilters

    override fun getSpanEnd(tag: Any?): Int {
        val map = mIndexOfSpan ?: return -1
        val i = map[tag] ?: return -1
        return resolveGap(mSpanEnds[i])
    }

    override fun getSpanFlags(tag: Any?): Int {
        val map = mIndexOfSpan ?: return 0
        val i = map[tag] ?: return 0
        return mSpanFlags[i]
    }

    override fun getSpanStart(tag: Any?): Int {
        val map = mIndexOfSpan ?: return -1
        val i = map[tag] ?: return -1
        return resolveGap(mSpanStarts[i])
    }

    override fun <T> getSpans(queryStart: Int, queryEnd: Int, kind: Class<T>?): Array<T> =
        getSpans(queryStart, queryEnd, kind, true)

    /**
     * Returns the spans overlapping the range; with [sortByInsertionOrder] they are ordered by priority and
     * insertion order, otherwise only the prioritised ones are insertion-sorted.
     */
    @Suppress("UNCHECKED_CAST")
    open fun <T> getSpans(queryStart: Int, queryEnd: Int, kind: Class<T>?, sortByInsertionOrder: Boolean): Array<T> {
        if (kind == null) return Grow.emptyArray(Any::class.java) as Array<T>
        if (mSpanCount == 0) return Grow.emptyArray(kind)
        val spanCount = countSpans(queryStart, queryEnd, kind, treeRoot())
        if (spanCount == 0) return Grow.emptyArray(kind)

        val ret = JArray.newInstance(kind, spanCount) as Array<T>
        val prioSortBuffer = if (sortByInsertionOrder) obtain(spanCount) else IntArray(0)
        val orderSortBuffer = if (sortByInsertionOrder) obtain(spanCount) else IntArray(0)
        getSpansRec(queryStart, queryEnd, kind, treeRoot(), ret, prioSortBuffer, orderSortBuffer, 0, sortByInsertionOrder)
        if (sortByInsertionOrder) {
            sort(ret, prioSortBuffer, orderSortBuffer)
            recycle(prioSortBuffer)
            recycle(orderSortBuffer)
        }
        return ret
    }

    open fun getTextWatcherDepth(): Int = mTextWatcherDepth

    override fun hashCode(): Int {
        var hash = toString().hashCode()
        hash = hash * 31 + mSpanCount
        for (i in 0 until mSpanCount) {
            val span = mSpans[i]
            if (span !== this) hash = hash * 31 + span.hashCode()
            hash = hash * 31 + getSpanStart(span)
            hash = hash * 31 + getSpanEnd(span)
            hash = hash * 31 + getSpanFlags(span)
        }
        return hash
    }

    override fun insert(where: Int, text: CharSequence): PieceTableEditable =
        replace(where, where, text, 0, text.length)

    override fun insert(where: Int, text: CharSequence, start: Int, end: Int): PieceTableEditable =
        replace(where, where, text, start, end)

    override val length: Int
        get() = mCap - mGapLength

    override fun nextSpanTransition(start: Int, limit: Int, type: Class<*>?): Int {
        if (mSpanCount == 0) return limit
        return nextSpanTransitionRec(start, limit, type ?: Any::class.java, treeRoot())
    }

    override fun removeSpan(what: Any?) {
        removeSpan(what, 0)
    }

    open fun removeSpan(what: Any?, flags: Int) {
        val map = mIndexOfSpan ?: return
        val i = map.remove(what)
        if (i != null) removeSpanAt(i, flags)
    }

    override fun replace(start: Int, end: Int, tb: CharSequence): PieceTableEditable =
        replace(start, end, tb, 0, tb.length)

    override fun replace(start: Int, end: Int, tb0: CharSequence, tbstart0: Int, tbend0: Int): PieceTableEditable {
        var tb = tb0
        var tbstart = tbstart0
        var tbend = tbend0
        checkRange("replace", start, end)

        val filtercount = mFilters.size
        for (i in 0 until filtercount) {
            val repl = mFilters[i].filter(tb, tbstart, tbend, this, start, end)
            if (repl != null) {
                tb = repl
                tbstart = 0
                tbend = repl.length
            }
        }

        val origLen = end - start
        val newLen = tbend - tbstart
        if (origLen == 0 && newLen == 0 && !hasNonExclusiveExclusiveSpanAt(tb, tbstart)) {
            // This is a no-op iif there are no spans in tb that would be added (with a 0-length)
            return this
        }

        val textWatchers = getSpans(start, start + origLen, TextWatcher::class.java)
        sendBeforeTextChanged(textWatchers, start, origLen, newLen)

        // Try to keep the cursor / selection at the same relative position during a text replacement.
        val adjustSelection = origLen != 0 && newLen != 0
        var selectionStart = 0
        var selectionEnd = 0
        if (adjustSelection) {
            selectionStart = Selection.getSelectionStart(this)
            selectionEnd = Selection.getSelectionEnd(this)
        }

        change(start, end, tb, tbstart, tbend)

        if (adjustSelection) {
            var changed = false
            if (selectionStart > start && selectionStart < end) {
                val offset = Math.toIntExact((selectionStart - start).toLong() * newLen.toLong() / origLen.toLong())
                selectionStart = start + offset
                setSpan(false, Selection.SELECTION_START, selectionStart, selectionStart, Spanned.SPAN_POINT_POINT, true)
                changed = true
            }
            if (selectionEnd > start && selectionEnd < end) {
                val offset = Math.toIntExact((selectionEnd - start).toLong() * newLen.toLong() / origLen.toLong())
                selectionEnd = start + offset
                setSpan(false, Selection.SELECTION_END, selectionEnd, selectionEnd, Spanned.SPAN_POINT_POINT, true)
                changed = true
            }
            if (changed) restoreInvariants()
        }

        sendTextChanged(textWatchers, start, origLen, newLen)
        sendAfterTextChanged(textWatchers)

        // Span watchers need to be called after text watchers, which may update the layout
        sendToSpanWatchers(start, end, newLen - origLen)
        return this
    }

    override fun setFilters(filters: Array<InputFilter>?) {
        if (filters == null) throw IllegalArgumentException()
        mFilters = filters
    }

    override fun setSpan(what: Any?, start: Int, end: Int, flags: Int) {
        setSpan(true, what, start, end, flags, true)
    }

    override fun subSequence(start: Int, end: Int): CharSequence = SpannableStringBuilder(this, start, end)

    /** Returns the text of `[start, end)` as a [String]. */
    open fun substring(start: Int, end: Int): String {
        val buf = CharArray(end - start)
        getChars(start, end, buf, 0)
        return String(buf)
    }

    override fun toString(): String = mPT.toString()

    companion object {
        /** Fragment [t] jako ChunkedCharSequence (blokami), bez pośredniego Stringa. */
        private fun sub(t: CharSequence, start: Int, end: Int): CharSequence {
            val b = ChunkedCharSequence.Builder()
            val buf = CharArray(8192)
            var pos = start
            while (pos < end) {
                val e = minOf(end, pos + buf.size)
                Chars.get(t, pos, e, buf)
                b.append(buf, 0, e - pos)
                pos = e
            }
            return b.build()
        }

        private const val END_MASK = 15
        private const val MARK = 1
        private val NO_FILTERS: Array<InputFilter> = arrayOf()
        private const val PARAGRAPH = 3
        private const val POINT = 2
        private const val SPAN_ADDED = 2048
        private const val SPAN_END_AT_END = 32768
        private const val SPAN_END_AT_START = 16384
        private const val SPAN_START_AT_END = 8192
        private const val SPAN_START_AT_START = 4096
        private const val SPAN_START_END_MASK = 61440
        private const val SPAN_PARAGRAPH = 51
        private const val START_MASK = 240
        private const val START_SHIFT = 4
        private const val TAG = "PieceTableEditable"
        private val sCachedIntBuffer: Array<IntArray?> = Array(6) { IntArray(0) }

        /** Returns [source] itself when it already is a [PieceTableEditable], otherwise a copy. */
        @JvmStatic
        fun valueOf(source: CharSequence): PieceTableEditable =
            if (source is PieceTableEditable) source else PieceTableEditable(source)

        private fun leftChild(i: Int): Int = i - (((i + 1) and i.inv()) shr 1)

        private fun rightChild(i: Int): Int = i + (((i + 1) and i.inv()) shr 1)

        private fun region(start: Int, end: Int): String = "($start ... $end)"

        private fun hasNonExclusiveExclusiveSpanAt(text: CharSequence, offset: Int): Boolean {
            if (text is Spanned) {
                val spans = text.getSpans(offset, offset, Any::class.java)
                for (span in spans) {
                    if (text.getSpanFlags(span) != Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) return true
                }
            }
            return false
        }

        private fun checkSortBuffer(buffer: IntArray?, size: Int): IntArray =
            if (buffer == null || size > buffer.size) IntArray(Grow.growSize(size)) else buffer

        /** Obtains a temporary sort buffer of at least [elementCount] ints, reusing a cached one if possible. */
        private fun obtain(elementCount: Int): IntArray {
            var result: IntArray? = null
            synchronized(sCachedIntBuffer) {
                var candidateIndex = -1
                for (i in sCachedIntBuffer.indices.reversed()) {
                    val b = sCachedIntBuffer[i]
                    if (b != null) {
                        if (b.size >= elementCount) {
                            candidateIndex = i
                            break
                        } else if (candidateIndex == -1) {
                            candidateIndex = i
                        }
                    }
                }
                if (candidateIndex != -1) {
                    result = sCachedIntBuffer[candidateIndex]
                    sCachedIntBuffer[candidateIndex] = null
                }
            }
            return checkSortBuffer(result, elementCount)
        }

        private fun recycle(buffer: IntArray) {
            synchronized(sCachedIntBuffer) {
                for (i in sCachedIntBuffer.indices) {
                    val b = sCachedIntBuffer[i]
                    if (b == null || buffer.size > b.size) {
                        sCachedIntBuffer[i] = buffer
                        break
                    }
                }
            }
        }
    }
}

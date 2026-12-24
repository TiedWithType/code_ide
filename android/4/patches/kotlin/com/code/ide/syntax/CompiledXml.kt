package com.code.ide.syntax

import org.xml.sax.helpers.AttributesImpl
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/**
 * Syntax modes and the catalog compiled at build time (extensions/sign.py compile_xml, expat – the parser Android uses):
 * the SAX events of the minified XML in binary form, replayed into the same handlers (XModeHandler,
 * ModeCatalogHandler), so the rules built are those of the XML. No XML parsing on the device.
 *
 * Format: "CIDM" u8 version (3), then events: 1 start u8 name u8 n (u8 attr, value)×n · 2 end of the open element ·
 * 3 u8 name, texts of consecutive `<X>text</X>` elements separated by \n (keywords) · 4 text · 0 end of document.
 * Strings are UTF-8 ending with a 0 byte; names are positions in [NAMES]. Values stay inline so the APK's deflate compresses them well.
 */
object CompiledXml {
    private val MAGIC = byteArrayOf('C'.code.toByte(), 'I'.code.toByte(), 'D'.code.toByte(), 'M'.code.toByte())
    const val VERSION = 3

    /** Tag and attribute names of the modes = XML_NAMES in extensions/sign.py (new names only at the end). */
    private val NAMES = ("AT_CHAR AT_LINE_START AT_WHITESPACE_END AT_WORD_START BEGIN COMMENT1 COMMENT2 COMMENT4 DEFAULT DELEGATE " +
        "DIGIT_RE END EOL_SPAN EOL_SPAN_REGEXP ESCAPE FILE FILE_NAME_GLOB FIRST_LINE_GLOB FUNCTION HASH_CHAR HASH_CHARS " +
        "HIGHLIGHT_DIGITS IGNORE_CASE IMPORT INVALID KEYWORD1 KEYWORD2 KEYWORD3 KEYWORD4 KEYWORDS LABEL LITERAL1 " +
        "LITERAL2 LITERAL3 LITERAL4 MARKUP MARK_FOLLOWING MARK_PREVIOUS MATCH_TYPE MODE MODES NAME NO_LINE_BREAK " +
        "NO_WORD_BREAK NO_WORD_SEP NULL OPERATOR PROPERTY PROPS REGEXP RULES SEQ SEQ_REGEXP SET SPAN SPAN_REGEXP " +
        "TERMINATE TYPE VALUE").split(' ')

    /** True when [input] starts with the compiled header (the stream is left at its start). */
    @JvmStatic
    fun isCompiled(input: BufferedInputStream): Boolean {
        input.mark(MAGIC.size)
        val head = ByteArray(MAGIC.size)
        var n = 0
        while (n < head.size) {
            val r = input.read(head, n, head.size - n)
            if (r < 0) break
            n += r
        }
        input.reset()
        return n == head.size && head.contentEquals(MAGIC)
    }

    private interface Events {
        fun start(name: String, attrs: AttributesImpl)
        fun end(name: String)
        fun text(text: String)
    }

    /** Buffered reader of strings ending with a 0 byte. */
    private class Source(input: InputStream) {
        private val input = input as? BufferedInputStream ?: BufferedInputStream(input)
        private var buf = ByteArray(1024)

        fun u8(): Int = input.read().also { if (it < 0) throw EOFException() }

        fun string(): String {
            var n = 0
            while (true) {
                val b = u8()
                if (b == 0) return String(buf, 0, n, Charsets.UTF_8)
                if (n == buf.size) buf = buf.copyOf(2 * n)
                buf[n++] = b.toByte()
            }
        }

        fun name(): String = u8().let { NAMES.getOrNull(it) ?: throw IOException("compiled mode: name $it") }
    }

    @Throws(IOException::class)
    private fun read(input: InputStream, events: Events) {
        val data = Source(input)
        for (b in MAGIC) if (data.u8() != b.toInt()) throw IOException("not a compiled mode")
        val version = data.u8()
        if (version != VERSION) throw IOException("compiled mode version $version")
        val attrs = AttributesImpl()
        val open = ArrayList<String>()
        while (true) {
            when (val op = data.u8()) {
                0 -> return
                1 -> {
                    val name = data.name()
                    attrs.clear()
                    repeat(data.u8()) {
                        val a = data.name()
                        attrs.addAttribute("", a, a, "CDATA", data.string())
                    }
                    open.add(name)
                    events.start(name, attrs)
                }
                2 -> events.end(open.removeAt(open.size - 1))
                3 -> {
                    val name = data.name()
                    attrs.clear()
                    for (word in data.string().split('\n')) { events.start(name, attrs); events.text(word); events.end(name) }
                }
                4 -> events.text(data.string())
                else -> throw IOException("compiled mode: event $op")
            }
        }
    }

    /** Replays the document into [handler] (startDocument … endDocument), as a SAX parser would. */
    @JvmStatic
    @Throws(IOException::class)
    fun replay(input: InputStream, handler: DefaultHandler) {
        handler.startDocument()
        read(input, object : Events {
            override fun start(name: String, attrs: AttributesImpl) = handler.startElement("", name, name, attrs)
            override fun end(name: String) = handler.endElement("", name, name)
            override fun text(text: String) = text.toCharArray().let { handler.characters(it, 0, it.size) }
        })
        handler.endDocument()
    }

    /**
     * Equivalent XML text (same as apply.py decompile_xml): attributes in document order, empty elements as
     * <X …/>; for code that reads mode properties with regular expressions (LineComments, snippet editor) and for
     * modes of downloaded extensions. Longer than [max] characters = [IOException] (a short list of keywords can stand for a lot of XML).
     */
    @JvmStatic
    @Throws(IOException::class)
    @JvmOverloads
    fun text(input: InputStream, max: Int = Int.MAX_VALUE): String {
        val out = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        var open = false   // "<X …" written, ">" pending
        fun esc(t: String, attr: Boolean) {
            for (c in t) when {
                c == '&' -> out.append("&amp;")
                c == '<' -> out.append("&lt;")
                c == '>' -> out.append("&gt;")
                c == '\r' -> out.append("&#13;")
                attr && c == '"' -> out.append("&quot;")
                attr && c == '\n' -> out.append("&#10;")
                attr && c == '\t' -> out.append("&#9;")
                else -> out.append(c)
            }
        }
        read(input, object : Events {
            override fun start(name: String, attrs: AttributesImpl) {
                if (out.length > max) throw IOException("compiled mode: too long")
                if (open) out.append('>')
                out.append('<').append(name)
                for (i in 0 until attrs.length) {
                    out.append(' ').append(attrs.getQName(i)).append("=\"")
                    esc(attrs.getValue(i), true)
                    out.append('"')
                }
                open = true
            }
            override fun end(name: String) {
                if (open) out.append("/>") else out.append("</").append(name).append('>')
                open = false
            }
            override fun text(text: String) {
                if (open) out.append('>')
                open = false
                esc(text, false)
            }
        })
        return out.toString()
    }

    /** XML text of an asset that may be compiled. */
    @JvmStatic
    @Throws(IOException::class)
    fun assetText(input: InputStream): String {
        val b = BufferedInputStream(input)
        return b.use { if (isCompiled(it)) text(it) else it.readBytes().toString(Charsets.UTF_8) }
    }
}

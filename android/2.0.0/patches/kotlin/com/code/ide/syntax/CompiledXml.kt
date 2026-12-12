package com.code.ide.syntax

import org.xml.sax.helpers.AttributesImpl
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream

/**
 * Syntax modes and the catalog compiled at build time (apply.py compile_xml, expat – the parser Android uses):
 * the SAX events of the minified XML in binary form, replayed into the same handlers (XModeHandler,
 * ModeCatalogHandler), so the rules built are those of the XML. No XML parsing on the device.
 *
 * Format (big-endian): "CIDM" u8 version (2), u8 name count, tag/attribute names (DataOutput.writeUTF), then
 * events: 1 start u8 name u8 n (u8 attr, UTF value)×n · 2 end of the open element · 3 UTF text · 0 end of document.
 * Values stay inline so the APK's deflate compresses them like XML.
 */
object CompiledXml {
    private val MAGIC = byteArrayOf('C'.code.toByte(), 'I'.code.toByte(), 'D'.code.toByte(), 'M'.code.toByte())
    const val VERSION = 2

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

    @Throws(IOException::class)
    private fun read(input: InputStream, events: Events) {
        val data = DataInputStream(input)
        val head = ByteArray(MAGIC.size)
        data.readFully(head)
        if (!head.contentEquals(MAGIC)) throw IOException("not a compiled mode")
        val version = data.readUnsignedByte()
        if (version != VERSION) throw IOException("compiled mode version $version")
        val names = Array(data.readUnsignedByte()) { data.readUTF() }
        val attrs = AttributesImpl()
        val open = ArrayList<String>()
        while (true) {
            when (val op = data.readUnsignedByte()) {
                0 -> return
                1 -> {
                    val name = names[data.readUnsignedByte()]
                    attrs.clear()
                    repeat(data.readUnsignedByte()) {
                        val a = names[data.readUnsignedByte()]
                        attrs.addAttribute("", a, a, "CDATA", data.readUTF())
                    }
                    open.add(name)
                    events.start(name, attrs)
                }
                2 -> events.end(open.removeAt(open.size - 1))
                3 -> events.text(data.readUTF())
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
     * <X …/>; for code that reads mode properties with regular expressions (LineComments, snippet editor).
     */
    @JvmStatic
    @Throws(IOException::class)
    fun text(input: InputStream): String {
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

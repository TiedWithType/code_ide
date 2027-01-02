package com.code.ide.extension

import java.util.zip.CRC32
import kotlin.concurrent.thread

/**
 * Rozpakowuje `pack.bin` spakowany przez `extensions/pack.c` (ten sam model, więc zmiany w obu naraz): każdy bit jest przewidywany z poprzednich 1–8 bajtów, słowa i najdłuższego
 * wcześniejszego powtórzenia, a w pliku jest tylko to, czego model nie przewidział. Same liczby całkowite, żeby wynik był wszędzie ten sam.
 *
 * `CIDC`, u8 1, u8 liczba bloków, dla każdego u32 rozmiar i u32 rozmiar po spakowaniu; u32 CRC-32 danych; bloki.
 */
internal object ContextPack {
    private const val N = 7
    private const val IN = N + 3
    private const val ROW = 16
    private const val BLOCK = 2 shl 20
    private const val MAX = 16 shl 20
    private const val MIN_MATCH = 4
    private const val MAX_MATCH = 400
    private const val C1 = 0x9E3779B1.toInt()
    private const val C2 = 0x85EBCA6B.toInt()
    private const val C3 = 0x2F0B4C47
    private const val HALF = 1 shl 31

    private val squash = IntArray(4096).also { it[0] = 1 }
    private val stretch = IntArray(4096) { 2047 }

    init {
        val t = intArrayOf(1, 2, 3, 6, 10, 16, 27, 45, 73, 120, 194, 310, 488, 747, 1101, 1546, 2047, 2549, 2994, 3348, 3607, 3785, 3901, 3975, 4022, 4050, 4068, 4079, 4085, 4089, 4092, 4093, 4094)
        var p = 0
        for (d in -2047..2047) {
            val i = (d shr 7) + 16; val w = d and 127
            val v = (t[i] * (128 - w) + t[i + 1] * w + 64) shr 7
            squash[d + 2048] = v
            while (p <= v) stretch[p++] = d
        }
    }

    private fun int(b: ByteArray, at: Int) = (b[at].toInt() shl 24) or (b[at + 1].toInt() and 255 shl 16) or (b[at + 2].toInt() and 255 shl 8) or (b[at + 3].toInt() and 255)

    fun matches(b: ByteArray) = b.size >= 10 && String(b, 0, 5, Charsets.ISO_8859_1) == "CIDC\u0001"

    /** Dane z [b] albo null, gdy plik jest uszkodzony lub za duży; bloki naraz, po dwa (każdy potrzebuje ok. 30 MB). */
    fun unpack(b: ByteArray): ByteArray? {
        val count = b[5].toInt() and 255
        var at = 10L + 8 * count; var size = 0L
        if (at > b.size) return null
        val jobs = ArrayList<(ByteArray) -> Unit>()
        for (i in 0 until count) {
            val n = int(b, 6 + 8 * i); val k = int(b, 10 + 8 * i); val to = size.toInt(); val from = at.toInt()
            if (n !in 0..BLOCK || k < 0) return null
            size += n; at += k
            if (size > MAX || at > b.size) return null
            jobs.add { block(it, to, n, b, from, from + k) }
        }
        if (at != b.size.toLong()) return null
        val out = ByteArray(size.toInt())
        for (pair in jobs.chunked(2)) {
            var error: Throwable? = null
            val other = pair.getOrNull(1)?.let { thread { try { it(out) } catch (e: Throwable) { error = e } } }
            try { pair[0](out) } finally { other?.join() }
            error?.let { throw it }
        }
        return out.takeIf { CRC32().apply { update(out) }.value.toInt() == int(b, 6 + 8 * count) }
    }

    private fun clamp(d: Long): Int { val v = (d shr 16).toInt(); return if (v > 2047) 2047 else if (v < -2047) -2047 else v }

    private fun block(out: ByteArray, start: Int, n: Int, io: ByteArray, from: Int, end: Int) {
        var bits = 14
        while (bits < 20 && 1 shl (bits - 1) < n) bits++
        val squash = squash; val stretch = stretch
        // wiersz 16 pól: suma kontrolna kontekstu, potem prawdopodobieństwo shl 10 or licznik
        val table = IntArray(N shl bits) { if (it and 15 == 0) 0 else HALF }
        val last = IntArray(1 shl 18); val h = IntArray(N); val row = IntArray(N); val input = IntArray(IN)
        val w0 = IntArray(256 * ROW) { 19660 }; val w1 = w0.clone(); val w2 = w0.clone()
        val a2 = IntArray(65536 * 33) { squash[((it % 33 - 16) * 128).coerceIn(-2047, 2047) + 2048] * 16 }; val a1 = a2.copyOf(256 * 33)
        val trust = IntArray(32) { 49152 }; val gain = IntArray(32) { 131072 / (2 * it + 3) }
        val b = ByteArray(n + 9)   // 8 zer przed tekstem
        var x1 = 0; var x2 = -1; var x = 0; var at = from
        repeat(4) { x = x shl 8 or (if (at < end) io[at].toInt() and 255 else 0); at++ }
        var word = 0; var previous = 0; var match = 0; var length = 0
        for (pos in 8 until n + 8) {
            val c1 = b[pos - 1].toInt() and 255
            val c2 = c1 or (b[pos - 2].toInt() and 255 shl 8); val c3 = c2 or (b[pos - 3].toInt() and 255 shl 16); val c4 = c3 or (b[pos - 4].toInt() shl 24)
            val letter = (c1 or 32) - 97 in 0..25 || c1 - 48 in 0..9 || c1 == 95 || c1 == 36 || c1 > 127
            if (letter) word = (word + c1 + 1) * C3 else if (word != 0) { previous = word; word = 0 }
            h[0] = c1; h[1] = c2; h[2] = c3; h[3] = c4
            h[4] = c4 * C1 xor ((b[pos - 5].toInt() and 255 or (b[pos - 6].toInt() and 255 shl 8)) * C2)
            h[5] = word xor (if (letter) 0 else c1 * 0x3D4D51CB) xor previous * 0x2C1B3C6D
            h[6] = c2 or ((word shl 16) xor (word and -65536))
            for (i in 0 until N) { var g = (h[i] + i * 0x1F123BB5 + 1) * C1; g = g xor (g ushr 15); h[i] = g * C2 }
            if (length > 0 && b[match + 8].toInt() and 255 == c1) { length++; match++ } else length = 0
            if (pos - 8 >= MIN_MATCH) {
                var k = 0
                for (i in 1..MIN_MATCH) k = (k + (b[pos - i].toInt() and 255) + 1) * C3
                k = (k xor (k ushr 15)) ushr 14
                if (length == 0) {
                    match = last[k]
                    if (match != 0) {
                        while (length < MAX_MATCH && match > length && b[match + 7 - length] == b[pos - 1 - length]) length++
                        if (length < MIN_MATCH) length = 0
                    }
                }
                last[k] = pos - 8
            }
            val near = if (length < 16) length else if (length < 32) 16 + (length - 16 shr 2) else if (length < MAX_MATCH) 20 + (length - 32 shr 5) else 31
            val expected = if (length > 0) b[match + 8].toInt() and 255 or 256 else 0
            var c0 = 1
            for (bit in 7 downTo 0) {
                if (bit == 7 || bit == 3) for (i in 0 until N) {
                    var g = if (bit == 3) h[i] + c0 * C1 else h[i]
                    g = g xor (g ushr 16); g *= 0x2545F491
                    val r = (i shl bits) + (g ushr (36 - bits) shl 4); val check = (g and 0xfff) + 1
                    if (table[r] != check) { table[r] = check; table.fill(HALF, r + 1, r + 16) }
                    row[i] = r
                }
                val node = if (bit > 3) c0 else (c0 and (1 shl (3 - bit)) - 1) or (1 shl (3 - bit))
                for (i in 0 until N) { val v = table[row[i] + node]; input[i] = if (v and 1023 != 0) stretch[v ushr 20] else 0 }
                var state = 0; var guess = 0
                input[N] = 0; input[N + 1] = 0; input[N + 2] = 256
                if (expected != 0 && expected shr (bit + 1) == c0) {
                    state = near; guess = expected shr bit and 1
                    val s = stretch[trust[state] shr 4]; val r = trust[state] - 32768 shr 5
                    input[N] = if (guess == 1) s else -s; input[N + 1] = if (guess == 1) r else -r
                }
                val v0 = (state * 8 + bit) * ROW; val v1 = c0 * ROW; val v2 = c1 * ROW
                var d0 = 0L; var d1 = 0L; var d2 = 0L
                for (i in 0 until IN) { val v = input[i].toLong(); d0 += v * w0[v0 + i]; d1 += v * w1[v1 + i]; d2 += v * w2[v2 + i] }
                val e0 = clamp(d0); val e1 = clamp(d1); val e2 = clamp(d2)
                val e = (e0 + e1 + e2) / 3; val j = e + 2048 shr 7; val w = e + 2048 and 127
                val a = c0 * 33 + j; val z = (c0 or (c1 shl 8)) * 33 + j
                var q = 2 * squash[e + 2048] + (a1[a] * (128 - w) + a1[a + 1] * w shr 11) + (a2[z] * (128 - w) + a2[z + 1] * w shr 11) + 2 shr 2
                q = if (q < 1) 1 else if (q > 4095) 4095 else q
                val middle = x1 + (x2 - x1 ushr 12) * q
                val y = if (x + HALF <= middle + HALF) { x2 = middle; 1 } else { x1 = middle + 1; 0 }
                while (x1 xor x2 ushr 24 == 0) { x = x shl 8 or (if (at < end) io[at].toInt() and 255 else 0); at++; x1 = x1 shl 8; x2 = x2 shl 8 or 255 }
                val r0 = ((y shl 12) - squash[e0 + 2048]) * 18; val r1 = ((y shl 12) - squash[e1 + 2048]) * 18; val r2 = ((y shl 12) - squash[e2 + 2048]) * 18
                for (i in 0 until IN) { val v = input[i]; w0[v0 + i] += v * r0 + 8192 shr 14; w1[v1 + i] += v * r1 + 8192 shr 14; w2[v2 + i] += v * r2 + 8192 shr 14 }
                val top = if (y == 1) 4194303 else 0
                for (i in 0 until N) {
                    val c = row[i] + node; val v = table[c]; val k = v and 1023; val p = v ushr 10
                    table[c] = p + ((top - p shr 3).toLong() * gain[k] shr 13).toInt() shl 10 or (if (k < 20) k + 1 else k)
                }
                if (state != 0) trust[state] += (if (y == guess) 65535 else 0) - trust[state] shr 6
                val g = y shl 16
                a1[a] += g - a1[a] shr 6; a1[a + 1] += g - a1[a + 1] shr 6; a2[z] += g - a2[z] shr 6; a2[z + 1] += g - a2[z + 1] shr 6
                c0 = c0 shl 1 or y
            }
            b[pos] = c0.toByte()
        }
        b.copyInto(out, start, 8, n + 8)
    }
}

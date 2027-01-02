package com.code.ide.util

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Połączenia aplikacji: tylko https, każdy adres przekierowania sprawdzany przed połączeniem (AUD4), treść z limitem. */
object Https {
    class TooLarge : IOException("too large")

    /** Najwyżej 5 przekierowań; null = adres niedozwolony (nie https albo host odrzucony przez [host]). */
    fun open(address: String, timeout: Int, accept: String? = null, /** pierwszy bajt (Range); serwer może odpowiedzieć 206 albo 200 od początku */ from: Long = 0, host: (String?) -> Boolean): HttpURLConnection? {
        var url = URL(address)
        for (hop in 0..5) {
            if (url.protocol != "https" || !host(url.host)) return null
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000; readTimeout = timeout
                accept?.let { setRequestProperty("Accept", it) }
                if (from > 0) setRequestProperty("Range", "bytes=$from-")
                setRequestProperty("User-Agent", "CodeIDE")
                instanceFollowRedirects = false
            }
            val code = try { conn.responseCode } catch (e: IOException) { conn.disconnect(); throw e }
            if (code !in 300..399) return conn
            val next = conn.getHeaderField("Location")
            conn.disconnect()
            url = URL(url, next ?: throw IOException("HTTP $code"))
        }
        throw IOException("too many redirects")
    }

    /** Skrót małymi literami szesnastkowo. */
    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }

    fun sha256(b: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(b))

    /** SHA-256 pliku (małe litery szesnastkowo). */
    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val buf = ByteArray(65536); while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return hex(md.digest())
    }

    /** Kopiuje najwyżej [max] bajtów (więcej = [TooLarge]); [cancelled] przerywa. Zwraca liczbę bajtów. */
    fun copy(input: InputStream, out: OutputStream, max: Long, cancelled: () -> Boolean = { false }): Long {
        val buf = ByteArray(65536)
        var total = 0L
        while (true) {
            val n = input.read(buf); if (n < 0) return total
            if (cancelled()) throw IOException("cancelled")
            total += n
            if (total > max) throw TooLarge()
            out.write(buf, 0, n)
        }
    }
}

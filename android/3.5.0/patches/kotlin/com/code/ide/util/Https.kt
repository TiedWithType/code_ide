package com.code.ide.util

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Połączenia aplikacji: tylko https, każdy adres przekierowania sprawdzany przed połączeniem (AUD4), treść z limitem. */
object Https {
    class TooLarge : IOException("too large")

    /** Najwyżej 5 przekierowań; null = adres niedozwolony (nie https albo host odrzucony przez [host]). */
    fun open(address: String, timeout: Int, accept: String? = null, host: (String?) -> Boolean): HttpURLConnection? {
        var url = URL(address)
        for (hop in 0..5) {
            if (url.protocol != "https" || !host(url.host)) return null
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000; readTimeout = timeout
                accept?.let { setRequestProperty("Accept", it) }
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

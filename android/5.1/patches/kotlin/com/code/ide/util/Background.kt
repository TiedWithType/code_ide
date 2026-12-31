package com.code.ide.util

import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Kolejka zadań w tle na jednym wątku [name], który nie trzyma procesu. */
fun worker(name: String): ExecutorService = Executors.newSingleThreadExecutor { Thread(it, name).apply { isDaemon = true } }

/** Zapisuje [text] w całości albo wcale: plik obok i podmiana nazwy. */
@Throws(IOException::class)
fun File.replaceText(text: String) {
    val tmp = File("$path.tmp")
    try {
        tmp.writeText(text)
        if (!tmp.renameTo(this)) throw IOException("rename $name")
    } finally { tmp.delete() }
}

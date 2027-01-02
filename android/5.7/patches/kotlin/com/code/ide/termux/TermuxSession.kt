package com.code.ide.termux

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import com.code.ide.tools.BunRun
import com.code.ide.tools.RunService
import com.code.ide.tools.Terminal
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore

/**
 * Powłoka w Termuksie połączona z kartą terminala. Most łączy się z aplikacją na losowym porcie tego telefonu i podaje jednorazowy klucz, który dostał
 * na standardowe wejście, więc inna aplikacja nie podszyje się pod żadną ze stron. Emulator i pola bez opisu – tylko wątek interfejsu.
 */
class TermuxSession(context: Context, /** folder na początek */ val dir: File) {
    /** Karta, która pokazuje sesję. */
    interface Screen {
        fun changed()
        fun copied(text: String)
        /** Termux nie widzi folderu [dir]. */
        fun noAccess()
        /** [text] – błąd z Termuksa, null – powłoka skończyła się albo Termux ją zamknął ([lost]). */
        fun ended(text: String?, lost: Boolean)
        /** Serwer podał adres strony. */
        fun page(url: String)
    }

    private val c = context.applicationContext
    private val token = BigInteger(1, ByteArray(16).also { SecureRandom().nextBytes(it) }).toString(16)
    private val out = Executors.newSingleThreadExecutor { Thread(it, "termux-out").apply { isDaemon = true } }
    private val server = ServerSocket()
    @Volatile private var closed = false
    @Volatile private var terminal: Socket? = null
    @Volatile private var control: Socket? = null
    private var started = false
    private var connected = false
    private var exited = false
    var screen: Screen? = null
    /** Czeka na pierwszy znak zachęty. */
    private var waiting: ArrayList<() -> Unit>? = ArrayList()
    private var asked: ((String?, String) -> Unit)? = null
    private var page: Terminal.Output? = null

    val emulator = TerminalEmulator(object : TerminalOutput() {
        override fun write(data: ByteArray, offset: Int, count: Int) = send(data.copyOfRange(offset, offset + count))
        override fun titleChanged(oldTitle: String?, newTitle: String?) {}
        override fun onCopyTextToClipboard(text: String) { screen?.copied(text) }
        override fun onPasteTextFromClipboard() {}   // schowek tylko na polecenie użytkownika
        override fun onBell() {}
        override fun onColorsChanged() {}
    }, 80, 24, 10, 20, LINES)

    private val results = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = result(intent.getBundleExtra("result"))
    }

    /** Rozmiar okna w znakach; pierwszy uruchamia powłokę. */
    fun resize(columns: Int, rows: Int, width: Int, height: Int) {
        val same = emulator.mColumns == columns && emulator.mRows == rows
        emulator.resize(columns, rows, width, height)
        if (!started) start() else if (!same) control("$rows $columns")
    }

    private fun start() {
        started = true
        val script = try { Termux.bridge(c)?.readText() } catch (e: IOException) { null } ?: return fail("")
        RunService.start(c)
        c.registerReceiver(results, IntentFilter(RESULT), Context.RECEIVER_NOT_EXPORTED)
        Thread({
            try {
                server.bind(java.net.InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), 0), 4)
                val port = server.localPort
                Ui.main.post { command(script, port) }
                while (terminal == null || control == null) accept(server.accept())
                server.close()
            } catch (e: IOException) { if (!closed) AppLog.w("CodeIDE", "Termux", e) }
        }, "termux").start()
        Ui.main.postDelayed({ if (!connected && !closed) fail("") }, TIMEOUT)
    }

    private fun command(script: String, port: Int) {
        if (closed) return
        val result = PendingIntent.getBroadcast(c, 0, Intent(RESULT).setPackage(c.packageName), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_ONE_SHOT)
        try { Termux.run(c, script, listOf("$port", "${emulator.mRows}", "${emulator.mColumns}", dir.path), token + "\n", result) }
        catch (e: RuntimeException) { AppLog.w("CodeIDE", "Termux", e); fail("") }   // odebrana zgoda albo system nie pozwolił uruchomić Termuksa
    }

    private fun accept(s: Socket) {
        val input = s.getInputStream()
        s.soTimeout = HELLO
        val line = try { line(input, MAX_HELLO) } catch (e: IOException) { null }
        val kind = line?.takeIf { it.length == token.length + 2 && MessageDigest.isEqual(it.substring(0, token.length).toByteArray(), token.toByteArray()) }?.last()
        if (closed || kind != 't' && kind != 'c') return s.close()
        s.soTimeout = 0
        s.tcpNoDelay = true
        if (kind == 't' && terminal == null) { terminal = s; Ui.main.post { connected = true }; thread("termux-in") { read(input) } }
        else if (kind == 'c' && control == null) { control = s; thread("termux-control") { while (true) { val l = line(input, MAX_LINE) ?: break; Ui.main.post { answer(l) } } } }
        else s.close()
        if (closed) closeSockets()
    }

    private fun thread(name: String, work: () -> Unit) = Thread({ try { work() } catch (e: IOException) { /* połączenie zamknięte */ } }, name).start()

    /** Wiersz bez końca; null – koniec połączenia albo wiersz dłuższy niż [max]. */
    private fun line(input: InputStream, max: Int): String? {
        val b = java.io.ByteArrayOutputStream()
        while (b.size() < max) { val x = input.read(); if (x < 0) return null; if (x == 10) return b.toString("UTF-8"); b.write(x) }
        return null
    }

    /** Wyjście programu do emulatora; przy nadmiarze czeka, aż ekran nadąży. */
    private fun read(input: InputStream) {
        val room = Semaphore(4)
        try {
            while (true) {
                val b = ByteArray(16 * 1024)
                val n = input.read(b)
                if (n < 0) break
                room.acquire()
                Ui.main.post {
                    try { if (!closed) append(b, n) } finally { room.release() }
                }
            }
        } catch (e: IOException) { /* połączenie zamknięte */ }
        Ui.main.postDelayed({ if (!closed) { val s = screen; end(); s?.ended(null, !exited) } }, LAST)   // „exit” przychodzi drugim połączeniem
    }

    private fun append(b: ByteArray, n: Int) {
        emulator.append(b, n)
        page?.let { p ->
            p.add(String(b, 0, n))
            BunRun.pageUrl(BunRun.lines(p.text().first))?.let { page = null; screen?.page(it) }
        }
        screen?.changed()
        waiting?.let { all -> waiting = null; control("${emulator.mRows} ${emulator.mColumns}"); Ui.main.postDelayed({ all.forEach { it() } }, PROMPT) }
    }

    private fun answer(line: String) {
        when {
            line == "access" -> screen?.noAccess()
            line == "exit" -> exited = true
            line.startsWith("state ") -> {
                val (dir, program) = line.substring(6).split('\t', limit = 2).let { it[0] to it.getOrElse(1) { "" }.trim() }
                asked?.also { asked = null }?.invoke(dir, program)
            }
        }
    }

    private fun write(s: Socket?, data: ByteArray) { try { s?.getOutputStream()?.write(data) } catch (e: IOException) { /* powłoka już się skończyła */ } }
    private fun post(work: () -> Unit) { if (!closed) out.execute(work) }
    fun send(data: ByteArray) = post { write(terminal, data) }
    fun send(text: String) = send(text.toByteArray())
    private fun control(line: String) = post { write(control, (line + "\n").toByteArray()) }

    /** Folder powłoki i działający program (pusty – żaden); bez odpowiedzi w porę folder jest null. */
    fun ask(done: (String?, String) -> Unit) {
        if (waiting != null || closed) return done(null, "")
        asked = done
        control("?")
        Ui.main.postDelayed({ if (asked === done) { asked = null; done(null, "") } }, ANSWER)
    }

    /** Wpisuje polecenie [command] w folderze [dir]; [enter] – od razu wykonuje, [page] – czeka na adres strony serwera. Gdy powłoka jeszcze startuje, po pierwszym znaku zachęty. */
    fun type(command: String, dir: File, enter: Boolean, page: Boolean = false) {
        waiting?.let { it.add { type(command, dir, enter, page) }; return }
        ask { cwd, _ ->
            if (page) this.page = Terminal.Output()
            send(Termux.line(command, dir.path, cwd) + if (enter) "\r" else "")
        }
    }

    /** Wynik polecenia RUN_COMMAND: liczy się tylko przed połączeniem, na przykład brak zgody w Termuksie. */
    private fun result(r: Bundle?) {
        if (connected || closed) return
        val text = listOfNotNull(r?.getString("errmsg"), r?.getString("stderr")).joinToString("\n") { it.trim() }.trim()
        fail(text.take(MAX_ERROR))
    }

    private fun fail(text: String) { Ui.main.post { if (!closed) { val s = screen; end(); s?.ended(text, false) } } }

    private fun closeSockets() { for (s in listOf(server, terminal, control)) try { s?.close() } catch (e: IOException) { /* już zamknięte */ } }

    /** Zamyka połączenia; most kończy wtedy wszystko, co uruchomiono w karcie. */
    fun end() {
        if (closed) return
        closed = true
        if (current === this) current = null
        screen = null
        RunService.stop(c)
        if (started) try { c.unregisterReceiver(results) } catch (e: IllegalArgumentException) { /* nie zdążyła wystartować */ }
        out.shutdownNow()
        thread("termux-end", ::closeSockets)
    }

    companion object {
        /** Terminal jest jeden; żyje tak długo jak proces aplikacji. */
        var current: TermuxSession? = null

        private const val RESULT = "com.code.ide.TERMUX"
        private const val LINES = 5000
        private const val TIMEOUT = 15_000L
        private const val HELLO = 3000
        private const val MAX_HELLO = 80
        private const val MAX_LINE = 16 * 1024
        private const val MAX_ERROR = 500
        private const val ANSWER = 1000L
        private const val LAST = 200L
        private const val PROMPT = 60L
    }
}

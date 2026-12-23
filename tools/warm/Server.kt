// Rozgrzana JVM dla kotlinc i R8: zimny start to ok. 60 s samego JIT przy każdej kompilacji aplikacji.
// Klient i uruchamianie: tools/warm/warm.py. Gniazdo Unix w katalogu tylko dla właściciela; po godzinie bez pracy serwer się kończy.
// Żądanie: wiersze UTF-8 – „kotlinc” albo „r8”, potem argumenty, na końcu pusty wiersz. Odpowiedź: wyjście, \0, kod wyjścia.
import java.io.*
import java.net.*
import java.nio.channels.*
import java.nio.file.*
import java.util.concurrent.atomic.AtomicLong
import kotlin.system.exitProcess

private const val IDLE_MS = 3_600_000L

fun main(args: Array<String>) {
    val socket = Path.of(args[0]); Files.deleteIfExists(socket)
    System.setProperty("kotlin.environment.keepalive", "true")
    val last = AtomicLong(System.currentTimeMillis())
    Thread { while (true) { Thread.sleep(60_000); if (System.currentTimeMillis() - last.get() > IDLE_MS) { Files.deleteIfExists(socket); exitProcess(0) } } }
        .apply { isDaemon = true }.start()
    val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(UnixDomainSocketAddress.of(socket))
    while (true) server.accept().use { c ->   // po kolei: kompilacje i tak zajmują wszystkie rdzenie
        last.set(Long.MAX_VALUE / 2)
        try {
            val input = Channels.newInputStream(c).bufferedReader()
            val request = generateSequence { input.readLine()?.ifEmpty { null } }.toList()
            val out = ByteArrayOutputStream(); val print = PrintStream(out, true, "UTF-8")
            val code = try { run(request, print) } catch (e: Throwable) { (e.cause ?: e).printStackTrace(print); 1 }
            print.print("\u0000$code"); Channels.newOutputStream(c).write(out.toByteArray())
        } catch (e: IOException) { println("klient: $e") }
        last.set(System.currentTimeMillis())
    }
}

private fun run(request: List<String>, out: PrintStream): Int {
    val args = request.drop(1).toTypedArray()
    if (request[0] == "kotlinc") return org.jetbrains.kotlin.cli.jvm.K2JVMCompiler().exec(out, *args).code
    // R8.run zamiast main: main kończy cały proces przy błędzie
    val command = com.android.tools.r8.R8Command.parse(args, com.android.tools.r8.origin.Origin.root()).build()
    com.android.tools.r8.R8.run(command); return 0
}

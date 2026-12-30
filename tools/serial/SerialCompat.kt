import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InvalidClassException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.ObjectStreamClass
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.net.URLClassLoader
import kotlin.system.exitProcess

/**
 * Java serialization compatibility of persisted classes between two APKs (open tabs in tabs.dat).
 * Each APK's classes (dex2jar) get their own class loader. An APK before 2.0.0 (other packages; its data is
 * cleared by LegacyData on update) is skipped.
 * 1) per class: serialVersionUID is equal and every old serialized field (name + type) is still there; added fields are
 *    compatible (Java serialization: missing on read = default value, unknown on read in the old app = ignored);
 * 2) objects built in one loader are written and read back in the other (both directions), getters compared.
 * Usage: java -cp cls:kotlin-stdlib.jar SerialCompatKt OLD_JARS NEW_JARS   (jar lists separated by ':', android.jar included)
 */
val CLASSES = arrayOf(
    "com.code.ide.fs.implementation.FSElement", "com.code.ide.fs.implementation.FSFile",
    "com.code.ide.fs.implementation.FSFolder", "com.code.ide.fs.implementation.FileSystem",
    "com.code.ide.fs.implementation.local.LocalFile", "com.code.ide.fs.implementation.local.LocalFolder",
    "com.code.ide.fs.implementation.local.LocalFileSystem",
    "com.code.ide.fs.implementation.recent.RecentFileSystem",
    "com.code.ide.fs.implementation.recent.RecentFolder",
    "com.code.ide.fs.exception.FSException", "com.code.ide.fs.exception.FSException\$REASON",
    "com.code.ide.fs.implementation.FileSystem\$INIT",
    "com.code.ide.document.Change", "com.code.ide.document.Change\$ChangeType",
    "com.code.ide.document.Encoding", "com.code.ide.document.Encoding\$BOM",
    "com.code.ide.document.Document",
    "com.code.ide.storage.SafFileSystem", "com.code.ide.storage.SafFile", "com.code.ide.storage.SafFolder",
    "com.code.ide.storage.AppStorageFileSystem",
)
/** Pola usunięte świadomie: typ prosty, bez znaczenia dla stanu – brakujące = domyślne, nadmiarowe Java pomija (próba zapisu i odczytu niżej). */
val REMOVED = mapOf("com.code.ide.fs.implementation.FileSystem" to setOf("mInitializationCanceled:Z"),   // 3.4.0 TIDY2
    "com.code.ide.document.Document" to setOf("clearNext:Z", "lastSHLineEnd:I", "lastSHLineStart:I"))   // 5: kolorowanie dawnego pola
var checks = 0
var errors = 0

fun check(ok: Boolean, what: String) {
    checks++
    if (!ok) { errors++; println("BŁĄD: $what") }
}

fun loader(jars: String): ClassLoader =
    URLClassLoader(jars.split(':').filter { it.isNotEmpty() }.map { File(it).toURI().toURL() }.toTypedArray(),
        ClassLoader.getPlatformClassLoader())

fun shape(cl: ClassLoader, name: String): String = try {
    val d = ObjectStreamClass.lookupAny(Class.forName(name, false, cl))
    buildString {
        append("suid=").append(d.serialVersionUID)
        for (f in d.fields) append(' ').append(f.name).append(':').append(f.typeString ?: f.typeCode.toString())
    }
} catch (e: ClassNotFoundException) {
    "brak klasy"
}

fun make(cl: ClassLoader, cls: String, types: Array<Class<*>>, vararg args: Any?): Any =
    Class.forName(cls, true, cl).getConstructor(*types).newInstance(*args)

fun call(o: Any, m: String, vararg args: Any?): Any? {
    for (x in o.javaClass.methods)
        if (x.name == m && x.parameterCount == args.size) {
            try { return x.invoke(o, *args) } catch (e: IllegalArgumentException) { /* overload */ }
        }
    throw NoSuchMethodException(o.javaClass.name + "." + m)
}

fun en(cl: ClassLoader, cls: String, name: String): Any =
    Class.forName(cls, true, cl).enumConstants.firstOrNull { (it as Enum<*>).name == name } ?: throw IllegalArgumentException(name)

/** Sample objects with their expected getter values (same calls work on old and new classes). */
fun samples(cl: ClassLoader): List<Any> {
    val out = ArrayList<Any>()
    val none = arrayOf<Class<*>>()
    val f = arrayOf<Class<*>>(File::class.java)
    val str = String::class.java
    val fs = make(cl, "com.code.ide.fs.implementation.local.LocalFileSystem", none)
    val file = make(cl, "com.code.ide.fs.implementation.local.LocalFile", f, File("/storage/emulated/0/a b/ż.txt"))
    call(file, "setFileSystem", fs)
    call(file, "setLocalPath", "/data/user/0/com.code.ide/files/0123abcd.tmp")
    call(file, "setDownloaded", true)
    call(file, "setLastModified", 1765000000000L)
    out.add(file)
    out.add(make(cl, "com.code.ide.fs.implementation.local.LocalFolder", arrayOf<Class<*>>(File::class.java, str), File("/storage/emulated/0"), ".."))
    out.add(make(cl, "com.code.ide.fs.implementation.local.LocalFolder", f, File("/storage/emulated/0/Download")))
    out.add(make(cl, "com.code.ide.fs.implementation.recent.RecentFolder", arrayOf<Class<*>>(Long::class.javaPrimitiveType!!), 5L))
    out.add(make(cl, "com.code.ide.fs.implementation.recent.RecentFileSystem", none))
    val c = arrayOf<Class<*>>(Int::class.javaPrimitiveType!!, str, str)
    out.add(make(cl, "com.code.ide.document.Change", c, 3, "", "abc"))
    out.add(make(cl, "com.code.ide.document.Change", c, 7, "xy", ""))
    out.add(make(cl, "com.code.ide.document.Change", c, 0, "old", "new"))
    val bom = Class.forName("com.code.ide.document.Encoding\$BOM", true, cl)
    out.add(make(cl, "com.code.ide.document.Encoding", arrayOf<Class<*>>(str, str, bom), "UTF8", "UTF-8", en(cl, bom.name, "UTF_8")))
    out.add(make(cl, "com.code.ide.document.Encoding", arrayOf(str, str), "Cp1250", "Eastern (Windows-1250)"))
    val reason = Class.forName("com.code.ide.fs.exception.FSException\$REASON", true, cl)
    out.add(make(cl, "com.code.ide.fs.exception.FSException", arrayOf<Class<*>>(str, reason), "msg", en(cl, reason.name, "PERMISSION")))
    val enc = make(cl, "com.code.ide.document.Encoding", arrayOf<Class<*>>(str, str, bom), "UnicodeBigUnmarked", "UTF-16-BE", en(cl, bom.name, "UTF_16_BE"))
    val doc = make(cl, "com.code.ide.document.Document",
        arrayOf<Class<*>>(Class.forName("com.code.ide.fs.implementation.FSFile", true, cl), enc.javaClass), file, enc)
    call(doc, "setText", "zażółć\nlinia 2\n")
    call(doc, "setSelection", 3, 9)
    call(doc, "setScrollPosition", 12, 340)
    call(doc, "setChanged", true)
    out.add(doc)
    return out
}

/** Kodowanie dokumentu: getHumanEncoding (getJavaEncoding i usesBOM usunięte w 4; te pola sprawdza próbka Encoding). */
val GETTERS = arrayOf("getPath", "getName", "getLocalPath", "isDownloaded", "getLastModified", "getFileSystem",
    "getStart", "getOldText", "getNewText", "getType", "getHumanName", "getJavaName", "getBom", "getReason", "getMessage", "getSize",
    "getText", "getSelectionStart", "getSelectionEnd", "getScrollPositionX", "getScrollPositionY", "changed",
    "getHumanEncoding", "canUndo", "getExtension", "getChangedMark")

fun view(o: Any): String = buildString {
    append(o.javaClass.name)
    for (g in GETTERS) {
        try {
            var v = call(o, g)
            if (v != null && v.javaClass.name.startsWith("com.")) v = if (v is Enum<*>) v.name else v.javaClass.name
            append(' ').append(g).append('=').append(v)
        } catch (e: NoSuchMethodException) {
            // not this type
        } catch (e: Exception) {
            val t = if (e is InvocationTargetException) e.cause!! else e
            append(' ').append(g).append('!').append(t.javaClass.simpleName)
        }
    }
}

/** Biała lista klas stanu z APK (AtomicStore.allowed, od 2.1.0) albo null – odczyt jak w aplikacji. */
fun allowedOf(l: ClassLoader): Method? = try {
    Class.forName("com.code.ide.document.AtomicStore", true, l).getMethod("allowed", String::class.java)
} catch (t: Throwable) {
    null
}

fun transfer(o: Any, to: ClassLoader): Any? {
    val bytes = ByteArrayOutputStream()
    ObjectOutputStream(bytes).use { it.writeObject(o) }
    // filtr tabs.dat tylko dla obiektów stanu kart; wyjątki (FSException) nie trafiają do tabs.dat
    val allowed = if (o is Throwable) null else allowedOf(to)
    return object : ObjectInputStream(ByteArrayInputStream(bytes.toByteArray())) {
        override fun resolveClass(d: ObjectStreamClass): Class<*> {
            try {
                if (allowed != null && allowed.invoke(null, d.name) != true)
                    throw InvalidClassException(d.name, "odrzucona przez AtomicStore.allowed")
            } catch (e: ReflectiveOperationException) { throw IOException(e) }
            return Class.forName(d.name, false, to)
        }
    }.use { it.readObject() }
}

fun main(a: Array<String>) {
    val oldL = loader(a[0])
    val newL = loader(a[1])
    if (shape(oldL, "com.code.ide.document.Document") == "brak klasy") {
        println("serializacja: pominięto (poprzedni APK sprzed 2.0.0, dane czyści LegacyData)")
        exitProcess(0)
    }
    for (c in CLASSES) {
        val o = shape(oldL, c)
        val n = shape(newL, c)
        if (o == "brak klasy") continue   // class new in this release
        val of = o.split(' '); val nf = n.split(' ')
        check(of[0] == nf[0] && nf.containsAll(of - REMOVED[c].orEmpty()), "$c\n  stara: $o\n  nowa:  $n")
        if (o != n) println("dodane pola $c:" + (nf - of.toSet()).joinToString(" ", " "))
    }
    println("filtr klas stanu: " + if (allowedOf(newL) != null) "AtomicStore.allowed z nowego APK" else "brak")
    val olds = samples(oldL)
    val news = samples(newL)
    for (i in olds.indices) {
        val vo = view(olds[i])
        val vn = view(news[i])
        if (System.getenv("VERBOSE") != null) println(vn)
        check(vo == vn, "API różne\n  stara: $vo\n  nowa:  $vn")
        try {
            check(view(transfer(olds[i], newL)!!) == vo, "stara→nowa: $vo")
            check(view(transfer(news[i], oldL)!!) == vn, "nowa→stara: $vn")
        } catch (e: Exception) {
            check(false, "serializacja $vo: $e")
        }
    }
    println(if (errors == 0) "serializacja zgodna: $checks sprawdzeń" else "BŁĘDY: $errors/$checks")
    exitProcess(if (errors == 0) 0 else 1)
}

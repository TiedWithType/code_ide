package com.code.ide.extension

import com.code.ide.syntax.CompiledXml
import com.code.ide.syntax.CustomModes
import com.code.ide.syntax.ModePack
import com.code.ide.util.Config
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.DataInputStream
import java.io.OutputStream
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Spis rozszerzeń repozytorium: `extensions/files.json` = `{"name", "description", "signature", "serial", "extensions": [{"name", "author", "version", "description",
 * "types", "path", "pack": SHA-256 pack.bin, "size": jego rozmiar z programami narzędzi, "requires": jak w manifeście, "files": {ścieżka: SHA-256}}], "parts": [tak samo, części aplikacji [AppParts]]}` (`pack` od 3.4.0, wtedy `files` zbędne). Tworzy go i podpisuje extensions/sign.py z ręcznie pisanego config.json i manifestów podfolderów
 * (opis: extensions/README.md). [parse] nic nie pobiera i pomija błędne wpisy, żeby jeden nie ukrył reszty. [address] to adres config.json.
 */
class ExtensionCatalog(val address: String, val name: String, val entries: List<Entry>, /** błędne albo powtórzone wpisy */ val skipped: Int,
                    val description: String = "", /** tekst autora, tylko do pokazania – niczego nie dowodzi */ val signature: String = "",
                    /** Rośnie z każdym podpisem (sign.py); 0 = spis go nie ma. */ val serial: Long = 0) {
    /** Nazwa do pokazania na liście: obce repozytorium, które w nazwie podaje się za Code IDE, widać pod adresem. */
    fun title(official: Boolean): String =
        if (!official && name.filter { it.isLetterOrDigit() }.contains(Extensions.AUTHOR.filter { it.isLetterOrDigit() }, true)) label(address) else name

    /** [version] pusta = repozytorium jej nie podaje (bez śledzenia aktualizacji); [author] także z config.json, gdy manifest go nie ma. */
    class Entry(val name: String, val author: String, val version: String, val description: String, val types: Set<String>,
                /** Pełny adres folderu rozszerzenia. */ val url: String, /** Ścieżka w folderze → SHA-256 (małe litery); puste przy [pack]. */ val files: Map<String, String>,
                /** SHA-256 pack.bin z folderu rozszerzenia; pusty = repozytorium go nie ma, pliki pobierane osobno. */ val pack: String = "",
                /** Rozmiar pack.bin i programów podany w spisie, tylko do pokazania; 0 = brak. */ val size: Long = 0,
                /** `requires` z manifestu: sprawdzane przed pobraniem, a po nim jeszcze raz z samego manifestu. */ val needs: List<ExtensionManifest.Need> = emptyList()) {
        val id: String = ExtensionManifest.idOf(author, name)
        /** Podpisane jako Code IDE (porównanie jak w id). */
        val official: Boolean get() = author.trim().equals(Extensions.AUTHOR, ignoreCase = true)

        fun updates(installed: String?) = installed != null && version.isNotEmpty() && ExtensionManifest.compareVersions(version, installed) > 0

        /** Wszystkie słowa [query] w nazwie, autorze, opisie albo nazwie repozytorium. */
        fun matches(query: String, repository: String): Boolean {
            val text = "$name\n$author\n$description\n$repository".lowercase(Locale.ROOT)
            return query.lowercase(Locale.ROOT).split(Regex("\\s+")).all { it in text }
        }

        /**
         * Składa ZIP dla [ExtensionArchive] z plików podanych przez [read] (adres, limit bajtów); każdy musi mieć SHA-256 ze spisu.
         * Manifest bez autora dostaje autora ze spisu. Gdy jest [pack] – z jednego pack.bin.
         */
        fun zip(out: OutputStream, read: (String, Long) -> ByteArray) {
            if (pack.isNotEmpty()) {
                val data = read("$url/$PACK", ExtensionArchive.MAX_ZIP)
                if (ExtensionCert.sha256(data) != pack) throw ExtensionError("checksum", PACK)
                return unpack(data, out)
            }
            val zip = ZipOutputStream(out)
            var left = ExtensionArchive.MAX_ZIP
            for ((path, sha) in files) {
                var data = read(resolve("$url/", path)!!, minOf(left, ExtensionArchive.maxBytes(path).toLong()))
                left -= data.size
                if (ExtensionCert.sha256(data) != sha) throw ExtensionError("checksum", path)
                if (path == MANIFEST) data = withAuthor(data)
                zip.putNextEntry(ZipEntry(path)); zip.write(data); zip.closeEntry()
            }
            zip.finish()
        }

        /**
         * pack.bin (sign.py): paczka [ModePack] skompresowana zlib w całości, składnie skompilowane ([CompiledXml]) – tu wracają do XML,
         * więc [ExtensionArchive] sprawdza je tak samo jak z ZIP-a. Podpis nie znaczy, że dane są poprawne: autorem może być każdy.
         */
        private fun unpack(data: ByteArray, out: OutputStream) {
            fun <T> valid(read: () -> T): T = try { read() } catch (e: ExtensionError) { throw e } catch (e: Exception) { throw ExtensionError("pack_bad", PACK, e.message ?: "") }
            val input = DataInputStream(ExtensionArchive.Limited(InflaterInputStream(data.inputStream()), ExtensionArchive.MAX_UNPACKED, "unpacked").buffered())
            val entries = valid { ModePack.header(input, ExtensionArchive.MAX_ENTRIES) }
            entries.groupBy { it.first }.values.firstOrNull { it.size > 1 }?.let { throw ExtensionError("zip_duplicate", it[0].first) }
            val zip = ZipOutputStream(out)
            zip.setLevel(Deflater.BEST_SPEED)   // plik tymczasowy
            for ((name, length) in entries) {
                val mode = name.startsWith("syntax/")
                if (length > if (mode) CustomModes.MAX_BYTES else ExtensionArchive.maxBytes(name)) throw ExtensionError("limit", name, if (mode) "syntax_size" else "unpacked")
                val b = valid {
                    val raw = ByteArray(length).also { input.readFully(it) }
                    if (mode && CompiledXml.isCompiled(raw.inputStream().buffered())) CompiledXml.text(raw.inputStream(), CustomModes.MAX_BYTES).toByteArray() else raw
                }
                zip.putNextEntry(ZipEntry(name)); zip.write(b); zip.closeEntry()
            }
            zip.finish()
        }

        private fun withAuthor(manifest: ByteArray): ByteArray {
            val o = try { JSONTokener(String(manifest, Charsets.UTF_8).removePrefix("\uFEFF")).nextValue() as? JSONObject }
                catch (e: JSONException) { null } catch (e: StackOverflowError) { null } ?: return manifest   // błąd pokaże ExtensionManifest.parse
            return if (field(o, "author", Int.MAX_VALUE) != null) manifest else o.put("author", author).toString().toByteArray()
        }
    }

    companion object {
        /** Spis Code IDE: z głównej gałęzi, a w buildzie testowym z gałęzi roboczej ([useBranch]). */
        var DEFAULT = default("HEAD")
            private set
        private fun default(ref: String) = "https://raw.githubusercontent.com/${Config.REPOSITORY}/$ref/${Config.Extensions.FOLDER}/${Config.Extensions.CONFIG}"

        /** TEST-CATALOG: gałąź z assets/branch, którą dopisuje build.sh tylko do buildu testowego; podpis i certyfikat bez zmian. */
        fun useBranch(name: String) { DEFAULT = default("refs/heads/$name") }

        const val MAX_SIZE = 2L shl 20
        private const val MANIFEST = Config.Extensions.MANIFEST
        private const val LIST = Config.Extensions.LIST
        const val PACK = Config.Extensions.PACK
        private const val MAX_ENTRIES = 1000
        private const val MAX_ADDRESS = 500
        /** Rodzaje elementów: pola manifestu i nazwy folderów; kolejność na listach. */
        val TYPES = listOf("themes", "fonts", "syntax", "snippets", "blocks", "tools", "parts")
        private const val FILE = "${Config.Extensions.FOLDER}/${Config.Extensions.CONFIG}"
        private val SHA256 = Regex("[0-9a-f]{64}")
        /** Segment `.` albo `..`, także zapisany jako `%2e`: klient HTTP może go zwinąć i pobrać coś spod innego adresu niż pokazany. */
        private val DOTS = Regex("(?:^|/)(?:\\.|%2e)+(?:/|$)", RegexOption.IGNORE_CASE)
        private val REPO = Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9._-]{1,100}")

        /**
         * Adres wpisany przez użytkownika → adres config.json: `autor/repo`, `https://github.com/autor/repo[/tree/gałąź]` albo pełny adres
         * pliku `.json`. Null = nierozpoznany.
         */
        fun address(text: String): String? {
            val s = text.trim().trimEnd('/')
            if (s.length > MAX_ADDRESS) return null
            if (REPO.matches(s)) return github(s, "HEAD")
            val u = try { URI(s) } catch (e: URISyntaxException) { return null }
            if (!u.scheme.equals("https", true) || u.host.isNullOrEmpty() || u.rawUserInfo != null || u.rawQuery != null || u.rawFragment != null) return null
            val path = u.rawPath.orEmpty()
            if (DOTS.containsMatchIn(path)) return null
            if (u.host.removePrefix("www.").equals("github.com", true)) {
                val parts = path.trim('/').split('/', limit = 4)
                val repo = parts.take(2).joinToString("/")
                if (!REPO.matches(repo)) return null
                return when {
                    parts.size == 2 -> github(repo, "HEAD")
                    parts.size == 4 && parts[2] == "tree" -> github(repo, "refs/heads/" + parts[3].removeSuffix("/" + Config.Extensions.FOLDER))
                    else -> null
                }
            }
            return if (path.endsWith(".json", true) && ".." !in path) "https://${u.rawAuthority.lowercase(Locale.ROOT)}$path" else null
        }

        private fun github(repo: String, ref: String): String? {
            val r = repo.removeSuffix(".git")
            return if (r.substringAfter('/').all { it == '.' }) null else "https://raw.githubusercontent.com/$r/$ref/$FILE"
        }

        /** Krótka nazwa adresu na liście: `autor/repo` albo host ze ścieżką. */
        fun label(address: String): String {
            val s = address.removePrefix("https://")
            val p = s.removePrefix("raw.githubusercontent.com/").split('/')
            return if (s.startsWith("raw.githubusercontent.com/") && p.size > 2) p[0] + "/" + p[1] +
                (if (p[2] == "HEAD") "" else " · " + p.drop(2).joinToString("/").removePrefix("refs/heads/").removeSuffix("/$FILE")) else s
        }

        /** Certyfikat ([ExtensionCert]) i spis leżą obok config.json; podpis to adres spisu + `.sig`. */
        fun certificate(address: String): String = address.substringBeforeLast('/') + "/" + ExtensionCert.FILE
        fun list(address: String): String = address.substringBeforeLast('/') + "/" + LIST

        /** Ścieżka względem katalogu pliku [address]; bez wyjścia w górę i innego hosta. Null = błędna. */
        internal fun resolve(address: String, path: String): String? {
            if (path.length > MAX_ADDRESS || ExtensionManifest.HIDDEN.containsMatchIn(path)) return null
            if (path.any { it in "\\:?#" } || path.split('/').any { it.isBlank() || it == "." || it == ".." }) return null
            return address.substringBeforeLast('/') + "/" + URI(null, null, "/$path", null).toASCIIString().drop(1)
        }

        /** Spis z treści files.json repozytorium [address]; null = to nie jest spis rozszerzeń. */
        fun parse(text: String, address: String): ExtensionCatalog? {
            val o = try { JSONTokener(text.removePrefix("\uFEFF")).nextValue() as? JSONObject }
                catch (e: JSONException) { null } catch (e: StackOverflowError) { null } ?: return null
            val list = o.opt("extensions") as? JSONArray ?: return null
            val entries = LinkedHashMap<String, Entry>()
            val parts = o.opt("parts") as? JSONArray ?: JSONArray()   // osobno, bo do 4.4 są w samej aplikacji
            val all = (0 until minOf(list.length(), MAX_ENTRIES)).map(list::opt) + (0 until minOf(parts.length(), MAX_ENTRIES)).map(parts::opt)
            for (item in all) {
                val e = (item as? JSONObject)?.let { entry(it, address) } ?: continue
                if (e.id !in entries) entries[e.id] = e
            }
            return ExtensionCatalog(address, field(o, "name", ExtensionManifest.MAX_NAME) ?: label(address), entries.values.toList(), list.length() + parts.length() - entries.size,
                field(o, "description", ExtensionManifest.MAX_DESCRIPTION).orEmpty(), field(o, "signature", ExtensionManifest.MAX_DESCRIPTION).orEmpty(),
                (o.opt("serial") as? Number)?.toLong() ?: 0)
        }

        private fun entry(o: JSONObject, address: String): Entry? {
            val name = field(o, "name", ExtensionManifest.MAX_NAME) ?: return null
            val author = field(o, "author", ExtensionManifest.MAX_NAME) ?: return null
            val url = (o.opt("path") as? String)?.let { resolve(address, it) } ?: return null
            val pack = o.opt("pack")?.let { p -> (p as? String)?.takeIf { SHA256.matches(it) } ?: return null }.orEmpty()
            val list = if (pack.isEmpty()) o.opt("files") as? JSONObject ?: return null else JSONObject()
            if (pack.isEmpty() && (list.length() > ExtensionArchive.MAX_ENTRIES || !list.has(MANIFEST))) return null
            val files = LinkedHashMap<String, String>()
            for (path in list.keys()) {
                if (resolve(address, path) == null) return null
                files[path] = (list.opt(path) as? String)?.takeIf { SHA256.matches(it) } ?: return null
            }
            val types = o.opt("types") as? JSONArray
            val needs = try { ExtensionManifest.needs(o, name, author) } catch (e: ExtensionError) { return null }
            return Entry(name, author, field(o, "version", ExtensionManifest.MAX_VERSION).orEmpty(), field(o, "description", ExtensionManifest.MAX_DESCRIPTION).orEmpty(),
                if (types == null) emptySet() else (0 until minOf(types.length(), 20)).mapNotNull { types.opt(it) as? String }.filter { it in TYPES }.toSet(), url, files, pack,
                (o.opt("size") as? Number)?.toLong()?.takeIf { pack.isNotEmpty() && it in 1..ExtensionArchive.MAX_ZIP + ExtensionTool.MAX_PROGRAM } ?: 0, needs)
        }

        /** Tekst jak w manifeście (jedna linia bez niewidocznych znaków); null = brak, pusty albo za długi. */
        private fun field(o: JSONObject, key: String, max: Int): String? {
            val v = o.opt(key)
            return ExtensionManifest.visible(if (v is Number) v.toString() else v as? String ?: return null).takeIf { it.isNotEmpty() && it.length <= max }
        }
    }
}

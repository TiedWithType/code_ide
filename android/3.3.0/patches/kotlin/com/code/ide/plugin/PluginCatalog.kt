package com.code.ide.plugin

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Spis pluginów repozytorium: `plugins/config.json` = `{"name", "plugins": [{"name", "author", "path", "sha256", "version", "description", "types"}]}`
 * (opis: plugins/README.md). [parse] nic nie pobiera i pomija błędne wpisy, żeby jeden nie ukrył reszty.
 */
class PluginCatalog(val address: String, val name: String, val entries: List<Entry>, /** błędne albo powtórzone wpisy */ val skipped: Int) {
    /** [version] pusta = repozytorium jej nie podaje (bez śledzenia aktualizacji); [url] – pełny adres ZIP-a. */
    class Entry(val name: String, val author: String, val version: String, val description: String, val types: Set<String>, val url: String,
                /** SHA-256 ZIP-a, małe litery */ val sha256: String) {
        val id: String = PluginManifest.idOf(author, name)

        fun updates(installed: String?) = installed != null && version.isNotEmpty() && PluginManifest.compareVersions(version, installed) > 0

        /** Wszystkie słowa [query] w nazwie, autorze, opisie albo nazwie repozytorium. */
        fun matches(query: String, repository: String): Boolean {
            val text = "$name\n$author\n$description\n$repository".lowercase(Locale.ROOT)
            return query.lowercase(Locale.ROOT).split(Regex("\\s+")).all { it in text }
        }
    }

    companion object {
        const val DEFAULT = "https://raw.githubusercontent.com/TiedWithType/code_ide/HEAD/plugins/config.json"
        const val MAX_SIZE = 512L * 1024
        private const val MAX_ENTRIES = 1000
        private const val MAX_ADDRESS = 500
        val TYPES = listOf("themes", "fonts", "syntax", "snippets", "blocks")
        private const val FILE = "plugins/config.json"
        private val SHA256 = Regex("[0-9a-f]{64}")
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
            if (u.host.removePrefix("www.").equals("github.com", true)) {
                val parts = path.trim('/').split('/', limit = 4)
                val repo = parts.take(2).joinToString("/")
                if (!REPO.matches(repo)) return null
                return when {
                    parts.size == 2 -> github(repo, "HEAD")
                    parts.size == 4 && parts[2] == "tree" -> github(repo, "refs/heads/" + parts[3].removeSuffix("/plugins"))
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

        /** Certyfikat obok spisu ([PluginCert]); podpis to adres spisu + `.sig`. */
        fun certificate(address: String): String = address.substringBeforeLast('/') + "/" + PluginCert.FILE

        /** Ścieżka ZIP-a względem katalogu config.json; bez wyjścia w górę i innego hosta. Null = błędna. */
        internal fun resolve(address: String, path: String): String? {
            if (path.length > MAX_ADDRESS || !path.endsWith(".zip", true) || PluginManifest.HIDDEN.containsMatchIn(path)) return null
            if (path.any { it in "\\:?#" } || path.split('/').any { it.isBlank() || it == "." || it == ".." }) return null
            return address.substringBeforeLast('/') + "/" + URI(null, null, "/$path", null).toASCIIString().drop(1)
        }

        /** Spis z treści config.json pobranej z [address]; null = to nie jest spis pluginów. */
        fun parse(text: String, address: String): PluginCatalog? {
            val o = try { JSONTokener(text.removePrefix("\uFEFF")).nextValue() as? JSONObject }
                catch (e: JSONException) { null } catch (e: StackOverflowError) { null } ?: return null
            val list = o.opt("plugins") as? JSONArray ?: return null
            val entries = LinkedHashMap<String, Entry>()
            for (i in 0 until minOf(list.length(), MAX_ENTRIES)) {
                val e = (list.opt(i) as? JSONObject)?.let { entry(it, address) } ?: continue
                if (e.id !in entries) entries[e.id] = e
            }
            return PluginCatalog(address, field(o, "name", PluginManifest.MAX_NAME) ?: label(address), entries.values.toList(), list.length() - entries.size)
        }

        private fun entry(o: JSONObject, address: String): Entry? {
            val name = field(o, "name", PluginManifest.MAX_NAME) ?: return null
            val author = field(o, "author", PluginManifest.MAX_NAME) ?: return null
            val url = (o.opt("path") as? String)?.let { resolve(address, it) } ?: return null
            val sha = (o.opt("sha256") as? String)?.takeIf { SHA256.matches(it) } ?: return null
            val types = o.opt("types") as? JSONArray
            return Entry(name, author, field(o, "version", PluginManifest.MAX_VERSION).orEmpty(), field(o, "description", PluginManifest.MAX_DESCRIPTION).orEmpty(),
                if (types == null) emptySet() else (0 until minOf(types.length(), 20)).mapNotNull { types.opt(it) as? String }.filter { it in TYPES }.toSet(), url, sha)
        }

        /** Tekst jak w manifeście (jedna linia bez niewidocznych znaków); null = brak, pusty albo za długi. */
        private fun field(o: JSONObject, key: String, max: Int): String? {
            val v = o.opt(key)
            return PluginManifest.visible(if (v is Number) v.toString() else v as? String ?: return null).takeIf { it.isNotEmpty() && it.length <= max }
        }
    }
}

package com.code.ide.extension

import android.app.Activity
import android.content.Context
import com.code.ide.ui.AppUi
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** APP-PART: część aplikacji wydawana jako rozszerzenie (pole `parts`): [files] z folderu parts/ dla aplikacji, która zna wersję [api]. */
class AppPart(val name: String, val api: Int, val files: List<String>) {
    val json: JSONObject get() = JSONObject().put("name", name).put("api", api).put("files", JSONArray(files))
    /** Ta aplikacja umie z niej korzystać. */
    val fits: Boolean get() = AppParts.ALL.any { it.part == name && it.api == api }
}

/**
 * Silnik Emmet i Pomoc (od 4.5 poza APK), ikony plików (5.6). Instalują się tylko z podpisanego spisu Code IDE ([ExtensionStore.stage]), bo mogą zawierać skrypt działający w aplikacji,
 * a czytane są tylko z rozszerzenia o stałym id. Część nowsza niż aplikacja nie zastąpi działającej.
 */
object AppParts {
    class Known(val part: String, val api: Int, val extension: String) { val id: String = ExtensionManifest.idOf(ExtensionsEngine.AUTHOR, extension) }

    val EMMET = Known("emmet", 1, "Emmet")
    val HELP = Known("help", 1, "Help")
    /** Ikony listy plików; brak = zwykłe ikony, bez komunikatu. */
    val ICONS = Known("icons", 1, "File Icons")
    internal val ALL = listOf(EMMET, HELP, ICONS)

    /** Folder z plikami części włączonego rozszerzenia; null = trzeba je pobrać, zaktualizować albo włączyć. */
    fun dir(c: Context, known: Known): File? = ExtensionsEngine.store(c).find(known.id)?.takeIf { it.active && it.part(known) }?.dir?.let { File(it, "parts") }

    /** Pobrane, ale wyłączone. */
    fun off(c: Context, known: Known): Boolean = ExtensionsEngine.store(c).find(known.id)?.let { !it.active && it.part(known) } == true

    /** Napis przycisku, który woła [get]. */
    fun action(c: Context, known: Known): String = AppUi.text(c, if (off(c, known)) "extensions_title" else "part_get")

    /** Wyłączone – lista rozszerzeń; inaczej okno pobierania. */
    fun get(a: Activity, known: Known) {
        if (off(a, known)) a.startActivity(android.content.Intent(a, ExtensionsActivity::class.java))
        else ExtensionCatalogActivity.open(a, known.extension, known.id)
    }

    private fun Extension.part(known: Known) = manifest.parts.any { it.name == known.part && it.fits }
}

package android.content.res

import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/** Zaślepka JVM: assets czytane z katalogu (np. assets z rozpakowanego APK). */
class AssetManager(private val root: File) {
    fun open(name: String): InputStream = FileInputStream(File(root, name))
}

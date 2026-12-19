package android.content

/** Zaślepka JVM dla silnika składni aplikacji: tylko getAssets(). */
abstract class Context {
    abstract fun getAssets(): android.content.res.AssetManager
}

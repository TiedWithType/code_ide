package android.content;

/** Zaślepka JVM dla silnika składni aplikacji: tylko getAssets(). */
public abstract class Context {
    public abstract android.content.res.AssetManager getAssets();
}

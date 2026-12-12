package android.content.res;

import java.io.*;

/** Zaślepka JVM: assets czytane z katalogu (np. assets z rozpakowanego APK). */
public class AssetManager {
    private final File root;
    public AssetManager(File root) { this.root = root; }
    public InputStream open(String name) throws IOException { return new FileInputStream(new File(root, name)); }
}

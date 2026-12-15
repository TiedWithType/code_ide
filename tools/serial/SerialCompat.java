import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.util.*;

/**
 * Java serialization compatibility of persisted classes between two APKs (open tabs in tabs.dat).
 * Each APK's classes (dex2jar) get their own class loader. An APK before 2.0.0 (other packages; its data is
 * cleared by LegacyData on update) is skipped.
 * 1) per class: serialVersionUID and serialized fields (name + type) are equal;
 * 2) objects built in one loader are written and read back in the other (both directions), getters compared.
 * Usage: java SerialCompat OLD_JARS NEW_JARS   (jar lists separated by ':', android.jar included)
 */
public class SerialCompat {
    static final String[] CLASSES = {
        "com.code.ide.fs.implementation.FSElement", "com.code.ide.fs.implementation.FSFile",
        "com.code.ide.fs.implementation.FSFolder", "com.code.ide.fs.implementation.FileSystem",
        "com.code.ide.fs.implementation.local.LocalFile", "com.code.ide.fs.implementation.local.LocalFolder",
        "com.code.ide.fs.implementation.local.LocalFileSystem",
        "com.code.ide.fs.implementation.recent.RecentFileSystem",
        "com.code.ide.fs.implementation.recent.RecentFolder",
        "com.code.ide.fs.exception.FSException", "com.code.ide.fs.exception.FSException$REASON",
        "com.code.ide.fs.implementation.FileSystem$INIT",
        "com.code.ide.document.Change", "com.code.ide.document.Change$ChangeType",
        "com.code.ide.document.Encoding", "com.code.ide.document.Encoding$BOM",
        "com.code.ide.document.SyntaxHighlightSpan", "com.code.ide.document.Document",
        "com.code.ide.storage.SafFileSystem", "com.code.ide.storage.SafFile", "com.code.ide.storage.SafFolder",
        "com.code.ide.storage.AppStorageFileSystem",
    };
    static int checks, errors;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { errors++; System.out.println("BŁĄD: " + what); }
    }

    static ClassLoader loader(String jars) throws Exception {
        List<URL> urls = new ArrayList<>();
        for (String j : jars.split(":")) if (!j.isEmpty()) urls.add(new File(j).toURI().toURL());
        return new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getPlatformClassLoader());
    }

    static String shape(ClassLoader cl, String name) {
        try {
            ObjectStreamClass d = ObjectStreamClass.lookupAny(Class.forName(name, false, cl));
            StringBuilder b = new StringBuilder("suid=" + d.getSerialVersionUID());
            for (ObjectStreamField f : d.getFields()) b.append(' ').append(f.getName()).append(':').append(f.getTypeString() != null ? f.getTypeString() : String.valueOf(f.getTypeCode()));
            return b.toString();
        } catch (ClassNotFoundException e) {
            return "brak klasy";
        }
    }

    static Object make(ClassLoader cl, String cls, Class<?>[] types, Object... args) throws Exception {
        Constructor<?> c = Class.forName(cls, true, cl).getConstructor(types);
        return c.newInstance(args);
    }

    static Object call(Object o, String m, Object... args) throws Exception {
        for (Method x : o.getClass().getMethods())
            if (x.getName().equals(m) && x.getParameterCount() == args.length) {
                try { return x.invoke(o, args); } catch (IllegalArgumentException e) { /* overload */ }
            }
        throw new NoSuchMethodException(o.getClass().getName() + "." + m);
    }

    static Object en(ClassLoader cl, String cls, String name) throws Exception {
        for (Object c : Class.forName(cls, true, cl).getEnumConstants()) if (((Enum<?>) c).name().equals(name)) return c;
        throw new IllegalArgumentException(name);
    }

    /** Sample objects with their expected getter values (same calls work on old and new classes). */
    static List<Object> samples(ClassLoader cl) throws Exception {
        List<Object> out = new ArrayList<>();
        Class<?>[] F = {File.class};
        Object fs = make(cl, "com.code.ide.fs.implementation.local.LocalFileSystem", new Class<?>[0]);
        Object file = make(cl, "com.code.ide.fs.implementation.local.LocalFile", F, new File("/storage/emulated/0/a b/ż.txt"));
        call(file, "setFileSystem", fs);
        call(file, "setLocalPath", "/data/user/0/com.code.ide/files/0123abcd.tmp");
        call(file, "setDownloaded", true);
        call(file, "setLastModified", 1765000000000L);
        out.add(file);
        out.add(make(cl, "com.code.ide.fs.implementation.local.LocalFolder", new Class<?>[]{File.class, String.class}, new File("/storage/emulated/0"), ".."));
        out.add(make(cl, "com.code.ide.fs.implementation.local.LocalFolder", F, new File("/storage/emulated/0/Download")));
        out.add(make(cl, "com.code.ide.fs.implementation.recent.RecentFolder", new Class<?>[]{long.class}, 5L));
        out.add(make(cl, "com.code.ide.fs.implementation.recent.RecentFileSystem", new Class<?>[0]));
        Class<?>[] C = {int.class, String.class, String.class};
        out.add(make(cl, "com.code.ide.document.Change", C, 3, "", "abc"));
        out.add(make(cl, "com.code.ide.document.Change", C, 7, "xy", ""));
        out.add(make(cl, "com.code.ide.document.Change", C, 0, "old", "new"));
        Class<?> bom = Class.forName("com.code.ide.document.Encoding$BOM", true, cl);
        out.add(make(cl, "com.code.ide.document.Encoding", new Class<?>[]{String.class, String.class, bom}, "UTF8", "UTF-8", en(cl, bom.getName(), "UTF_8")));
        out.add(make(cl, "com.code.ide.document.Encoding", new Class<?>[]{String.class, String.class}, "Cp1250", "Eastern (Windows-1250)"));
        Class<?> reason = Class.forName("com.code.ide.fs.exception.FSException$REASON", true, cl);
        out.add(make(cl, "com.code.ide.fs.exception.FSException", new Class<?>[]{String.class, reason}, "msg", en(cl, reason.getName(), "PERMISSION")));
        Object enc = make(cl, "com.code.ide.document.Encoding", new Class<?>[]{String.class, String.class, bom}, "UnicodeBigUnmarked", "UTF-16-BE", en(cl, bom.getName(), "UTF_16_BE"));
        Object doc = make(cl, "com.code.ide.document.Document",
            new Class<?>[]{Class.forName("com.code.ide.fs.implementation.FSFile", true, cl), enc.getClass()}, file, enc);
        call(doc, "setText", "zażółć\nlinia 2\n");
        call(doc, "setSelection", 3, 9);
        call(doc, "setScrollPosition", 12, 340);
        call(doc, "setChanged", true);
        out.add(doc);
        return out;
    }

    static final String[] GETTERS = {"getPath", "getName", "getLocalPath", "isDownloaded", "getLastModified", "getFileSystem",
        "getStart", "getOldText", "getNewText", "getType", "getHumanName", "getJavaName", "getBom", "getReason", "getMessage", "getSize",
        "getText", "getSelectionStart", "getSelectionEnd", "getScrollPositionX", "getScrollPositionY", "changed", "getJavaEncoding",
        "getHumanEncoding", "usesBOM", "canUndo", "getExtension", "getChangedMark"};

    static String view(Object o) {
        StringBuilder b = new StringBuilder(o.getClass().getName());
        for (String g : GETTERS) {
            try {
                Object v = call(o, g);
                if (v != null && v.getClass().getName().startsWith("com.")) v = v instanceof Enum ? ((Enum<?>) v).name() : v.getClass().getName();
                b.append(' ').append(g).append('=').append(v);
            } catch (NoSuchMethodException e) {
                // not this type
            } catch (Exception e) {
                Throwable t = e instanceof InvocationTargetException ? e.getCause() : e;
                b.append(' ').append(g).append("!").append(t.getClass().getSimpleName());
            }
        }
        return b.toString();
    }

    /** Biała lista klas stanu z APK (AtomicStore.allowed, od 2.1.0) albo null – odczyt jak w aplikacji. */
    static java.lang.reflect.Method allowedOf(ClassLoader l) {
        try { return Class.forName("com.code.ide.document.AtomicStore", true, l).getMethod("allowed", String.class); }
        catch (Throwable t) { return null; }
    }

    static Object transfer(Object o, ClassLoader to) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) { out.writeObject(o); }
        // filtr tabs.dat tylko dla obiektów stanu kart; wyjątki (FSException) nie trafiają do tabs.dat
        java.lang.reflect.Method allowed = o instanceof Throwable ? null : allowedOf(to);
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray())) {
            @Override protected Class<?> resolveClass(ObjectStreamClass d) throws IOException, ClassNotFoundException {
                try {
                    if (allowed != null && !(Boolean) allowed.invoke(null, d.getName()))
                        throw new java.io.InvalidClassException(d.getName(), "odrzucona przez AtomicStore.allowed");
                } catch (ReflectiveOperationException e) { throw new IOException(e); }
                return Class.forName(d.getName(), false, to);
            }
        }) { return in.readObject(); }
    }

    public static void main(String[] a) throws Exception {
        ClassLoader oldL = loader(a[0]), newL = loader(a[1]);
        if (shape(oldL, "com.code.ide.document.Document").equals("brak klasy")) {
            System.out.println("serializacja: pominięto (poprzedni APK sprzed 2.0.0, dane czyści LegacyData)");
            System.exit(0);
        }
        for (String c : CLASSES) {
            String o = shape(oldL, c), n = shape(newL, c);
            if (o.equals("brak klasy")) continue;   // class new in this release
            check(o.equals(n), c + "\n  stara: " + o + "\n  nowa:  " + n);
        }
        System.out.println("filtr klas stanu: " + (allowedOf(newL) != null ? "AtomicStore.allowed z nowego APK" : "brak"));
        List<Object> olds = samples(oldL), news = samples(newL);
        for (int i = 0; i < olds.size(); i++) {
            String vo = view(olds.get(i)), vn = view(news.get(i));
            if (System.getenv("VERBOSE") != null) System.out.println(vn);
            check(vo.equals(vn), "API różne\n  stara: " + vo + "\n  nowa:  " + vn);
            try {
                check(view(transfer(olds.get(i), newL)).equals(vo), "stara→nowa: " + vo);
                check(view(transfer(news.get(i), oldL)).equals(vn), "nowa→stara: " + vn);
            } catch (Exception e) {
                check(false, "serializacja " + vo + ": " + e);
            }
        }
        System.out.println(errors == 0 ? "serializacja zgodna: " + checks + " sprawdzeń" : "BŁĘDY: " + errors + "/" + checks);
        System.exit(errors == 0 ? 0 : 1);
    }
}

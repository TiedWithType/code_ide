package com.code.ide.compat;
/** Stub – rdzeń bufora zostaje w smali (Java, serializowany w pliku odzyskiwania). */
public final class PieceTable implements CharSequence {
    interface MaterializeListener { void onMaterialize(int chars, int total); }
    static volatile java.io.File spillDir;
    static volatile MaterializeListener materializeListener;
    public static PieceTable of(CharSequence s) { return null; }
    public static PieceTable of(String s) { return null; }
    public String[] applyEdit(CharSequence s, int start, int before, int count) { return null; }
    public void replace(int start, int len, CharSequence text) {}
    public int length() { return 0; }
    public char charAt(int i) { return 0; }
    public CharSequence subSequence(int a, int b) { return null; }
    public void getChars(int start, int end, char[] dest, int off) {}
}

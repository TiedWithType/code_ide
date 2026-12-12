package com.aor.droidedit.theme;
/** Stub – prawdziwa klasa w smali. */
public class Theme {
    public Theme(String id, boolean builtin) {}
    public static Theme getTheme(int index, android.content.Context c) { return null; }
    public static CharSequence[] getCustomThemes(android.content.Context c) { return null; }
    public static CharSequence[] getThemes(android.content.Context c) { return null; }
    public static void reloadCustomThemes() {}
    public static void saveTo(Theme t, android.content.SharedPreferences.Editor e, String id) {}
    public int getBackground() { return 0; }
    public void setBackground(int c) {}
    public int getColor(int slot) { return 0; }
    public void setColor(int slot, int c) {}
    public String getId() { return null; }
    public Style getStyleForToken(int id) { return null; }
    public static void loadModeCatalog(android.content.Context c) {}
}

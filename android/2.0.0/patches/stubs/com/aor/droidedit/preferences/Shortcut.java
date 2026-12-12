package com.aor.droidedit.preferences;
/** Stub do kompilacji – prawdziwa klasa jest w smali (skrót: ctrl, shift, alt, kod klawisza; CSV w ustawieniach). */
public class Shortcut {
    public Shortcut(boolean ctrl, boolean shift, boolean alt, int keyCode) {}
    public Shortcut(String csv) {}
    public int getKeyCode() { return -1; }
    public boolean isCtrlPressed() { return false; }
    public boolean isShiftPressed() { return false; }
    public boolean isAltPressed() { return false; }
    public String getDisplayLabel() { return ""; }
    public String toCSV() { return ""; }
}

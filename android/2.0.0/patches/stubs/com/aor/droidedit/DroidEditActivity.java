package com.aor.droidedit;
/** Stub do kompilacji – prawdziwa klasa jest w smali (Action staje się publiczny łatką). */
public class DroidEditActivity extends android.app.Activity {
    public interface Action { void execute(); }
    static void access$52(DroidEditActivity a) {}
    static void access$53(DroidEditActivity a) {}
    public void setCompatAction(Action a) {}
    public void saveCompatAction() {}
    public void resumeCompatAction() {}
    public void cancelCompatAction() {}
    public boolean compatAutomaticEdit() { return false; }
    public String getEmmetIndent() { return null; }
    public String getEmmetSyntaxName() { return null; }
    public com.aor.droidedit.custom.ObservableEditText compatEditor() { return null; }
    /** Bieżący dokument (Document jest w Kotlinie – stub nie może go nazwać). */
    public Object compatDocument() { return null; }
    // M5b: EditorKeys (Kotlin, ten sam pakiet) – pola i metody z smali
    protected android.widget.SlidingDrawer menuLayout;
    protected String tabCharacter;
    protected com.aor.droidedit.custom.ObservableEditText textEditor;
    protected synchronized void changeDocument(int id, boolean saveState) {}
    protected boolean hasNoModifiers(android.view.KeyEvent e) { return false; }
    protected void emmetExpand() {}
    public void toggleComment() {}
    public void wrapAbbreviation() {}
    public void moveLinesUp() {}
    public void moveLinesDown() {}
    public void changeCase() {}
    public void sortLines() {}
    public void removeDuplicateLines() {}
    public void compatSave(boolean saveAs) {}
    public void compatOpen() {}
    static java.util.ArrayList access$26(DroidEditActivity a) { return null; }
    static android.widget.SlidingDrawer access$30(DroidEditActivity a) { return null; }
    static void access$34(DroidEditActivity a, String s, boolean b) {}
    static void access$35(DroidEditActivity a, String s, boolean b) {}
    static void access$36(DroidEditActivity a) {}
    static boolean access$37(DroidEditActivity a) { return false; }
    static boolean access$38(DroidEditActivity a) { return false; }
    static boolean access$39(DroidEditActivity a) { return false; }
    static void access$40(DroidEditActivity a) {}
    static void access$41(DroidEditActivity a) {}
    static void access$43(DroidEditActivity a) {}
    static int access$44(DroidEditActivity a) { return 0; }
    static void access$45(DroidEditActivity a, int i) {}
    static void access$46(DroidEditActivity a) {}
    static void access$47(DroidEditActivity a) {}
    static void access$48(DroidEditActivity a) {}
    static android.widget.ToggleButton access$49(DroidEditActivity a) { return null; }
    static boolean access$50(DroidEditActivity a, boolean b, boolean c) { return false; }
    static void access$51(DroidEditActivity a) {}
}

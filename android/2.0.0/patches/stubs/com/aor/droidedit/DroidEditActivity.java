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
}

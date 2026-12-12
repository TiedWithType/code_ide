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
    static android.widget.SlidingDrawer access$30(DroidEditActivity a) { return null; }
    static android.widget.ToggleButton access$49(DroidEditActivity a) { return null; }
    static boolean access$50(DroidEditActivity a, boolean b, boolean c) { return false; }
    // M5c: metody i pola publiczne łatką (dawniej prywatne, wołane przez access$NN)
    public int currentDocument;
    public boolean extraKeys;
    public java.util.ArrayList openDocuments;
    public void insertColor() {}
    public void updateSpellCheckerState() {}
    public boolean isVisibleSoftKeyboard() { return false; }
    public void createShortcut() {}
    public void openPreferenceScreen() {}
    public void changeSyntax() {}
    public void openFindDialog() {}
    public void openGotoLineDialog() {}
    public void shareDocument() {}
    public void openInBrowser() {}
    public void exit() {}
    public void selectAll() {}
    public boolean cutText() { return false; }
    public boolean copyText() { return false; }
    public boolean pasteText() { return false; }
    public void executeUndoAction() {}
    public void executeRedoAction() {}
    public void closeDocument(int i) {}
    public void insertTabRight(String s, boolean b) {}
    public void insertTabLeft(String s, boolean b) {}
    public void insertEnter() {}
    public void executeNewDocumentEncodingAction() {}
    protected boolean canEmmetExpand() { return true; }
    public void showCustomKeyboard() {}
    public void hideCustomKeyboard() {}
}

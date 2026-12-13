package com.aor.droidedit;
/** Stub do kompilacji – prawdziwa klasa jest w smali (Action staje się publiczny łatką). */
public class DroidEditActivity extends android.app.Activity {
    public interface Action { void execute(); }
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
    // M5 FileActions
    public void compatSaveAndClose(int id) {}
    public void notifyDocumentListChanged() {}
    public static void writeObjectToFile(android.content.Context c, Object o, String name) {}
    public void updateProgress(boolean show, int done, int total) {}
    protected synchronized void updateSaveState() {}
    protected void updateFooter() {}
    protected void syntaxHighlight(int start, int end, boolean all) {}
    protected void updateEditor(boolean keep) {}
    public android.widget.EditText findText, replaceText;
    public android.widget.ImageButton replaceButton;
    // M5k FindPanel
    public android.widget.ImageButton findButton, replaceAllButton;
    public android.widget.SlidingDrawer documentListDrawer;
    public android.widget.ViewAnimator docFindAnim;
    public boolean wasOpenedDrawer;
    // M5l Gutter
    public boolean updateLineCount;
    public void adjustOpenedDrawer() {}
    public void adjustClosedDrawer() {}
    public android.widget.ToggleButton toggleIgnoreCase, toggleRegularExpression, toggleWrap;
    // M5c: metody i pola publiczne łatką (dawniej prywatne, wołane przez access$NN)
    public int currentDocument;
    public boolean extraKeys;
    // M5 ExtraKeys/EditCommands
    public android.inputmethodservice.KeyboardView keyboard;
    public android.widget.FrameLayout editorOuterLayout;
    public java.util.ArrayList openDocuments;
    public void updateSpellCheckerState() {}
    public void changeSyntax() {}
    public void exit() {}
    public void executeUndoAction() {}
    public void executeRedoAction() {}
    public void closeDocument(int i) {}
    public void executeNewDocumentEncodingAction() {}
    protected boolean canEmmetExpand() { return true; }
    // M5q EditorChanges
    public boolean autoTextChange;
    public int hlStart;
    protected synchronized void updateUndoRedoState() {}
    protected void updateLineCount(boolean b) {}
    // M5s EditorController
    public int highlightSize, previousLineCount;
    public android.widget.TextView textInfo, lineNumbers;
    public boolean mTextInfo, textWrap, syntaxHighlighting;
    public void changeTheme(String id) {}
    public void adjustWrappedTextEditor(boolean opened) {}
    protected void adjustMenus() {}
    // M5t EditorController.create
    public android.view.View lineDivider;
    public android.widget.ProgressBar mProgress;
    public android.widget.LinearLayout editorInnerLayout;
    public android.widget.HorizontalScrollView editorHorizontalLayout;
    public android.widget.ImageView documentListButton;
    public android.content.Intent initialIntent;
    protected com.aor.droidedit.custom.ObservableScrollView scrollView;
    protected android.widget.LinearLayout keyboardLayout;
    public void loadCurrentState() {}
    public void removeTempFiles() {}
    public void initializeLeftDrawer() {}
    public void updateReplaceState() {}
}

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
    // M5 FileActions
    protected void syntaxHighlight(int start, int end, boolean all) {}
    public android.widget.EditText findText, replaceText;
    public android.widget.ImageButton replaceButton;
    // M5k FindPanel
    public android.widget.ImageButton findButton, replaceAllButton;
    public android.widget.SlidingDrawer documentListDrawer;
    public android.widget.ViewAnimator docFindAnim;
    public boolean wasOpenedDrawer;
    // M5l Gutter
    public boolean updateLineCount;
    public android.widget.ToggleButton toggleIgnoreCase, toggleRegularExpression, toggleWrap;
    // M5c: metody i pola publiczne łatką (dawniej prywatne, wołane przez access$NN)
    public int currentDocument;
    public boolean extraKeys;
    // M5 ExtraKeys/EditCommands
    public android.inputmethodservice.KeyboardView keyboard;
    public android.widget.FrameLayout editorOuterLayout;
    public java.util.ArrayList openDocuments;
    // M5q EditorChanges
    public boolean autoTextChange;
    // M5s EditorController
    public int highlightSize, previousLineCount;
    public android.widget.TextView textInfo, lineNumbers;
    public boolean mTextInfo, textWrap, syntaxHighlighting;
    // M5t EditorController.create
    public android.view.View lineDivider;
    public android.widget.ProgressBar mProgress;
    public android.widget.LinearLayout editorInnerLayout;
    public android.widget.HorizontalScrollView editorHorizontalLayout;
    public android.widget.ImageView documentListButton;
    public android.content.Intent initialIntent;
    protected com.aor.droidedit.custom.ObservableScrollView scrollView;
    protected android.widget.LinearLayout keyboardLayout;
    // M5w EditorState
    protected Action mWaitingAction;
    // M5z EditorHighlight (typy Theme/EditorHighlight nienazywalne w stubie)
    public Object currentTheme;
    public Runnable shTask;
    // M5aa EditorDocs
    public boolean lastUndoState, lastRedoState, lastSaveState;
}

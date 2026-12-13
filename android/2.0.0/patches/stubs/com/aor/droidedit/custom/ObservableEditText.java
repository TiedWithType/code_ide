package com.aor.droidedit.custom;
/** Stub do kompilacji – prawdziwa klasa jest w smali (edytor; isEditable = przełącznik „tylko do odczytu”). */
public class ObservableEditText extends android.widget.EditText {
    public ObservableEditText(android.content.Context c) { super(c); }
    public boolean isEditable() { return true; }
    public void setEditable(boolean editable) {}
    public void setArrowKeyPressed(boolean pressed) {}
    public boolean isWrapped() { return false; }
    public void requestReflow() {}
    public void setSelectionNoHack(int start, int end) {}
    public void setWrapped(boolean wrapped) {}
    public void setBracketSpanColor(int color) {}
    public int getLineNumber(int offset) { return 0; }
    public void setTextSelectionListener(TextSelectionListener l) {}
}

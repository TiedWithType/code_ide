package com.aor.droidedit.custom;
/** Stub – pasek komunikatu z przyciskiem (smali). */
public class MessageBarController {
    public interface MessageListener { void messageRead(); }
    public MessageBarController(android.view.View bar, MessageListener listener) {}
    public void showUndoBar(boolean immediate, CharSequence message) {}
    public void hideUndoBar(boolean immediate) {}
}

package com.aor.droidedit.fs.implementation;
public abstract class FSFolder extends FSElement {
    public FSFolder(long lastModified) { super(lastModified); }
    public String getDisplayPath() { return null; }
    public String getSize() { return ""; }
    public int getIcon() { return 0; }
}

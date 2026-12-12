package com.aor.droidedit.fs.implementation;
public abstract class FSFile extends FSElement {
    public FSFile(long lastModified) { super(lastModified); }
    public boolean isDownloaded() { return false; }
    public void setLocalPath(String p) {}
    public String getLocalPath() { return null; }
    public void setDownloaded(boolean d) {}
    public String getDisplayPath() { return null; }
    public int getIcon() { return 0; }
}

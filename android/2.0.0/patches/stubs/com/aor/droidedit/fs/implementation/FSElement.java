package com.aor.droidedit.fs.implementation;
public abstract class FSElement implements java.io.Serializable {
    public FSElement(long lastModified) {}
    public abstract int getIcon();
    public abstract String getName();
    public abstract String getPath();
    public abstract String getSize();
    public void setFileSystem(FileSystem fs) {}
    public FileSystem getFileSystem() { return null; }
    public long getLastModified() { return 0; }
    public void setLastModified(long t) {}
    public String getLastModified(java.text.DateFormat f) { return null; }
}

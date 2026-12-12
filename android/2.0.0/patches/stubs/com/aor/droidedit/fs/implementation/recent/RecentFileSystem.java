package com.aor.droidedit.fs.implementation.recent;
import android.content.Context;
import com.aor.droidedit.fs.implementation.*;
import com.aor.droidedit.fs.tasks.listeners.DownloadListener;
import com.aor.droidedit.fs.tasks.listeners.UploadListener;
import java.util.List;
public class RecentFileSystem extends FileSystem {
    public FSFolder getLastFolder(Context c) throws java.io.IOException { return null; }
    public INIT initialize(Context c, boolean z) { return null; }
    public boolean isInitialized(Context c) { return false; }
    public List<FSElement> getFiles(Context c, FSFolder f) throws java.io.IOException { return null; }
    public FSFolder getDefaultFolder() { return null; }
    public int getIcon() { return 0; }
    public void download(Context c, FSFile f, DownloadListener l) {}
    public void upload(Context c, FSFile f, UploadListener l) {}
    public String getUID() { return null; }
    public long lastModified(Context c, FSFile f) { return 0; }
    public boolean fileExists(Context c, FSFile f) { return false; }
    public FSFolder createFolder(Context c, FSFolder f, String n) { return null; }
    public FSFile createFile(FSFolder f, String n) { return null; }
    public void unlink(Context c) {}
}

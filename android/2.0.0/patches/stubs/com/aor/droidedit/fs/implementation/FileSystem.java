package com.aor.droidedit.fs.implementation;
import android.content.Context;
import com.aor.droidedit.fs.exception.FSException;
import com.aor.droidedit.fs.tasks.listeners.DownloadListener;
import com.aor.droidedit.fs.tasks.listeners.UploadListener;
import java.util.List;
public abstract class FileSystem implements java.io.Serializable {
    public enum INIT { FAILED, SUCCESS, WAIT, CANCELED }
    public boolean canCreateFolders() { return true; }
    public void cancelInitialization() {}
    public abstract FSFile createFile(FSFolder folder, String name);
    public abstract FSFolder createFolder(Context c, FSFolder folder, String name) throws FSException;
    public abstract void download(Context c, FSFile f, DownloadListener l) throws FSException;
    public abstract boolean fileExists(Context c, FSFile f) throws FSException;
    public void forgetLastFolder(Context c) {}
    public abstract FSFolder getDefaultFolder();
    public abstract List<FSElement> getFiles(Context c, FSFolder folder) throws Exception;
    public abstract int getIcon();
    public FSFolder getLastFolder(Context c) throws java.io.IOException { return null; }
    public abstract String getUID();
    public boolean hasDefaultFolder() { return true; }
    public abstract INIT initialize(Context c, boolean start) throws FSException;
    public boolean isInitializationCanceled() { return false; }
    public abstract boolean isInitialized(Context c);
    public abstract long lastModified(Context c, FSFile f) throws FSException;
    public void saveLastFolder(Context c, FSFolder f) throws java.io.IOException {}
    public abstract void unlink(Context c);
    public void updateLocalPath(Context c, FSFile f) {}
    public abstract void upload(Context c, FSFile f, UploadListener l) throws FSException;
}

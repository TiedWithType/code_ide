package com.aor.droidedit.fs.tasks.listeners;
public interface DownloadListener {
    void downloadFailed(com.aor.droidedit.fs.exception.FSException e);
    void downloadSuccessful();
    void progress(long a, long b);
}

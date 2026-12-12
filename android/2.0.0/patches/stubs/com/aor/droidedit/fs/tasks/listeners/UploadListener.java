package com.aor.droidedit.fs.tasks.listeners;
public interface UploadListener {
    void progress(long a, long b);
    void uploadFailed(com.aor.droidedit.fs.exception.FSException e);
    void uploadSuccessful();
}

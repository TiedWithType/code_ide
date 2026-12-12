// File system tasks (M2): replaces android.os.AsyncTask (deprecated). Same constructors as before; callers start a
// task with execute() (apply.py rewrites the old execute(Object[]) call sites).
package com.aor.droidedit.fs.tasks

import android.app.AlertDialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.aor.droidedit.fs.exception.FSException
import com.aor.droidedit.fs.implementation.FSElement
import com.aor.droidedit.fs.implementation.FSFile
import com.aor.droidedit.fs.implementation.FSFolder
import com.aor.droidedit.fs.implementation.FileSystem
import com.aor.droidedit.fs.tasks.listeners.CreateFolderListener
import com.aor.droidedit.fs.tasks.listeners.DownloadListener
import com.aor.droidedit.fs.tasks.listeners.FileExistsListener
import com.aor.droidedit.fs.tasks.listeners.FileListingListener
import com.aor.droidedit.fs.tasks.listeners.InitializationListener
import com.aor.droidedit.fs.tasks.listeners.ModifiedListener
import com.aor.droidedit.fs.tasks.listeners.UploadListener
import com.aor.droidedit.lib.R
import com.code.ide.compat.AppUi
import com.code.ide.compat.RetryListing
import com.code.ide.compat.StorageAccess
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Background work with the result delivered on the main thread. Tasks run one at a time, in order (as AsyncTask's
 * default serial executor did), so e.g. a save and the following modification check cannot overlap.
 */
abstract class FsTask<T> {
    @Volatile
    private var canceled = false

    protected open fun onPreExecute() {}
    protected abstract fun doInBackground(): T
    protected abstract fun onPostExecute(result: T)

    /** The result is dropped; work already running in the background is not interrupted. */
    fun cancel() {
        canceled = true
    }

    fun isCancelled(): Boolean = canceled

    /** Call on the main thread. */
    fun execute() {
        onPreExecute()
        background.execute {
            val result = doInBackground()
            main.execute { if (!canceled) onPostExecute(result) }
        }
    }

    companion object {
        internal const val TAG = "DroidEdit"

        /** Replaced by host tests (no Android main looper there). */
        @JvmStatic
        internal var background: Executor = Executors.newSingleThreadExecutor { r -> Thread(r, "fs-task").apply { isDaemon = true } }

        @JvmStatic
        internal var main: Executor = object : Executor {
            private val handler by lazy { Handler(Looper.getMainLooper()) }
            override fun execute(command: Runnable) {
                handler.post(command)
            }
        }
    }
}

class CreateFolderTask(
    private val mContext: Context,
    private val mFileSystem: FileSystem,
    private val mFolder: FSFolder,
    private val mName: String,
    private val mListener: CreateFolderListener,
) : FsTask<FSFolder?>() {
    override fun doInBackground(): FSFolder? = try {
        mFileSystem.createFolder(mContext, mFolder, mName)
    } catch (e: Exception) {
        Log.e(TAG, "createFolder", e)
        null
    }

    override fun onPostExecute(result: FSFolder?) {
        if (result != null) mListener.folderCreated(result) else mListener.failed()
    }
}

class DownloadFileTask(
    private val mContext: Context,
    private val mFileSystem: FileSystem,
    private val mFile: FSFile,
    private val mListener: DownloadListener,
) : FsTask<FSException?>() {
    private var ok = false

    override fun doInBackground(): FSException? = try {
        mFileSystem.download(mContext, mFile, mListener)
        mFile.isDownloaded = true
        ok = true
        null
    } catch (e: FSException) {
        Log.e(TAG, "download", e)
        e
    } catch (e: Exception) {
        Log.e(TAG, "download", e)
        null
    }

    override fun onPostExecute(result: FSException?) {
        if (ok) mListener.downloadSuccessful() else mListener.downloadFailed(result)
    }
}

class UploadFileTask(
    private val mContext: Context,
    private val mFileSystem: FileSystem,
    private val mFile: FSFile,
    private val mListener: UploadListener,
) : FsTask<FSException?>() {
    private var ok = false

    override fun doInBackground(): FSException? = try {
        mFileSystem.upload(mContext, mFile, mListener)
        ok = true
        null
    } catch (e: FSException) {
        Log.e(TAG, "upload", e)
        e
    } catch (e: Exception) {
        Log.e(TAG, "upload", e)
        null
    }

    override fun onPostExecute(result: FSException?) {
        if (ok) mListener.uploadSuccessful() else mListener.uploadFailed(result)
    }
}

class FileExistsTask(
    private val mContext: Context,
    private val mFileSystem: FileSystem,
    private val mFile: FSFile,
    private val mListener: FileExistsListener,
) : FsTask<Boolean>() {
    override fun doInBackground(): Boolean = try {
        mFileSystem.fileExists(mContext, mFile)
    } catch (e: Exception) {
        Log.e(TAG, "fileExists", e)
        false
    }

    override fun onPostExecute(result: Boolean) {
        if (result) mListener.fileExists() else mListener.noSuchFile()
    }
}

/** Last modification time of the original file, -1 when unknown. */
class ModifiedTask(
    private val mContext: Context,
    private val mFileSystem: FileSystem,
    private val mFile: FSFile,
    private val mListener: ModifiedListener,
) : FsTask<Long>() {
    override fun doInBackground(): Long = try {
        if (!mFileSystem.isInitialized(mContext)) mFileSystem.initialize(mContext, false)
        mFileSystem.lastModified(mContext, mFile)
    } catch (e: Exception) {
        -1L
    }

    override fun onPostExecute(result: Long) = mListener.fileModified(result)
}

/** Initializes a file system behind a cancelable "connecting" dialog; WAIT asks for the missing storage access. */
class InitializationTask(
    private val mContext: Context,
    private val mFileSystem: FileSystem,
    private val mStartAuthProcess: Boolean,
    private val mListener: InitializationListener,
) : FsTask<FileSystem.INIT>() {
    private var mDialog: AlertDialog? = null

    override fun onPreExecute() {
        mDialog = AppUi.show(
            AlertDialog.Builder(mContext)
                .setTitle(R.string.remote_connecting)
                .setMessage(R.string.remote_establishing_connection)
                .setOnCancelListener { mFileSystem.cancelInitialization() }
                .setNegativeButton(R.string.generic_cancel) { _, _ -> mFileSystem.cancelInitialization() })
    }

    override fun doInBackground(): FileSystem.INIT = try {
        mFileSystem.initialize(mContext, mStartAuthProcess)
    } catch (e: Exception) {
        Log.e(TAG, "initialize", e)
        FileSystem.INIT.FAILED
    }

    override fun onPostExecute(result: FileSystem.INIT) {
        try {
            mDialog?.takeIf { it.isShowing }?.dismiss()
        } catch (e: Exception) {
            // window already gone (activity finishing)
        }
        mListener.initializationResult(result)
        if (result == FileSystem.INIT.WAIT && StorageAccess.missing(mContext, mFileSystem) != 0) {
            StorageAccess.request(mContext, mFileSystem)
        }
    }
}

/**
 * Lists and sorts a folder. On failure caused by missing storage access it asks for access and retries afterwards
 * ([RetryListing]); otherwise the error message is shown.
 */
class ListFilesTask(
    private val mContext: Context,
    private val mFileSystem: FileSystem,
    private val mFolder: FSFolder,
    private val mListener: FileListingListener,
) : FsTask<List<FSElement>?>() {
    private var failure: String? = null

    override fun doInBackground(): List<FSElement>? = try {
        mFileSystem.getFiles(mContext, mFolder).also { mFileSystem.sortFiles(it) }
    } catch (e: Exception) {
        failure = e.message
        Log.e(TAG, "getFiles", e)
        null
    }

    override fun onPostExecute(result: List<FSElement>?) {
        if (result != null) {
            mListener.listingComplete(result)
            return
        }
        if (StorageAccess.missing(mContext, mFileSystem) != 0) {
            val activity = StorageAccess.activity(mContext)
            if (activity != null) {
                activity.setCompatAction(RetryListing(this))
                StorageAccess.request(mContext, mFileSystem)
                return
            }
        }
        failure?.let { Toast.makeText(mContext, it, Toast.LENGTH_LONG).show() }
        mListener.listingFailed()
    }

    fun cancelCompat() = mListener.listingFailed()

    fun retryCompat() = ListFilesTask(mContext, mFileSystem, mFolder, mListener).execute()
}

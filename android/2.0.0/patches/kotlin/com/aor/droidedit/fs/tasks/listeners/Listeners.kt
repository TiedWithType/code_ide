package com.aor.droidedit.fs.tasks.listeners

import com.aor.droidedit.fs.exception.FSException
import com.aor.droidedit.fs.implementation.FSElement
import com.aor.droidedit.fs.implementation.FSFolder
import com.aor.droidedit.fs.implementation.FileSystem

interface CreateFolderListener {
    fun failed()
    fun folderCreated(folder: FSFolder)
}

interface DownloadListener {
    fun downloadFailed(e: FSException?)
    fun downloadSuccessful()
    fun progress(done: Long, total: Long)
}

interface UploadListener {
    fun progress(done: Long, total: Long)
    fun uploadFailed(e: FSException?)
    fun uploadSuccessful()
}

interface FileExistsListener {
    fun fileExists()
    fun noSuchFile()
}

interface FileListingListener {
    fun listingComplete(files: List<FSElement>)
    fun listingFailed()
}

interface InitializationListener {
    fun initializationResult(result: FileSystem.INIT)
}

interface ModifiedListener {
    fun fileModified(time: Long)
}

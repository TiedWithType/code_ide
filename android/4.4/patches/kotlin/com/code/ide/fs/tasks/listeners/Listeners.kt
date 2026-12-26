package com.code.ide.fs.tasks.listeners

import com.code.ide.fs.exception.FSException
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem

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

package com.code.ide.fs.tasks

import com.code.ide.CodeActivity
import com.code.ide.fs.tasks.ListFilesTask

/**
 * Ponowienie listowania katalogu po nadaniu uprawnienia.
 */
class RetryListing(private val task: ListFilesTask) : CodeActivity.Action {
    fun cancel() = task.cancelCompat()
    override fun execute() = task.retryCompat()
}

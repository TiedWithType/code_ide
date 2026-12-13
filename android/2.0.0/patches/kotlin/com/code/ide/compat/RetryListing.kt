package com.code.ide.compat

import com.code.ide.CodeActivity
import com.code.ide.fs.tasks.ListFilesTask

/**
 * Ponowienie listowania katalogu po nadaniu uprawnienia.
 * 2026.12.13: interfejs CodeActivity$Action jest publiczny (łatka smali) – wcześniej ta klasa
 * z innego pakietu implementowała interfejs pakietowy, co ART odrzuca przy ładowaniu (IllegalAccessError).
 */
class RetryListing(private val task: ListFilesTask) : CodeActivity.Action {
    fun cancel() = task.cancelCompat()
    override fun execute() = task.retryCompat()
}

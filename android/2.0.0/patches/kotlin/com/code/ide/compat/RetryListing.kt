package com.code.ide.compat

import com.aor.droidedit.DroidEditActivity
import com.aor.droidedit.fs.tasks.ListFilesTask

/**
 * Ponowienie listowania katalogu po nadaniu uprawnienia.
 * 2026.12.13: interfejs DroidEditActivity$Action jest publiczny (łatka smali) – wcześniej ta klasa
 * z innego pakietu implementowała interfejs pakietowy, co ART odrzuca przy ładowaniu (IllegalAccessError).
 */
class RetryListing(private val task: ListFilesTask) : DroidEditActivity.Action {
    fun cancel() = task.cancelCompat()
    override fun execute() = task.retryCompat()
}

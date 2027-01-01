package com.code.ide.editor

import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.document.TabsFile
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog

/**
 * Stan aktywności: karty między uruchomieniami, punkt odzyskiwania, wyjście.
 */
object EditorState {
    /** Karty z ostatniego zapisu ([TabsFile]), także po obrocie i zabiciu procesu; brak → jedna pusta karta. */
    fun load(a: CodeActivity) {
        val tabs = TabsFile.read(a)
        val docs = tabs?.list ?: ArrayList()
        // karta bez treści (brak pliku wymiany): ostatnia zapisana wersja z dysku; bez niej znika – pusta nadpisałaby plik
        docs.removeAll { d ->
            d.textLost() && try { d.load(a); false } catch (e: Exception) {
                AppLog.w("CodeIDE", "karta bez treści", e)
                Notice.show(a, AppUi.text(a, "tab_lost", d.getName())); true
            }
        }
        if (docs.isEmpty()) docs.add(Document(a.applicationContext))
        a.openDocuments = docs
        a.currentDocument = (tabs?.current ?: 0).coerceIn(0, docs.size - 1)
    }

    /** Pliki tymczasowe zdalnych dokumentów (*.remote, *.tmp) w katalogu aplikacji. */
    fun removeTempFiles(a: CodeActivity) {
        a.filesDir?.listFiles()?.forEach { f ->
            if (f.absolutePath.endsWith(".remote") || f.absolutePath.endsWith(".tmp")) f.delete()
        }
    }

    /** Wyjście: przy niezapisanych zmianach pytanie, inaczej zapis stanu i zamknięcie. */
    fun exit(a: CodeActivity) {
        val changed = a.openDocuments.any { it.changed() }
        if (!changed) return close(a)
        Dialogs.confirm(a, AppUi.text(a, "exit_really"), AppUi.text(a, "exit_really_msg"), AppUi.text(a, "exit")) { close(a) }
    }

    private fun close(a: CodeActivity) {
        com.code.ide.tools.BunRun.current?.stop()
        com.code.ide.editor.CodeEngine.stop()
        FileActions.saveState(a)
        a.finish()
    }

    /** onResume: nowa intencja (inna niż startowa) i cykliczny punkt odzyskiwania oraz podpowiedzi edytora. */
    fun resume(a: CodeActivity) {
        a.mWaitingAction = null
        val i = a.intent
        if (i != null && i != a.initialIntent) IntentOpen.open(a, i)
        RecoveryTicker.start(a, a.textEditor) { checkpoint(a) }
        EditorAssist.start(a, a.textEditor)
        a.problems.resume()
        a.textEditor.scripts.reset()
        com.code.ide.browser.ResultsActivity.deliver(a)
        FileActions.verifyChanges(a)
        // powrót z Ustawień po imporcie/usunięciu trybu własnego: karta z trybem dobranym automatycznie koloruje się od nowa
        val gen = com.code.ide.syntax.ModeProvider.instance.generation
        if (seenGen != -1 && seenGen != gen) a.syntaxHighlight()
        seenGen = gen
    }

    private var seenGen = -1

    /** onPause/onDestroy: zatrzymanie zadań w tle i zapis stanu. */
    fun pause(a: CodeActivity) {
        EditorAssist.stop(a)
        com.code.ide.editor.CodeEngine.rest()
        a.problems.stop()
        RecoveryTicker.stop(a)
        EmmetBridge.cancel(a)
        FileActions.saveState(a)
        // STOR3: czyszczenie pamięci podręcznej nie usuwa kopii plików otwartych w kartach
        com.code.ide.files.AppSpace.openFiles = a.openDocuments.flatMap { d ->
            listOfNotNull(d.getFile()?.getPath(), d.getFile()?.localPath)
        }.toSet()
    }

    /** Duże zmienione karty najpierw zapisuje wątek w tle; [tries]: pisanie w trakcie zapisu odkłada punkt o kolejną próbę. */
    private fun checkpoint(a: CodeActivity, tries: Int = 3) {
        if (a.isFinishing || a.isDestroyed) return
        val big = a.openDocuments.filter { it.spillPending() }
        if (big.isNotEmpty() && tries > 0) {
            Thread({
                try { for (it in big) it.spillNow() } catch (e: OutOfMemoryError) { AppLog.e("CodeIDE", "checkpoint: OOM", e) }
                Ui.main.post { checkpoint(a, tries - 1) }
            }, "checkpoint").start()
            return
        }
        FileActions.saveState(a)
    }
}

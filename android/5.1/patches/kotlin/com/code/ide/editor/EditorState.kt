package com.code.ide.editor

import com.code.ide.CodeActivity

import com.code.ide.document.Document
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.editor.EditorAssist
import com.code.ide.emmet.EmmetBridge
import com.code.ide.document.RecoveryTicker
import com.code.ide.document.TabsFile

/**
 * Stan aktywności: karty między uruchomieniami, punkt odzyskiwania, wyjście.
 */
object EditorState {
    /** Karty z ostatniego zapisu ([TabsFile]), także po obrocie i zabiciu procesu; brak → jedna pusta karta. */
    @JvmStatic fun load(a: CodeActivity) {
        val tabs = TabsFile.read(a.applicationContext)
        val docs = tabs?.list ?: ArrayList()
        // karta bez treści (brak pliku wymiany): ostatnia zapisana wersja z dysku; bez niej znika – pusta nadpisałaby plik
        docs.removeAll { d ->
            d.textLost() && try { d.load(a, false); false } catch (e: Exception) { AppLog.w("CodeIDE", "karta bez treści", e); true }
        }
        if (docs.isEmpty()) docs.add(Document(a.applicationContext))
        a.openDocuments = docs
        a.currentDocument = (tabs?.current ?: 0).coerceIn(0, docs.size - 1)
    }

    /** Pliki tymczasowe zdalnych dokumentów (*.remote, *.tmp) w katalogu aplikacji. */
    @JvmStatic fun removeTempFiles(a: CodeActivity) {
        a.filesDir?.listFiles()?.forEach { f ->
            if (f.absolutePath.endsWith(".remote") || f.absolutePath.endsWith(".tmp")) f.delete()
        }
    }

    /** Wyjście: przy niezapisanych zmianach pytanie, inaczej zapis stanu i zamknięcie. */
    @JvmStatic fun exit(a: CodeActivity) {
        val changed = a.openDocuments.any { (it as Document).changed() }
        if (!changed) return close(a)
        AppUi.confirm(a, AppUi.text(a, "exit_really"), AppUi.text(a, "exit_really_msg"), AppUi.text(a, "exit")) { close(a) }
    }

    private fun close(a: CodeActivity) {
        com.code.ide.tools.BunRun.current?.stop()
        com.code.ide.tools.CodeEngine.stop()
        FileActions.saveState(a)
        a.finish()
    }

    /** onResume: nowa intencja (inna niż startowa) i cykliczny punkt odzyskiwania oraz podpowiedzi edytora. */
    @JvmStatic fun resume(a: CodeActivity) {
        a.mWaitingAction = null
        val i = a.intent
        if (i != null && i != a.initialIntent) IntentOpen.open(a, i)
        RecoveryTicker.start(a, a.textEditor) { checkpoint(a) }
        EditorAssist.start(a, a.textEditor)
        a.problems.resume()
        a.textEditor.scripts.reset()
        com.code.ide.files.ResultsActivity.deliver(a)
        // powrót z Ustawień po imporcie/usunięciu trybu własnego: karta z trybem dobranym automatycznie koloruje się od nowa
        val gen = com.code.ide.syntax.ModeProvider.instance.generation
        if (seenGen != -1 && seenGen != gen) a.syntaxHighlight()
        seenGen = gen
    }

    private var seenGen = -1

    /** onPause/onDestroy: zatrzymanie zadań w tle i zapis stanu. */
    @JvmStatic fun pause(a: CodeActivity) {
        EditorAssist.stop(a)
        com.code.ide.tools.CodeEngine.rest()
        a.problems.stop()
        RecoveryTicker.stop(a)
        EmmetBridge.cancel(a)
        FileActions.saveState(a)
        // STOR3: czyszczenie pamięci podręcznej nie usuwa kopii plików otwartych w kartach
        com.code.ide.storage.AppSpace.openFiles = a.openDocuments.flatMap { d ->
            listOfNotNull((d as? Document)?.getFile()?.getPath(), (d as? Document)?.getFile()?.localPath)
        }.toSet()
    }

    /** Duże zmienione karty najpierw zapisuje wątek w tle; [tries]: pisanie w trakcie zapisu odkłada punkt o kolejną próbę. */
    private fun checkpoint(a: CodeActivity, tries: Int = 3) {
        if (a.isFinishing || a.isDestroyed) return
        val big = a.openDocuments.filter { it is Document && it.spillPending() }
        if (big.isNotEmpty() && tries > 0) {
            Thread({
                try { for (it in big) (it as Document).spillNow() } catch (e: OutOfMemoryError) { AppLog.e("CodeIDE", "checkpoint: OOM", e) }
                Ui.main.post { checkpoint(a, tries - 1) }
            }, "checkpoint").start()
            return
        }
        FileActions.saveState(a)
    }
}

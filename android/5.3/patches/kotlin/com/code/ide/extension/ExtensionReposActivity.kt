package com.code.ide.extension

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Menu
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import com.code.ide.ui.AppUi
import com.code.ide.ui.Buttons
import com.code.ide.ui.Dialogs
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import com.code.ide.util.Config

/** Przeglądaj → Repozytoria: lista, dodawanie, zgoda na certyfikat i usuwanie. Spisy pobiera [ExtensionRepos]. */
class ExtensionReposActivity : ExtensionInstallActivity() {
    override val installs get() = false
    private val refresh = CatalogRefresh(this, ::rebuild)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = t("catalog_repos")
        showList()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean { refresh.add(menu); return true }
    override fun onDestroy() { refresh.stop(); super.onDestroy() }

    override fun rebuild() {
        if (!catalogsReady()) return
        list.removeAllViews()
        repositories()
        styleList()
    }

    private fun repositories() {
        row("add", t("catalog_repo_add"), t("catalog_repo_add_summary")) { add() }
        row("help", t("catalog_repo_help"), t("catalog_repo_help_summary")) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DOCS)).addCategory(Intent.CATEGORY_BROWSABLE)) }
            catch (e: android.content.ActivityNotFoundException) { toast(DOCS) }
        }
        header("catalog_repos")
        for (address in ExtensionRepos.all(this)) {
            val c = ExtensionRepos.cached(this, address)
            val locked = ExtensionRepos.trusted(this, address) == null
            val name = c?.title(address == ExtensionCatalog.DEFAULT) ?: ExtensionCatalog.label(address)
            val sub = when {
                locked -> t(if (ExtensionRepos.changed(this, address)) "catalog_cert_changed" else "catalog_cert_needed")
                c == null -> t("catalog_not_loaded")
                else -> c.description.ifEmpty { null }
            }
            row("cloud", name, sub, if (locked) removeButton(address) else toggle(address, name),
                click = { if (locked) review(address) else about(address, c) })
        }
        list.addView(ListRows.gap(this))
        note(t("catalog_foreign"))
    }

    /** Opis i podpis od autora, liczba rozszerzeń, a przy nich to, co da się sprawdzić: adres i odcisk zaakceptowanego certyfikatu. */
    private fun about(address: String, c: ExtensionCatalog?) {
        val print = ExtensionCert.display(ExtensionRepos.trusted(this, address) ?: return)
        val b = Dialogs.title(AlertDialog.Builder(this), c?.title(address == ExtensionCatalog.DEFAULT) ?: ExtensionCatalog.label(address)).setView(ListRows.dialog(this) {
            c?.description?.ifEmpty { null }?.let { addView(ListRows.note(context, it)) }
            addView(ListRows.row(context, "cloud", ExtensionCatalog.label(address), c?.signature?.ifEmpty { null }?.let { t("catalog_signature", it) }).view)
            if (c != null) addView(ListRows.row(context, "extension", t("catalog_count", c.entries.size), c.skipped.takeIf { it > 0 }?.let { t("catalog_skipped", it) }).view)
            addView(fingerprint(print))
        })
        if (address == ExtensionCatalog.DEFAULT) b.setPositiveButton(android.R.string.ok, null)
        else Dialogs.destructive(b.setNegativeButton(android.R.string.ok, null).setPositiveButton(t("extensions_remove_yes")) { _, _ -> confirmRemove(address) }, AlertDialog.BUTTON_POSITIVE)
        ask(b)
    }

    private fun fingerprint(print: String) =
        ListRows.row(this, "info", t("catalog_cert_print"), print).apply { sub.typeface = android.graphics.Typeface.MONOSPACE; sub.tag = AppUi.KEEP_FONT }.view

    /** Repozytorium bez zgody na certyfikat i tak nic nie daje – zamiast przełącznika ma usuwanie. */
    private fun removeButton(address: String) =
        ListRows.iconButton(this, "close", t("extensions_item_remove_title", ExtensionCatalog.label(address))) { confirmRemove(address) }

    private fun confirmRemove(address: String) {
        dialog = Dialogs.confirmDelete(this, t("catalog_repo_remove_title")) {
            ExtensionRepos.remove(this, address); rebuild()
        }
    }

    private fun toggle(address: String, name: String) = Buttons.switch(this).apply {
        isChecked = ExtensionRepos.isEnabled(context, address)
        contentDescription = name
        setOnCheckedChangeListener { _, on ->
            ExtensionRepos.setEnabled(context, address, on)
            if (on && ExtensionRepos.cached(context, address) == null) post { if (!isFinishing && !isDestroyed) refresh.start() }
        }
    }

    /** Praca w tle, wynik na wątku interfejsu, o ile okno [d] jest nadal otwarte (zamknięte = anulowane). */
    private fun check(d: AlertDialog, work: () -> Any, done: (Any) -> Unit) = Thread({
        val r = work()
        Ui.main.post { if (d.isShowing) done(r) }
    }, "ExtensionCatalogs").start()

    private fun problem(key: String) =
        ask(Dialogs.title(AlertDialog.Builder(this), t("catalog_err_title")).setMessage(t(key)).setPositiveButton(android.R.string.ok, null))

    /** Repozytorium bez zgody albo z innym certyfikatem niż zaakceptowany. */
    private fun review(address: String) {
        ask(Dialogs.title(AlertDialog.Builder(this), ExtensionCatalog.label(address)).setMessage(t("catalog_checking")).setNegativeButton(android.R.string.cancel, null))
        val d = dialog ?: return
        check(d, { ExtensionRepos.certificate(address) }) { r -> d.dismiss(); if (r is ExtensionCert) accept(address, r) else problem(r as String) }
    }

    /** Zgoda na certyfikat; dopiero po niej pobierany jest spis, a repozytorium zapisywane po sprawdzeniu podpisu. */
    private fun accept(address: String, cert: ExtensionCert) {
        val until = android.text.format.DateFormat.getMediumDateFormat(this).format(cert.expires)
        ask(Dialogs.title(AlertDialog.Builder(this), t("catalog_cert_title")).setView(ListRows.dialog(this) {
            addView(ListRows.row(context, "cloud", ExtensionCatalog.label(address), t("catalog_cert_until", until)).view)
            addView(fingerprint(cert.display()))
            if (ExtensionRepos.changed(context, address)) addView(ListRows.note(context, t("catalog_cert_changed_note")))
            addView(ListRows.note(context, t("catalog_cert_note")))
        })
            .setPositiveButton(t("catalog_cert_accept"), null).setNegativeButton(android.R.string.cancel, null))
        val d = dialog ?: return
        val ok = d.getButton(AlertDialog.BUTTON_POSITIVE)
        ok.setOnClickListener {
            ok.isEnabled = false; ok.text = t("catalog_checking")
            check(d, { ExtensionRepos.catalog(address, cert) }) { r ->
                d.dismiss()
                if (r is String) return@check problem(r)
                val (catalog, body) = r as Pair<*, *>
                ExtensionRepos.add(this, cert, catalog as ExtensionCatalog, body as String)
                rebuild()
            }
        }
    }

    /** Adres → certyfikat ([accept]); przy błędzie okno zostaje otwarte. */
    private fun add() {
        val input = EditText(this).apply {
            hint = t("catalog_repo_address")
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        }
        val hint = TextView(this).apply { text = t("catalog_repo_hint"); textSize = 13f; setPadding(0, 0, 0, dp(12)) }
        dialog = Dialogs.input(this, t("catalog_repo_add"), input, t("catalog_repo_add_yes"), note = hint) { d ->
            val ok = d.getButton(AlertDialog.BUTTON_POSITIVE)
            if (!ok.isEnabled) return@input
            val address = ExtensionCatalog.address(input.text.toString())
            val known = ExtensionRepos.all(this)
            val problem = when {
                address == null -> "catalog_err_address"
                known.any { it.equals(address, true) } -> "catalog_err_known"
                known.size > ExtensionRepos.MAX -> "catalog_err_many"
                else -> null
            }
            if (problem != null) { input.error = t(problem, ExtensionRepos.MAX); return@input }
            ok.isEnabled = false; ok.text = t("catalog_checking")
            check(d, { ExtensionRepos.certificate(address!!) }) { r ->
                if (r is ExtensionCert) { d.dismiss(); accept(address!!, r) }
                else { ok.isEnabled = true; ok.text = t("catalog_repo_add_yes"); input.error = t(r as String) }
            }
        }
    }

    private fun note(text: String) = list.addView(ListRows.note(this, text))

    private companion object {
        const val DOCS = "https://github.com/${Config.REPOSITORY}/blob/HEAD/${Config.Extensions.FOLDER}/${Config.Extensions.GUIDE}"
    }
}

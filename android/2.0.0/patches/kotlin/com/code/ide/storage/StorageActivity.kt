package com.code.ide.storage

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MenuItem
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.code.ide.ui.AppUi
import com.code.ide.storage.StorageAccess

/**
 * Ustawienia → Pamięć i foldery: stan dostępu do pamięci współdzielonej, foldery SAF
 * (dodawanie, własna nazwa, odłączanie) i informacja o pamięci aplikacji.
 */
class StorageActivity : Activity() {
    private lateinit var list: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = AppUi.text(this, "storage_title")
        actionBar?.setDisplayHomeAsUpEnabled(true)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(ScrollView(this).apply { addView(list) })
    }

    override fun onResume() {
        super.onResume()
        rebuild()
    }

    private fun rebuild() {
        list.removeAllViews()
        header("storage_shared")
        val granted = StorageAccess.hasStorage(this)
        row("ic_fs_local", AppUi.text(this, "storage_all_files"),
            AppUi.text(this, if (granted) "storage_all_files_on" else "storage_all_files_off")) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    .setData(Uri.fromParts("package", packageName, null)))
            } catch (e: RuntimeException) {
                Toast.makeText(this, AppUi.text(this, "storage_saf_unavailable"), Toast.LENGTH_LONG).show()
            }
        }

        header("storage_saf")
        val trees = SafTrees.list(this)
        if (trees.isEmpty()) note(AppUi.text(this, "storage_saf_empty"))
        for (tree in trees) {
            row("ic_fs_saf", SafTrees.label(this, tree), SafTrees.describe(tree), action = "ic_assist_close",
                onAction = { confirmRemove(tree) }) { rename(tree) }
        }
        if (trees.isNotEmpty()) note(AppUi.text(this, "storage_saf_rename_note"))
        row("ic_fs_saf_add", AppUi.text(this, "file_system_saf_add"), AppUi.text(this, "storage_saf_add_summary")) {
            StorageAccess.pickTree(this, null)
        }

        header("storage_app")
        row("ic_fs_app", AppUi.text(this, "file_system_app"), applicationInfo.dataDir, click = null)
        note(AppUi.text(this, "storage_app_note"))
        AppUi.applyFont(list)
    }

    private fun confirmRemove(tree: Uri) {
        AppUi.show(AppUi.destructive(AlertDialog.Builder(this), android.content.DialogInterface.BUTTON_POSITIVE)
            .setTitle(AppUi.text(this, "storage_saf_remove_title", SafTrees.label(this, tree)))
            .setMessage(AppUi.text(this, "storage_saf_remove_message"))
            .setPositiveButton(AppUi.text(this, "storage_saf_remove")) { _, _ -> SafTrees.remove(this, tree); rebuild() }
            .setNegativeButton(android.R.string.cancel, null))
    }

    /** Własna nazwa folderu na liście (np. „Termux” zamiast „home”); puste pole przywraca nazwę dostawcy. */
    private fun rename(tree: Uri) {
        val input = EditText(this).apply {
            setSingleLine()
            filters = arrayOf(android.text.InputFilter.LengthFilter(SafTrees.MAX_NAME))
            hint = SafTrees.providerLabel(this@StorageActivity, tree)
            setText(SafTrees.label(this@StorageActivity, tree))
            selectAll()
        }
        val pad = dp(20)
        val box = FrameLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(com.code.ide.ui.AppUi.labeled(input)) }
        var done = false
        fun save() {
            if (done) return
            done = true
            SafTrees.rename(this, tree, input.text.toString())
            rebuild()
        }
        val dialog = AppUi.show(AlertDialog.Builder(this)
            .setTitle(AppUi.text(this, "storage_saf_rename_title"))
            .setMessage(AppUi.text(this, "storage_saf_rename_message", SafTrees.providerLabel(this, tree)))
            .setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ -> save() }
            .setNegativeButton(android.R.string.cancel, null))
        // Enter z klawiatury fizycznej przychodzi dwa razy (KEY_DOWN i KEY_UP) – zapis raz, przy puszczeniu
        input.setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == KeyEvent.ACTION_UP) { save(); dialog.dismiss() }
            true
        }
        input.requestFocus()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    @Deprecated("Activity API")
    override fun onActivityResult(request: Int, code: Int, data: Intent?) {
        super.onActivityResult(request, code, data)
        if (StorageAccess.result(this, request, code, data)) rebuild()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun dp(v: Int) = (resources.displayMetrics.density * v + 0.5f).toInt()

    private fun color(name: String, attr: Int): Int {
        val id = AppUi.id(this, name, "color")
        if (id != 0) return getColor(id)
        val a = obtainStyledAttributes(intArrayOf(attr))
        return try { a.getColor(0, 0xFF888888.toInt()) } finally { a.recycle() }
    }

    private fun header(key: String) {
        list.addView(TextView(this).apply {
            text = AppUi.text(this@StorageActivity, key)
            textSize = 13f
            setTextColor(color("accent_primary", android.R.attr.colorAccent))
            setPadding(dp(16), dp(20), dp(16), dp(6))
        })
    }

    private fun note(text: String) {
        list.addView(TextView(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(color("text_secondary", android.R.attr.textColorSecondary))
            setPadding(dp(16), dp(4), dp(16), dp(8))
        })
    }

    private fun row(icon: String, title: String, sub: String?, action: String? = null, onAction: (() -> Unit)? = null,
                    click: (() -> Unit)?) {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(64)
            setPadding(dp(16), dp(8), dp(8), dp(8))
            if (click != null) {
                val a = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
                background = a.getDrawable(0); a.recycle()
                setOnClickListener { click() }
            }
        }
        val res = AppUi.id(this, icon, "drawable")
        if (res != 0) line.addView(ImageView(this).apply {
            setImageResource(res)
            imageTintList = android.content.res.ColorStateList.valueOf(color("text_secondary", android.R.attr.textColorSecondary))
        }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(24) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = title; textSize = 16f
            setTextColor(color("text_primary", android.R.attr.textColorPrimary))
        })
        if (!sub.isNullOrEmpty()) texts.addView(TextView(this).apply {
            text = sub; textSize = 13f
            setTextColor(color("text_secondary", android.R.attr.textColorSecondary))
            setTextIsSelectable(click == null)
        })
        line.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (action != null) {
            val a = AppUi.id(this, action, "drawable")
            if (a != 0) line.addView(ImageView(this).apply {
                setImageResource(a)
                contentDescription = AppUi.text(this@StorageActivity, "storage_saf_remove")
                imageTintList = android.content.res.ColorStateList.valueOf(color("text_secondary", android.R.attr.textColorSecondary))
                scaleType = ImageView.ScaleType.CENTER
                if (onAction != null) {
                    val b = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackgroundBorderless))
                    background = b.getDrawable(0); b.recycle()
                    setOnClickListener { onAction() }
                }
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        list.addView(line)
    }
}

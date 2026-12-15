package com.code.ide.document

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import java.util.WeakHashMap

/** Co 15 s zapisuje punkt kontrolny sesji, jeśli tekst się zmienił. */
class RecoveryTicker private constructor(
    private val activity: Activity,
    private val editor: EditText,
    private val save: Runnable,
) : TextWatcher, Runnable {
    private val handler = Handler(Looper.getMainLooper())
    private var dirty = true

    override fun run() {
        if (active[activity] !== this || activity.isFinishing) return
        if (dirty) {
            dirty = false
            save.run()
        }
        handler.postDelayed(this, PERIOD)
    }

    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { dirty = true }
    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
    override fun afterTextChanged(s: Editable?) {}

    companion object {
        private const val PERIOD = 15_000L
        private val active = WeakHashMap<Activity, RecoveryTicker>()

        @JvmStatic
        fun start(activity: Activity, editor: EditText?, save: Runnable) {
            stop(activity)
            if (editor == null) return
            val ticker = RecoveryTicker(activity, editor, save)
            active[activity] = ticker
            editor.addTextChangedListener(ticker)
            ticker.handler.postDelayed(ticker, PERIOD)
        }

        @JvmStatic
        fun stop(activity: Activity) {
            val ticker = active.remove(activity) ?: return
            ticker.handler.removeCallbacks(ticker)
            ticker.editor.removeTextChangedListener(ticker)
        }
    }
}

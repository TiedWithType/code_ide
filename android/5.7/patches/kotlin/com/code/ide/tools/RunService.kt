package com.code.ide.tools

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.code.ide.termux.TermuxSession
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog

/**
 * Powiadomienie o działającym poleceniu Buna; dotknięcie otwiera kartę terminala, gdzie można je zatrzymać. Usługa pierwszego planu, bo bez niej
 * Android zamraża aplikację w tle, a z nią serwer strony otwartej w przeglądarce. Znika z końcem polecenia albo procesu.
 * Krótkich poleceń nie widać: system pokazuje takie powiadomienie z opóźnieniem do 10 s.
 */
class RunService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val run = BunRun.current?.takeIf { it.running }
        if (run == null && TermuxSession.current == null) stopSelf()
        else try { startForeground(ID, notification(run)) } catch (e: RuntimeException) {
            AppLog.w("CodeIDE", "RunService", e)   // system odmówił: polecenie działa dalej, tylko bez powiadomienia
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** Aplikacja usunięta z listy ostatnich: nic nie zostaje w tle; usługa znika, gdy polecenie się skończy. */
    override fun onTaskRemoved(rootIntent: Intent?) = closed()

    /** [run] null – otwarty terminal Termuksa: bez usługi system zamknąłby go razem z aplikacją w tle. */
    private fun notification(run: BunRun?): Notification = (if (run != null) builder(this, AppUi.text(this, "run_still", run.command), AppUi.text(this, "run_tap_to_stop"))
        else builder(this, AppUi.text(this, "termux_still"), AppUi.text(this, "termux_still_note")))
        .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED)
        .setOngoing(true)
        .build()

    companion object {
        private const val CHANNEL = "run"
        private const val ID = 2
        private const val RESULT = 3

        /** Ekran z kartą terminala i jej zamknięcie razem z poleceniem; ustawia karta. */
        var screen: (Context) -> Intent = { Intent() }
        var closed: () -> Unit = {}

        private fun builder(c: Context, title: String, text: String): Notification.Builder {
            c.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, AppUi.text(c, "terminal_title"), NotificationManager.IMPORTANCE_LOW))
            return Notification.Builder(c, CHANNEL).setSmallIcon(Ui.drawable(c, "play")).setContentTitle(title).setContentText(text)
                .setContentIntent(PendingIntent.getActivity(c, 2, screen(c), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }

        /** Wynik polecenia, które skończyło się, gdy aplikacja była w tle; false = użytkownik nie pozwolił na powiadomienia. */
        fun result(c: Context, title: String, text: String): Boolean {
            val manager = c.getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled()) return false
            val notice = builder(c, title, text).setAutoCancel(true).build()
            if (manager.getNotificationChannel(CHANNEL).importance == NotificationManager.IMPORTANCE_NONE) return false
            manager.notify(RESULT, notice)
            return true
        }

        fun clear(c: Context) = c.getSystemService(NotificationManager::class.java).cancel(RESULT)

        /** Z widocznego ekranu, po starcie polecenia. */
        fun start(c: Context) {
            try { c.startService(Intent(c, RunService::class.java)) } catch (e: RuntimeException) { AppLog.w("CodeIDE", "RunService", e) }
        }

        fun stop(c: Context) { c.stopService(Intent(c, RunService::class.java)) }
    }
}

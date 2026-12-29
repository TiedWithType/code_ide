package com.code.ide.tools

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog

/**
 * Powiadomienie o działającym poleceniu Buna; dotknięcie otwiera [RunActivity], gdzie można je zatrzymać. Usługa pierwszego planu, bo bez niej
 * Android zamraża aplikację w tle, a z nią serwer strony otwartej w przeglądarce. Znika z końcem polecenia albo procesu.
 * Krótkich poleceń nie widać: system pokazuje takie powiadomienie z opóźnieniem do 10 s.
 */
class RunService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val run = BunRun.current?.takeIf { it.running }
        if (run == null) stopSelf()
        else try { startForeground(ID, notification(run)) } catch (e: RuntimeException) {
            AppLog.w("CodeIDE", "RunService", e)   // system odmówił: polecenie działa dalej, tylko bez powiadomienia
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun notification(run: BunRun): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, AppUi.text(this, "run_title"), NotificationManager.IMPORTANCE_LOW))
        val open = Intent(this, RunActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(Ui.drawable(this, "play"))
            .setContentTitle(AppUi.text(this, "run_still", run.command))
            .setContentText(AppUi.text(this, "run_tap_to_stop"))
            .setContentIntent(PendingIntent.getActivity(this, 2, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "run"
        private const val ID = 2

        /** Z widocznego ekranu, po starcie polecenia. */
        fun start(c: Context) {
            try { c.startService(Intent(c, RunService::class.java)) } catch (e: RuntimeException) { AppLog.w("CodeIDE", "RunService", e) }
        }

        fun stop(c: Context) { c.stopService(Intent(c, RunService::class.java)) }
    }
}

package com.code.ide.update

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.widget.Toast
import com.code.ide.CodeActivity
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui

/**
 * Wynik sesji instalacji ([Updater.commit]) i MY_PACKAGE_REPLACED (nieeksportowany odbiornik):
 * potwierdzenie systemowe, gdy Android go wymaga; błąd jako komunikat; po aktualizacji powiadomienie „otwórz”.
 */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STATUS -> when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION ->
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.let { confirm ->
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        // AUD3-10: z tła Android może zablokować start okna – wtedy powiadomienie; na pierwszym planie samo okno
                        val front = try { c.startActivity(confirm); foreground() } catch (e: RuntimeException) { false }
                        if (!front) post(c, AppUi.text(c, "update_confirm"), AppUi.text(c, "update_tap_to_confirm"),
                            PendingIntent.getActivity(c, 1, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                    }
                PackageInstaller.STATUS_SUCCESS -> Unit   // proces zaraz zostanie zamknięty; dalej MY_PACKAGE_REPLACED
                PackageInstaller.STATUS_FAILURE_ABORTED -> cancel(c)   // użytkownik anulował
                else -> {
                    cancel(c)
                    Toast.makeText(c, AppUi.text(c, "update_failed"), Toast.LENGTH_LONG).show()
                }
            }
            Intent.ACTION_MY_PACKAGE_REPLACED -> notifyUpdated(c)
        }
    }

    private fun notifyUpdated(c: Context) {
        val name = try { Updater.currentName(c) } catch (e: Exception) { "" }
        val open = PendingIntent.getActivity(c, 0, Intent(c, CodeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        post(c, AppUi.text(c, "update_done", name), AppUi.text(c, "update_tap_to_open"), open)
    }

    /** Jedno powiadomienie kanału „updates” (to samo id: potwierdzenie zastępuje „zaktualizowano” i odwrotnie). */
    private fun post(c: Context, title: String, text: String, pi: PendingIntent) {
        if (c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, AppUi.text(c, "update_title"), NotificationManager.IMPORTANCE_DEFAULT))
        nm.notify(NOTIFICATION, Notification.Builder(c, CHANNEL)
            .setSmallIcon(Ui.drawable(c, "ic_sheet_update"))
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build())
    }

    /** Proces na pierwszym planie (widoczne okno) – start okna potwierdzenia nie jest blokowany. */
    private fun foreground(): Boolean = android.app.ActivityManager.RunningAppProcessInfo().also {
        android.app.ActivityManager.getMyMemoryState(it)
    }.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    private fun cancel(c: Context) { c.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION) }

    companion object {
        const val ACTION_STATUS = "com.code.ide.update.STATUS"
        private const val CHANNEL = "updates"
        private const val NOTIFICATION = 0x5e1
    }
}

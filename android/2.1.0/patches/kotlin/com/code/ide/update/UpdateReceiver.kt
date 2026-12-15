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
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.let {
                        c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                PackageInstaller.STATUS_SUCCESS -> Unit   // proces zaraz zostanie zamknięty; dalej MY_PACKAGE_REPLACED
                PackageInstaller.STATUS_FAILURE_ABORTED -> Unit   // użytkownik anulował
                else -> Toast.makeText(c, AppUi.text(c, "update_failed"), Toast.LENGTH_LONG).show()
            }
            Intent.ACTION_MY_PACKAGE_REPLACED -> notifyUpdated(c)
        }
    }

    private fun notifyUpdated(c: Context) {
        if (c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, AppUi.text(c, "update_title"), NotificationManager.IMPORTANCE_DEFAULT))
        val name = try { Updater.currentName(c) } catch (e: Exception) { "" }
        val open = PendingIntent.getActivity(c, 0, Intent(c, CodeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(Ui.drawable(c, "ic_sheet_update"))
            .setContentTitle(AppUi.text(c, "update_done", name))
            .setContentText(AppUi.text(c, "update_tap_to_open"))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIFICATION, n)
    }

    companion object {
        const val ACTION_STATUS = "com.code.ide.update.STATUS"
        private const val CHANNEL = "updates"
        private const val NOTIFICATION = 0x5e1
    }
}

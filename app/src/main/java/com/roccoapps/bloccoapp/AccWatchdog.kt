package com.roccoapps.bloccoapp

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Oppo/Xiaomi spengono i servizi di Accessibilità quando "puliscono" le app.
 * Con il permesso WRITE_SECURE_SETTINGS (dato una volta via adb) lo riaccendiamo da soli;
 * senza, mostriamo una notifica per riattivarlo con un tocco.
 */
object AccWatchdog {
    const val PERM = "android.permission.WRITE_SECURE_SETTINGS"
    private const val CH = "acc_off"
    private const val NOTIF_ID = 77

    fun command(ctx: Context) = "adb shell pm grant ${ctx.packageName} $PERM"

    fun canFix(ctx: Context) = ctx.checkSelfPermission(PERM) == PackageManager.PERMISSION_GRANTED

    /** true se l'Accessibilità è (o è stata rimessa) attiva. */
    fun ensure(ctx: Context): Boolean {
        if (BlockAccessibilityService.isEnabled(ctx)) { cancelNotice(ctx); return true }
        if (canFix(ctx)) {
            val ok = runCatching {
                val me = ComponentName(ctx, BlockAccessibilityService::class.java).flattenToString()
                val cr = ctx.contentResolver
                val cur = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                val list = cur.split(':').filter { it.isNotBlank() && !it.equals(me, true) } + me
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.joinToString(":"))
                Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            }.isSuccess
            if (ok) {
                val n = (Prefs.diag(ctx, "acc_fixes")?.toIntOrNull() ?: 0) + 1
                Prefs.setDiag(ctx, "acc_fixes", n.toString())
                Prefs.setDiag(ctx, "acc_fix_last", System.currentTimeMillis().toString())
                cancelNotice(ctx)
                return true
            }
        }
        notice(ctx)
        return false
    }

    private fun notice(ctx: Context) = runCatching {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Blocco disattivato", NotificationManager.IMPORTANCE_HIGH))
        val pi = PendingIntent.getActivity(
            ctx, 0, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = android.app.Notification.Builder(ctx, CH)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Blocco App è stato disattivato dal telefono")
            .setContentText("Tocca per riattivarlo in Accessibilità")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        nm.notify(NOTIF_ID, n)
    }

    private fun cancelNotice(ctx: Context) = runCatching {
        ctx.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
    }
}

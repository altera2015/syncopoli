package org.amoradi.syncopoli.sync

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.data.RunRecord
import org.amoradi.syncopoli.ui.MainActivity
import org.amoradi.syncopoli.ui.formatBytes
import org.amoradi.syncopoli.ui.formatDuration
import org.amoradi.syncopoli.ui.formatRate

object Notifications {
    const val CHANNEL_PROGRESS = "sync_progress"
    const val CHANNEL_PROBLEMS = "sync_problems"
    const val ID_PROGRESS = 1
    private const val ID_PROBLEM_BASE = 1000

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, context.getString(R.string.notif_channel_progress), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.notif_channel_progress_desc)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PROBLEMS, context.getString(R.string.notif_channel_problems), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.notif_channel_problems_desc)
            }
        )
    }

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun cancelIntent(context: Context) = PendingIntent.getBroadcast(
        context, 0, Intent(context, CancelReceiver::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    fun progress(context: Context, live: LiveSync?): Notification {
        val b = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openApp(context))
            .addAction(0, context.getString(R.string.notif_cancel), cancelIntent(context))
        if (live == null) {
            return b.setContentTitle(context.getString(R.string.notif_starting)).setProgress(0, 0, true).build()
        }
        b.setContentTitle(
            if (live.count > 1) context.getString(R.string.notif_batch, live.profile, live.index, live.count) else live.profile
        )
        when (live.phase) {
            Phase.CONNECTING -> b.setContentText(context.getString(R.string.notif_connecting)).setProgress(0, 0, true)
            Phase.CHECKING -> b.setContentText(context.getString(R.string.notif_comparing)).setProgress(0, 0, true)
            Phase.TRANSFERRING -> {
                val parts = mutableListOf<String>()
                live.percent?.let { parts += "$it%" }
                live.bytesPerSecond?.takeIf { it > 0 }?.let { parts += formatRate(it) }
                live.etaSeconds?.let { parts += context.getString(R.string.live_time_left, formatDuration(it)) }
                b.setContentText(parts.joinToString(" · "))
                live.bytesTotal?.let { total ->
                    b.setSubText(context.getString(R.string.live_bytes_of, formatBytes(live.bytesDone), formatBytes(total)))
                }
                live.currentFile?.let { b.setStyle(NotificationCompat.BigTextStyle().bigText("${parts.joinToString(" · ")}\n${it.substringAfterLast('/')}")) }
                if (live.percent != null) b.setProgress(100, live.percent, false) else b.setProgress(0, 0, true)
            }
        }
        return b.build()
    }

    fun problem(context: Context, run: RunRecord) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val n = NotificationCompat.Builder(context, CHANNEL_PROBLEMS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_problem_title, run.profile, run.title))
            .setContentText(run.hint ?: context.getString(R.string.notif_tap_for_log))
            .setStyle(NotificationCompat.BigTextStyle().bigText(run.hint ?: context.getString(R.string.notif_tap_for_log)))
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        NotificationManagerCompat.from(context).notify(ID_PROBLEM_BASE + run.profile.hashCode() % 1000, n)
    }
}

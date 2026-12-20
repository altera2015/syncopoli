package org.amoradi.syncopoli.sync

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import org.amoradi.syncopoli.data.Outcome
import org.amoradi.syncopoli.data.Repo
import org.amoradi.syncopoli.data.Trigger

/**
 * Runs a batch of profiles. Every sync goes through here, manual or scheduled, so there is one
 * code path and one notification. It asks to run as a foreground service, so long syncs aren't
 * stopped after WorkManager's 10 minute limit.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo() = foregroundInfo(null)

    private fun foregroundInfo(live: LiveSync?): ForegroundInfo {
        val n = Notifications.progress(applicationContext, live)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(Notifications.ID_PROGRESS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(Notifications.ID_PROGRESS, n)
        }
    }

    override suspend fun doWork(): Result {
        val trigger = Trigger.valueOf(inputData.getString(KEY_TRIGGER) ?: Trigger.MANUAL.name)
        val names = inputData.getStringArray(KEY_PROFILES)?.toList()
        val settings = Repo.settings.current
        val all = Repo.profiles.profiles.value
        val profiles = if (names.isNullOrEmpty()) all else names.mapNotNull { n -> all.firstOrNull { it.name == n } }
        if (profiles.isEmpty()) return Result.success()

        // Only syncs started by the user in the app skip the conditions: any app on the phone can
        // send the external trigger, and it must not get around "Wi-Fi only" or "only while charging".
        if (trigger != Trigger.MANUAL) {
            val blocker = Conditions.blocker(applicationContext, settings, external = trigger == Trigger.EXTERNAL)
            if (blocker != null) {
                LiveStatus.setWaiting(Waiting(blocker))
                return Result.success()
            }
        }
        LiveStatus.setWaiting(null)

        var foreground = true
        try {
            setForeground(foregroundInfo(null))
        } catch (e: Exception) {
            foreground = false
            // Android 12+ refuses foreground services started from the background unless the app is
            // exempt from battery optimisation. The sync still runs, but may be stopped after 10 minutes;
            // rsync picks up where it left off next time.
            Log.w(TAG, "Running without foreground service: ${e.message}")
        }

        val wakeLock = applicationContext.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "syncopoli:sync")
        wakeLock.acquire(6 * 60 * 60 * 1000L)
        try {
            coroutineScope {
                val updater = launch {
                    LiveStatus.live.collect { live ->
                        if (foreground) {
                            try { setForeground(foregroundInfo(live)) } catch (_: Exception) {}
                        } else {
                            postProgress(live)
                        }
                        delay(1000) // the notification doesn't need more than one update a second
                    }
                }
                val batch = launch {
                    val runner = RsyncRunner(applicationContext)
                    profiles.forEachIndexed { i, p ->
                        val run = runner.run(p, Repo.settings.current, trigger, i + 1, profiles.size)
                        if (run.outcome == Outcome.FAILED || run.outcome == Outcome.WARNING && trigger != Trigger.MANUAL) {
                            Notifications.problem(applicationContext, run)
                        }
                    }
                }
                active = batch
                batch.join() // returns normally when the user cancels the batch
                active = null
                updater.cancel()
            }
        } finally {
            LiveStatus.set(null)
            if (!foreground) NotificationManagerCompat.from(applicationContext).cancel(Notifications.ID_PROGRESS)
            if (wakeLock.isHeld) wakeLock.release()
        }
        return Result.success()
    }

    @SuppressLint("MissingPermission")
    private fun postProgress(live: LiveSync?) {
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) NotificationManagerCompat.from(applicationContext).notify(Notifications.ID_PROGRESS, Notifications.progress(applicationContext, live))
    }

    companion object {
        private const val TAG = "SyncWorker"

        /** The batch running in this process, so it can be stopped without cancelling its work request. */
        @Volatile
        var active: Job? = null
        const val KEY_TRIGGER = "trigger"
        const val KEY_PROFILES = "profiles"

        fun input(trigger: Trigger, profiles: List<String>?) = workDataOf(
            KEY_TRIGGER to trigger.name,
            KEY_PROFILES to profiles?.toTypedArray(),
        )
    }
}

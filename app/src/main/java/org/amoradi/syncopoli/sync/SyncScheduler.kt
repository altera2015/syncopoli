package org.amoradi.syncopoli.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.amoradi.syncopoli.data.Repo
import org.amoradi.syncopoli.data.Settings
import org.amoradi.syncopoli.data.Trigger
import java.util.concurrent.TimeUnit

object SyncScheduler {
    private const val TAG = "sync"
    private const val NOW = "sync-now"
    private const val PERIODIC = "sync-periodic"

    /** Runs the given profiles, or all of them, now. Queues behind a sync that is already running. */
    fun runNow(context: Context, profiles: List<String>? = null, trigger: Trigger = Trigger.MANUAL) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(SyncWorker.input(trigger, profiles))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    /** (Re)creates the periodic sync from the settings. Safe to call often. */
    fun schedule(context: Context, s: Settings = Repo.settings.current) {
        val wm = WorkManager.getInstance(context)
        if (s.frequencyHours <= 0) {
            wm.cancelUniqueWork(PERIODIC)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (s.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresCharging(s.chargerOnly)
            .build()
        val req = PeriodicWorkRequestBuilder<SyncWorker>(s.frequencyHours.toLong(), TimeUnit.HOURS)
            // Otherwise the first automatic sync starts the moment the schedule is created.
            .setInitialDelay(s.frequencyHours.toLong(), TimeUnit.HOURS)
            .setConstraints(constraints)
            .setInputData(SyncWorker.input(Trigger.SCHEDULED, null))
            .addTag(TAG)
            .build()
        wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /**
     * Stops whatever is syncing now and clears the queue of manual syncs. The automatic schedule is
     * left alone: cancelling its work request would remove it, and re-adding it would start a sync at once.
     */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(NOW)
        SyncWorker.active?.cancel()
    }

    /** Next automatic run, in epoch millis, if one is scheduled. */
    fun nextScheduledRun(context: Context): Flow<Long?> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(PERIODIC).map { infos ->
            infos.firstOrNull { it.state == WorkInfo.State.ENQUEUED }?.nextScheduleTimeMillis
                ?.takeIf { it != Long.MAX_VALUE }
        }

    /** True while a sync is queued or running. */
    fun busy(context: Context): Flow<Boolean> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(NOW).map { infos ->
            infos.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
        }
}

class CancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = SyncScheduler.cancel(context)
}

/** `am broadcast -a org.amoradi.syncopoli.SYNC_PROFILE --es profile_name NAME`, as in the original app. */
class ExternalTriggerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val name = intent.getStringExtra("profile_name")
        if (name != null && Repo.profiles.find(name) == null) return
        SyncScheduler.runNow(context, name?.let { listOf(it) }, Trigger.EXTERNAL)
    }

    companion object {
        const val ACTION = "org.amoradi.syncopoli.SYNC_PROFILE"
    }
}

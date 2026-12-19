package org.amoradi.syncopoli

import android.app.Application
import org.amoradi.syncopoli.data.Repo
import org.amoradi.syncopoli.sync.Notifications
import org.amoradi.syncopoli.sync.SyncScheduler

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        Notifications.createChannels(this)
        SyncScheduler.schedule(this)
    }
}

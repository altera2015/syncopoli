package org.amoradi.syncopoli

import android.app.Application
import org.amoradi.syncopoli.data.Repo
import org.amoradi.syncopoli.sync.Notifications
import org.amoradi.syncopoli.sync.SyncScheduler
import org.amoradi.syncopoli.ui.Units

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        Units.init(this)
        Notifications.createChannels(this)
        SyncScheduler.schedule(this)
    }
}

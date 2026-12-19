package org.amoradi.syncopoli.data

import android.content.Context

/** App-wide stores, created once in [org.amoradi.syncopoli.App]. */
object Repo {
    lateinit var settings: SettingsStore
        private set
    lateinit var profiles: ProfileStore
        private set

    fun init(context: Context) {
        if (::settings.isInitialized) return
        settings = SettingsStore(context)
        profiles = ProfileStore(context)
    }
}

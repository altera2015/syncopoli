package org.amoradi.syncopoli.data

import android.content.Context

/** Small UI choices that should survive restarts, such as setup cards the user turned down. */
class UiPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)

    fun isDismissed(card: String) = prefs.getBoolean("dismissed_$card", false)
    fun dismiss(card: String) = prefs.edit().putBoolean("dismissed_$card", true).apply()

    companion object {
        const val CARD_NOTIFICATIONS = "notifications"
        const val CARD_BACKGROUND = "background"
    }
}

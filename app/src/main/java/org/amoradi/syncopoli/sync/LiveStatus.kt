package org.amoradi.syncopoli.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class Phase {
    /** Starting rsync and connecting to the server. */
    CONNECTING,
    /** Both sides are listing and comparing files. */
    CHECKING,
    TRANSFERRING,
}

/** What a running sync is doing right now. Shared by the UI and the notification. */
data class LiveSync(
    val profile: String,
    /** Position of this profile in the current batch, from 1. */
    val index: Int,
    val count: Int,
    val phase: Phase = Phase.CONNECTING,
    val startedAt: Long = System.currentTimeMillis(),
    val percent: Int? = null,
    val bytesDone: Long = 0,
    /** Estimated from rsync's percentage, which counts unchanged files as done. */
    val bytesTotal: Long? = null,
    val bytesPerSecond: Double? = null,
    val etaSeconds: Long? = null,
    val filesTransferred: Int = 0,
    val filesChecked: Int? = null,
    val filesTotal: Int? = null,
    val currentFile: String? = null,
)

/** Why the last automatic sync didn't run, for the home screen. */
data class Waiting(val reason: String, val at: Long = System.currentTimeMillis())

object LiveStatus {
    private val _live = MutableStateFlow<LiveSync?>(null)
    val live: StateFlow<LiveSync?> = _live.asStateFlow()

    private val _waiting = MutableStateFlow<Waiting?>(null)
    val waiting: StateFlow<Waiting?> = _waiting.asStateFlow()

    fun set(value: LiveSync?) { _live.value = value }
    fun update(f: (LiveSync) -> LiveSync) { _live.value?.let { _live.value = f(it) } }
    fun setWaiting(value: Waiting?) { _waiting.value = value }
}

package org.amoradi.syncopoli.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

enum class Direction {
    /** Phone to server. */
    OUTGOING,
    /** Server to phone. */
    INCOMING,
}

@Serializable
data class Profile(
    val name: String,
    val sources: List<String>,
    val destination: String,
    val rsyncOptions: String = "",
    val direction: Direction = Direction.OUTGOING,
)

enum class Outcome { SUCCESS, WARNING, FAILED, CANCELLED }

enum class Trigger { MANUAL, SCHEDULED, EXTERNAL }

@Serializable
data class RunRecord(
    val profile: String,
    val trigger: Trigger,
    val startedAt: Long,
    val endedAt: Long,
    val outcome: Outcome,
    val exitCode: Int,
    /** One line for lists, e.g. "Synced 12 files" or "Server refused the SSH key". */
    val title: String,
    /** What to do about it, for failures. */
    val hint: String? = null,
    val filesTransferred: Int? = null,
    val bytesTransferred: Long? = null,
    val totalFiles: Int? = null,
    /** The server's key was unknown or changed: the app offers to check it. */
    val hostKeyProblem: Boolean = false,
) {
    /** Also recognises records saved before [hostKeyProblem] existed, by their English titles. */
    val isHostKeyProblem: Boolean
        get() = hostKeyProblem || title in LEGACY_HOST_KEY_TITLES
}

private val LEGACY_HOST_KEY_TITLES = setOf(
    "The server's identity changed", "The server's identity isn't trusted yet", "The server's host key changed",
)

/** Profiles and run history, kept as JSON files in app storage. */
class ProfileStore(private val dir: File) {
    constructor(context: Context) : this(context.filesDir)

    private val profilesFile = File(dir, "profiles.json")
    private val historyFile = File(dir, "history.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private val _profiles = MutableStateFlow(load<List<Profile>>(profilesFile) ?: emptyList())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    private val _history = MutableStateFlow(load<List<RunRecord>>(historyFile) ?: emptyList())
    /** Newest first. */
    val history: StateFlow<List<RunRecord>> = _history.asStateFlow()

    fun find(name: String) = _profiles.value.firstOrNull { it.name == name }

    @Synchronized
    fun upsert(profile: Profile, oldName: String? = null) {
        val key = oldName ?: profile.name
        val list = _profiles.value.toMutableList()
        val i = list.indexOfFirst { it.name == key }
        if (i >= 0) list[i] = profile else list.add(profile)
        save(list.sortedBy { it.name.lowercase() })
        if (oldName != null && oldName != profile.name) {
            _history.value = _history.value.map { if (it.profile == oldName) it.copy(profile = profile.name) else it }
            saveHistory()
            LogFiles.rename(dir, oldName, profile.name)
        }
    }

    @Synchronized
    fun delete(name: String) {
        save(_profiles.value.filterNot { it.name == name })
        _history.value = _history.value.filterNot { it.profile == name }
        saveHistory()
        LogFiles.file(dir, name).delete()
    }

    fun uniqueName(base: String): String {
        if (find(base) == null) return base
        var n = 1
        while (find("$base (copy $n)") != null) n++
        return "$base (copy $n)"
    }

    @Synchronized
    fun record(run: RunRecord) {
        _history.value = (listOf(run) + _history.value).take(MAX_HISTORY)
        saveHistory()
    }

    fun historyFor(name: String) = _history.value.filter { it.profile == name }
    fun lastRun(name: String) = _history.value.firstOrNull { it.profile == name }

    private fun save(list: List<Profile>) {
        _profiles.value = list
        writeAtomically(profilesFile, json.encodeToString(list))
    }

    private fun saveHistory() = writeAtomically(historyFile, json.encodeToString(_history.value))

    private inline fun <reified T> load(f: File): T? = try {
        if (f.exists()) json.decodeFromString<T>(f.readText()) else null
    } catch (e: Exception) {
        null
    }

    private fun writeAtomically(f: File, text: String) {
        val tmp = File(f.path + ".tmp")
        tmp.writeText(text)
        tmp.renameTo(f)
    }

    companion object {
        const val MAX_HISTORY = 300
    }
}

/** One log file per profile holding the output of its latest run. */
object LogFiles {
    fun file(filesDir: File, profile: String): File {
        val safe = profile.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(File(filesDir, "logs").apply { mkdirs() }, "$safe-${profile.hashCode().toUInt()}.log")
    }

    fun rename(filesDir: File, from: String, to: String) {
        file(filesDir, from).takeIf { it.exists() }?.renameTo(file(filesDir, to))
    }
}

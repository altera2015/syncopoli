package org.amoradi.syncopoli.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class Protocol { SSH, Rsync }

/** Global settings. Stored under the original Syncopoli preference keys so exports stay compatible. */
data class Settings(
    val protocol: Protocol = Protocol.SSH,
    val serverAddress: String = "",
    val port: Int = 22,
    val username: String = "",
    val sshPassword: String = "",
    val privateKeyPath: String = "",
    val rsyncPassword: String = "",
    val rsyncOptions: String = DEFAULT_RSYNC_OPTIONS,
    /** Hours between automatic syncs; 0 turns them off. */
    val frequencyHours: Int = 8,
    val wifiOnly: Boolean = false,
    val chargerOnly: Boolean = false,
    /** Semicolon-separated network names; empty means any Wi-Fi network. */
    val wifiNames: String = "",
    val asRoot: Boolean = false,
) {
    val isServerConfigured get() = serverAddress.isNotBlank() && username.isNotBlank()
    val wifiNameList get() = wifiNames.split(';').map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val DEFAULT_RSYNC_OPTIONS = "-vrlt --no-perms"
    }
}

/**
 * Settings in SharedPreferences. The SSH and rsync passwords are stored encrypted with [cipher];
 * plain-text passwords left by older versions (or the original app) are encrypted on first start.
 */
class SettingsStore(
    private val prefs: SharedPreferences,
    private val cipher: SecretCipher,
    private val keyReadable: (String) -> Boolean = { File(it).canRead() },
) {
    constructor(context: Context) : this(context.getSharedPreferences("settings", Context.MODE_PRIVATE), KeystoreCipher())

    init {
        migratePlainSecrets()
    }

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    val current get() = _settings.value

    fun update(transform: (Settings) -> Settings) {
        val next = transform(_settings.value)
        write(next)
        _settings.value = next
    }

    private fun read(): Settings = with(prefs) {
        Settings(
            protocol = if (getString(KEY_PROTOCOL, "SSH") == "Rsync") Protocol.Rsync else Protocol.SSH,
            serverAddress = getString(KEY_SERVER_ADDRESS, "")!!,
            port = getString(KEY_PORT, "22")!!.toIntOrNull() ?: 22,
            username = getString(KEY_USERNAME, "")!!,
            sshPassword = secret(KEY_SSH_PASSWORD),
            privateKeyPath = getString(KEY_PRIVATE_KEY, "")!!,
            rsyncPassword = secret(KEY_RSYNC_PASSWORD),
            rsyncOptions = getString(KEY_OPTIONS, Settings.DEFAULT_RSYNC_OPTIONS)!!,
            frequencyHours = getString(KEY_FREQUENCY, "8")!!.toIntOrNull() ?: 0,
            wifiOnly = getBoolean(KEY_WIFI_ONLY, false),
            chargerOnly = getBoolean(KEY_CHARGER_ONLY, false),
            wifiNames = getString(KEY_WIFI_NAME, "")!!,
            asRoot = getBoolean(KEY_AS_ROOT, false),
        )
    }

    private fun write(s: Settings) {
        prefs.edit()
            .putString(KEY_PROTOCOL, s.protocol.name)
            .putString(KEY_SERVER_ADDRESS, s.serverAddress)
            .putString(KEY_PORT, s.port.toString())
            .putString(KEY_USERNAME, s.username)
            .putString(KEY_SSH_PASSWORD, seal(s.sshPassword))
            .putString(KEY_PRIVATE_KEY, s.privateKeyPath)
            .putString(KEY_RSYNC_PASSWORD, seal(s.rsyncPassword))
            .putString(KEY_OPTIONS, s.rsyncOptions)
            .putString(KEY_FREQUENCY, s.frequencyHours.toString())
            .putBoolean(KEY_WIFI_ONLY, s.wifiOnly)
            .putBoolean(KEY_CHARGER_ONLY, s.chargerOnly)
            .putString(KEY_WIFI_NAME, s.wifiNames)
            .putBoolean(KEY_AS_ROOT, s.asRoot)
            .apply()
    }

    /** Raw key/value access for the export format, which mirrors the original preference keys. */
    fun exportValues(): Map<String, Any> =
        // Passwords stay on the phone: the export is a plain file, often saved to shared storage.
        (EXPORT_KEYS - SECRET_KEYS).associateWith { k ->
            if (k in BOOLEAN_KEYS) prefs.getBoolean(k, false) else prefs.getString(k, "")!!
        }

    fun importValues(values: Map<String, Any>) {
        val e = prefs.edit()
        for ((k, v) in values) {
            if (k !in EXPORT_KEYS) continue
            // Store each key with the type read() expects, whatever the file holds: a mismatch
            // would crash every later start.
            if (k == KEY_PRIVATE_KEY) {
                // A path from another install (the original app, another phone) points at a file
                // this app can't read. Keep the current key then; the user imports it again.
                if (v is String && v.isNotEmpty() && keyReadable(v)) e.putString(k, v)
            } else if (k in BOOLEAN_KEYS) {
                val on = v == true || v == "true"
                // A file can't switch on running as root; that stays a choice made in Settings.
                if (k == KEY_AS_ROOT && on && !prefs.getBoolean(k, false)) continue
                e.putBoolean(k, on)
            } else if (k in SECRET_KEYS) {
                // Exports from the original app carry passwords in plain text.
                if (v is String) e.putString(k, seal(v))
            } else if (v is String || v is Number) {
                e.putString(k, v.toString())
            }
        }
        e.apply()
        _settings.value = read()
    }

    private fun seal(plain: String) = if (plain.isEmpty()) "" else cipher.encrypt(plain)

    /** A stored password: decrypted, or a legacy plain-text value as is. Unreadable ones read as empty. */
    private fun secret(key: String): String {
        val stored = prefs.getString(key, "") ?: ""
        return when {
            stored.isEmpty() -> ""
            SecretCipher.isEncrypted(stored) -> cipher.decrypt(stored) ?: ""
            else -> stored
        }
    }

    private fun migratePlainSecrets() {
        val plain = SECRET_KEYS.mapNotNull { k ->
            prefs.getString(k, "")?.takeIf { it.isNotEmpty() && !SecretCipher.isEncrypted(it) }?.let { k to it }
        }
        if (plain.isEmpty()) return
        val e = prefs.edit()
        for ((k, v) in plain) e.putString(k, cipher.encrypt(v))
        e.apply()
    }

    companion object {
        const val KEY_SERVER_ADDRESS = "pref_key_server_address"
        const val KEY_PROTOCOL = "pref_key_protocol"
        const val KEY_USERNAME = "pref_key_username"
        const val KEY_OPTIONS = "pref_key_options"
        const val KEY_PRIVATE_KEY = "pref_key_private_key"
        const val KEY_PORT = "pref_key_port"
        const val KEY_FREQUENCY = "pref_key_frequency"
        const val KEY_RSYNC_PASSWORD = "pref_key_rsync_password"
        const val KEY_SSH_PASSWORD = "pref_key_ssh_password"
        const val KEY_WIFI_ONLY = "pref_key_wifi_only"
        const val KEY_WIFI_NAME = "pref_key_wifi_name"
        const val KEY_AS_ROOT = "pref_key_as_root"
        const val KEY_CHARGER_ONLY = "pref_key_charger_only"

        val BOOLEAN_KEYS = setOf(KEY_WIFI_ONLY, KEY_AS_ROOT, KEY_CHARGER_ONLY)
        val SECRET_KEYS = setOf(KEY_RSYNC_PASSWORD, KEY_SSH_PASSWORD)
        val EXPORT_KEYS = listOf(
            KEY_SERVER_ADDRESS, KEY_PROTOCOL, KEY_USERNAME, KEY_RSYNC_PASSWORD, KEY_OPTIONS,
            KEY_PRIVATE_KEY, KEY_PORT, KEY_FREQUENCY, KEY_SSH_PASSWORD, KEY_WIFI_ONLY,
            KEY_WIFI_NAME, KEY_AS_ROOT, KEY_CHARGER_ONLY,
        )
    }
}

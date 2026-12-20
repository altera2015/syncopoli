package org.amoradi.syncopoli.sync

import android.content.Context
import org.amoradi.syncopoli.data.Settings
import java.io.File

/** Locations of the bundled programs (rsync, dropbear's ssh and dropbearconvert) and of ssh's home directory. */
class Tools(context: Context) {
    private val nativeDir = File(context.applicationInfo.nativeLibraryDir)
    val rsync = File(nativeDir, "librsync.so")
    val ssh = File(nativeDir, "libssh.so")
    val keyConvert = File(nativeDir, "libdropbearconvert.so")

    /** Dropbear keeps known_hosts under $HOME/.ssh. */
    val home: File = context.filesDir
    val sshDir = File(home, ".ssh")
    val knownHosts = File(sshDir, "known_hosts")
    val importedKey = File(sshDir, "id_imported")

    fun ensureSshDir() {
        sshDir.mkdirs()
        if (!knownHosts.exists()) knownHosts.createNewFile()
    }

    fun environment(settings: Settings, env: MutableMap<String, String>) {
        env["HOME"] = home.path
        if (settings.protocol == org.amoradi.syncopoli.data.Protocol.Rsync && settings.rsyncPassword.isNotEmpty()) {
            env["RSYNC_PASSWORD"] = settings.rsyncPassword
        }
        if (settings.protocol == org.amoradi.syncopoli.data.Protocol.SSH && settings.privateKeyPath.isEmpty() &&
            settings.sshPassword.isNotEmpty()
        ) {
            env["DROPBEAR_PASSWORD"] = settings.sshPassword
        }
    }
}

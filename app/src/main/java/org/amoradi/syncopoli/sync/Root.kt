package org.amoradi.syncopoli.sync

import java.io.File

/** Whether this phone looks rooted, so "Run as root" is worth offering. */
object Root {
    /** Where Magisk, SuperSU and similar tools put `su`, plus everything on PATH. */
    private val FIXED_DIRS = listOf("/system/bin", "/system/xbin", "/sbin", "/su/bin", "/debug_ramdisk", "/system_ext/bin", "/vendor/bin")

    fun hasSu(path: String? = System.getenv("PATH"), dirs: List<String> = FIXED_DIRS): Boolean =
        (dirs + path.orEmpty().split(':').filter { it.isNotEmpty() }).distinct().any { File(it, "su").exists() }
}

package org.amoradi.syncopoli.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Settings export in the original Syncopoli format (version 2), so profiles move between the
 * original app and this one in both directions. Version 1 (a bare array of profiles) is
 * accepted on import.
 */
object ExportImport {
    fun export(settings: SettingsStore, profiles: List<Profile>): String {
        val globals = JSONObject()
        for ((k, v) in settings.exportValues()) globals.put(k, v)
        val list = JSONArray()
        for (p in profiles) {
            list.put(JSONObject().apply {
                put("name", p.name)
                put("sources", JSONArray(p.sources))
                put("destination", p.destination)
                put("rsync_options", p.rsyncOptions)
                put("direction", p.direction.name)
            })
        }
        return JSONObject().put("version", 2).put("globals", globals).put("profiles", list).toString(2)
    }

    data class Imported(val globals: Map<String, Any>?, val profiles: List<Profile>)

    /** @throws IllegalArgumentException when the text is not a Syncopoli export. */
    fun parse(text: String): Imported {
        val trimmed = text.trim()
        if (trimmed.startsWith("[")) return Imported(null, parseProfiles(JSONArray(trimmed)))
        val obj = JSONObject(trimmed)
        val version = obj.optInt("version", -1)
        require(version == 2) { "Unsupported export version $version" }
        val g = obj.getJSONObject("globals")
        val globals = g.keys().asSequence().associateWith { g.get(it) }
        return Imported(globals, parseProfiles(obj.getJSONArray("profiles")))
    }

    private fun parseProfiles(arr: JSONArray): List<Profile> = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        val sources = o.optJSONArray("sources")?.let { s -> (0 until s.length()).map { s.getString(it) } }
            ?: listOf(o.getString("source"))
        Profile(
            name = o.getString("name"),
            sources = sources,
            destination = o.getString("destination"),
            rsyncOptions = o.optString("rsync_options", ""),
            direction = if (o.optString("direction") == "INCOMING") Direction.INCOMING else Direction.OUTGOING,
        )
    }
}

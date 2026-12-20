package org.amoradi.syncopoli.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProfileStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun run(profile: String, outcome: Outcome = Outcome.SUCCESS, at: Long = 0) =
        RunRecord(profile, Trigger.MANUAL, at, at + 1000, outcome, 0, "Up to date")

    @Test
    fun savesAndReloadsProfilesSortedByName() {
        val store = ProfileStore(tmp.root)
        store.upsert(Profile("b", listOf("/b"), "B"))
        store.upsert(Profile("A", listOf("/a"), "A"))
        assertEquals(listOf("A", "b"), ProfileStore(tmp.root).profiles.value.map { it.name })
    }

    @Test
    fun renameMovesHistory() {
        val store = ProfileStore(tmp.root)
        store.upsert(Profile("old", listOf("/x"), "y"))
        store.record(run("old"))
        store.upsert(Profile("new", listOf("/x"), "y"), oldName = "old")
        assertNull(store.find("old"))
        assertEquals(1, store.historyFor("new").size)
        assertEquals(1, ProfileStore(tmp.root).historyFor("new").size)
    }

    @Test
    fun deleteRemovesProfileAndHistory() {
        val store = ProfileStore(tmp.root)
        store.upsert(Profile("p", listOf("/x"), "y"))
        store.record(run("p"))
        store.delete("p")
        assertNull(store.find("p"))
        assertTrue(store.historyFor("p").isEmpty())
    }

    @Test
    fun historyIsNewestFirstAndCapped() {
        val store = ProfileStore(tmp.root)
        repeat(ProfileStore.MAX_HISTORY + 5) { store.record(run("p", at = it.toLong())) }
        assertEquals(ProfileStore.MAX_HISTORY, store.historyFor("p").size)
        assertEquals((ProfileStore.MAX_HISTORY + 4).toLong(), store.historyFor("p").first().startedAt)
    }

    @Test
    fun uniqueNameAddsCopySuffix() {
        val store = ProfileStore(tmp.root)
        assertEquals("p", store.uniqueName("p"))
        store.upsert(Profile("p", listOf("/x"), "y"))
        assertEquals("p (copy 1)", store.uniqueName("p"))
        store.upsert(Profile("p (copy 1)", listOf("/x"), "y"))
        assertEquals("p (copy 2)", store.uniqueName("p"))
    }

    @Test
    fun corruptFilesStartEmptyInsteadOfCrashing() {
        tmp.newFile("profiles.json").writeText("{not json")
        assertTrue(ProfileStore(tmp.root).profiles.value.isEmpty())
    }

    @Test
    fun logFileNamesAreSafeAndDistinct() {
        val a = LogFiles.file(tmp.root, "../../etc/passwd")
        val b = LogFiles.file(tmp.root, "Camera roll")
        assertEquals(tmp.root.resolve("logs").canonicalPath, a.parentFile!!.canonicalPath)
        assertTrue(b.name.startsWith("Camera_roll-"))
        assertTrue(LogFiles.file(tmp.root, "a/b") != LogFiles.file(tmp.root, "a_b"))
    }
}

package org.amoradi.syncopoli.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RootTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun findsSuOnThePath() {
        val bin = tmp.newFolder("bin")
        assertFalse(Root.hasSu(path = bin.path, dirs = emptyList()))
        bin.resolve("su").writeText("")
        assertTrue(Root.hasSu(path = "/nonexistent:${bin.path}", dirs = emptyList()))
    }

    @Test
    fun findsSuInAFixedDirectory() {
        val dir = tmp.newFolder("xbin")
        dir.resolve("su").writeText("")
        assertTrue(Root.hasSu(path = null, dirs = listOf(dir.path)))
    }
}

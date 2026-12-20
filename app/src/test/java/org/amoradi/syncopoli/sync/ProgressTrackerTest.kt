package org.amoradi.syncopoli.sync

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ProgressTrackerTest {
    private var now = 0L
    private val tracker = ProgressTracker { now }
    private val live get() = LiveStatus.live.value!!

    @Before fun start() = LiveStatus.set(LiveSync("p", 1, 1))
    @After fun stop() = LiveStatus.set(null)

    private fun progress(bytes: Long, percent: Int, rate: Double = 1e6, transferred: Int? = null, total: Int? = null) =
        ProgressLine(bytes, percent, rate, transferred, toCheck = total?.let { 0 }, totalFiles = total, listComplete = total != null)

    @Test
    fun publishesTotalsAndEta() {
        now = 1000
        tracker.onProgress(progress(50_000_000, 50, rate = 10e6, transferred = 3, total = 10))
        assertEquals(50, live.percent)
        assertEquals(100_000_000L, live.bytesTotal)
        assertEquals(5L, live.etaSeconds)
        assertEquals(3, live.filesTransferred)
        assertEquals(10, live.filesTotal)
        assertEquals(Phase.TRANSFERRING, live.phase)
    }

    @Test
    fun noTotalBelowFivePercent() {
        now = 1000
        tracker.onProgress(progress(1_000_000, 2))
        assertNull(live.bytesTotal)
        assertNull(live.etaSeconds)
    }

    @Test
    fun throttlesButKeepsTheFileCountAndAlwaysPublishesTheEnd() {
        now = 1000
        tracker.onProgress(progress(10, 10, transferred = 1))
        now = 1100
        tracker.onProgress(progress(20, 20, transferred = 2)) // within 250 ms: not published
        assertEquals(10, live.percent)
        now = 1150
        tracker.onProgress(progress(100, 100, transferred = 3)) // 100% always published
        assertEquals(100, live.percent)
        assertEquals(3, live.filesTransferred)
    }

    @Test
    fun fileCountNeverGoesBackwards() {
        now = 1000
        tracker.onProgress(progress(10, 10, transferred = 5))
        now = 2000
        tracker.onProgress(progress(20, 20, transferred = null))
        assertEquals(5, live.filesTransferred)
    }

    @Test
    fun rateIsSmoothed() {
        now = 1000
        tracker.onProgress(progress(10, 10, rate = 1000.0 * 1024))
        now = 2000
        tracker.onProgress(progress(20, 20, rate = 2000.0 * 1024))
        assertEquals((1000 * 0.7 + 2000 * 0.3) * 1024, live.bytesPerSecond!!, 0.01)
    }

    @Test
    fun fileNamesBecomeTheCurrentFileButStatusLinesDoNot() {
        tracker.onLine("DCIM/IMG_0001.jpg")
        assertEquals("DCIM/IMG_0001.jpg", live.currentFile)
        for (l in listOf("sending incremental file list", "DCIM/", "Number of files: 3", "rsync error: x", " 1,024 100%")) tracker.onLine(l)
        assertEquals("DCIM/IMG_0001.jpg", live.currentFile)
    }
}

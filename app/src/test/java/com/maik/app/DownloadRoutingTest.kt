package com.maik.app

import com.maik.app.data.Download
import com.maik.app.data.DownloadEta
import com.maik.app.data.Effect
import com.maik.app.data.reduceDownload
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A download of one model used to take over the chat of another. */
class DownloadRoutingTest {

    private fun done(id: String) = Download.Done(File("$id.litertlm"), id)

    @Test
    fun `progress never changes the stage`() {
        assertEquals(Stage.Ready to Effect.None, reduceDownload(Stage.Ready, "e2b", Download.Progress(1, 2), false))
    }

    @Test
    fun `another model finishing leaves a ready chat alone`() {
        assertEquals(Stage.Ready to Effect.None, reduceDownload(Stage.Ready, "e2b", done("e4b"), false))
    }

    @Test
    fun `another model finishing while this screen showed a download re-checks the target`() {
        val downloading = Stage.Downloading(1, 2)
        assertEquals(downloading to Effect.LoadTarget, reduceDownload(downloading, "e2b", done("e4b"), false))
    }

    @Test
    fun `the target finishing on the setup screen opens a chat, elsewhere just loads`() {
        assertEquals(Effect.OpenChat, reduceDownload(Stage.Downloading(1, 2), "e2b", done("e2b"), true).second)
        assertEquals(Effect.LoadTarget, reduceDownload(Stage.Downloading(1, 2), "e2b", done("e2b"), false).second)
    }

    @Test
    fun `another model finishing on the setup screen never opens a chat`() {
        val downloading = Stage.Downloading(1, 2)
        assertEquals(downloading to Effect.LoadTarget, reduceDownload(downloading, "e2b", done("e4b"), true))
    }

    @Test
    fun `cancelling the target goes back to needing it`() {
        val failed = Download.Failed("e2b", "Cancelled", cancelled = true)
        assertEquals(Stage.NeedsModel to Effect.None, reduceDownload(Stage.Downloading(1, 2), "e2b", failed, false))
    }

    @Test
    fun `another model failing leaves a ready chat alone`() {
        assertEquals(Stage.Ready to Effect.None, reduceDownload(Stage.Ready, "e4b", Download.Failed("e2b", "boom"), false))
    }

    @Test
    fun `the target failing offers to continue`() {
        assertEquals(
            Stage.Broken("boom", "", Fix.RESUME_DOWNLOAD) to Effect.None,
            reduceDownload(Stage.Downloading(1, 2), "e2b", Download.Failed("e2b", "boom"), false)
        )
    }

    /* ---------- time left ---------- */

    @Test
    fun `no estimate until the rate has settled`() {
        val eta = DownloadEta()
        eta.add(0, 0)
        eta.add(1_000_000, 1_000)
        assertNull(eta.secondsLeft(100_000_000))
    }

    @Test
    fun `a steady rate gives the plain answer`() {
        val eta = DownloadEta()
        // 1 MB a second for ten seconds, 90 MB to go.
        for (s in 0..10) eta.add(s * 1_000_000L, s * 1_000L)
        assertEquals(90L, eta.secondsLeft(100_000_000))
    }

    @Test
    fun `one burst does not swing the estimate`() {
        val eta = DownloadEta()
        for (s in 0..10) eta.add(s * 1_000_000L, s * 1_000L)
        // Ten seconds' worth in one second. The raw rate would now promise 8 seconds.
        eta.add(20_000_000L, 11_000L)
        val left = eta.secondsLeft(100_000_000)!!
        assertTrue("left = $left", left > 25)
    }

    @Test
    fun `going backwards starts the estimate over`() {
        val eta = DownloadEta()
        for (s in 0..10) eta.add(s * 1_000_000L, s * 1_000L)
        eta.add(0, 11_000L)
        assertNull(eta.secondsLeft(100_000_000))
    }

    @Test
    fun `clearing forgets the rate, so a pause does not count as slow`() {
        val eta = DownloadEta()
        for (s in 0..10) eta.add(s * 1_000_000L, s * 1_000L)
        eta.clear()
        assertNull(eta.secondsLeft(100_000_000))
        // Picking up again needs to settle afresh before it says anything.
        eta.add(11_000_000L, 60_000L)
        eta.add(12_000_000L, 61_000L)
        assertNull(eta.secondsLeft(100_000_000))
    }

    @Test
    fun `nothing left means no time left, never a negative`() {
        val eta = DownloadEta()
        for (s in 0..10) eta.add(s * 1_000_000L, s * 1_000L)
        assertEquals(0L, eta.secondsLeft(10_000_000))
        assertEquals(0L, eta.secondsLeft(5_000_000))
    }
}

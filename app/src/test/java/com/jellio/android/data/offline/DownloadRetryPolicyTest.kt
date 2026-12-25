package com.jellio.android.data.offline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class DownloadRetryPolicyTest {
    @Test
    fun networkExceptionsAreTransient() {
        listOf(
            UnknownHostException("Unable to resolve host"),
            ConnectException("refused"),
            SocketTimeoutException("timeout"),
            SSLException("connection reset"),
            EOFException("unexpected end of stream"),
            IOException("unexpected end of stream"),
        ).forEach { assertEquals(it.toString(), FailureKind.TRANSIENT, classifyFailure(it)) }
    }

    @Test
    fun httpStatusSplit() {
        listOf(408, 429, 500, 502, 503, 504).forEach {
            assertEquals(it.toString(), FailureKind.TRANSIENT, classifyHttpStatus(it))
            assertEquals(FailureKind.TRANSIENT, classifyFailure(DownloadHttpException(it, "HTTP $it")))
        }
        listOf(400, 401, 403, 404, 410).forEach {
            assertEquals(it.toString(), FailureKind.PERMANENT, classifyHttpStatus(it))
            assertEquals(FailureKind.PERMANENT, classifyFailure(DownloadHttpException(it, "HTTP $it")))
        }
    }

    @Test
    fun permanentFailures() {
        assertEquals(FailureKind.PERMANENT, classifyFailure(IllegalArgumentException("Unsupported offline download kind: x")))
        assertEquals(FailureKind.PERMANENT, classifyFailure(PermanentDownloadException("No server configured")))
        assertEquals(FailureKind.PERMANENT, classifyFailure(FileNotFoundException("gone")))
        assertEquals(FailureKind.PERMANENT, classifyFailure(IOException("write failed: ENOSPC (No space left on device)")))
    }

    @Test
    fun causeChainIsInspected() {
        val wrapped = RuntimeException("wrapped", UnknownHostException("host"))
        assertEquals(FailureKind.TRANSIENT, classifyFailure(wrapped))
        assertEquals(FailureKind.TRANSIENT, classifyFailure(TransientDownloadException("busy")))
    }

    @Test
    fun backoffSchedule() {
        assertEquals(5_000L, DownloadBackoff.delayMs(1))
        assertEquals(15_000L, DownloadBackoff.delayMs(2))
        assertEquals(45_000L, DownloadBackoff.delayMs(3))
        assertEquals(120_000L, DownloadBackoff.delayMs(4))
        assertEquals(120_000L, DownloadBackoff.delayMs(20))
        assertEquals(5_000L, DownloadBackoff.delayMs(0))
    }

    @Test
    fun givesUpAfterEightAttemptsWithoutProgress() {
        val t = RetryTracker()
        repeat(8) { assertTrue(t.onTransientFailure(0L, true) is RetryDecision.Retry) }
        assertEquals(RetryDecision.GiveUp, t.onTransientFailure(0L, true))
    }

    @Test
    fun progressResetsCounter() {
        val t = RetryTracker()
        repeat(7) { t.onTransientFailure(100L, true) }
        val d = t.onTransientFailure(500L, true)
        assertEquals(RetryDecision.Retry(DownloadBackoff.delayMs(1)), d)
        assertEquals(1, t.attemptsWithoutProgress)
    }

    @Test
    fun offlineNeverGivesUp() {
        val t = RetryTracker()
        repeat(50) {
            assertEquals(RetryDecision.Retry(DownloadBackoff.capMs), t.onTransientFailure(0L, false))
        }
        assertEquals(0, t.attemptsWithoutProgress)
    }

    @Test
    fun delayGrowsWithAttempts() {
        val t = RetryTracker()
        assertEquals(RetryDecision.Retry(5_000L), t.onTransientFailure(0L, true))
        assertEquals(RetryDecision.Retry(15_000L), t.onTransientFailure(0L, true))
        assertEquals(RetryDecision.Retry(45_000L), t.onTransientFailure(0L, true))
        assertEquals(RetryDecision.Retry(120_000L), t.onTransientFailure(0L, true))
    }

    @Test
    fun busyWaitDoesNotCountAsAttempt() {
        val t = RetryTracker()
        repeat(20) {
            assertEquals(RetryDecision.Retry(15_000L), t.onTransientFailure(0L, true, countsAsAttempt = false))
        }
        assertEquals(0, t.attemptsWithoutProgress)
    }

    private fun c(id: String, transcode: Boolean = false, ready: Long = 0L) =
        SchedulerCandidate(id, transcode, ready)

    @Test
    fun oneParallelBehavesSequentially() {
        val q = listOf(c("a"), c("b"))
        assertEquals(listOf("a"), DownloadScheduler.selectStartable(q, 0, 0, 1, 10))
        assertEquals(emptyList<String>(), DownloadScheduler.selectStartable(q, 1, 0, 1, 10))
    }

    @Test
    fun directDownloadsFillTheBudget() {
        val q = listOf(c("a"), c("b"), c("c"), c("d"))
        assertEquals(listOf("a", "b"), DownloadScheduler.selectStartable(q, 0, 0, 2, 10))
        assertEquals(listOf("a", "b", "c"), DownloadScheduler.selectStartable(q, 0, 0, 3, 10))
        assertEquals(listOf("a"), DownloadScheduler.selectStartable(q, 2, 0, 3, 10))
    }

    @Test
    fun onlyOneTranscodeAtATime() {
        val q = listOf(c("t1", true), c("t2", true), c("d1"))
        assertEquals(listOf("t1", "d1"), DownloadScheduler.selectStartable(q, 0, 0, 3, 10))
        assertEquals(listOf("d1"), DownloadScheduler.selectStartable(q, 1, 1, 3, 10))
    }

    @Test
    fun transcodeDoesNotBlockDirectItemsBehindIt() {
        val q = listOf(c("t2", true), c("d1"))
        assertEquals(listOf("d1"), DownloadScheduler.selectStartable(q, 1, 1, 2, 10))
    }

    @Test
    fun waitingItemsAreSkipped() {
        val q = listOf(c("a", ready = 5_000), c("b"))
        assertEquals(listOf("b"), DownloadScheduler.selectStartable(q, 0, 0, 2, 1_000))
    }

    @Test
    fun parallelSettingIsClamped() {
        assertEquals(1, DownloadScheduler.clampParallel(0))
        assertEquals(3, DownloadScheduler.clampParallel(9))
        assertEquals(2, DownloadScheduler.clampParallel(2))
        val q = listOf(c("a"), c("b"), c("c"), c("d"))
        assertEquals(3, DownloadScheduler.selectStartable(q, 0, 0, 99, 10).size)
        assertEquals(1, DownloadScheduler.selectStartable(q, 0, 0, -4, 10).size)
    }

    @Test
    fun combinedProgressUsesBytesWhenSizesKnown() {
        val p = combinedProgressPercent(
            listOf(ProgressSample(500, 1000, 0.5f), ProgressSample(0, 3000, 0f)),
        )
        assertEquals(12, p)
    }

    @Test
    fun combinedProgressFallsBackToAverage() {
        val p = combinedProgressPercent(
            listOf(ProgressSample(0, 0, 0.5f), ProgressSample(10, 100, 1f)),
        )
        assertEquals(75, p)
        assertEquals(null, combinedProgressPercent(emptyList()))
    }
}

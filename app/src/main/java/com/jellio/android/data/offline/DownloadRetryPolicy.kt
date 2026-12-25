package com.jellio.android.data.offline

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Pure decisions for offline downloads; no Android classes so they stay unit-testable. */

enum class FailureKind { TRANSIENT, PERMANENT }

/** The server answered with an HTTP error status while downloading. */
class DownloadHttpException(val code: Int, message: String) : IOException(message)

/** A failure that is worth retrying, with an optional text for the queue row. */
class TransientDownloadException(
    message: String,
    val waitingText: String? = null,
    val countsAsAttempt: Boolean = true,
) : IOException(message)

/** A failure that retrying cannot fix. */
class PermanentDownloadException(message: String) : IOException(message)

fun classifyHttpStatus(code: Int): FailureKind = when {
    code == 408 || code == 425 || code == 429 -> FailureKind.TRANSIENT
    code in 500..599 -> FailureKind.TRANSIENT
    else -> FailureKind.PERMANENT
}

fun classifyFailure(throwable: Throwable): FailureKind {
    var current: Throwable? = throwable
    var depth = 0
    while (current != null && depth < 8) {
        when (current) {
            is PermanentDownloadException -> return FailureKind.PERMANENT
            is TransientDownloadException -> return FailureKind.TRANSIENT
            is DownloadHttpException -> return classifyHttpStatus(current.code)
            is retrofit2.HttpException -> return classifyHttpStatus(current.code())
            is java.io.FileNotFoundException -> return FailureKind.PERMANENT
            is UnknownHostException,
            is ConnectException,
            is NoRouteToHostException,
            is SocketTimeoutException,
            is SocketException,
            is SSLException,
            -> return FailureKind.TRANSIENT
            is IOException -> {
                if (isDiskFull(current)) return FailureKind.PERMANENT
                return FailureKind.TRANSIENT
            }
        }
        current = current.cause?.takeIf { it !== current }
        depth++
    }
    return FailureKind.PERMANENT
}

private fun isDiskFull(e: IOException): Boolean {
    val msg = e.message?.lowercase() ?: return false
    return "no space left" in msg || "enospc" in msg
}

object DownloadBackoff {
    const val MAX_ATTEMPTS_WITHOUT_PROGRESS = 8
    const val BUSY_RECHECK_MS = 15_000L
    private val STEPS_MS = longArrayOf(5_000L, 15_000L, 45_000L, 120_000L)

    /** Delay before retry number [attempt] (1-based); capped at the last step. */
    fun delayMs(attempt: Int): Long =
        STEPS_MS[(attempt - 1).coerceIn(0, STEPS_MS.lastIndex)]

    val capMs: Long get() = STEPS_MS.last()
}

sealed class RetryDecision {
    data class Retry(val delayMs: Long) : RetryDecision()
    object GiveUp : RetryDecision()
}

/**
 * Counts consecutive failed attempts that made no byte progress. While the device is
 * offline the counter does not grow, so a long outage never fails the download.
 */
class RetryTracker {
    private var bestBytes = -1L
    var attemptsWithoutProgress = 0
        private set

    fun onTransientFailure(bytesNow: Long, networkAvailable: Boolean, countsAsAttempt: Boolean = true): RetryDecision {
        if (bytesNow > bestBytes) {
            if (bestBytes >= 0L) attemptsWithoutProgress = 0
            bestBytes = bytesNow
        }
        if (!countsAsAttempt) return RetryDecision.Retry(DownloadBackoff.BUSY_RECHECK_MS)
        if (!networkAvailable) return RetryDecision.Retry(DownloadBackoff.capMs)
        attemptsWithoutProgress++
        if (attemptsWithoutProgress > DownloadBackoff.MAX_ATTEMPTS_WITHOUT_PROGRESS) return RetryDecision.GiveUp
        return RetryDecision.Retry(DownloadBackoff.delayMs(attemptsWithoutProgress))
    }

    fun reset() {
        bestBytes = -1L
        attemptsWithoutProgress = 0
    }
}

data class SchedulerCandidate(val id: String, val knownTranscode: Boolean, val readyAtMs: Long)

object DownloadScheduler {
    const val MIN_PARALLEL = 1
    const val MAX_PARALLEL = 3
    const val DEFAULT_PARALLEL = 2

    fun clampParallel(n: Int): Int = n.coerceIn(MIN_PARALLEL, MAX_PARALLEL)

    /**
     * Picks which queued items to start now. [candidates] are in queue order and exclude
     * items already running. Direct downloads fill the [maxParallel] budget; server-side
     * transcodes are limited to one at a time.
     */
    fun selectStartable(
        candidates: List<SchedulerCandidate>,
        runningCount: Int,
        runningTranscodes: Int,
        maxParallel: Int,
        nowMs: Long,
    ): List<String> {
        val limit = clampParallel(maxParallel)
        var running = runningCount
        var transcodes = runningTranscodes
        val picked = mutableListOf<String>()
        for (c in candidates) {
            if (running >= limit) break
            if (c.readyAtMs > nowMs) continue
            if (c.knownTranscode && transcodes >= 1) continue
            picked += c.id
            running++
            if (c.knownTranscode) transcodes++
        }
        return picked
    }
}

data class ProgressSample(val bytes: Long, val total: Long, val progress: Float)

/** Overall progress in 0..100 for the notification; null when nothing is active. */
fun combinedProgressPercent(samples: List<ProgressSample>): Int? {
    if (samples.isEmpty()) return null
    val allSized = samples.all { it.total > 0L }
    val ratio = if (allSized) {
        val total = samples.sumOf { it.total }
        samples.sumOf { it.bytes.coerceIn(0L, it.total) }.toDouble() / total.toDouble()
    } else {
        samples.sumOf { it.progress.coerceIn(0f, 1f).toDouble() } / samples.size
    }
    return (ratio * 100.0).toInt().coerceIn(0, 100)
}

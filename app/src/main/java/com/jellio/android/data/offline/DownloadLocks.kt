package com.jellio.android.data.offline

import android.content.Context
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log

/**
 * One shared partial wake lock and Wi-Fi lock for all running transfers. Acquired with the
 * first transfer, released with the last; the wake lock also carries a timeout as a safety net.
 */
class DownloadLocks(context: Context) {
    private val appContext = context.applicationContext
    private var holders = 0
    private var lastRenewAt = 0L
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Synchronized
    fun begin() {
        holders++
        if (holders == 1) acquire()
    }

    @Synchronized
    fun end() {
        if (holders > 0) holders--
        if (holders == 0) release()
    }

    /** Extends the wake lock timeout while transfers are still running. */
    @Synchronized
    fun renewIfDue() {
        if (holders == 0) return
        if (SystemClock.elapsedRealtime() - lastRenewAt < RENEW_EVERY_MS) return
        acquireWake()
    }

    private fun acquire() {
        acquireWake()
        try {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wifiLock == null) {
                @Suppress("DEPRECATION")
                wifiLock = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Jellio:downloads")
                    ?.apply { setReferenceCounted(false) }
            }
            wifiLock?.acquire()
        } catch (t: Throwable) {
            Log.w(TAG, "Wi-Fi lock unavailable", t)
        }
    }

    private fun acquireWake() {
        try {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (wakeLock == null) {
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Jellio:downloads")
                    ?.apply { setReferenceCounted(false) }
            }
            wakeLock?.acquire(WAKE_TIMEOUT_MS)
            lastRenewAt = SystemClock.elapsedRealtime()
        } catch (t: Throwable) {
            Log.w(TAG, "Wake lock unavailable", t)
        }
    }

    private fun release() {
        try {
            wakeLock?.takeIf { it.isHeld }?.release()
        } catch (_: Throwable) {
        }
        try {
            wifiLock?.takeIf { it.isHeld }?.release()
        } catch (_: Throwable) {
        }
    }

    private companion object {
        const val TAG = "DownloadLocks"
        const val WAKE_TIMEOUT_MS = 10L * 60L * 1000L
        const val RENEW_EVERY_MS = 5L * 60L * 1000L
    }
}

package com.dustline.game

import android.app.Activity
import android.os.Handler
import android.os.Looper
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration

/**
 * Thread-safe single initializer and shared fullscreen-ad guard for all AdMob formats.
 * Prevents concurrent MobileAds.initialize() races on release builds and coordinates
 * background music pausing/resuming across Rewarded, Interstitial, Rewarded Interstitial,
 * and App Open ads.
 */
object AdSdk {
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val waiters = ArrayList<() -> Unit>()
    private var started = false
    @Volatile var ready = false
        private set

    @Volatile var isFullscreenAdShowing = false
    @Volatile var lastFullscreenDismissedMs = 0L

    @Volatile var pauseMusic: (() -> Unit)? = null
    @Volatile var resumeMusic: (() -> Unit)? = null

    fun ensureInitialized(act: Activity, onReady: () -> Unit) {
        if (ready) {
            if (Looper.myLooper() == Looper.getMainLooper()) onReady() else main.post(onReady)
            return
        }
        var shouldStart = false
        synchronized(lock) {
            if (ready) {
                main.post(onReady)
                return
            }
            waiters.add(onReady)
            if (!started) {
                started = true
                shouldStart = true
            }
        }
        if (!shouldStart) return

        val appCtx = act.applicationContext
        Thread {
            try {
                MobileAds.setRequestConfiguration(
                    RequestConfiguration.Builder()
                        .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_T)
                        .build()
                )
                MobileAds.initialize(appCtx) {
                    val list: List<() -> Unit>
                    synchronized(lock) {
                        ready = true
                        list = ArrayList(waiters)
                        waiters.clear()
                    }
                    main.post { list.forEach { try { it() } catch (_: Throwable) {} } }
                }
            } catch (_: Throwable) {
                synchronized(lock) {
                    started = false
                }
            }
        }.start()
    }

    fun markFullscreenStarted() {
        isFullscreenAdShowing = true
        try { pauseMusic?.invoke() } catch (_: Throwable) {}
    }

    fun markFullscreenEnded() {
        isFullscreenAdShowing = false
        lastFullscreenDismissedMs = System.currentTimeMillis()
        try { resumeMusic?.invoke() } catch (_: Throwable) {}
    }
}

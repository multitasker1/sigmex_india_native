package com.dustline.game

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.appopen.AppOpenAd.AppOpenAdLoadCallback

/**
 * App Open Ad controller (AdMob unit: ca-app-pub-7233890075921654/3088010256).
 * Preloads cleanly after UMP consent and shows ONLY when returning from background
 * while not in live 3D combat and not colliding with another fullscreen ad.
 */
class AppOpenAdManager(private val act: Activity) {
    companion object {
        const val UNIT_ID = "ca-app-pub-7233890075921654/3088010256"
        private const val TAG = "SigmexAds"
        private const val EXPIRE_MS = 4L * 60L * 60_000L
        private const val COOLDOWN_MS = 60_000L
        private const val RETRY_MIN_MS = 20_000L
        private const val RETRY_MAX_MS = 5L * 60_000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var ad: AppOpenAd? = null
    private var loadedAt = 0L
    private var loading = false
    private var showing = false
    @Volatile private var sdkReady = false
    private var started = false
    private var retryMs = RETRY_MIN_MS
    private var lastShownMs = 0L

    private fun fresh() = ad != null && System.currentTimeMillis() - loadedAt < EXPIRE_MS

    fun start() {
        if (started) return
        started = true
        AdSdk.ensureInitialized(act) {
            sdkReady = true
            load()
        }
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        ad = null
        loading = false
    }

    fun load() {
        if (!sdkReady || loading || showing || fresh() || act.isDestroyed || act.isFinishing) return
        if (!ConsentManager.canRequestAds(act)) return
        ad = null
        loading = true
        try {
            AppOpenAd.load(act, UNIT_ID, AdRequest.Builder().build(), object : AppOpenAdLoadCallback() {
                override fun onAdLoaded(loaded: AppOpenAd) {
                    ad = loaded
                    loadedAt = System.currentTimeMillis()
                    loading = false
                    retryMs = RETRY_MIN_MS
                }
                override fun onAdFailedToLoad(e: LoadAdError) {
                    ad = null
                    loading = false
                    Log.d(TAG, "[app_open] no ad (code ${e.code}: ${e.message})")
                    handler.postDelayed({ load() }, retryMs)
                    retryMs = (retryMs * 2).coerceAtMost(RETRY_MAX_MS)
                }
            })
        } catch (_: Throwable) {
            loading = false
        }
    }

    fun showIfAvailable(canShowNow: () -> Boolean) {
        val now = System.currentTimeMillis()
        if (!sdkReady || showing || AdSdk.isFullscreenAdShowing || act.isDestroyed || act.isFinishing) return
        if (!ConsentManager.canRequestAds(act)) return
        if (now - AdSdk.lastFullscreenDismissedMs < 5_000L) return
        if (now - lastShownMs < COOLDOWN_MS) return
        if (!canShowNow()) return
        val a = ad
        if (a == null || !fresh()) {
            ad = null
            load()
            return
        }
        a.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                showing = false
                ad = null
                lastShownMs = System.currentTimeMillis()
                AdSdk.markFullscreenEnded()
                load()
            }
            override fun onAdFailedToShowFullScreenContent(e: AdError) {
                showing = false
                ad = null
                AdSdk.markFullscreenEnded()
                load()
            }
        }
        showing = true
        AdSdk.markFullscreenStarted()
        try {
            a.show(act)
        } catch (_: Throwable) {
            showing = false
            ad = null
            AdSdk.markFullscreenEnded()
            load()
        }
    }
}

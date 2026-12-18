package com.dustline.game

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback

/**
 * Full-screen Interstitial + Rewarded Interstitial ad controller:
 *  - INTERSTITIAL:          ca-app-pub-7233890075921654/1719088262 (warmup, win, loss)
 *  - REWARDED INTERSTITIAL: ca-app-pub-7233890075921654/6097316977 (lucky spin, mission claims, purchases)
 * Both preload in parallel and automatically fall back to each other if one isn't filled yet,
 * while guaranteeing user gameplay/rewards/purchases never block when offline or unfilled.
 */
class MatchAdManager(private val act: Activity) {
    companion object {
        const val UNIT_ID = "ca-app-pub-7233890075921654/1719088262"
        const val REWARDED_INTERSTITIAL_UNIT_ID = "ca-app-pub-7233890075921654/6097316977"
        private const val TAG = "SigmexAds"
        private const val EXPIRE_MS = 50L * 60_000L
        private const val RETRY_MIN_MS = 15_000L
        private const val RETRY_MAX_MS = 5L * 60_000L
    }

    private val handler = Handler(Looper.getMainLooper())

    private var interAd: InterstitialAd? = null
    private var interLoadedAt = 0L
    private var interLoading = false
    private var interRetryMs = RETRY_MIN_MS

    private var rewInterAd: RewardedInterstitialAd? = null
    private var rewInterLoadedAt = 0L
    private var rewInterLoading = false
    private var rewInterRetryMs = RETRY_MIN_MS

    private var showing = false
    @Volatile private var sdkReady = false
    private var started = false

    private fun freshInter() = interAd != null && System.currentTimeMillis() - interLoadedAt < EXPIRE_MS
    private fun freshRewInter() = rewInterAd != null && System.currentTimeMillis() - rewInterLoadedAt < EXPIRE_MS

    fun isReady(): Boolean = sdkReady && !showing && !AdSdk.isFullscreenAdShowing && (freshInter() || freshRewInter())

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
        interAd = null
        rewInterAd = null
        interLoading = false
        rewInterLoading = false
    }

    fun load() {
        loadInterstitial()
        loadRewardedInterstitial()
    }

    private fun loadInterstitial() {
        if (!sdkReady || interLoading || showing || freshInter() || act.isDestroyed || act.isFinishing) return
        if (!ConsentManager.canRequestAds(act)) return
        interAd = null
        interLoading = true
        try {
            InterstitialAd.load(act, UNIT_ID, AdRequest.Builder().build(), object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(a: InterstitialAd) {
                    interAd = a
                    interLoadedAt = System.currentTimeMillis()
                    interLoading = false
                    interRetryMs = RETRY_MIN_MS
                }
                override fun onAdFailedToLoad(e: LoadAdError) {
                    interAd = null
                    interLoading = false
                    Log.d(TAG, "[interstitial] no ad (code ${e.code}: ${e.message})")
                    handler.postDelayed({ loadInterstitial() }, interRetryMs)
                    interRetryMs = (interRetryMs * 2).coerceAtMost(RETRY_MAX_MS)
                }
            })
        } catch (_: Throwable) {
            interLoading = false
        }
    }

    private fun loadRewardedInterstitial() {
        if (!sdkReady || rewInterLoading || showing || freshRewInter() || act.isDestroyed || act.isFinishing) return
        if (!ConsentManager.canRequestAds(act)) return
        rewInterAd = null
        rewInterLoading = true
        try {
            RewardedInterstitialAd.load(act, REWARDED_INTERSTITIAL_UNIT_ID, AdRequest.Builder().build(), object : RewardedInterstitialAdLoadCallback() {
                override fun onAdLoaded(a: RewardedInterstitialAd) {
                    rewInterAd = a
                    rewInterLoadedAt = System.currentTimeMillis()
                    rewInterLoading = false
                    rewInterRetryMs = RETRY_MIN_MS
                }
                override fun onAdFailedToLoad(e: LoadAdError) {
                    rewInterAd = null
                    rewInterLoading = false
                    Log.d(TAG, "[rew_interstitial] no ad (code ${e.code}: ${e.message})")
                    handler.postDelayed({ loadRewardedInterstitial() }, rewInterRetryMs)
                    rewInterRetryMs = (rewInterRetryMs * 2).coerceAtMost(RETRY_MAX_MS)
                }
            })
        } catch (_: Throwable) {
            rewInterLoading = false
        }
    }

    fun show(): Boolean = showActionAd(preferRewardedInterstitial = false)

    fun showActionAd(preferRewardedInterstitial: Boolean = true, after: () -> Unit = {}): Boolean {
        if (!sdkReady || showing || AdSdk.isFullscreenAdShowing || act.isDestroyed || act.isFinishing || !ConsentManager.canRequestAds(act)) {
            if (!ConsentManager.canRequestAds(act)) ConsentManager.retryIfNeeded(act)
            if (sdkReady) load()
            after()
            return false
        }
        return if (preferRewardedInterstitial) {
            if (freshRewInter() && rewInterAd != null) showRewardedInterstitialInternal(after)
            else if (freshInter() && interAd != null) showInterstitialInternal(after)
            else { load(); after(); false }
        } else {
            if (freshInter() && interAd != null) showInterstitialInternal(after)
            else if (freshRewInter() && rewInterAd != null) showRewardedInterstitialInternal(after)
            else { load(); after(); false }
        }
    }

    private fun showInterstitialInternal(after: () -> Unit): Boolean {
        val a = interAd ?: run { after(); return false }
        a.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                showing = false
                interAd = null
                AdSdk.markFullscreenEnded()
                loadInterstitial()
                after()
            }
            override fun onAdFailedToShowFullScreenContent(e: AdError) {
                showing = false
                interAd = null
                AdSdk.markFullscreenEnded()
                loadInterstitial()
                after()
            }
        }
        showing = true
        AdSdk.markFullscreenStarted()
        return try {
            a.show(act)
            true
        } catch (_: Throwable) {
            showing = false
            interAd = null
            AdSdk.markFullscreenEnded()
            loadInterstitial()
            after()
            false
        }
    }

    private fun showRewardedInterstitialInternal(after: () -> Unit): Boolean {
        val a = rewInterAd ?: run { after(); return false }
        a.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                showing = false
                rewInterAd = null
                AdSdk.markFullscreenEnded()
                loadRewardedInterstitial()
                after()
            }
            override fun onAdFailedToShowFullScreenContent(e: AdError) {
                showing = false
                rewInterAd = null
                AdSdk.markFullscreenEnded()
                loadRewardedInterstitial()
                after()
            }
        }
        showing = true
        AdSdk.markFullscreenStarted()
        return try {
            a.show(act) { /* Rewarded interstitial impression completed */ }
            true
        } catch (_: Throwable) {
            showing = false
            rewInterAd = null
            AdSdk.markFullscreenEnded()
            loadRewardedInterstitial()
            after()
            false
        }
    }
}

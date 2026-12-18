package com.dustline.game

import android.app.Activity
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.OnUserEarnedRewardListener
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlin.random.Random

/**
 * Rewarded video ads (AdMob) using the real publisher Rewarded unit ID.
 * Used for Result "WATCH VIDEO 2X COINS" and Level Up "2X REWARD".
 */
class AdManager(private val act: Activity, unitIds: List<String>, private val slot: String) {
    companion object {
        const val REWARDED_UNIT_ID = "ca-app-pub-7233890075921654/4846805320"

        val DIAMOND_UNIT_IDS: List<String> = listOf(REWARDED_UNIT_ID)
        val COIN2X_UNIT_IDS: List<String> = listOf(REWARDED_UNIT_ID)
        val LEVELUP_UNIT_IDS: List<String> get() = COIN2X_UNIT_IDS

        const val REWARD_DIAMONDS = 5
        private const val TAG = "SigmexAds"
        private const val EXPIRE_MS = 50L * 60_000L
        private const val RETRY_MIN_MS = 15_000L
        private const val RETRY_MAX_MS = 5L * 60_000L
        private const val COOLDOWN_MS = 25_000L

        fun rollDiamonds(@Suppress("UNUSED_PARAMETER") rnd: Random = Random.Default): Int = REWARD_DIAMONDS
    }

    interface Listener {
        fun onReward(diamonds: Int)
        fun onClosed(rewarded: Boolean)
        fun onMessage(text: String)
    }

    private val ids: List<String> = unitIds.filter { it.startsWith("ca-app-pub-") && it.contains('/') }
    private val handler = Handler(Looper.getMainLooper())
    private var ad: RewardedAd? = null
    private var loadedAt = 0L
    private var loading = false
    private var showing = false
    @Volatile private var sdkReady = false
    private var started = false
    private var retryMs = RETRY_MIN_MS
    private var cooldownUntil = 0L

    private fun nextUnitId(): String = if (ids.isEmpty()) REWARDED_UNIT_ID else ids[0]

    fun isReady(): Boolean = sdkReady && !showing && !AdSdk.isFullscreenAdShowing && fresh() && System.currentTimeMillis() >= cooldownUntil

    fun start() {
        if (started || ids.isEmpty()) return
        started = true
        AdSdk.ensureInitialized(act) {
            sdkReady = true
            load()
        }
    }

    private fun fresh() = ad != null && System.currentTimeMillis() - loadedAt < EXPIRE_MS

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        ad = null
        loading = false
    }

    fun load() {
        if (ids.isEmpty() || !sdkReady || loading || showing || fresh() || act.isDestroyed || act.isFinishing) return
        if (!ConsentManager.canRequestAds(act)) return
        ad = null
        loading = true
        val unit = nextUnitId()
        Log.d(TAG, "[$slot] ad request -> $unit")
        try {
            RewardedAd.load(act, unit, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
                override fun onAdLoaded(a: RewardedAd) {
                    ad = a
                    loadedAt = System.currentTimeMillis()
                    loading = false
                    retryMs = RETRY_MIN_MS
                }
                override fun onAdFailedToLoad(e: LoadAdError) {
                    ad = null
                    loading = false
                    Log.d(TAG, "[$slot] no ad from $unit (code ${e.code}: ${e.message})")
                    handler.postDelayed({ load() }, retryMs)
                    retryMs = (retryMs * 2).coerceAtMost(RETRY_MAX_MS)
                }
            })
        } catch (_: Throwable) {
            loading = false
        }
    }

    private fun online(): Boolean = try {
        val cm = act.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Throwable) { true }

    fun show(l: Listener) {
        if (showing || AdSdk.isFullscreenAdShowing) return
        if (ids.isEmpty()) { l.onMessage("VIDEO NOT AVAILABLE YET"); return }
        val wait = cooldownUntil - System.currentTimeMillis()
        if (wait > 0L) { l.onMessage("NEXT VIDEO IN ${(wait + 999L) / 1000L}s"); return }
        if (!sdkReady) {
            ConsentManager.retryIfNeeded(act)
            if (!ConsentManager.canRequestAds(act)) l.onMessage("ADS OFF - ALLOW IN SETTINGS > SYSTEM > AD & DATA PRIVACY")
            else if (!online()) l.onMessage("NO INTERNET - CONNECT TO WATCH ADS")
            else l.onMessage("ADS STARTING... TRY AGAIN IN A FEW SECONDS")
            return
        }
        val a = ad
        if (a == null || !fresh()) {
            ad = null
            if (!online()) { l.onMessage("NO INTERNET - CONNECT TO WATCH ADS"); return }
            retryMs = RETRY_MIN_MS
            load()
            l.onMessage("AD LOADING... TRY AGAIN IN A FEW SECONDS")
            return
        }
        var rewarded = false
        a.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                showing = false
                ad = null
                AdSdk.markFullscreenEnded()
                if (rewarded) cooldownUntil = System.currentTimeMillis() + COOLDOWN_MS
                l.onClosed(rewarded)
                load()
            }
            override fun onAdFailedToShowFullScreenContent(e: AdError) {
                showing = false
                ad = null
                AdSdk.markFullscreenEnded()
                l.onMessage("AD FAILED - TRY AGAIN")
                load()
            }
        }
        showing = true
        AdSdk.markFullscreenStarted()
        try {
            a.show(act, OnUserEarnedRewardListener { _ ->
                if (!rewarded) {
                    rewarded = true
                    l.onReward(rollDiamonds())
                }
            })
        } catch (_: Throwable) {
            showing = false
            ad = null
            AdSdk.markFullscreenEnded()
            l.onMessage("AD FAILED - TRY AGAIN")
            load()
        }
    }
}

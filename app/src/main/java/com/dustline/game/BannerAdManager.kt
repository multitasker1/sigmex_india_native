package com.dustline.game

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import java.lang.ref.WeakReference

/**
 * IN-MATCH BANNER ADS (AdMob banner, 320x50).
 * Unit ID: ca-app-pub-7233890075921654/4536823294
 * Positioned cleanly below COORDS and ZONE TIMER in live combat so zero HUD buttons,
 * vitals bars, minimap, or lobby wooden controls are ever obscured.
 */
class BannerAdManager(private val act: Activity, private val root: FrameLayout) {
    companion object {
        const val UNIT_ID = "ca-app-pub-7233890075921654/4536823294"
        val MATCH_TIMES = floatArrayOf(60f, 160f, 260f, 360f, 460f)
        private const val SHOW_MS = 24_000L
        private const val TAG = "SigmexAds"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var view: AdView? = null
    @Volatile private var sdkReady = false
    private var started = false
    private var shown = 0
    private var forGame: WeakReference<GameScreen>? = null

    fun start() {
        if (started) return
        started = true
        AdSdk.ensureInitialized(act) { sdkReady = true }
    }

    /** One tick per second from MainActivity: decides if an in-match banner is due without covering HUD overlays. */
    fun tick(game: GameScreen?, overlayOpen: Boolean = false) {
        if (game == null) { hide(); forGame = null; return }
        if (forGame?.get() !== game) { forGame = WeakReference(game); shown = 0; hide() }
        if (overlayOpen || !game.inLiveMatch() || AdSdk.isFullscreenAdShowing) { hide(); return }
        if (!sdkReady || shown >= MATCH_TIMES.size || view != null) return
        if (act.isDestroyed || act.isFinishing || !ConsentManager.canRequestAds(act)) return
        if (game.matchSeconds() >= MATCH_TIMES[shown]) {
            shown++
            show(UNIT_ID)
        }
    }

    private fun show(unit: String) {
        if (act.isDestroyed || act.isFinishing || !ConsentManager.canRequestAds(act)) return
        try {
            val v = AdView(act)
            v.setAdSize(AdSize.BANNER)
            v.adUnitId = unit
            v.visibility = View.GONE
            v.adListener = object : AdListener() {
                override fun onAdLoaded() {
                    if (view === v) v.visibility = View.VISIBLE
                }
                override fun onAdFailedToLoad(e: LoadAdError) {
                    Log.d(TAG, "[banner] no ad (code ${e.code}: ${e.message})")
                    if (view === v) hide()
                }
            }
            val d = act.resources.displayMetrics.density
            val safeTop = maxOf((46f * d).toInt(), (root.height * 0.115f).toInt())
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            )
            lp.topMargin = safeTop
            root.addView(v, lp)
            view = v
            v.loadAd(AdRequest.Builder().build())
            handler.postDelayed({ if (view === v) hide() }, SHOW_MS)
        } catch (_: Throwable) {
            view = null
        }
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        val v = view ?: return
        view = null
        try { root.removeView(v); v.destroy() } catch (_: Throwable) {}
    }

    fun stop() { hide() }
}

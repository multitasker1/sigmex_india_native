package com.dustline.game

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView

/**
 * Native Advanced Ad controller (AdMob unit: ca-app-pub-7233890075921654/5992366034).
 * Preloads a NativeAd and binds it into a compact bottom Blue-Emerald sponsored bar
 * shown cleanly below MoreGamesView cards without overlapping any button or scrollbar.
 */
class NativeAdManager(private val act: Activity, private val root: FrameLayout) {
    companion object {
        const val UNIT_ID = "ca-app-pub-7233890075921654/5992366034"
        private const val TAG = "SigmexAds"
    }

    private var currentAd: NativeAd? = null
    private var adView: NativeAdView? = null
    @Volatile private var sdkReady = false
    private var started = false
    private var loading = false
    private var wantsVisible = false

    val barHeightPx: Int
        get() = if (adView?.visibility == View.VISIBLE) (64f * act.resources.displayMetrics.density).toInt() else 0

    fun start() {
        if (started) return
        started = true
        AdSdk.ensureInitialized(act) {
            sdkReady = true
            load()
        }
    }

    fun load() {
        if (!sdkReady || loading || currentAd != null || act.isDestroyed || act.isFinishing) return
        if (!ConsentManager.canRequestAds(act)) return
        loading = true
        try {
            val loader = AdLoader.Builder(act, UNIT_ID)
                .forNativeAd { native ->
                    loading = false
                    if (act.isDestroyed || act.isFinishing) {
                        native.destroy()
                        return@forNativeAd
                    }
                    currentAd?.destroy()
                    currentAd = native
                    if (wantsVisible) bindAndShow(native)
                }
                .withAdListener(object : AdListener() {
                    override fun onAdFailedToLoad(e: LoadAdError) {
                        loading = false
                        Log.d(TAG, "[native] no ad (code ${e.code}: ${e.message})")
                    }
                })
                .withNativeAdOptions(NativeAdOptions.Builder().setRequestCustomMuteThisAd(false).build())
                .build()
            loader.loadAd(AdRequest.Builder().build())
        } catch (_: Throwable) {
            loading = false
        }
    }

    fun showAttachedBar(): Int {
        wantsVisible = true
        val ad = currentAd
        if (ad == null) {
            if (sdkReady) load()
            return 0
        }
        bindAndShow(ad)
        return barHeightPx
    }

    fun hideBar() {
        wantsVisible = false
        adView?.visibility = View.GONE
    }

    private fun bindAndShow(native: NativeAd) {
        if (act.isDestroyed || act.isFinishing) return
        val d = act.resources.displayMetrics.density
        val existing = adView
        val nav = if (existing != null) existing else createBarView(d).also {
            adView = it
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (58f * d).toInt(),
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                val mx = (18f * d).toInt()
                setMargins(mx, 0, mx, (8f * d).toInt())
            }
            root.addView(it, lp)
        }
        val icon = nav.findViewWithTag<ImageView>("ad_icon")
        val headline = nav.findViewWithTag<TextView>("ad_headline")
        val body = nav.findViewWithTag<TextView>("ad_body")
        val cta = nav.findViewWithTag<Button>("ad_cta")

        headline.text = native.headline ?: "Featured App"
        body.text = native.advertiser ?: native.body ?: "Sponsored recommendation"
        val drawable = native.icon?.drawable
        if (drawable != null) {
            icon.setImageDrawable(drawable)
            icon.visibility = View.VISIBLE
        } else {
            icon.visibility = View.GONE
        }
        cta.text = native.callToAction ?: "OPEN"
        nav.iconView = icon
        nav.headlineView = headline
        nav.bodyView = body
        nav.callToActionView = cta
        nav.setNativeAd(native)
        nav.visibility = View.VISIBLE
        nav.bringToFront()
    }

    private fun createBarView(d: Float): NativeAdView {
        val nav = NativeAdView(act)
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((10f * d).toInt(), (6f * d).toInt(), (10f * d).toInt(), (6f * d).toInt())
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xF2081728.toInt(), 0xF2062420.toInt())
            ).apply {
                cornerRadius = 10f * d
                setStroke((1.5f * d).toInt(), 0x8838BDF8.toInt())
            }
        }
        val badge = TextView(act).apply {
            text = "AD"
            textSize = 9.5f
            typeface = Ui.FONT_BOLD
            setTextColor(0xFF04101B.toInt())
            setPadding((5f * d).toInt(), (2f * d).toInt(), (5f * d).toInt(), (2f * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 4f * d
                setColor(Ui.GOLD_LIGHT)
            }
        }
        val icon = ImageView(act).apply {
            tag = "ad_icon"
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        val txtCol = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
        }
        val headline = TextView(act).apply {
            tag = "ad_headline"
            textSize = 13f
            typeface = Ui.FONT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val body = TextView(act).apply {
            tag = "ad_body"
            textSize = 11f
            typeface = Ui.FONT_MED
            setTextColor(0xFFB7C6D6.toInt())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val cta = Button(act).apply {
            tag = "ad_cta"
            textSize = 11.5f
            typeface = Ui.FONT_TECH
            setTextColor(0xFF04101B.toInt())
            stateListAnimator = null
            setPadding((14f * d).toInt(), 0, (14f * d).toInt(), 0)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Ui.BLUE_LIGHT, Ui.GREEN)
            ).apply {
                cornerRadius = 8f * d
            }
        }

        row.addView(badge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = (8f * d).toInt()
        })
        row.addView(icon, LinearLayout.LayoutParams((38f * d).toInt(), (38f * d).toInt()).apply {
            marginEnd = (8f * d).toInt()
        })
        txtCol.addView(headline)
        txtCol.addView(body)
        row.addView(txtCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = (8f * d).toInt()
        })
        row.addView(cta, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (34f * d).toInt()))

        nav.addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        nav.visibility = View.GONE
        return nav
    }

    fun stop() {
        wantsVisible = false
        try {
            adView?.let { root.removeView(it) }
            currentAd?.destroy()
        } catch (_: Throwable) {}
        adView = null
        currentAd = null
    }
}

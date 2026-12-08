package com.dinoevo.game

import android.app.Activity
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean

/**
 * AdMob: a banner on the menus, an interstitial between some runs, and a rewarded ad
 * that doubles the DNA from a run. Ads are only requested after the consent form
 * (shown to EU/UK players) says we may. Debug builds always use Google's test ads.
 */
object Ads {
    /** Show an interstitial at most every this many finished runs... */
    private const val RUNS_PER_INTERSTITIAL = 3
    /** ...and never twice within this many milliseconds. */
    private const val INTERSTITIAL_COOLDOWN_MS = 90_000L

    private val started = AtomicBoolean(false)
    private var ready = false
    private lateinit var consent: ConsentInformation

    private var interstitial: InterstitialAd? = null
    private var interstitialLoading = false
    private var runsSinceInterstitial = 0
    private var lastInterstitialAt = 0L

    private var rewarded: RewardedAd? = null
    private var rewardedLoading = false

    /** Called whenever ads become available, so the open screen can add its banner. */
    var onReady: (() -> Unit)? = null

    val rewardedAvailable: Boolean get() = rewarded != null

    /** True when the player must be offered a way to change their consent choice. */
    val privacyOptionsRequired: Boolean
        get() = ::consent.isInitialized &&
            consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun init(activity: Activity) {
        consent = UserMessagingPlatform.getConsentInformation(activity)
        val params = ConsentRequestParameters.Builder().build()
        consent.requestConsentInfoUpdate(
            activity,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { _ ->
                    if (consent.canRequestAds()) start(activity)
                }
            },
            { _ -> if (consent.canRequestAds()) start(activity) },
        )
        // Consent given in an earlier session: no need to wait for the update.
        if (consent.canRequestAds()) start(activity)
    }

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { _ -> }
    }

    private fun start(activity: Activity) {
        if (!started.compareAndSet(false, true)) return
        MobileAds.setRequestConfiguration(
            RequestConfiguration.Builder()
                .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_T)
                .build(),
        )
        val app = activity.applicationContext
        Thread {
            MobileAds.initialize(app) {
                activity.runOnUiThread {
                    ready = true
                    loadInterstitial(activity)
                    loadRewarded(activity)
                    onReady?.invoke()
                }
            }
        }.start()
    }

    // Banner

    /** An anchored adaptive banner as wide as the screen, or null if ads aren't ready. */
    fun banner(activity: Activity): View? {
        if (!ready) return null
        val metrics: DisplayMetrics = activity.resources.displayMetrics
        val widthDp = (metrics.widthPixels / metrics.density).toInt()
        val adView = AdView(activity).apply {
            adUnitId = BuildConfig.ADMOB_BANNER_ID
            setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, widthDp))
        }
        val holder = FrameLayout(activity).apply {
            visibility = View.GONE // stays out of the way until an ad actually arrives
            addView(adView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.CENTER,
            ))
        }
        adView.adListener = object : AdListener() {
            override fun onAdLoaded() {
                holder.visibility = View.VISIBLE
            }
        }
        adView.loadAd(AdRequest.Builder().build())
        return holder
    }

    // Interstitial

    private fun loadInterstitial(activity: Activity) {
        if (!ready || interstitial != null || interstitialLoading) return
        interstitialLoading = true
        InterstitialAd.load(
            activity,
            BuildConfig.ADMOB_INTERSTITIAL_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialLoading = false
                    interstitial = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    interstitialLoading = false
                }
            },
        )
    }

    /** Counts a finished run. Call before leaving the result screen. */
    fun runFinished() {
        runsSinceInterstitial += 1
    }

    /**
     * Shows an interstitial if one is due, then runs [next]. [next] always runs exactly once,
     * whether or not an ad was shown.
     */
    fun maybeShowInterstitial(activity: Activity, next: () -> Unit) {
        val ad = interstitial
        val due = runsSinceInterstitial >= RUNS_PER_INTERSTITIAL &&
            SystemClock.elapsedRealtime() - lastInterstitialAt >= INTERSTITIAL_COOLDOWN_MS
        if (ad == null || !due) {
            loadInterstitial(activity)
            next()
            return
        }
        interstitial = null
        runsSinceInterstitial = 0
        lastInterstitialAt = SystemClock.elapsedRealtime()
        var done = false
        fun finish() {
            if (done) return
            done = true
            loadInterstitial(activity)
            next()
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = finish()
            override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) = finish()
        }
        ad.show(activity)
    }

    // Rewarded

    private fun loadRewarded(activity: Activity) {
        if (!ready || rewarded != null || rewardedLoading) return
        rewardedLoading = true
        RewardedAd.load(
            activity,
            BuildConfig.ADMOB_REWARDED_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedLoading = false
                    rewarded = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedLoading = false
                }
            },
        )
    }

    /**
     * Shows the rewarded ad. [onReward] runs only if the player watched it to the end;
     * [onClosed] runs once the ad is gone either way.
     */
    fun showRewarded(activity: Activity, onReward: () -> Unit, onClosed: () -> Unit) {
        val ad = rewarded ?: run {
            loadRewarded(activity)
            onClosed()
            return
        }
        rewarded = null
        var closed = false
        fun close() {
            if (closed) return
            closed = true
            loadRewarded(activity)
            onClosed()
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = close()
            override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) = close()
        }
        ad.show(activity) { onReward() }
    }
}

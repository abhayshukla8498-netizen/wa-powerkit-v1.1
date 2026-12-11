package com.example.util

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsShowOptions
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Centralized manager for Unity Ads full-screen video ads triggered ONLY on
 * Download / Save / Copy actions across WA PowerKit.
 *
 * Notes on placement type:
 * - Standalone Unity Ads SDK loads standard (non-bidding) placements such as "Rewarded_Android".
 * - Header-bidding placements prefixed with "BP_" (e.g. "BP_Rewarded_Android") require an
 *   external mediation auction payload (adMarkup + objectId) and fail when loaded standalone.
 *
 * Behavior:
 * - Initializes Unity Ads at app startup and preloads the standalone rewarded video placement.
 * - Automatically reloads after an ad finishes or closes, and backs off safely on transient failures.
 * - Stops retrying on permanent placement/configuration errors instead of spamming errors.
 * - Never blocks or delays user operations if offline or if no ad is loaded yet.
 */
object UnityAdsManager {

    private const val TAG = "UnityAdsManager"

    const val UNITY_GAME_ID = "800524438"
    // Standard standalone Unity Ads rewarded video placement (non-header-bidding)
    const val PLACEMENT_ID = "Rewarded_Android"
    const val TEST_MODE = false

    private const val INITIAL_RETRY_DELAY_MS = 30_000L
    private const val STARTUP_INIT_DELAY_MS = 1_500L
    private const val POST_INIT_PRELOAD_DELAY_MS = 500L
    private const val POST_SHOW_RELOAD_DELAY_MS = 1_500L
    private const val MAX_AUTO_RETRIES = 2

    private val mainHandler = Handler(Looper.getMainLooper())
    private val isStartupScheduled = AtomicBoolean(false)
    private val isInitializing = AtomicBoolean(false)
    private val isLoading = AtomicBoolean(false)
    private val isAdLoaded = AtomicBoolean(false)
    private val isShowing = AtomicBoolean(false)
    private val isPermanentLoadError = AtomicBoolean(false)
    private val retryAttempts = AtomicInteger(0)

    @Volatile
    private var appContext: Context? = null

    private val retryLoadRunnable = Runnable {
        preloadAd()
    }

    /**
     * Defers Unity Ads initialization slightly after the main Activity window is created
     * so Chromium WebView renderer initialization does not race cold-start or SplashActivity teardown.
     */
    fun scheduleStartupInitialize(context: Context) {
        val applicationContext = context.applicationContext
        appContext = applicationContext
        if (UnityAds.isInitialized) {
            preloadAd()
            return
        }
        if (!isStartupScheduled.compareAndSet(false, true)) {
            return
        }
        mainHandler.postDelayed({
            initialize(applicationContext)
        }, STARTUP_INIT_DELAY_MS)
    }

    fun initialize(context: Context) {
        val applicationContext = context.applicationContext
        appContext = applicationContext

        if (UnityAds.isInitialized) {
            preloadAd()
            return
        }

        if (!isInitializing.compareAndSet(false, true)) {
            return
        }

        try {
            UnityAds.debugMode = false
            UnityAds.initialize(
                applicationContext,
                UNITY_GAME_ID,
                TEST_MODE,
                object : IUnityAdsInitializationListener {
                    override fun onInitializationComplete() {
                        isInitializing.set(false)
                        Log.d(TAG, "Unity Ads initialized successfully.")
                        mainHandler.postDelayed({ preloadAd() }, POST_INIT_PRELOAD_DELAY_MS)
                    }

                    override fun onInitializationFailed(
                        error: UnityAds.UnityAdsInitializationError?,
                        message: String?
                    ) {
                        isInitializing.set(false)
                        Log.w(TAG, "Unity Ads init failed: $error - $message")
                    }
                }
            )
        } catch (t: Throwable) {
            isInitializing.set(false)
            Log.w(TAG, "Unity Ads init exception", t)
        }
    }

    fun preloadAd() {
        mainHandler.removeCallbacks(retryLoadRunnable)

        if (isPermanentLoadError.get()) {
            return
        }

        if (!UnityAds.isInitialized) {
            appContext?.let { initialize(it) }
            return
        }

        if (isAdLoaded.get() || !isLoading.compareAndSet(false, true)) {
            return
        }

        try {
            UnityAds.load(
                PLACEMENT_ID,
                object : IUnityAdsLoadListener {
                    override fun onUnityAdsAdLoaded(placementId: String?) {
                        isLoading.set(false)
                        isAdLoaded.set(true)
                        retryAttempts.set(0)
                        Log.d(TAG, "Unity Ad preloaded for placement: $placementId")
                    }

                    override fun onUnityAdsFailedToLoad(
                        placementId: String?,
                        error: UnityAds.UnityAdsLoadError?,
                        message: String?
                    ) {
                        isLoading.set(false)
                        isAdLoaded.set(false)
                        Log.w(TAG, "Unity Ad failed to load ($placementId): $error - $message")

                        if (isNonRetryableLoadError(error, message)) {
                            isPermanentLoadError.set(true)
                            return
                        }
                        scheduleRetryPreload()
                    }
                }
            )
        } catch (t: Throwable) {
            isLoading.set(false)
            isAdLoaded.set(false)
            Log.w(TAG, "Unity Ad load exception", t)
            scheduleRetryPreload()
        }
    }

    private fun isNonRetryableLoadError(
        error: UnityAds.UnityAdsLoadError?,
        message: String?
    ): Boolean {
        if (error == UnityAds.UnityAdsLoadError.INVALID_ARGUMENT) {
            return true
        }
        val lower = message?.lowercase().orEmpty()
        return lower.contains("admarkup") ||
            lower.contains("header bidding") ||
            lower.contains("objectid") ||
            lower.contains("no placement configured") ||
            (lower.contains("placement") && lower.contains("not found")) ||
            lower.contains("disabled")
    }

    private fun scheduleRetryPreload() {
        val attempt = retryAttempts.incrementAndGet()
        if (attempt > MAX_AUTO_RETRIES) {
            return
        }
        val delayMs = INITIAL_RETRY_DELAY_MS * attempt
        mainHandler.removeCallbacks(retryLoadRunnable)
        mainHandler.postDelayed(retryLoadRunnable, delayMs)
    }

    /**
     * Call AFTER the copy / download / save operation has already succeeded.
     *
     * - If the Unity video ad is loaded and ready, shows it immediately and invokes
     *   [onFinished] on the main thread when the ad finishes or closes.
     * - If offline or the ad is not loaded yet, invokes [onFinished] immediately with zero delay
     *   and triggers a background preload (unless a permanent placement error occurred).
     */
    fun showAdThenConfirm(activity: Activity?, onFinished: () -> Unit) {
        val runConfirmOnMain = {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                onFinished()
            } else {
                mainHandler.post(onFinished)
            }
        }

        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            runConfirmOnMain()
            return
        }

        if (appContext == null) {
            appContext = activity.applicationContext
        }

        if (!UnityAds.isInitialized) {
            initialize(activity.applicationContext)
            runConfirmOnMain()
            return
        }

        if (isShowing.get() || !isAdLoaded.compareAndSet(true, false)) {
            if (!isPermanentLoadError.get()) {
                retryAttempts.set(0)
                preloadAd()
            }
            runConfirmOnMain()
            return
        }

        if (!isShowing.compareAndSet(false, true)) {
            if (!isPermanentLoadError.get()) {
                preloadAd()
            }
            runConfirmOnMain()
            return
        }

        val completedOnce = AtomicBoolean(false)
        val finishAndReload = {
            isShowing.set(false)
            retryAttempts.set(0)
            if (completedOnce.compareAndSet(false, true)) {
                runConfirmOnMain()
            }
            mainHandler.removeCallbacks(retryLoadRunnable)
            mainHandler.postDelayed(retryLoadRunnable, POST_SHOW_RELOAD_DELAY_MS)
        }

        mainHandler.post {
            if (activity.isFinishing || activity.isDestroyed) {
                finishAndReload()
                return@post
            }

            try {
                UnityAds.show(
                    activity,
                    PLACEMENT_ID,
                    UnityAdsShowOptions(),
                    object : IUnityAdsShowListener {
                        override fun onUnityAdsShowFailure(
                            placementId: String?,
                            error: UnityAds.UnityAdsShowError?,
                            message: String?
                        ) {
                            Log.w(TAG, "Unity Ad show failed ($placementId): $error - $message")
                            finishAndReload()
                        }

                        override fun onUnityAdsShowStart(placementId: String?) {
                            Log.d(TAG, "Unity Ad started: $placementId")
                        }

                        override fun onUnityAdsShowClick(placementId: String?) {
                            Log.d(TAG, "Unity Ad clicked: $placementId")
                        }

                        override fun onUnityAdsShowComplete(
                            placementId: String?,
                            state: UnityAds.UnityAdsShowCompletionState?
                        ) {
                            Log.d(TAG, "Unity Ad completed ($placementId): $state")
                            finishAndReload()
                        }
                    }
                )
            } catch (t: Throwable) {
                Log.w(TAG, "Unity Ad show exception", t)
                finishAndReload()
            }
        }
    }
}

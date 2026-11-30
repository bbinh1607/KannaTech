package loli.kanna.monetization

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val DEMO_APP_ID = "ca-app-pub-3940256099942544~3347511713"
private const val DEMO_BANNER_ID = "ca-app-pub-3940256099942544/9214589741"

private fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> if (baseContext !== this) baseContext.activity() else null
    else -> null
}

/** Manifest-backed configuration avoids a dependency from composeApp back to androidApp. */
private fun Context.bannerUnit(): String? {
    val info = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
    val metadata = info.metaData ?: return null
    val appId = metadata.getString("com.google.android.gms.ads.APPLICATION_ID").orEmpty()
    val debug = info.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    if (debug) return DEMO_BANNER_ID.takeIf { appId == DEMO_APP_ID }
    val unit = metadata.getString("loli.kanna.ads.BANNER_UNIT_ID").orEmpty()
    val appPattern = Regex("ca-app-pub-[0-9]{16}~[0-9]{10}")
    val unitPattern = Regex("ca-app-pub-[0-9]{16}/[0-9]{10}")
    return unit.takeIf {
        metadata.getBoolean("loli.kanna.ads.ENABLED", false) &&
            appPattern.matches(appId) && unitPattern.matches(unit) &&
            !appId.startsWith("ca-app-pub-3940256099942544") &&
            !unit.startsWith("ca-app-pub-3940256099942544")
    }
}

private object AdsInitialization {
    private var ready = false
    private var started = false
    private val waiters = mutableListOf<() -> Unit>()

    // Called on the main thread. Keep only application context; waiters are cancellable.
    suspend fun awaitReady(context: Context) = suspendCancellableCoroutine<Unit> { continuation ->
        if (ready) {
            continuation.resume(Unit)
        } else {
            val callback: () -> Unit = { if (continuation.isActive) continuation.resume(Unit) }
            waiters += callback
            continuation.invokeOnCancellation { android.os.Handler(android.os.Looper.getMainLooper()).post { waiters.remove(callback) } }
            if (!started) {
                started = true
                MobileAds.initialize(context.applicationContext) {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        ready = true
                        val callbacks = waiters.toList()
                        waiters.clear()
                        callbacks.forEach { it() }
                    }
                }
            }
        }
    }
}

/** Home-only banner. Consent failure leaves all offline app functionality available. */
@Composable
actual fun MonetizationBanner(modifier: Modifier) {
    val context = LocalContext.current
    val activity = context.activity() ?: return
    // Defense in depth if accidentally mounted outside home: never initialize on lock-screen activity.
    if (activity.javaClass.name == "loli.kanna.LockScreenActivity") return
    val unit = remember(context) { context.bannerUnit() } ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var unlocked by remember { mutableStateOf(!context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) }
    val consent = remember(context) { UserMessagingPlatform.getConsentInformation(context.applicationContext) }
    var consentReady by remember { mutableStateOf(false) }
    var privacyRequired by remember { mutableStateOf(false) }
    var privacyVersion by remember { mutableIntStateOf(0) }
    var privacyBusy by remember { mutableStateOf(false) }
    var disposed by remember { mutableStateOf(false) }
    var privacyError by remember { mutableStateOf<String?>(null) }
    DisposableEffect(lifecycle) {
        disposed = false
        val observer = LifecycleEventObserver { _, event ->
            resumed = event == Lifecycle.Event.ON_RESUME || lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            unlocked = !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        }
        lifecycle.addObserver(observer)
        onDispose { disposed = true; lifecycle.removeObserver(observer) }
    }
    // Request fresh consent information when this home placement enters the foreground.
    LaunchedEffect(activity, resumed, unlocked) {
        if (!resumed || !unlocked || consentReady || privacyBusy) return@LaunchedEffect
        privacyBusy = true
        consent.requestConsentInfoUpdate(activity, ConsentRequestParameters.Builder().build(), {
            if (!disposed && !activity.isFinishing && !activity.isDestroyed &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    if (!disposed) {
                        privacyBusy = false
                        consentReady = consent.canRequestAds()
                        privacyRequired = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                    }
                }
            } else if (!disposed) { privacyBusy = false }
        }, {
            if (!disposed) {
                privacyBusy = false
                consentReady = consent.canRequestAds()
                privacyRequired = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
            }
        })
    }
    Column(modifier) {
        if (privacyRequired) {
            TextButton(enabled = !privacyBusy && resumed && unlocked, onClick = {
                privacyBusy = true
                consentReady = false // Dispose the old ad while changing consent.
                UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
                    if (!disposed) {
                        privacyBusy = false
                        privacyError = error?.message
                        consentReady = consent.canRequestAds()
                        privacyRequired = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                        privacyVersion++
                    }
                }
            }) { Text(monetizationString(MonetizationText.PrivacyChoices)) }
        }
        privacyError?.let { Text(monetizationString(MonetizationText.PrivacyError)) }
        if (consentReady && !privacyBusy && unlocked) {
            key(unit, privacyVersion) { ConsentBanner(context, unit, consent, lifecycle, resumed) }
        }
    }
}

@Composable
private fun ConsentBanner(context: Context, unit: String, consent: ConsentInformation, lifecycle: Lifecycle, resumed: Boolean) {
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (consent.canRequestAds()) {
            AdsInitialization.awaitReady(context)
            initialized = true
        }
    }
    if (!initialized) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth.value.toInt().coerceAtLeast(1)
        key(width) {
            val ad = remember {
                AdView(context).apply {
                    adUnitId = unit
                    setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, width))
                }
            }
            var requested by remember { mutableStateOf(false) }
            DisposableEffect(ad, lifecycle) {
                var destroyed = false
                fun destroy() {
                    if (!destroyed) { destroyed = true; ad.destroy() }
                }
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> if (!destroyed && consent.canRequestAds()) ad.resume()
                        Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> if (!destroyed) ad.pause()
                        Lifecycle.Event.ON_DESTROY -> destroy()
                        else -> Unit
                    }
                }
                lifecycle.addObserver(observer)
                if (!resumed) ad.pause()
                onDispose { lifecycle.removeObserver(observer); destroy() }
            }
            LaunchedEffect(ad, resumed) {
                if (resumed && !requested && consent.canRequestAds() &&
                    !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                    requested = true
                    ad.loadAd(AdRequest.Builder().build())
                }
            }
            AndroidView(factory = { ad }, modifier = Modifier.fillMaxWidth().height(ad.adSize?.height?.dp ?: 50.dp))
        }
    }
}

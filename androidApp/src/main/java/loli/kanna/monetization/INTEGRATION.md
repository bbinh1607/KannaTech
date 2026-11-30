# Parent integration: wake reminders and home banner

## Localization and reduced motion

`loli.kanna.monetization.MonetizationText` and the public composable
`monetizationString(text: MonetizationText, vararg args: Any): String` expose UI
strings to androidApp without exposing the internal Compose resources class.
The helper calls `loli.kanna.localization.appStringResource` for immediate app
language updates. Paired `values/monetization_strings.xml` (Vietnamese) and
`values-en/monetization_strings.xml` supply all wake/settings/ad privacy text.
Habit names and units remain user data. Parent owns wrapping LockScreenActivity
in AppLanguageProvider and AppTheme; that wrapper was not edited in this update.

WakeReminderTaskContent reads `loli.kanna.ui.motion.LocalMotionEnabled` and
disables reveal/exit, completion-color, and content-size transitions when false.
The shared receiver localizes the channel name and body using Koin Settings
`app.language` (`vi`/`en`) first, then Android context locale, with English as the
fallback for other locales. It refreshes the existing channel's display name on
delivery without changing the channel ID or the user's notification settings.

## Public UI APIs

```kotlin
// Home only; already coordinated with the animations agent.
import loli.kanna.monetization.MonetizationBanner
MonetizationBanner(modifier = Modifier.fillMaxWidth())

// Add inside the existing reminder settings screen.
import loli.kanna.reminderui.WakeReminderSettingsContent
WakeReminderSettingsContent()
```

The banner and wake settings use common expect / Android actual / iOS actual.
The reminderui entry point delegates to that settings expect. Both iOS actuals
render nothing. No app initialization hook, auth gate, DI change, or network
requirement is added to offline entry or habit actions. Do not mount the banner
globally, in navigation chrome, or in LockScreenActivity.

## Dependencies (parent edits Gradle)

In `composeApp`'s `androidMain.dependencies` add:

```kotlin
implementation("com.google.android.gms:play-services-ads:25.5.0")
implementation("com.google.android.ump:user-messaging-platform:4.0.0")
```

These match Google's current documented versions for the `com.google.android.gms.ads`
API family (now called Legacy). Do not substitute the Next-Gen artifact, whose
APIs/packages differ. Use existing Google/Maven Central repositories.

In `androidApp.dependencies` add the project's lifecycle Compose alias, since
the new task composable directly uses LocalLifecycleOwner:

```kotlin
implementation(libs.androidx.lifecycle.runtimeCompose)
```

`composeApp` already declares this alias in commonMain. Verify that
`androidx.lifecycle.repeatOnLifecycle` and `kotlinx.coroutines` resolve for
androidApp; if they are not exported by the current dependencies, explicitly add
`androidx.lifecycle:lifecycle-runtime-ktx:2.10.0` and the project's coroutines
Android version. No new Compose animation artifact should be necessary: existing
Compose Material3/foundation resolve animation; parent build should verify.

## Manifest and build-type configuration (parent owned)

Add at manifest root:

```xml
<uses-permission android:name="android.permission.USE_FULL_SCREEN_INTENT" />
```

Retain existing INTERNET / POST_NOTIFICATIONS permissions and the existing
non-exported shared ReminderReceiver. Inside application add:

```xml
<meta-data android:name="com.google.android.gms.ads.APPLICATION_ID"
    android:value="${admobAppId}" />
<meta-data android:name="loli.kanna.ads.ENABLED"
    android:value="${adsEnabled}" />
<meta-data android:name="loli.kanna.ads.BANNER_UNIT_ID"
    android:value="${admobBannerUnitId}" />
```

Set these exact manifest placeholder defaults in androidApp.defaultConfig:

```kotlin
manifestPlaceholders["admobAppId"] = "ca-app-pub-3940256099942544~3347511713"
manifestPlaceholders["admobBannerUnitId"] = ""
manifestPlaceholders["adsEnabled"] = false
```

Debug must retain the official demo app ID above; the code always uses the
official adaptive banner demo unit `ca-app-pub-3940256099942544/9214589741`
in a debuggable application. Release is disabled by default, even with SDKs
installed. A future production configuration must explicitly override all three
placeholders with `adsEnabled = true`, a real app ID, and a real banner unit ID;
demo publisher IDs are rejected by the release runtime gate. For this task keep
release disabled and use only demo IDs. The SDK's provider requires a valid app
ID even in the disabled build, hence the demo placeholder default.

No BuildConfig flags are required: the runtime checks ApplicationInfo.FLAG_DEBUGGABLE
and the typed manifest metadata. This avoids a module dependency cycle from
composeApp back to androidApp. If the parent prefers BuildConfig fields, use them
only to populate the same placeholder values; the implementation does not read
BuildConfig. Do not enable eager SDK initialization in Application.

Retain LockScreenActivity exported=false, showWhenLocked=true, turnScreenOn=true,
excludeFromRecents=true; prefer launchMode=singleTop instead of the existing
singleTask so a reminder cannot clear unrelated activities from the main task.
It calls modern setShowWhenLocked/setTurnScreenOn and does not request keyguard
dismissal, KEEP_SCREEN_ON, overlay/accessibility permissions, or a foreground service.
It finishes after 60 seconds. The ordinary notification still opens the app's
normal launcher destination. Do not add ALARM category or alarm usage claims.

Keep legacy LockScreenService, LockScreenReceiver, MyAccessibilityService,
AlarmHelper, and LockScreenTrigger inactive/unregistered. The updated activity
also rejects their action-less launches. The observed manifest does not declare
these services; MainApplication already stops the legacy LockScreenService.

## Preference/action contract

* Android private SharedPreferences file: `kanna_wake_reminder`.
* Boolean key: `wake_reminder_enabled`, default **false**.
* Full-screen activity intent action: `loli.kanna.action.WAKE_REMINDER`.
* Notification channel: existing `habit_reminder_channel`, CATEGORY_REMINDER.

The shared receiver checks the preference, manifest permission, and Android 14+
NotificationManager.canUseFullScreenIntent before attaching a full-screen
PendingIntent. Its existing generation-checked scheduling/delivery is unchanged.
The notification is always built normally first; denied full-screen access means
the normal notification, subject to the user's notification permission/channel
settings. A permission race retries notify once with full-screen intent removed.
Android decides whether to display a heads-up notification or open full-screen.
Settings show current opt-in, notification status, FSI status and an explicit
Android settings link. The toggle does not silently grant permission or launch
the reminder immediately. The activity rechecks opt-in/access before display.

## Consent and account configuration

The banner calls requestConsentInfoUpdate and loadAndShowConsentFormIfRequired
on a foreground home activity before any MobileAds initialization/loadAd.
Every load checks canRequestAds. Denial/errors never block app use. An Ad privacy
choices button is rendered whenever UMP requires it; changing choices disposes
the previous banner. MobileAds initializes lazily once per process, with only
application context retained. AdView pauses/resumes with lifecycle and is
destroyed on disposal/destroy. No ads or consent UI are placed on the lock screen.

Before eventual production use, the account owner must register the app/banner
in AdMob, configure and publish the appropriate Privacy & messaging UMP message,
provide a privacy policy, complete store disclosures and any required app-ads.txt
setup, and verify consent using registered test devices. This task does not
publish or configure an external account. Full-screen permission distribution
remains subject to Android/Play eligibility; do not assume habits qualify for an
automatic grant. Ordinary reminders work without it.

## Verification pending parent integration

No Gradle was run to avoid colliding with the parent build. Run one coordinated
Android compile after adding dependencies/placeholders and the UI slots. Verify:

* Fresh install: wake toggle off; normal reminder; no wake launch on screen ON.
* Android 14+: toggle on + denied FSI produces normal notification; granting FSI
  permits OS-mediated wake, and revocation falls back normally.
* PIN remains required after closing the wake UI; screen timeout is normal;
  reminder auto-finishes in 60 seconds, empty/error states and midnight update work.
* Completion writes appear in home and transactional logs; rapid taps do not
  enqueue concurrent writes; no ads appear in any reminder state.
* Home: test banner only after consent allows; privacy options accessible;
  rotation/navigation/background destroys/pauses correctly; release defaults
  render no banner; offline home/habits stay usable.

Official references verified during implementation:

* https://developers.google.com/admob/android/quick-start
* https://developers.google.com/admob/android/privacy
* https://developers.google.com/admob/android/banner
* https://developers.google.com/admob/android/test-ads
* https://source.android.com/docs/core/permissions/fsi-limits

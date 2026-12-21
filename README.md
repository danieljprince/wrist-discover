# WristDiscover

A **Wear OS watch app** built in **Material 3 Expressive** design paired with an **Android phone companion** that delivers a personalized news feed in your pocket—trained on your real interests.

## Why this architecture?

Google does not offer a public API for a user's personal Google Discover feed, and blocks third-party apps from signing in as Chrome/Google App via APK signature verification. WristDiscover works within stock, unrooted Android by combining:

1. **Standalone Wear OS Material 3 Expressive Watch App (`:wear`)**
   - Uses `androidx.wear.compose:compose-material3` (`AppScaffold`, `ScreenScaffold`, `TransformingLazyColumn`, `EdgeButton`, `TitleCard`, `ConfirmationDialog`, rotary crown scrolling, OLED dark palette).
   - Fetches **Google News RSS** + dynamic topic queries + custom RSS feeds directly when standalone, and receives pushed ranked feeds from your phone when paired.
   - Article detail reader with live excerpt loading, **More / Less** feedback, **Save offline**, **Hide publisher**, and **Open on phone**.

2. **Android Phone Companion & Multi-Signal Trainer (`:mobile`)**
   - **Google Discover Passive Trainer (`AccessibilityService`, opt-in):** Whenever you naturally swipe left to Google Discover on your phone, it reads visible headlines & publishers locally to train your interest graph (and optionally mirrors recently seen cards to the watch).
   - **Google Takeout Local Import:** Import `MyActivity.json` (Discover/Search/Chrome), `MyActivity.html`, YouTube `watch-history.json`, or `subscriptions.csv` right on-device—100% private, no server needed.
   - **YouTube Data API v3 (`youtube.readonly`, optional):** Import Subscriptions & Liked Videos using an OAuth token from your own Google Cloud project. *(Google deprecated the Watch History REST endpoint, so Takeout covers watch/search/Chrome history.)*
   - **Background Watch Sync (`WorkManager` + Wearable Data Layer):** Periodically fetches fresh personalized stories and pushes them to your watch while your phone stays locked in your pocket.

3. **Shared Core Engine (`:core`)**
   - Unicode-aware English & Hebrew keyword/phrase extractor.
   - Multi-signal `InterestEngine` with freshness decay, phrase bonuses, muted topics, blocked publishers, and publisher diversity.
   - RSS 2.0 / Atom parser + Jsoup article excerpt reader.
   - DataStore persistence.

## Modules

- `:core` — Shared models, `KeywordExtractor`, `InterestEngine`, `TakeoutParser`, `RssClient`, `AppStore`, `WearPaths`
- `:wear` — Wear OS Material 3 Expressive watch app
- `:mobile` — Android phone companion & trainer app

## Downloads & CI

Every push to `main` runs `.github/workflows/build-apk.yml` to execute `:core:testDebugUnitTest`, compile both APKs, upload them as workflow artifacts, and publish them on the **latest** GitHub Release:

- `WristDiscover-Wear.apk`
- `WristDiscover-Phone.apk`

Both APKs share `applicationId = "com.wristdiscover"` as required by the Wearable Data Layer API for watch ↔ phone communication.

## Building Locally

```bash
./gradlew :core:testDebugUnitTest :wear:assembleDebug :mobile:assembleDebug
```

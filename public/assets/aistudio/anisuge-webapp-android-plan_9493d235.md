# AniSuge — Native Android WebApp Shell Implementation Plan

**Target Platform:** Google AI Studio (Android Build Mode)\
**Project Name:** **AniSuge** (`com.anisuge.app`, new standalone Android project)\
**Architecture:** Pure Kotlin Android Host + Hardened `AppWebView` + Native uBlock Origin Lite (uBOL) Filter Engine + Dual-Layer Local Cache/Preload + True Native Fullscreen & PiP\
**Target Website:** `https://anisuge.tv` (`https://anisuge.tv/home`)

---

## 1. Architectural Overview & Core Product Decisions

This is a **new standalone Android project** named **AniSuge** that wraps `https://anisuge.tv` in a native Kotlin host engineered to feel indistinguishable from a native app—removing browser chrome, text-selection clutter, tap-and-hold menus, ads, popups, and cold-start blank screens.

| Feature | Locked Implementation Approach |
| :--- | :--- |
| **App Name & Branding** | **AniSuge** (`com.anisuge.app`), matching the real website name and dark crimson palette (`#161616` background, `#1B1B1B` surfaces, `#E50914` / `#F6212B` crimson accents) from launch splash through WebView paint. |
| **uBlock Origin Lite (uBOL) Integration** | Integrates official **uBlock Origin Lite** rulesets from GitHub (`https://github.com/uBlockOrigin/uBOL-home`) with **all filter lists enabled by default** inside a native Kotlin `UbolFilterEngine` hooking `WebViewClient.shouldInterceptRequest()`, `ServiceWorkerClient.shouldInterceptRequest()`, popup traps (`onCreateWindow`), and cosmetic CSS injection. *(Technical note below on Android WebView vs. GeckoView.)* |
| **Zero Text Selection & No Browser Menus** | Dual-layer suppression: custom `AppWebView` overriding `startActionMode` / `onCreateContextMenu` / `OnLongClickListener`, **plus** injected CSS (`user-select: none`, `-webkit-touch-callout: none`) and JS event guards—strictly exempted on `<input>`, `<textarea>`, and `[contenteditable="true"]` so Search, Jump-to-Episode, and Settings inputs work normally. |
| **Fullscreen Optimizations** | Native `WebChromeClient.onShowCustomView` overlay container, `configChanges` zero-reload rotation, `WindowInsetsControllerCompat` immersive sticky bars, API 30+ `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` (API 28–29 `SHORT_EDGES`), sensor landscape lock, `FLAG_KEEP_SCREEN_ON`, PiP support, and clean Back gesture hierarchy. |
| **Preload / Local Cache + Seamless Online Transition** | **Dual-WebView Crossfade Architecture**: instantly renders the locally cached page snapshot (`filesDir/page_cache/home_snapshot.html`, or bundled `assets/preload/home_shell.html` on first boot) in `< 150ms`, fetches live `https://anisuge.tv/home` in a hidden `liveWebView` in parallel, crossfades (`250ms`) on ready, releases the cache WebView to free RAM, and updates the disk cache asynchronously. |
| **SDK & Build Stability** | `minSdk = 26`, `targetSdk = 35`, `compileSdk = 35` (or AI Studio's pre-tested template SDK), pure Kotlin + Jetpack Compose shell (for splash, crimson loading bar, offline banner, and native Shields drawer) + OkHttp 4 + `kotlinx.serialization`. Zero Hilt/KSP complexity. |

> \[!NOTE\] **Why Native Kotlin uBOL Rulesets in Android `WebView` (vs. Raw `.crx`/`.xpi` Extensions):** Standard Android `WebView` does not expose Chrome's Manifest V3 `chrome.declarativeNetRequest` extension runtime (running an unmodified uBOL `.xpi` binary natively requires **Mozilla GeckoView**, which adds \~80 MB+ of native libraries and is incompatible with standard Android Build Mode templates). Because uBOL is 100% declarative—compiling filter lists into static JSON rulesets under `uBlockOrigin/uBOL-home/chromium/rulesets/`—parsing and executing those exact uBOL JSON rulesets natively inside Kotlin `shouldInterceptRequest()` delivers the same declarative blocking with zero bloat, faster startup, and full Build Mode compatibility.

---

## 2. Full Detailed Website Mapping (`anisuge.tv`)

This map is derived directly from `anisuge.tv.har` (`style.min.css`, `main.js`, `manifest.json`, and captured HTML structure) so the Android host, preloaded cache shell, ad-blocker allowlists, and UI/CSS injections align 1:1 with the real site.

### 2.1 Site Routes & Navigation Map

| Route Pattern | Page Purpose | Key Interactive Elements & Android Host Behavior |
| :--- | :--- | :--- |
| `/` & `/home` | Home Landing & Feeds | Continue Watching rail, Recently Updated (`All \| Sub \| Dub \| Trending`), Most Viewed (`Today \| Week \| Month` with `#1` hero + `#2–#10` list). **Primary cached/preloaded entry route.** |
| `/filter` | Multi-Facet Search & Filter | Keyword search, Type, Status, Rated, Score, Season, Language, Year, Sort dropdowns, Genre checkboxes. Editable `<input>` fields must remain text-selectable. |
| `/watch/<slug>` | Video Watch Page | Embedded HTML5 video player, `#media-controls`, `#media-servers`, `#media-seasons`, `#media-episode`, `#media-info`. Triggers fullscreen optimizations, `FLAG_KEEP_SCREEN_ON`, and PiP eligibility. |
| `/member/continue-watching` | Continue Watching List | Cards with `EP X`, `.d-info .current-time` (`#E50914`), `.d-info` duration (`#545454`), `.d-status` (`#2D2D2D`) + `.d-status .running` (`2px` `#F6212B`), remove & clear controls. |
| `/member/watch-list` | Watchlist Folders | Folder tabs (Watching, Plan to Watch, Completed, On-Hold, Dropped) and anime cards. |
| `/member/mal` | MyAnimeList Import | MAL list import/export form (`referer: https://anisuge.tv/member/mal`). Requires Android `WebChromeClient.onShowFileChooser` so picking `.xml`/`.xml.gz` files works natively! |
| `/member/users/settings` | Site Settings | `show_playing_in_home`, `title_lang` (`en`/`jp`), `prefered_source_type` (`""`/`sub`/`dub`), `auto_play`, `auto_next`, `auto_load_comment`, `skip_seconds` (default `5`), `auto_skip_intro`, `account_type`. |
| `/member/users/profile` & `/member/notifications` | Member Profile & Alerts | Linked from `#acc-nav`. Standard authenticated cookie persistence via `CookieManager.getInstance().setAcceptCookie(true)`. |

### 2.2 DOM Structure, CSS Selectors & Visual Tokens

| DOM Selector / Component | Exact Visual / Structural Role | Android Host / Injection Note |
| :--- | :--- | :--- |
| `body`, `html` | Canvas `#161616`, primary text `#EDEDED`, font `Pathway Extreme` | Match Android `windowBackground`, `statusBarColor`, `navigationBarColor`, and `WebView.setBackgroundColor(0xFF161616.toInt())` so transitions never flash white. |
| `header` & `#acc-nav` | Persistent header (`EN \| JP` switcher, live search overlay, menu, schedule trigger) | Apply safe-area `padding-top` CSS variable or edge-to-edge inset padding so header never collides with Android status bar / punch-hole cutout. |
| `#schedule-section` | Slide-over 7-day airing schedule drawer | Ensure horizontal swipe inside schedule does not accidentally trigger Android system back gesture or pull-to-refresh. |
| `#media-controls` | Auto Play, Auto Next, Auto Skip, Skip Time, Prev/Next, Bookmark | Protect all button taps from long-press callouts (`-webkit-touch-callout: none`). |
| `#media-servers` | `SUB` and `DUB` server switcher rows | Allow legitimate video player iframe hosts while blocking ad-redirect overlays and `window.open` popunders. |
| `#media-seasons` | Horizontal season/relation carousel | Preserve smooth horizontal touch scrolling. |
| `#media-episode` | Range dropdown, episode jump `<input>`, `SUB/DUB` toggle, dense grid (`.active` `#BE0711`/`#000`, `:visited` `#2E1313`/`#494949`, filler `#42360E`) | Keep episode jump `<input>` selectable/editable while blocking selection on episode tile links. |
| `#media-info` | Poster, EN/JP title, synopsis, metadata | Disable accidental text highlight when scrolling synopsis; allow intentional copy only if user enables "Allow Text Selection" in native settings. |
| `.type.type-tv` / `.type-movie` / `.type-ona` | Type badges (`#359FED` / `#14864D` / `#E50914`, `#EDEDED` text) | Replicated in `assets/preload/home_shell.html` skeleton for seamless visual continuity. |
| Inline SVG Symbols (`#icon-sub`, `#icon-dub`, `#icon-download`) | `viewBox="0 0 100 100"` badge icons | Cached locally along with `style.min.css` in `filesDir/page_cache/`. |

### 2.3 Verified Trackers & Ad Domains from `anisuge.tv.har` (Always Blocked)

These domains appeared directly in `anisuge.tv.har` and must be blocked at the network layer (`shouldInterceptRequest`) before any byte is fetched:

* `nekostream.site` (ad/monetization script loader)
* `statlytic.net` (analytics/tracker)
* `static.cloudflareinsights.com` (telemetry beacon)
* `platform-api.sharethis.com` (social tracking widget)
* Third-party popunder/redirect domains triggered via `window.open` or transparent overlay `<a>`/`<div>` traps on video clicks.
* *(Note: Only allow `www.google.com/recaptcha` / Cloudflare challenge scripts if an interactive login/turnstile gate is actively required by the user; otherwise block passive tracker beacons.)*

---

## 3. uBlock Origin Lite (uBOL) GitHub Integration (`data/adblock/`)

### 3.1 Official GitHub Source & Full Default Filter Profile

Source repository: **`https://github.com/uBlockOrigin/uBOL-home`** (GPL-3.0)

* Ruleset manifest index: `chromium/rulesets/ruleset-details.json`
* Compiled DNR JSON rulesets: `chromium/rulesets/main/<ruleset-id>.json`

**Full Filter Profile — ALL Enabled by Default on First Launch:**

1. `default` — uBlock Origin built-in filters + EasyList + EasyPrivacy + Peter Lowe's Ad & tracking server list
2. `ublock-badware` — Badware & malware risk domains
3. `adguard-mobile` — Mobile-specific ad & popunder networks
4. `annoyances-cookies` — Cookie consent banners
5. `annoyances-overlays` — Full-page overlays & modal traps
6. `annoyances-widgets` — Social share & chat widgets (e.g. ShareThis)
7. `annoyances-others` — Miscellaneous web annoyances
8. `anisuge-custom.json` — Local high-priority site rules (blocking `nekostream.site`, `statlytic.net`, `cloudflareinsights.com`, `sharethis.com`, plus cosmetic hiding rules for ad slots and transparent click-hijack overlays while explicitly allowlisting `anisuge.tv` core assets and video stream hosts).

### 3.2 Native Kotlin `UbolFilterEngine` Architecture

```text
app/src/main/assets/ubol/
├── ruleset-details.json
├── default.json                 (Pre-bundled snapshot from uBlockOrigin/uBOL-home)
├── ublock-badware.json
├── adguard-mobile.json
├── annoyances-cookies.json
├── annoyances-overlays.json
├── annoyances-widgets.json
├── annoyances-others.json
└── anisuge-custom.json
```

* **Fast Startup Parsing (`Dispatchers.Default`)**:
  * Parse DNR JSON rules (`id`, `priority`, `action.type` \[`block`, `allow`, `allowAllRequests`\], `condition.urlFilter`, `condition.requestDomains`, `condition.excludedRequestDomains`, `condition.initiatorDomains`, `condition.resourceTypes`).
  * Index domain-only rules into a `HashSet<String>` (matching exact host + parent subdomains in `O(labels)` time) and path/wildcard `urlFilter` rules into a lightweight compiled matcher.
  * Keep memory compact and lookup latency `< 0.2ms` per request so WebView page loads never stall.
* **Triple Interception Hook**:
  1. **`WebViewClient.shouldInterceptRequest(view, request)`**: Checks every subresource (scripts, XHR/fetch, images, iframes, stylesheets). Blocked requests immediately return an empty `WebResourceResponse("text/plain", "utf-8", 204, "No Content", mapOf("Access-Control-Allow-Origin" to "*"), ByteArrayInputStream(ByteArray(0)))`.
  2. **`ServiceWorkerController.getInstance().setServiceWorkerClient(...)`**: Runs the same `UbolFilterEngine` on Service Worker background fetches so trackers cannot bypass `WebViewClient`.
  3. **Popup & Redirect Shield (`WebChromeClient.onCreateWindow` + `shouldOverrideUrlLoading`)**:
     * Enable `settings.setSupportMultipleWindows(true)` and `settings.javaScriptCanOpenWindowsAutomatically = false`.
     * Inside `onCreateWindow`, inspect the target URL via `HitTestResult` or a disposable probe: if the domain is third-party / ad-blocked, **silently drop it** (`return false`) and increment the blocked counter. Never let a tap on the video player hijack the screen with a casino/ad redirect!
     * Inside `shouldOverrideUrlLoading`, block navigation away from `anisuge.tv` to unknown ad/redirect domains unless the user explicitly confirms an external link.
* **Cosmetic Filtering**: Injects a collapsed-element `<style id="ubol-cosmetic">` stylesheet (`display: none !important; visibility: hidden !important; pointer-events: none !important;`) targeting known ad containers and invisible click-jacking overlays.
* **GitHub Ruleset Auto-Updater (`UbolRulesetUpdater`)**:
  * Fetches updated `ruleset-details.json` and enabled `chromium/rulesets/main/<id>.json` files from `https://raw.githubusercontent.com/uBlockOrigin/uBOL-home/main/...` into `context.filesDir/ubol_rules/` on Wi-Fi / manual refresh in the native **Shields Sheet**, falling back cleanly to bundled `assets/ubol/` if offline.

---

## 4. Disabling Text Selection & Browser Tap-and-Hold Menus

To give AniSuge a crisp, native-app touch feel with zero accidental blue text highlights, magnifying loupes, or "Copy / Share / Open in New Tab" browser menus:

### 4.1 Native Android Layer (`AppWebView.kt`)

Create a custom `AppWebView(context, attrs) : WebView(context, attrs)`:

1. **Suppress Long-Press & Haptics**:

   ```kotlin
   isLongClickable = false
   isHapticFeedbackEnabled = false
   setOnLongClickListener { true } // Consumes long-press before Chromium opens link/image menus
   ```
2. **Suppress Floating Text-Selection `ActionMode` (Outside Inputs)**:
   * Track `var isEditableInputFocused: Boolean = false` (updated via a tiny `@JavascriptInterface` bridge on `focusin`/`focusout` of `input, textarea, [contenteditable="true"]`).
   * Override `startActionMode(callback: ActionMode.Callback?)` and `startActionMode(callback: ActionMode.Callback?, type: Int)`:
     * When `!isEditableInputFocused` (normal body elements), return `null` so Android never renders the floating Copy/Share/Web Search toolbar.
     * When `isEditableInputFocused` (Search bar, Episode Jump input, Settings number input), delegate to `super.startActionMode(...)` so paste/cut/select-all still work seamlessly!
3. **Suppress `ContextMenu`**: Override `onCreateContextMenu(menu: ContextMenu?)` as a no-op.

### 4.2 Injected CSS & JS Hardening Layer (`AppShellInjector.kt`)

Injected immediately on `onPageStarted` (via `evaluateJavascript`) and reinforced on `onPageFinished` (and inside `MutationObserver` for SPA/AJAX updates):

```css
/* Injected as <style id="anisuge-native-ux"> */
html, body, body * {
  -webkit-user-select: none !important;
  user-select: none !important;
  -webkit-touch-callout: none !important;
  -webkit-tap-highlight-color: transparent !important;
}
img, a, video {
  -webkit-user-drag: none !important;
  user-drag: none !important;
}
input, textarea, [contenteditable="true"], select {
  -webkit-user-select: text !important;
  user-select: text !important;
  -webkit-touch-callout: default !important;
}
```

```javascript
// Suppress browser contextmenu, selectstart, and dragstart outside editable fields
(function() {
  if (window.__anisugeUxLocked) return;
  window.__anisugeUxLocked = true;
  const isEditable = (el) => el && el.closest && el.closest('input, textarea, [contenteditable="true"], select');

  document.addEventListener('contextmenu', (e) => {
    if (!isEditable(e.target)) { e.preventDefault(); e.stopPropagation(); }
  }, true);

  document.addEventListener('selectstart', (e) => {
    if (!isEditable(e.target)) { e.preventDefault(); }
  }, true);

  document.addEventListener('dragstart', (e) => {
    if (!isEditable(e.target)) { e.preventDefault(); }
  }, true);

  document.addEventListener('focusin', (e) => {
    if (window.AniSugeBridge) window.AniSugeBridge.setEditableFocused(!!isEditable(e.target));
  }, true);

  document.addEventListener('focusout', () => {
    if (window.AniSugeBridge) window.AniSugeBridge.setEditableFocused(false);
  }, true);
})();
```

---

## 5. Additional Fullscreen & Video Playback Optimizations

### 5.1 Manifest & Window Configuration

```xml
<activity
    android:name=".MainActivity"
    android:exported="true"
    android:hardwareAccelerated="true"
    android:supportsPictureInPicture="true"
    android:resizeableActivity="true"
    android:launchMode="singleTask"
    android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|uiMode|keyboardHidden">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
</activity>
```

### 5.2 Zero-Reload Custom View Fullscreen (`FullscreenWebChromeClient.kt`)

1. **Dedicated Fullscreen Container**: Mount a full-screen `FrameLayout` (`#000000` background, `View.GONE` by default) directly above the `WebView` container in `MainActivity`.
2. **`onShowCustomView(view, callback)`**:
   * Store `customView` and `customViewCallback`.
   * Attach `view` to `fullscreenContainer` (`MATCH_PARENT x MATCH_PARENT`), set `fullscreenContainer.visibility = View.VISIBLE`, and hide the main `WebView` layer (`View.INVISIBLE`—never destroy or detach it!).
   * Lock orientation to `ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE`.
   * Enter immersive sticky mode via `WindowInsetsControllerCompat`:
     * `systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`
     * `hide(WindowInsetsCompat.Type.systemBars())`
   * Set display cutout mode to fill behind camera punch-holes without black bars:
     * API 30+: `WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS`
     * API 28–29: `WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`
   * Add `WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON`.
3. **`onHideCustomView()`**:
   * Remove `customView` from `fullscreenContainer`, hide `fullscreenContainer`, invoke `customViewCallback.onCustomViewHidden()`, restore `WebView` visibility (`View.VISIBLE`).
   * Restore `ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED`, show `WindowInsetsCompat.Type.systemBars()`, and clear `FLAG_KEEP_SCREEN_ON`.
4. **Embedded Player & Sensor Optimizations**:
   * Enable `settings.mediaPlaybackRequiresUserGesture = false` (supports site's Auto Play & Auto Next).
   * Enable `settings.domStorageEnabled = true`, `settings.javaScriptEnabled = true`, `settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE` (for video CDN compatibility), and `CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)` (only for non-blocked player frames).
   * **Sensor Auto-Fullscreen (Optional Toggle, Default ON)**: Attach an `OrientationEventListener` that checks `Settings.System.ACCELEROMETER_ROTATION == 1`; when on `/watch/` and rotated to landscape while a `<video>` is playing, dispatches a JS fullscreen request (`video.requestFullscreen()`) with an anti-snapback latch when the user manually exits fullscreen.
   * **Picture-in-Picture (PiP)**: When `customView != null` (video fullscreen active) and `onUserLeaveHint()` fires, enter 16:9 PiP (`PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))`) so video keeps playing in a floating window.
   * **Back Button Priority Chain (`OnBackPressedCallback`)**:
     1. If `customView != null` → call `onHideCustomView()` (exit fullscreen).
     2. Else if native Shields/Settings sheet is open → close sheet.
     3. Else if `liveWebView.canGoBack()` → `liveWebView.goBack()`.
     4. Else → finish activity.
   * **File Upload Support (`onShowFileChooser`)**: Wire `ActivityResultContracts.OpenDocument` inside `WebChromeClient.onShowFileChooser` so `/member/mal` XML file uploads work natively from Android storage.

---

## 6. Preload / Local Storage Cache & Seamless Transition to Online View

To eliminate blank white screens and slow mobile cold starts, AniSuge uses a **Dual-Layer Cache-First + Seamless Live Crossfade** architecture (`data/cache/PageCacheManager.kt`).

### 6.1 Storage Layout (`context.filesDir/page_cache/`)

```text
filesDir/page_cache/
├── home_snapshot.html       // Latest sanitized HTML of https://anisuge.tv/home
├── meta.json                // { "url": "...", "savedAtEpochMs": ..., "etag": "..." }
└── assets/                  // Cached static resources (style.min.css, fonts, icons)
```

Plus a lightweight **first-launch preloaded shell** bundled in `app/src/main/assets/preload/home_shell.html` styled with exact `#161616` / `#1B1B1B` / `#E50914` AniSuge header, skeleton cards, and crimson shimmer so even the very first cold boot before any cache exists renders instantaneously.

### 6.2 Step-by-Step Seamless Launch & Transition Flow

1. **T = 0ms (Cold Start)**:
   * Android Splash Screen (`#161616` background + AniSuge icon) hands off immediately to `MainActivity` (`#161616` window background).
2. **T < 150ms (Instant Preloaded / Cached Render)**:
   * `cachedWebView` loads `filesDir/page_cache/home_snapshot.html` (if present and valid) or `assets/preload/home_shell.html` via `loadDataWithBaseURL("https://anisuge.tv/home", html, "text/html", "UTF-8", null)`.
   * Cached static CSS/fonts/images inside `filesDir/page_cache/assets/` are served locally via `shouldInterceptRequest()` so the cached page paints immediately—even with zero network!
   * A thin, non-intrusive `2.dp` `#F6212B` crimson progress bar animates along the top edge while the online view loads.
3. **T = 150ms (Parallel Live Online Fetch)**:
   * In parallel, `liveWebView` (initially `alpha = 0f`, invisible behind or layered ready to reveal) loads `https://anisuge.tv/home` with `UbolFilterEngine`, `AppShellInjector`, and `WebSettings.LOAD_DEFAULT` active.
4. **T = Live Ready (Seamless Crossfade)**:
   * When `liveWebView` fires `onPageFinished` and passes a readiness check (`document.readyState === 'complete'` and no network error):
     * Sync any user scroll offset (`cachedWebView.scrollY` → `liveWebView.scrollTo(0, scrollY)`).
     * Animate `liveWebView.alpha` `0f → 1f` over `250ms` (`FastOutSlowInEasing`) while hiding the crimson progress bar.
     * Once the crossfade completes, remove and call `cachedWebView.destroy()` to reclaim RAM completely.
5. **Post-Load Snapshot Refresh (Background)**:
   * After `liveWebView` settles on `/home`, extract the clean rendered HTML (`document.documentElement.outerHTML` stripped of transient ad/script tags) via `evaluateJavascript` on a background coroutine and atomically write it to `filesDir/page_cache/home_snapshot.html` (via temp file + rename) for the next launch.
   * Cache immutable static assets (`style.min.css`, `.woff2`, logo/icons) in `filesDir/page_cache/assets/` with a `50 MB` LRU size cap.
6. **Offline Fallback (Zero Ugly Error Pages)**:
   * If `liveWebView` encounters `ERROR_HOST_LOOKUP`, `ERROR_CONNECT`, `ERROR_TIMEOUT`, or `onReceivedError` for the main frame:
     * Keep `cachedWebView` visible (`alpha = 1f`) so the user never sees Chromium's `net::ERR_INTERNET_DISCONNECTED` page.
     * Show a slim dark `#1B1B1B` bottom bar with `#E50914` accent: **"Offline — viewing cached page"** + **"Retry"** button.

---

## 7. Clean Project Package Structure

```text
app/src/main/
├── assets/
│   ├── preload/
│   │   └── home_shell.html              // Instant dark #161616 AniSuge first-boot shell
│   └── ubol/
│       ├── ruleset-details.json         // Official uBlockOrigin/uBOL-home index
│       ├── default.json                 // uBlock filters + EasyList + EasyPrivacy + Peter Lowe
│       ├── ublock-badware.json
│       ├── adguard-mobile.json
│       ├── annoyances-cookies.json
│       ├── annoyances-overlays.json
│       ├── annoyances-widgets.json
│       ├── annoyances-others.json
│       └── anisuge-custom.json          // Site-specific HAR blocks (nekostream, statlytic, etc.)
└── java/com/anisuge/app/
    ├── AniSugeApplication.kt            // Initializes AppContainer + ServiceWorker ad-block hook
    ├── AppContainer.kt                  // Singletons: UbolFilterEngine, PageCacheManager, OkHttp, Prefs
    ├── MainActivity.kt                  // Edge-to-edge, Dual-WebView crossfade, Fullscreen, PiP, Back chain
    ├── data/
    │   ├── adblock/
    │   │   ├── UbolRuleModels.kt        // DNR JSON @Serializable models
    │   │   ├── UbolFilterEngine.kt      // Fast domain trie + URL filter + cosmetic CSS
    │   │   └── UbolRulesetUpdater.kt    // Fetches updates from GitHub uBlockOrigin/uBOL-home
    │   ├── cache/
    │   │   └── PageCacheManager.kt      // Disk HTML snapshot + 50MB LRU static asset cache
    │   └── prefs/
    │       └── AppPreferences.kt        // DataStore: uBOL toggles, text-select lock, sensor fullscreen, PiP
    └── ui/
        ├── webview/
        │   ├── AppWebView.kt            // Custom WebView: disables long-press, ActionMode, ContextMenu
        │   ├── AppShellInjector.kt      // Injects anti-selection CSS/JS, uBOL cosmetic CSS, UX bridge
        │   ├── AniSugeWebViewClient.kt  // Ad-block interception, cache serving, popup/redirect guard
        │   └── FullscreenWebChromeClient.kt // CustomView fullscreen, cutouts, sensor landscape, file chooser
        └── overlay/
            ├── TopProgressBar.kt        // 2.dp #F6212B loading bar
            ├── OfflineBanner.kt         // Dark crimson cached-mode retry bar
            └── ShieldsDrawerSheet.kt    // Native overlay: blocked count, uBOL rulesets, Refresh GitHub, Clear Cache
```

---

## 8. Phased Copy-Paste Prompts for Google AI Studio (Android Build Mode)

Run these **4 sequential prompts** in order in a **new Android project** in Google AI Studio. Confirm each phase compiles cleanly before pasting the next.

### Phase 1 Prompt — New `AniSuge` Project Shell, Dark Theme, Custom `AppWebView` & Text-Selection Lock

> Create a new Android app in Kotlin named **AniSuge** (`com.anisuge.app`, `minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`) using Jetpack Compose (Material 3) for native overlays and a hardened native Android `WebView` hosting `https://anisuge.tv/home`. Do NOT use Hilt—use a manual `AppContainer` initialized in `AniSugeApplication`.
>
> Add dependencies: Compose BOM, Material 3, Material Icons Extended, OkHttp 4, `kotlinx-serialization-json`, DataStore Preferences, and AndroidX Core SplashScreen (`androidx.core:core-splashscreen`).
>
> 1. **Theme & Zero White Flash**: Set `windowBackground`, Splash Screen background, status bar, navigation bar, and `WebView` background to `#161616`, with crimson accent `#E50914` / `#F6212B` and surface `#1B1B1B`. Enable `enableEdgeToEdge()`.
> 2. **Manifest**: Configure `MainActivity` with `android:hardwareAccelerated="true"`, `android:supportsPictureInPicture="true"`, `android:resizeableActivity="true"`, and `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|uiMode|keyboardHidden"`.
> 3. **Custom `AppWebView` (`ui/webview/AppWebView.kt`)**:
>    * Disable browser long-press menus: `isLongClickable = false`, `isHapticFeedbackEnabled = false`, `setOnLongClickListener { true }`, and no-op `onCreateContextMenu`.
>    * Override `startActionMode` (both overloads) to return `null` whenever `isEditableInputFocused == false`, suppressing Copy/Share/Web Search toolbars on normal page body elements while still allowing editing/paste inside `<input>`, `<textarea>`, and `[contenteditable="true"]`.
> 4. **`AppShellInjector` (`ui/webview/AppShellInjector.kt`)**: Inject CSS (`-webkit-user-select: none !important; user-select: none !important; -webkit-touch-callout: none !important; -webkit-tap-highlight-color: transparent !important; -webkit-user-drag: none !important;`, exempted for `input, textarea, [contenteditable="true"], select`) plus JS listeners blocking `contextmenu`, `selectstart`, and `dragstart` outside editable fields and notifying `AniSugeBridge.setEditableFocused(Boolean)`. Verify clean compilation.

### Phase 2 Prompt — uBlock Origin Lite (uBOL) GitHub Ruleset Engine (Full Filters Enabled by Default)

> Implement the native Kotlin **uBlock Origin Lite (uBOL)** blocking engine in `data/adblock/` sourced from `https://github.com/uBlockOrigin/uBOL-home`:
>
> 1. Create `assets/ubol/` with `ruleset-details.json` and pre-bundled starter DNR JSON rulesets (`default.json`, `ublock-badware.json`, `adguard-mobile.json`, `annoyances-cookies.json`, `annoyances-overlays.json`, `annoyances-widgets.json`, `annoyances-others.json`, and `anisuge-custom.json` explicitly blocking `nekostream.site`, `statlytic.net`, `static.cloudflareinsights.com`, `platform-api.sharethis.com`, and common popunder networks).
> 2. Implement `UbolRuleModels.kt` and `UbolFilterEngine.kt` with **all rulesets enabled by default**: parse DNR JSON rules (`urlFilter`, `requestDomains`, `excludedRequestDomains`, `initiatorDomains`, `resourceTypes`, `action.type` = `block`/`allow`) into a fast domain-set + URL matcher running in `< 0.2ms` per check, plus a `StateFlow<Int>` blocked-request counter and cosmetic CSS hiding stylesheet.
> 3. Wire `UbolFilterEngine` into:
>    * `AniSugeWebViewClient.shouldInterceptRequest` (returning empty `204` `WebResourceResponse` on match),
>    * `ServiceWorkerController.getInstance().setServiceWorkerClient` (filtering Service Worker requests),
>    * `onCreateWindow` popup trap (`setSupportMultipleWindows(true)`, `javaScriptCanOpenWindowsAutomatically = false`) that silently drops third-party ad popups/popunders,
>    * `shouldOverrideUrlLoading` guard preventing silent hijacks to ad domains.
> 4. Implement `UbolRulesetUpdater.kt` using OkHttp to download fresh `ruleset-details.json` and `chromium/rulesets/main/<id>.json` from `https://raw.githubusercontent.com/uBlockOrigin/uBOL-home/main/chromium/rulesets/` into `filesDir/ubol_rules/` and hot-reload the engine. Verify clean compilation.

### Phase 3 Prompt — Preload / Local Page Cache & Seamless Transition to Online View

> Implement the instant-launch local cache and seamless online transition system in `data/cache/PageCacheManager.kt` and `MainActivity.kt`:
>
> 1. Create `assets/preload/home_shell.html` styled in exact AniSuge dark crimson (`#161616` background, `#1B1B1B` header/cards, `#2D2D2D` borders, `#E50914` accent, `Pathway Extreme` / sans-serif) as the first-boot preloaded shell.
> 2. Implement `PageCacheManager.kt` storing:
>    * `filesDir/page_cache/home_snapshot.html` + `meta.json` (atomic temp-file write + rename),
>    * `filesDir/page_cache/assets/` (50 MB LRU disk cache for static CSS, fonts, and icons).
> 3. Wire a **Dual-WebView Seamless Crossfade** in `MainActivity`:
>    * On cold launch, immediately render `filesDir/page_cache/home_snapshot.html` (or `assets/preload/home_shell.html` if no snapshot exists yet) in `cachedWebView` using `loadDataWithBaseURL("https://anisuge.tv/home", ...)` while showing a slim `2.dp` `#F6212B` top progress bar.
>    * In parallel, load live `https://anisuge.tv/home` in `liveWebView` (`alpha = 0f`) with `UbolFilterEngine` and `AppShellInjector` active.
>    * When `liveWebView` completes (`onPageFinished` + no main-frame error), sync scroll position, crossfade `liveWebView` `alpha` `0f → 1f` over `250ms`, destroy `cachedWebView` to reclaim RAM, and asynchronously capture & save the cleaned live HTML back to `filesDir/page_cache/home_snapshot.html`.
>    * If offline or main-frame load fails, keep `cachedWebView` visible and display a dark `#1B1B1B`/`#E50914` `OfflineBanner` ("Offline — viewing cached page" + "Retry") instead of Chromium's error page. Verify clean compilation.

### Phase 4 Prompt — Native Fullscreen Optimizations, PiP, File Chooser & Shields Drawer

> Complete the fullscreen video player experience and native controls:
>
> 1. **`FullscreenWebChromeClient.kt`**:
>    * Implement `onShowCustomView` / `onHideCustomView` attaching fullscreen HTML5 video into a top-level `#000000` `FrameLayout` above the `WebView` without reloading the page.
>    * Lock `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`, hide system bars via `WindowInsetsControllerCompat` (`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`), set `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` on API 30+ (`SHORT_EDGES` on API 28–29), and toggle `FLAG_KEEP_SCREEN_ON`.
>    * Implement `onShowFileChooser` with `ActivityResultContracts.OpenDocument` so `/member/mal` XML file uploads work natively.
> 2. **Sensor Auto-Fullscreen & PiP**:
>    * Add an `OrientationEventListener` (enabled by default, respecting `Settings.System.ACCELEROMETER_ROTATION` + manual-exit anti-snapback latch) and 16:9 PiP entry in `onUserLeaveHint()` when fullscreen video is active.
> 3. **Back Gesture Priority Chain (`OnBackPressedCallback`)**:
>    * (1) Exit video fullscreen (`onHideCustomView()`) → (2) close native Shields sheet → (3) `liveWebView.goBack()` → (4) exit app.
> 4. **`ShieldsDrawerSheet.kt`**:
>    * Add a subtle native floating/edge-swipe **AniSuge Shields** bottom sheet displaying: live uBOL blocked-request count, toggles for each uBOL ruleset (all ON by default), **"Update uBOL Filters from GitHub"** button, **Sensor Auto-Fullscreen** & **PiP** toggles, **Text-Selection Lock** toggle (ON by default), and **Clear Page Cache** button. Verify full build and clean compilation.

---

## 9. Final Verification Checklist

* \[ \] **Real Branding & Zero White Flash**: App installs as **AniSuge**; cold launch transitions `#161616` splash → cached/preloaded view → live online view with zero white flash.
* \[ \] **uBOL Full Filter Blocking**: `nekostream.site`, `statlytic.net`, `cloudflareinsights.com`, `sharethis.com`, and video-click ad popunders are blocked (`204` / dropped `onCreateWindow`) with all uBOL rulesets enabled by default; GitHub ruleset refresh downloads cleanly into `filesDir/ubol_rules/`.
* \[ \] **No Text Selection or Browser Menus**: Long-pressing titles, synopses, posters, or episode tiles never highlights text, triggers haptics, or opens Copy/Share/Link menus—while tapping the Search bar, Episode Jump input, or Settings inputs still allows normal typing and paste.
* \[ \] **True Native Fullscreen & PiP**: Tapping video fullscreen fills 100% of the screen behind display cutouts in landscape with zero page reload, keeps the screen awake, enters 16:9 PiP on Home press, and exits fullscreen cleanly on Back gesture.
* \[ \] **Preload & Offline Transition**: Airplane-mode launch opens the cached snapshot smoothly with the crimson "Offline — viewing cached page • Retry" banner; re-enabling network transitions seamlessly to the live online view and refreshes `home_snapshot.html`.
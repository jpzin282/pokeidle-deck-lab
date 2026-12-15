# Engine comparison — Android WebView multi-profile

Date: 2026-12-15

## Why this branch exists
The public PokeIdle app page exposes multiple HTML canvas surfaces (the main game scene and separate PvP/event canvases). That confirms the engine must support a full DOM + JavaScript + Canvas runtime; a static page or simple HTTP client is not an equivalent replacement. Source page: https://pokeidle.io/app

GeckoView is no longer the assumed final engine. This branch evaluates the Android System WebView (Chromium/Blink/V8) with four isolated browser profiles.

## Confirmed API behavior
- AndroidX WebKit 1.9.0 introduced multi-profile WebView support.
- Each Profile has independent cookies, WebStorage and ServiceWorkerController.
- `WebViewCompat.setProfile(webView, profileName)` must run before the WebView is otherwise used (other than attaching it to the view hierarchy).
- `WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)` must be checked at runtime. The Lab refuses to open accounts if the installed Android System WebView does not support the feature.
- Profiles are named by fixed account slot, so the four account logins remain separate and persistent.

Sources:
- https://developer.android.com/reference/androidx/webkit/WebViewCompat#setProfile(android.webkit.WebView,java.lang.String)
- https://developer.android.com/reference/androidx/webkit/Profile
- https://developer.android.com/reference/androidx/webkit/ProfileStore
- https://developer.android.com/jetpack/androidx/releases/webkit

## Important memory caveat
This is not automatically a lower-RAM design. Chromium's upstream WebView renderer documentation states that each WebView Profile gets its own renderer process. Four profiles can therefore mean four Chromium renderer processes. The Android memory guide also warns that WebView memory is spread across the app/browser process and renderer processes, so measuring only the app's main process is misleading.

Sources:
- https://chromium.googlesource.com/chromium/src/+/HEAD/android_webview/renderer/README.md
- https://developer.android.com/topic/performance/memory/guide/webview-memory

## Current prototype
- Four WebViews, each assigned a distinct persistent profile: `pokeidle_lab_account_0` through `pokeidle_lab_account_3`.
- Four visible WebViews in a 2×2 grid to keep all four pages attached and observable.
- JavaScript and DOM storage enabled.
- Runtime feature detection; no unsafe fallback to a shared default profile.
- Main-frame load errors and renderer exits are recorded in diagnostics.
- Profile cookies are flushed after navigation completes and when a WebView is released.
- The Gecko runtime is not warmed up in this branch; it must remain uninitialized for a fair WebView memory test.

## Risks to verify on the Redmi 10
1. Whether the installed WebView provider supports MULTI_PROFILE.
2. Whether PokeIdle renders and progresses correctly in Chromium.
3. Whether Google login is accepted in embedded WebView and remains persistent per profile.
4. Whether all four profiles keep game progress and WebSocket connections alive.
5. Whether the four renderer processes use less total PSS/USS and CPU than GeckoView on the same device.
6. Whether four 2×2 viewports alter gameplay or server behavior.

## Measurement protocol
Use the same device, account state, hunt, game configuration, network and test duration for both engines:
- cold start and warm start;
- one account, then two, then four;
- PSS/USS for the app and every renderer/GPU process;
- total process count and peak memory;
- CPU load, input-to-response latency, frame times;
- per-account JS heartbeat, game-progress counter, WebSocket close/reconnect events;
- 30, 60 and 120-minute stability runs.

A candidate only wins if it preserves four independent logins and real game progress while reducing total memory and/or input latency. A successful build or a loaded page is not a pass.

## Other candidates
- Android System WebView with four profiles: first runnable Chromium alternative; process count may be high.
- WebLayer / Chromium embedder: investigate only if a supported Android embedding distribution and stable public API are available; likely not a lighter engine than WebView.
- CEF, Qt WebEngine, Crosswalk: not selected for the first Redmi 10 prototype because they bundle/bring a substantial engine or have weaker Android maintenance/support; require separate feasibility proof.
- Servo: not selected for the first test because it is not a drop-in browser runtime with demonstrated compatibility for this game's full web stack on Android.
- Native HTTP/WebSocket client: potentially the most radical low-memory path, but only after inspecting the game's public client behavior and proving the server exposes all required gameplay operations. It is not assumed feasible and must not be implemented by guessing undocumented endpoints.

## Safety / isolation
This branch is separate from the stable app and the other GeckoView experiment. It uses the Lab application ID and fixed independent WebView profile names. Never delete profiles except through an explicit per-slot reset after the associated WebView has been destroyed.

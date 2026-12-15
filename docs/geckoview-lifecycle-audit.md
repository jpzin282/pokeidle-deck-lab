# GeckoView lifecycle audit — baseline Lab

Date: 2026-12-15

## Source baseline
- Imported from `jpzin282/pokeidle-deck`, branch `fix/preserve-four-account-slots`, commit `0ee8d0a1d1c9c99ec6239865c264be22bcb00d86`.
- GeckoView dependency: `161.0.20261130185826`.
- This audit is based on the imported source and Mozilla's public API/architecture documentation. Javadocs surfaced by the current index include GeckoView 163; API behavior must be checked against 161 before relying on any newly added method.

## Findings from the app code
1. `AccountFocusScreen` creates a `GeckoView` only for the focused account and calls `setSession(session)`.
2. When the focus screen is disposed, `onRelease` calls `view.releaseSession()`. The session object is retained by `SessionManager`, but it is no longer attached to a GeckoView.
3. `SessionManager.suspend()` keeps a non-focused session active when memory saver is disabled, clears focus and applies the background Ultra script. `activate()` similarly marks non-focused sessions active and sets a priority hint.
4. The current state model can therefore report `Background` and call `setActive(true)` while the GeckoSession is detached from its GeckoView. That status alone does not prove that the page's timers, game loop or WebSocket remain alive.

## Mozilla documentation evidence
- GeckoView architecture: https://firefox-source-docs.mozilla.org/mobile/android/geckoview/contributor/geckoview-architecture.html
  - Describes GeckoRuntime as the engine instance, GeckoSession as a website/tab instance and GeckoView as the Android view that paints a session.
  - States that normally only GeckoSessions associated with a GeckoView are actually alive and able to receive events and fire timers.
  - Explains that recycling/destroying the view surface can mark the browser inactive and freeze the JavaScript engine.
- GeckoSession API: https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoSession.html
  - `open(runtime)` creates underlying Gecko objects asynchronously.
  - `close()` frees underlying objects and unloads the page; reopening does not restore page state.
  - `setActive(false)` significantly reduces memory but is intended only when the session is not visible; the API flushes session state.
- Android WebView memory guide: https://developer.android.com/topic/performance/memory/guide/webview-memory
  - WebView is a multi-process Chromium component with significant memory footprint; apps commonly share one renderer process among WebViews, unlike full Chrome's more separated renderer model.
- Android WebView API: https://developer.android.com/reference/android/webkit/WebView#setDataDirectorySuffix(java.lang.String)
  - Data-directory suffix is process-wide and must be configured before WebView initialization; separate processes require distinct data directories.

## Main engineering conclusion
The first experiment should not be a wholesale engine replacement. It should isolate the GeckoView lifecycle question: does a retained but detached session continue actual game progress? Current documentation says this is not a safe assumption. Build an experimental host that keeps each account's GeckoView attached to the Android view hierarchy while only one is interactable, then measure actual progress, heartbeat, WebSocket state, PSS and input latency.

## Experiment variants
- A: current behavior (one focused GeckoView; release view on navigation away).
- B: four GeckoViews remain attached in a 2x2 host; focused view receives touch/input, other views are non-interactive but remain attached.
- C: four attached views with inactive/offscreen rendering policy, only if supported and measured.
- D: detach non-focused views and compare as a control.

Do not use alpha=0, 1x1 sizing, or `setActive(true)` as proof that a background game continues. Each variant must record a JavaScript heartbeat, a game-progress counter and WebSocket/reconnect events for every account.

## Acceptance gate
A variant passes only if all four accounts demonstrate ongoing game progress over a 30/60/120-minute run, independent authentication persists, recovery does not loop, and memory/input-latency costs are measured against variant A on the same device and conditions.

# Servo Android feasibility spike

Date: 2026-12-15

## Why Servo is worth testing
Servo is a separate browser engine written in Rust, not a Chromium/WebView wrapper or a GeckoView build. The Servo project publishes an Android arm64 AAR and APK in release v0.2.0, so a real embedded-engine prototype is possible without compiling the full engine from scratch in the first step.

Sources:
- Release and Android AAR: https://github.com/servo/servo/releases/tag/v0.2.0
- Android embedding architecture: https://book.servo.org/design-documentation/android.html
- Android build requirements: https://book.servo.org/building/android.html

## Prototype scope
This branch loads the PokeIdle game in one ServoView and records page loading and frame metrics. It is deliberately a one-account compatibility/memory spike, not a four-account-ready build.

The CI downloads the arm64 AAR from the official Servo release and verifies its published SHA-256 checksum before compiling the app. The Android library's v0.2.0 build configuration declares minSdk 30; the target Redmi 10 running Android 12 meets that minimum.

## Browser capability risks
- PokeIdle's public app page contains multiple HTML canvas surfaces; a browser engine is required, not just an HTTP client.
- Servo has an implemented WebSocket DOM API in its source tree.
- Servo's Canvas support is actively improving, but some APIs such as IndexedDB and WebGL2 have been marked experimental in Servo's feature documentation. This prototype enables Servo's experimental web-platform mode to test the widest available feature set; it is not a production stability guarantee.
- Google OAuth, cookies, local storage, IndexedDB persistence and PokeIdle's actual game loop must all be tested on-device.

Sources:
- https://github.com/servo/servo/blob/main/components/script/dom/websocket.rs
- https://book.servo.org/design-documentation/experimental-features.html
- https://servo.org/blog/2026/05/31/april-in-servo/

## Four-account blocker
The first spike intentionally uses one account. The Android ServoView API in the released AAR does not expose a documented per-view profile/data-directory selector. Before attempting four simultaneous accounts, we must prove that each engine instance can have independent cookies, local storage, IndexedDB and cache. Sharing one profile would mix the four logins and is not acceptable.

If single-account compatibility and memory are promising, the next engineering task is to modify/fork the Android embedder so each account gets an explicit isolated data directory, then test whether multiple Servo instances coexist without excessive thread, GPU or memory overhead.

## Acceptance
A single-account Servo spike is worth advancing only if:
1. PokeIdle's canvas renders correctly and the game makes real progress.
2. WebSocket connection remains healthy.
3. Google or other login works and persists after app restart.
4. No critical required browser API is missing.
5. Total PSS/USS, CPU, frame time and input latency are competitive with GeckoView and Android WebView.

No memory advantage is assumed until measured on the same Redmi 10 under the same game conditions.

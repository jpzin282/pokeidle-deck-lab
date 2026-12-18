# Nexo headless port — Android design and verification plan

Branch: `experiment/nexo-headless-android-port`

## Objective

Port the architectural idea behind Nexo's Android Ultra-Eco mode into the native Deck APK: keep the game protocol engine outside the browser renderer and share one lightweight networking runtime across up to four account connections.

This is an Android/Kotlin implementation plan, not a port of Nexo's Node.js runtime. The existing OkHttp dependency is already present in the Lab and is the candidate transport.

## What the Nexo source establishes

At tag `v1.0.34`, Nexo's Android daemon starts one multi-account controller process, creates one controller per account, disables embedded-browser use, and shares the headless hunt evaluator. Its protocol engine connects to `wss://pokeidle.io`, with `https://pokeidle.io` as the origin. It also has reconnect backoff/jitter and watchdog logic.

The Android setup documented by Nexo is Termux + Node.js 22 + PWA. This branch deliberately does not embed Termux or Node.js: the target is a native Android APK.

Reference files:
- https://github.com/felipegakkeku/nexo-pokebot/blob/v1.0.34/src/headless/mobile-daemon.mjs
- https://github.com/felipegakkeku/nexo-pokebot/blob/v1.0.34/src/headless/multi-daemon.mjs
- https://github.com/felipegakkeku/nexo-pokebot/blob/v1.0.34/src/headless/protocol-engine.mjs
- https://github.com/felipegakkeku/nexo-pokebot/blob/v1.0.34/docs/CELULAR-ANDROID.md

## Proposed Deck architecture

1. **Native shell:** Compose remains the UI; it must not own the game connection lifecycle.
2. **Shared networking runtime:** one OkHttpClient for the app, with one WebSocket per account. Four account connections do not require four browser engines.
3. **Per-account state:** account identity, auth material, connection state, heartbeat/watchdog, reconnect budget and game state remain isolated by account ID.
4. **Protocol adapter:** translate verified PokeIdle frames to typed domain events and actions. Do not guess frame names, payloads, handshake order, or auth headers.
5. **Browser bridge:** GeckoView remains available for Google login, first-time session establishment, unsupported game features, manual interaction and recovery. It is not removed until headless parity is demonstrated.
6. **Fallback policy:** if headless auth/protocol is unavailable or a required feature is browser-only, that account stays in browser mode. Never run the same account in both modes concurrently.
7. **Persistence:** store credentials only using Android Keystore-backed encryption; never log tokens or copy them into diagnostics.

## Critical unknowns before enabling real gameplay

- How the browser's authenticated session is represented and safely extracted.
- Whether the server accepts the same session token from a native WebSocket client and what exact handshake is required.
- Session renewal, expiration and logout semantics.
- Which game actions/state updates are protocol-only and which depend on page JavaScript or DOM.
- Server heartbeat, rate limits, reconnect semantics and terminal close codes.
- Whether the server protocol changes independently of the app.

The Nexo implementation is AGPL-3.0. This branch records architectural findings and uses an independently written Android transport scaffold; copying or adapting Nexo source code requires a separate license-compliance review.

## Staged rollout

- [x] Create an isolated experiment branch from Lab main.
- [x] Add a shared OkHttp WebSocket transport scaffold with per-account isolation.
- [ ] Verify the Nexo handshake and session extraction against the exact tagged source.
- [ ] Implement typed protocol messages only after the handshake and payloads are verified.
- [ ] Add fake-server tests for handshake, heartbeat, reconnect, duplicate account protection and shutdown.
- [ ] Add a single-account headless proof of concept while GeckoView remains available.
- [ ] Test Google login/session handoff and account isolation on the Redmi 10.
- [ ] Expand to four accounts only after single-account parity and recovery tests pass.
- [ ] Compare total process PSS, CPU, battery, network stability and input latency against the current GeckoView build over 30/60/120-minute runs.

## Safety gates

- No changes to Lab main or the stable Deck repository.
- No automatic migration or deletion of existing Gecko profiles/cookies.
- No simultaneous browser and headless connection for the same account.
- No claim of Nexo-level RAM until measured on the target phone.
- No headless mode becomes the default until four-account soak tests pass.

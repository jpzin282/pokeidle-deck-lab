# Nexo-inspired native headless engine — Android Lab

Branch: `experiment/nexo-headless-android-port`

## Implemented in this experiment

- A separate Gradle application module, `:headless-app`, builds an independent headless APK. Its dependency graph contains no embedded browser engine; the original `:app` module and earlier experiments remain intact beside it.
- A four-account control screen accepts nick/token/device locally. Credentials are encrypted with Android Keystore-backed `EncryptedSharedPreferences`; the UI masks the token and never sends it to ChatGPT or logs it.
- A native Kotlin `HeadlessAccountEngine` using one shared OkHttp client and one shared scheduler for up to four independent account WebSockets.
- Nexo-compatible PokeIdle handshake: `hello` with `nick`, `token`, `delta: 1`, optional `dispositivo`; correct HTTPS Origin and User-Agent headers.
- Application-level ping, inbound-frame watchdog, reconnect backoff/jitter, token renewal callback, account isolation and terminal handling for session conflict close code 4001.
- No credentials or tokens are written to logs or persisted by the engine. The host app must provide a secure credential store and persist renewed credentials.
- Automated MockWebServer tests cover handshake, welcome, ping, renewed token callback, four-account limit, duplicate protection and 4001 conflict handling. CI builds this module alongside the earlier architecture branches.

The engine emits received JSON frames to a listener. It does **not** yet implement the full game-state merger, automation tick/economy logic, or every action in Nexo's 2,733-line protocol engine. Those features must be ported selectively after payload semantics and server rules are verified.

## Nexo source findings

At tag `v1.0.34`, Nexo's Android mode starts one multi-account controller process with browser use disabled. Each controller obtains a session with `nick`, `token` and optional `dispositivo`, opens `wss://pokeidle.io` with Origin `https://pokeidle.io`, sends the hello frame, sends application pings every 25 seconds, and treats a 35-second watchdog timeout as a reconnect condition. It persists tokens received through `sessao.renovada`. The controller uses exponential reconnect delay with jitter and treats close code 4001 as a conflicting active session.

Reference sources:
- https://github.com/felipegakkeku/nexo-pokebot/blob/v1.0.34/src/headless/mobile-daemon.mjs
- https://github.com/felipegakkeku/nexo-pokebot/blob/v1.0.34/src/headless/multi-daemon.mjs
- https://github.com/felipegakkeku/nexo-pokebot/blob/v1.0.34/src/headless/protocol-engine.mjs
- https://github.com/felipegakkeku/nexo-pokebot/blob/v1.0.34/src/headless/gui-server.mjs
- https://github.com/felipegakkeku/nexo-pokebot/blob/v1.0.34/docs/CELULAR-ANDROID.md

Nexo's documented Android deployment uses Termux + Node.js 22 + PWA. This branch implements the transport natively in Kotlin rather than embedding Node.js/Termux.

## Not yet implemented / blockers

1. Secure credential provisioning and persistence from the user's existing Google-authenticated sessions.
2. Full typed PokeIdle state merger and automation tick/action engine.
3. Account-specific UI for starting, pausing, and inspecting headless sessions.
4. Recovery and long-run tests on the Redmi 10, including four accounts for at least 1 hour.
5. Feature parity checks for restock, Snipe, PvP, notifications and other automations.

The `:headless-app` module is already a separate installable test APK with its own control screen, but it is currently a protocol transport proof-of-concept, not a full farm replacement or a claim of Nexo feature parity.

## Architecture test matrix

The Lab retains earlier architecture experiments on separate branches:
- `experiment/androidx-webview-multiprofile`
- `experiment/four-attached-geckoview`
- `experiment/servo-android-single-account`
- `experiment/nexo-headless-android-port`

The headless branch must be built and tested alongside the existing branches before selecting a winner. Compare total process PSS, CPU, battery, input latency, login success, account isolation, reconnects and four-account stability on the target phone. Do not compare RAM claims from Windows or Termux directly with Android APK measurements.

## Safety and licensing

- This branch does not alter Lab `main` or the stable Deck repository.
- Existing browser profiles, cookies and account data are not migrated, overwritten or deleted.
- Never run one account in both a browser client and the headless client simultaneously; Nexo documents close code 4001 for a competing session.
- Do not log or export tokens. Add Android Keystore-backed storage before exposing this runtime to the UI.
- Nexo is AGPL-3.0-only. This experiment reimplements the observed protocol behavior independently; copying Nexo source files requires license-compliance review.
- The engine defaults to TLS-only `wss://`. Plain `ws://` is accepted only when the explicit test-only flag is enabled.

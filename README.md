# RavenBridge

Independent Android companion for official Instagram. RB00 established application identity, package-visibility diagnostics and hosted Android CI; subsequent milestones add exact-build navigation with explicit approval. InstaDMX is not modified. No media extraction or sending.

- Application ID: `io.github.mikeyphw.ravenbridge`
- Android 8.0+; compile/target API 35; JDK 17; AGP 8.7.3 / Gradle 8.9
- Hosted Android builds only; the debug APK and source-bound evidence are GitHub Actions artifacts. No signed release or device acceptance is implied.
- Local source/JVM checks: `python3 -B tests/check_source.py` with a valid writable `TMPDIR` and JDK 17 or newer. SDK discovery regressions: `python3 -B -m unittest tests.test_sdk_setup` (no Android SDK or Gradle required). The hosted workflow resolves `sdkmanager` from `ANDROID_HOME`, not `PATH`, and verifies the required SDK files.
- This independent repository is public; a redistribution license has not yet been selected by the owner. No Instagram or InstaDM source code is included.

See [roadmap](docs/ROADMAP.md) and [security boundaries](docs/SECURITY.md).

## RB01 module

Enable RavenBridge in a modern API 102 framework manager and select official Instagram. Restart Instagram. The module emits a single `RB01_READY` diagnostic for the main Instagram process. The companion cannot infer whether injection is active. See [module acceptance](docs/RB01.md).

## RB02 navigation discovery

The companion provides a user-initiated, read-only version/APK identity and PackageManager candidate scan. No route is invoked or authorized. See [RB02 discovery and device acceptance](docs/RB02.md). Run `python3 -B tests/test_navigation_discovery.py` with JDK 17 and a private writable `TMPDIR`.

## RB03 authenticated IPC

RavenBridge now offers an explicitly enrolled InstaDMX client a versioned, call-only capability endpoint. Protocol 2 adds the explicitly reviewed existing-chat request described below; the bridge does not claim actual module activation or media capability. See [protocol and acceptance](docs/RB03.md). Test using `python3 -B tests/test_bridge_protocol.py` with a private writable `TMPDIR`.

## RB04–RB05 existing-chat navigation

For the exact reviewed IG459 build, the module supports one expiring existing-chat request with companion approval and a session-bound Instagram foreground confirmation. If another account is active, manually select the requested account before the original deadline. See [native route](docs/RB04.md) and [account binding](docs/RB05.md). No automatic switch or media action.

## RB06 specific-message navigation and RB05-HF01

Protocol 3 adds a single-use request to scroll to a specific native message item in an existing chat. Both approval screens show the target message ID. Only explicit canonical decimal native item IDs are accepted; there is no inference from opaque GraphQL, local, or offline-threading IDs. See [RB06](docs/RB06.md). The reflection lookup preserves exact declared signatures while addressing the Android Lint parser crash on digit-prefixed DEX class names; Lint remains enabled.

### RB07 — Temporary-media handoff

Protocol 4 adds `request_media_handoff` to locate an exact message for user-controlled viewing in Instagram, with both reviews and a distinct protected action. No automatic viewer invocation, replay, extraction or authorization claim. See [RB07](docs/RB07.md).

### RB08 — Native replay and composer handoffs

Protocol 5 adds `request_replay_handoff` (exact item) and `request_composer_handoff` (exact existing thread). Both require explicit review in RavenBridge and in the matching Instagram session. Only Instagram can authorize native replay and expose the composer; RavenBridge neither invokes a replay nor supplies draft content, attachments or a send operation. See [RB08](docs/RB08.md).

### RB09 — Return and local request reconciliation

Protocol 6 adds opaque, expiring local request receipts with status, pre-dispatch cancellation and terminal acknowledgment. After leaving Instagram through Android Back or Recents, a visible action returns to the currently enrolled InstaDMX launcher. A receipt never proves a native action, and the return request never restores an exact prior screen. See [RB09](docs/RB09.md).

### RB10 — Material 3 configuration and diagnostics

The companion uses the pinned Material Components 1.12.0 and AppCompat 1.7.0 libraries, Material 3 cards, buttons and approval dialogs, with system/light/dark appearance selection. The configuration screen groups trust enrollment, native handoff review, return navigation and read-only diagnostics. The copyable summary uses fixed vocabulary only; exact build evidence remains a separate, explicit discovery scan. Protocol 6 and native authorization are unchanged. See [RB10](docs/RB10.md).

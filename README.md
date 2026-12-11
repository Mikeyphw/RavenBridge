# RavenBridge

Independent Android companion for official Instagram. RB00 establishes the application identity, package-visibility diagnostics, and hosted Android CI. It does not register LSPosed hooks, accept IPC requests, access conversations, or view/send media. InstaDMX is not modified.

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

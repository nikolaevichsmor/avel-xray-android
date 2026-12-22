<h1>
  <img src="assets/logo.svg" alt="avel-xray-android" width="64" height="64" align="absmiddle">&nbsp;&nbsp;avel-xray-android
</h1>

<p>
  <a href="https://github.com/nikolaevichsmor/avel-xray-android/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/nikolaevichsmor/avel-xray-android/build.yml?label=build" alt="build"></a>
  <img src="https://img.shields.io/badge/version-1.0.1-2563EB" alt="version">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/nikolaevichsmor/avel-xray-android" alt="license"></a>
  <a href="https://github.com/XTLS/Xray-core"><img src="https://img.shields.io/badge/core-Xray%20v26.11.9-2563EB" alt="core"></a>
  <img src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3DDC84" alt="Android">
</p>

Native Android client (Kotlin + Jetpack Compose) for [Xray-core](https://github.com/XTLS/Xray-core), companion to [avel-xray](https://github.com/nikolaevichsmor/avel-xray) on Windows and Linux.

Uses a single tunnel backend (`Xray native TUN`, PR `#7130`) with no local SOCKS5/HTTP listener port, Zero-Geo defaults, and Go memory caps (`GOMEMLIMIT=96MiB`, `GOGC=75`).

<p align="center">
  <img src="assets/android-home.png" alt="avel-xray-android — Home tab" width="31%">&nbsp;
  <img src="assets/android-servers.png" alt="avel-xray-android — Servers tab" width="31%">&nbsp;
  <img src="assets/android-routing.png" alt="avel-xray-android — Routing settings" width="31%">
</p>

## What Changed in 1.0.1

- **In-app updates:** checks GitHub Releases (`update.json`) once a day on launch, downloads the matching ABI APK, verifies `SHA-256` and the release signing certificate before launching the Android installer. Manual check lives under `Settings -> App updates`.
- **Deep-link import:** handles `avel://import/...`, `avel://add/...`, and `avel://install-config?url=...` for HTTPS subscriptions and `vless://` links with a confirmation dialog before saving.
- **IPv6 leak fix:** defaults `IPv6` mode to `Block` (`::/0` to blackhole while keeping local IPv6 ranges direct) so dual-stack apps fall back to IPv4 inside the tunnel.
- **Android 7 & stability fixes:** replaced `java.util.Base64` with Kotlin stdlib encoding for API 24–25, moved VPN stop/revoke/destroy off the main thread with a `Mutex`, handled unexpected Xray core shutdowns, switched Quick Settings tile launches to `TileServiceCompat`, and enforced `lintDebug` in CI.
- **Storage & subscription hardening:** keeps an encrypted `.bak` state copy, blocks overwriting on Keystore read errors, writes state asynchronously on a dedicated IO thread, normalizes `type=raw` with `flow`, rejects unsupported transports explicitly, and remaps selected nodes and custom rules by unique name when subscription hosts rotate.

## Highlights (1.0.0 Base)

- **Core & stability**
  - `Xray-core v26.11.9` via `AndroidLibXrayLite v26.12.11` (commit `2588aa7d`), built with `-tags http2legacy` to avoid `XTLS/Xray-core#6797`.
  - Regression test (`scripts/test_http2legacy_6797.py`) and 16 KB ELF LOAD alignment check (`llvm-readelf -lW`) enforced in CI for `arm64-v8a` and `armeabi-v7a`.
  - Optional reconnect on default network switch (`registerDefaultNetworkCallback`), Quick Settings tile, and silent ongoing VPN notification (`IMPORTANCE_DEFAULT`, no sound/vibration/badge).
- **Protocol support**
  - `VLESS` only: `REALITY`, `TLS`, `TCP/Vision`, `XHTTP` (with `extra` JSON pass-through), and `ML-KEM-768` encryption.
- **Servers & subscriptions**
  - Offline-first refresh: connecting never waits on network updates, and failed/empty refreshes keep the last working node list.
  - Optional auto-update on launch (Wi-Fi only by default; interval from server header or 6/12/24 h).
  - TCP ping (default, configurable timeout) and real outbound delay ping (configurable HTTPS probe URL). `Best` runs real delay probes and selects the lowest node.
  - `X-HWID` header disabled by default; `User-Agent: Avel/1.0.1 (Android)`.
- **Routing & DNS (Zero-Geo)**
  - No `geoip.dat` or `geosite.dat` bundled or loaded.
  - `Bypass LAN`, `Bypass RU` (compact `.ru / .su / .rf` rules), `Block QUIC` (UDP/443), `IPv6` (`Ignore / Block / Tunnel`), `Domain strategy` (`AsIs / IPIfNonMatch`), custom `MTU`, `AdBlock DNS`, and `Split DNS for RU`.
  - Custom rules supporting domains, IPs, and per-app UID routing (`RegisterProcessFinder` + `ConnectivityManager.getConnectionOwnerUid` on Android 10+).
  - Per-app proxy (`All / Bypass selected / Only selected`).
- **Interface & theming**
  - Three tabs (`Home`, `Servers`, `Settings`) with Material 3 Expressive components.
  - `Dynamic color` enabled by default on Android 12+ with `Graphite` fallback, `System / Light / Dark` mode, and `AMOLED pure black`.
  - `Home` uses the rotating `Cookie9Sided` shape as the connect/disconnect control with a subtle `Tap to connect` cue when disconnected.
- **Privacy & security defaults**
  - Zero telemetry, zero push tokens, `allowBackup="false"`, `cleartextTrafficPermitted="false"`.
  - Subscription URLs and node credentials are encrypted at rest with Android Keystore (`AES-256-GCM`).
  - `log.access = "none"` and `log.error = ""` by default; optional RAM-only debug log with no disk log file and redacted diagnostics copy.
  - No `QUERY_ALL_PACKAGES` permission (queries launchable apps only via `<queries>`).

## Limitations

- Non-root Android split tunneling cannot hide `tun0`, `/proc/net/route`, or `queryIntentServices("android.net.VpnService")` from apps that inspect system APIs.
- Only `VLESS` links are supported in `1.0.0` (no VMess, Trojan, Shadowsocks, Hysteria2, or WireGuard yet).

## Release Verification

Tagged releases (`v*`) are built by `.github/workflows/release.yml`, signed with the project release keystore, checked for 16 KB `.so` alignment and `XTLS/Xray-core#6797`, and accompanied by `SHA256SUMS-android.txt`, `update.json`, and GitHub Build Provenance Attestations.

Signing certificate SHA-256 fingerprint:

```text
0E:A9:C0:05:CE:77:B0:23:40:38:C9:34:C8:08:1B:66:39:B6:A3:6B:60:1F:B1:5E:30:65:0C:1D:2B:FE:11:22
```

```bash
sha256sum -c SHA256SUMS-android.txt --ignore-missing
apksigner verify --print-certs avel-xray-android-v1.0.1-arm64-v8a.apk
gh attestation verify avel-xray-android-v1.0.1-arm64-v8a.apk --repo nikolaevichsmor/avel-xray-android
```

## Build from Source

Requirements: Go `1.27`, JDK `21`, Android SDK (`platforms;android-37.1`, `build-tools;37.0.0`), Android NDK `29.0.14206865`, and Gradle `9.9.4`.

```bash
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/29.0.14206865"
bash scripts/build_core.sh
python3 scripts/test_http2legacy_6797.py .tmp_build/xray-host
gradle --no-daemon --console=plain testDebugUnitTest assembleDebug
```

CI (`.github/workflows/build.yml`) runs the full sequence automatically on pushes to `main` and `v*` tags, verifies 16 KB `.so` alignment inside the APK, and uploads debug APKs with SHA-256 checksums.

## License

Licensed under [GNU GPL-3.0](LICENSE). Third-party components are listed in [THIRD_PARTY_LICENSES.txt](THIRD_PARTY_LICENSES.txt).

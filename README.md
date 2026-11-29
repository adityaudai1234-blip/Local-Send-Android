# LocalDrop — Private Local-Network File Sharing for Android

**Version:** `2.2.0` (Build `7`)  
**Protocol Compatibility:** LocalDrop `v1` & `v2` (Android ↔ Tauri Desktop on Windows, macOS, Linux)

LocalDrop is a privacy-focused, zero-cloud Android file-sharing application built with Kotlin, Jetpack Compose, and Material Design 3. Share files and entire folders directly across local Wi-Fi or wired LAN with nearby Android devices and companion Tauri desktop applications—without accounts, remote relays, or cloud uploads.

---

## Core Features

- **Zero-Cloud Local Transfers**: Peer-to-peer mDNS discovery (`_lsend._tcp.`) and direct TCP or EC P-256 fingerprint-pinned TLS 1.2/1.3 (`v2`) socket streaming.
- **Cross-Platform Wire Contract & Reference Peer**: Canonical JSON Schema (`protocol/localdrop-protocol.schema.json`), golden fixtures (`protocol/fixtures/`), `"LSD1"` / `"LSEO"` binary chunk framing, and an independent Node.js `v2` Reference Peer (`protocol/tests/protocol_reference_peer.mjs`) for automated cross-peer verification.
- **QR Code Device Pairing & Replay Hardening**: CameraX + ZXing QR scanning supporting both JSON payloads and `localdrop://pair?...` deep-link URIs (with one-tap link copy), single-use QR session locking, nonce + timestamp replay protection, and Android Keystore AES-256-GCM encrypted peer tokens.
- **Rich File & Folder Transfers**: Multi-file batches, multi-recipient sending, SAF folder hierarchy preservation (`relativePath`), >4 GB progress + live ETA tracking, cross-OS filename sanitization + case-insensitive collision handling, O(1) incremental SHA-256 resume checkpoints, and configurable duplicate handling.
- **Persistent History & Received Files Browser**: Room v6 local database with non-destructive migrations (`MIGRATION_1_2` through `MIGRATION_5_6`), sortable/filterable Received Files browser, previews (images, video, audio, PDF, text), and Storage Management.
- **Android System Integration**: Share Sheet (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`), Foreground Sync Service (`dataSync`) with notification actions, and Jetpack Glance Home Screen Widgets.
- **Polished First-Time Onboarding & Diagnostics**: 5-step guided setup, contextual runtime permissions with Android Settings deep links, dedicated Privacy Policy & About screens, What's New release notes modal, categorized error reporting, and local-only crash diagnostic logs.

---

## Architecture & Module Map

- `app/src/main/java/com/example/domain/` — Immutable domain models (`Device`, `PairedDevice`, `TransferItem`, `AppSettings`, `AppError`, `ReleaseNotes`) and repository interfaces.
- `app/src/main/java/com/example/data/` — Room database (`AppDatabase` v6), DataStore preferences (`SettingsDataStore`), NSD discovery (`NsdDiscoveryManager`), TCP/TLS sockets (`TcpServer`, `TcpClient`, `ConnectionManager`, `TlsTransport`), Keystore security (`SecurityKeyStore`, `SecurityValidator`), QR pairing (`PairingManager`), and streaming engine (`TransferManager`, `StorageManager`, `FileTransferService`).
- `app/src/main/java/com/example/presentation/` — Jetpack Compose Material 3 screens (`OnboardingScreen`, `HomeScreen`, `DevicesScreen`, `TransfersScreen`, `SettingsScreen`, `NetworkDiagnosticsScreen`, `PrivacyDashboardScreen`, `PrivacyPolicyScreen`, `AboutScreen`, `ReceivedFilesScreen`, `StorageManagementScreen`, `TrustedDevicesScreen`).
- `app/src/main/java/com/example/widget/` — Jetpack Glance widgets (`DeviceStatusWidget`, `QuickSendWidget`, `TransferStatusWidget`).
- `app/src/main/java/com/example/util/` — `NetworkUtils`, `PermissionHelper`, `LocalCrashReporter`, `PerformanceMonitor`.
- `protocol/` — Canonical `localdrop-protocol.schema.json`, golden JSON fixtures (`protocol/fixtures/`), and standalone Node.js Reference Peer wire suite (`protocol/tests/protocol_reference_peer.mjs`).

See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md), [`PROTOCOL_SPECIFICATION.md`](PROTOCOL_SPECIFICATION.md), [`docs/SECURITY.md`](docs/SECURITY.md), [`docs/SECURITY_AUDIT_REPORT.md`](docs/SECURITY_AUDIT_REPORT.md), [`docs/PLAY_STORE_LISTING.md`](docs/PLAY_STORE_LISTING.md), [`docs/COMPATIBILITY_MATRIX.md`](docs/COMPATIBILITY_MATRIX.md), and [`docs/INTEROP_TESTING.md`](docs/INTEROP_TESTING.md) for deep technical details.

---

## Building & Testing

```bash
# Run independent Node.js Reference Peer wire & schema tests
node --test protocol/tests/protocol_reference_peer.mjs

# Run Android JVM & Robolectric test suite (Phases 1-10 including live Android <-> Node interop, security audit, and stress tests)
gradle :app:testDebugUnitTest

# Build debug APK
gradle :app:assembleDebug

# Compile Release Kotlin & run Release Vital Lint
gradle :app:compileReleaseKotlin :app:lintVitalAnalyzeRelease

# Build signed Release APK & AAB (requires KEYSTORE_PATH, STORE_PASSWORD, KEY_PASSWORD)
gradle :app:assembleRelease :app:bundleRelease
```

See [`docs/RELEASE_GUIDE.md`](docs/RELEASE_GUIDE.md) for signing keystore configuration and release verification steps.

---

## Automatic APK Builds with GitHub Actions

**Workflow file:** [`.github/workflows/android-apk.yml`](.github/workflows/android-apk.yml)

GitHub Actions automatically builds and validates Android APKs for the `:app` module on every push to `main` or `master`, on pull requests targeting `main` or `master`, when triggered manually, or when pushing a `v*` version tag.

### 1. Push Code to GitHub
```bash
git add .
git commit -m "Update Android application"
git push origin main
```
*(Or push to `master` if that is your default branch.)*

### 2. Open the Actions Tab
Open your GitHub repository in a browser and click the **Actions** tab near the top navigation bar. Select **Android APK Build & Release** in the left sidebar.

### 3. Find the Latest Successful Build
Locate the most recent workflow run marked with a green checkmark (`Build & Validate Android APK`), and click its title to open the run summary. The summary table shows the Application Name (`LocalDrop`), Application ID (`com.aistudio.localdrop.wzkp`), Version Name, Version Code, Build Type, and Commit SHA.

### 4. Download the APK Artifact
Scroll to the bottom of the successful workflow run page under **Artifacts** and click **`LocalSend-Android-APK`** (retained for 14 days). Extract the downloaded `.zip` archive to get `app-debug.apk` (plus `app-release.apk` if signing secrets are configured) and `BUILD_INFO.txt`.

### 5. Run the Workflow Manually
1. Go to **Actions → Android APK Build & Release**.
2. Click **Run workflow** on the right.
3. Choose the target branch and click **Run workflow**.

### 6. Configure Release Signing Secrets (Optional for Debug, Required for Releases)
Debug APK builds require **no secrets**. To enable signed Release APKs (`:app:assembleRelease`) and automatic tagged GitHub Releases:

Encode your `.jks` upload keystore to Base64 locally (never commit the `.jks` file):
```bash
base64 -w 0 my-upload-key.jks
```
*(On macOS use `base64 -i my-upload-key.jks | pbcopy`.)*

Add these four secrets under **Repository → Settings → Secrets and variables → Actions → New repository secret**:

| Secret Name | Description |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Single-line Base64 string of your `.jks` upload keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Password for the upload keystore |
| `ANDROID_KEY_ALIAS` | Key alias inside the keystore (e.g. `upload`) |
| `ANDROID_KEY_PASSWORD` | Password for that key alias |

### 7. Create a Version Tag for Automatic GitHub Releases
Once all four signing secrets are configured, push a semantic version tag starting with `v`:
```bash
git tag v2.2.0
git push origin v2.2.0
```
GitHub Actions will build and verify the signed Release APK and publish a GitHub Release tagged `v2.2.0` (if signing secrets are missing, the release publishing job fails safely without publishing an unsigned APK).

### 8. Download APKs from GitHub Releases
Open your repository's **Releases** page on GitHub (right sidebar → **Releases**), choose the desired version tag, and download **`LocalDrop-<tag>-release.apk`** along with its `.sha256` checksum under **Assets**.


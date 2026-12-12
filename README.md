<div align="center">

<img src="Assets/Icon.png" alt="LocalDrop App Icon" width="112" height="112" />

# 🚀 LocalDrop — Private Local-Network File Sharing for Android

**Fast, zero-cloud, peer-to-peer file & folder transfers between Android devices and Tauri desktop apps (`Windows` · `Linux` · `macOS`)**

[![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024--36.1)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](gradle/libs.versions.toml)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](app/build.gradle.kts)
[![Gradle](https://img.shields.io/badge/Gradle-9.3.1%20%7C%20AGP%209.1.1-02303A?style=for-the-badge&logo=gradle&logoColor=white)](gradle/wrapper/gradle-wrapper.properties)
[![JDK](https://img.shields.io/badge/JDK-21%20Temurin-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](.github/workflows/android-apk.yml)
[![Zero Cloud](https://img.shields.io/badge/Privacy-100%25%20Offline%20%26%20Zero%20Cloud-0F9D58?style=for-the-badge&logo=shield&logoColor=white)](docs/PRIVACY_POLICY.md)

[![Android APK CI](https://img.shields.io/badge/GitHub%20Actions-Auto%20APK%20Build-2088FF?style=flat-square&logo=githubactions&logoColor=white)](.github/workflows/android-apk.yml)
[![Protocol](https://img.shields.io/badge/Protocol-LocalDrop%20v1%20%26%20v2-6E56CF?style=flat-square)](PROTOCOL_SPECIFICATION.md)
[![Version](https://img.shields.io/badge/Version-2.2.0%20(Build%207)-FF6F00?style=flat-square)](app/build.gradle.kts)
[![Build Guides](https://img.shields.io/badge/Build%20Guides-Linux%20%F0%9F%90%A7%20%7C%20Windows%20%F0%9F%AA%9F-1F2937?style=flat-square)](#-how-to-build-the-apk-on-linux)

<br />

<img src="docs/assets/localdrop-live-flow.svg" alt="LocalDrop Live Peer-to-Peer Working Flow" width="900" />

<br /><br />

<img src="app/src/main/res/drawable/img_onboarding_share_1795360246757.jpg" alt="LocalDrop Local File Sharing Banner" width="600" />

</div>

---

## 🧭 Table of Contents

- [✨ Overview & Why LocalDrop](#-overview--why-localdrop)
- [🎬 How LocalDrop Works (Live Diagrams)](#-how-localdrop-works-live-diagrams)
- [🎯 Key Features](#-key-features)
- [🏗️ Architecture & Repository Structure](#️-architecture--repository-structure)
- [🧰 Tech Stack & Project Specs](#-tech-stack--project-specs)
- [🐧 How to Build the APK on Linux](#-how-to-build-the-apk-on-linux)
- [🪟 How to Build the APK on Windows](#-how-to-build-the-apk-on-windows)
- [🔐 Creating a Signed Release APK & App Bundle](#-creating-a-signed-release-apk--app-bundle)
- [📲 Installing the APK on Your Android Device](#-installing-the-apk-on-your-android-device)
- [🤖 Automatic APK Builds via GitHub Actions](#-automatic-apk-builds-via-github-actions)
- [🧪 Running Tests & Protocol Verification](#-running-tests--protocol-verification)
- [🛠️ Troubleshooting Common Build Errors](#️-troubleshooting-common-build-errors)
- [📚 Additional Documentation](#-additional-documentation)

---

## ✨ Overview & Why LocalDrop

**LocalDrop** (`com.aistudio.localdrop.wzkp`) is a privacy-first, open local-network file-sharing Android application built natively in **Kotlin**, **Jetpack Compose**, and **Material Design 3**. It lets you discover nearby Android phones and **Tauri desktop companions** (`Windows`, `macOS`, `Linux`) on the same Wi-Fi or wired LAN and send files or nested directories directly over peer-to-peer sockets.

- 🚫 **Zero Cloud & Zero Accounts** — Files travel strictly over your local subnet; there are no Firebase dependencies, sign-in walls, telemetry trackers, or relay servers.
- 🔒 **Pinned TLS Encryption** — `v2` transfers support TLS 1.2/1.3 with EC P-256 certificate fingerprint pinning, Android Keystore AES-256-GCM token storage, and replay-hardened QR pairing.
- ⚡ **Built for Real Workflows** — Handles mixed multi-file batches, multi-recipient broadcasts, Storage Access Framework (SAF) folder trees, large (>4 GB) files, incremental SHA-256 resume checkpoints, and Android Share Sheet intents.

---

## 🎬 How LocalDrop Works (Live Diagrams)

LocalDrop runs an end-to-end **local-network transfer engine** compatible with both Android peers and Tauri desktop peers (`Windows`, `Linux`, `macOS`).

<div align="center">

<img src="docs/assets/localdrop-protocol-pipeline.svg" alt="LocalDrop v2 Live Protocol & Binary Transfer Pipeline" width="900" />

</div>

### Step-by-Step Lifecycle

1. **📡 Local Discovery (`_lsend._tcp.` on port `53317`)**
   - `NsdDiscoveryManager` advertises and discovers peers on the local Wi-Fi/LAN via DNS-SD (`NsdManager`) with `WifiManager.MulticastLock` active only while scanning or advertising.
   - Advertised TXT records share `alias`, `deviceType`, `protocol` (`v2`), `version`, `fingerprint`, `tlsSupported`, and the node's EC P-256 `certFingerprint`.

2. **🤝 QR Pairing & Replay Protection**
   - Peers pair via CameraX + ZXing QR codes (`localdrop://pair?...` deep links or JSON payloads) containing a **single-use `sessionId`** (`120s` TTL) and ephemeral token.
   - `PAIRING_ACCEPTED` exchanges a mutual permanent token encrypted at rest in **Android Keystore (`AES-256-GCM`)**, while `AUTHENTICATION_REQUEST` guards against replays with unique nonces and a `±5 minute` clock window.

3. **🛡️ TLS Pinning, Consent & O(1) Resume Negotiation**
   - `TcpServer` inspects the first byte (`0x16` TLS ClientHello vs length-prefixed JSON) to upgrade `v2` streams transparently to **TLS 1.2 / 1.3** and verify the pinned **EC P-256 SHA-256 fingerprint**.
   - Incoming `TRANSFER_REQUEST` messages validate storage headroom (`fileSize + 50 MB`), size limits, and executable extensions before prompting user consent (or honoring per-peer `autoAccept`).
   - Interrupted transfers resume cleanly via `TRANSFER_READY` using O(1) incremental `MessageDigest.clone()` SHA-256 checkpoints every `256 KB`.

4. **📦 Streaming Binary Chunks (`"LSD1"` / `"LSEO"`) & Atomic Commit**
   - Raw payloads stream in `32–256 KB` `"LSD1"` (`0x4C534431`) frames directly to `cacheDir/transfer_temp/` (never buffering multi-gigabyte files in RAM).
   - At EOF, an `"LSEO"` (`0x4C53454F`) frame carries the 32-byte SHA-256 digest; `StorageManager` verifies integrity, sanitizes `relativePath` (blocking `..` escapes and symlinks), resolves duplicate collisions (`Rename`, `Overwrite`, `Skip`), commits to `Downloads/LocalDrop` or a chosen SAF folder, and saves history in **Room v6**.

---

## 🎯 Key Features

| Category | Sticker | Capabilities |
|---|---|---|
| **Discovery & Pairing** | 📡 | mDNS / DNS-SD (`_lsend._tcp.`), manual IP/host entry, CameraX + ZXing QR code pairing (`localdrop://pair?...` deep links & JSON payloads), single-use nonce + timestamp replay protection |
| **Secure Transport** | 🔐 | Direct LAN TCP & TLS 1.2/1.3 (`v2`) with EC P-256 fingerprint pinning, `"LSD1"` / `"LSEO"` binary chunk framing, Android Keystore AES-256-GCM trusted peer tokens |
| **Files & Folders** | 📂 | Multi-file selection, multi-device simultaneous sending, full SAF folder hierarchy preservation (`relativePath`), >4 GB progress & live ETA tracking, cross-OS filename sanitization |
| **Reliability & Resume** | ♻️ | O(1) incremental SHA-256 chunk verification, resume checkpoints, configurable duplicate conflict handling (`Rename`, `Overwrite`, `Skip`), Foreground `dataSync` service with notification controls |
| **Android Ecosystem** | 🤖 | System Share Sheet receiver & sender (`ACTION_SEND`, `ACTION_SEND_MULTIPLE`), zero-permission storage/SAF compliance, 3 Jetpack Glance Home Screen Widgets, Received Files browser & built-in previews |
| **UX & Diagnostics** | 🩺 | 5-step guided onboarding, contextual permission rationale screens, Network Diagnostics, Privacy Dashboard, Storage Management, local-only crash diagnostic logs |

---

## 🏗️ Architecture & Repository Structure

LocalDrop follows **MVVM + Clean Architecture** with immutable domain models, `StateFlow`-driven ViewModels, manual constructor wiring via `DefaultAppContainer`, `Room v6` persistence, `DataStore` preferences, and a standalone Node.js protocol test harness:

<div align="center">

<img src="docs/assets/localdrop-architecture.svg" alt="LocalDrop Android Layered MVVM Architecture & Live StateFlow Diagram" width="900" />

</div>

```text
.
├── 📁 app/
│   ├── 📄 build.gradle.kts                      # App module config (minSdk 24, compileSdk 36.1, targetSdk 36)
│   ├── 📄 proguard-rules.pro                    # R8 production shrinking rules
│   └── 📁 src/
│       ├── 📁 main/
│       │   ├── 📄 AndroidManifest.xml           # Permissions, Share Sheet intent filters, ForegroundService, Widgets
│       │   ├── 📁 java/com/example/
│       │   │   ├── 📁 domain/                   # Device, PairedDevice, TransferItem, AppSettings, AppError, ReleaseNotes
│       │   │   ├── 📁 data/                     # Room v6 DB, DataStore, NSD discovery, TCP/TLS transport, Keystore, SAF & TransferManager
│       │   │   ├── 📁 di/                       # Dependency container / manual constructor wiring
│       │   │   ├── 📁 presentation/             # Compose M3 screens (Home, Devices, Transfers, Settings, Onboarding, Diagnostics, Previews)
│       │   │   ├── 📁 ui/theme/                 # Material 3 color schemes, typography, shapes
│       │   │   ├── 📁 util/                     # NetworkUtils, PermissionHelper, LocalCrashReporter, PerformanceMonitor
│       │   │   └── 📁 widget/                   # Jetpack Glance widgets (DeviceStatus, QuickSend, TransferStatus)
│       │   └── 📁 res/                          # Drawables, adaptive launcher icons, splash screen, strings, XML rules
│       └── 📁 test/                             # JVM & Robolectric test suites (Phases 1–10 + interop + stress tests)
├── 📁 protocol/
│   ├── 📄 localdrop-protocol.schema.json        # Canonical Android <-> Tauri JSON wire schema
│   ├── 📁 fixtures/                             # Golden handshake & manifest fixtures
│   └── 📁 tests/protocol_reference_peer.mjs     # Independent Node.js v2 Reference Peer verifier
├── 📁 gradle/
│   ├── 📄 libs.versions.toml                    # Centralized dependency & plugin catalog
│   └── 📁 wrapper/gradle-wrapper.properties     # Gradle 9.3.1 wrapper specification
├── 📁 .github/workflows/
│   └── 📄 android-apk.yml                       # GitHub Actions CI/CD pipeline for APK builds & tagged Releases
├── 📁 docs/                                     # Architecture, Security Audit, Interop, Release & Play Store guides
├── 📄 build.gradle.kts                          # Root Gradle plugins
├── 📄 settings.gradle.kts                       # Root project name ("LocalDrop") & ":app" module include
└── 📄 debug.keystore.base64                     # Base64-encoded shared debug keystore (decoded locally to debug.keystore)
```

---

## 🧰 Tech Stack & Project Specs

| Component | Configured Value | Source |
|---|---|---|
| **Application Name** | `LocalDrop` | [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml) |
| **Application ID** | `com.aistudio.localdrop.wzkp` | [`app/build.gradle.kts`](app/build.gradle.kts) |
| **Version** | `2.2.0` (`versionCode = 7`) | [`app/build.gradle.kts`](app/build.gradle.kts) |
| **Gradle Module** | `:app` | [`settings.gradle.kts`](settings.gradle.kts) |
| **Minimum SDK** | `24` (Android 7.0 Nougat) | [`app/build.gradle.kts`](app/build.gradle.kts) |
| **Compile / Target SDK** | `36` (`minorApiLevel = 1` → `platforms;android-36.1`) | [`app/build.gradle.kts`](app/build.gradle.kts) |
| **Android Build Tools** | `36.0.0` (`build-tools;36.0.0`) | [`.github/workflows/android-apk.yml`](.github/workflows/android-apk.yml) |
| **Java / JDK** | **JDK 21** (required `17+` for AGP 9; compiles to Java 11 bytecode) | [`app/build.gradle.kts`](app/build.gradle.kts) |
| **Android Gradle Plugin** | `9.1.1` | [`gradle/libs.versions.toml`](gradle/libs.versions.toml) |
| **Gradle Version** | `9.3.1` | [`gradle/wrapper/gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties) |
| **Kotlin & KSP** | Kotlin `2.2.10` · KSP `2.3.5` | [`gradle/libs.versions.toml`](gradle/libs.versions.toml) |
| **Cloud / Firebase** | **None required** (100% offline/LAN) | [`app/build.gradle.kts`](app/build.gradle.kts) |

> [!IMPORTANT]
> **Two Important Repository Notes Before Building Locally:**
> 1. **`debug.keystore` is gitignored** for security hygiene — the project ships [`debug.keystore.base64`](debug.keystore.base64) instead. Always decode `debug.keystore.base64` to `debug.keystore` in the project root before building a Debug APK!
> 2. **Gradle Wrapper (`gradlew` / `gradlew.bat`)**: If you cloned or exported a lightweight archive containing only `gradle/wrapper/gradle-wrapper.properties` without `gradlew` / `gradlew.bat`, bootstrap the wrapper once using Gradle `9.3.1` (instructions included below).

---

## 🐧 How to Build the APK on Linux

Follow these exact steps to compile a working Android APK from scratch on **Ubuntu / Debian / Fedora / Arch Linux** (no Android Studio GUI required).

### Step 1: Install Prerequisites (JDK 21, `unzip`, `curl`, `git`)

#### Ubuntu / Debian
```bash
sudo apt update
sudo apt install -y openjdk-21-jdk git curl unzip coreutils
```

#### Fedora
```bash
sudo dnf install -y java-21-openjdk-devel git curl unzip coreutils
```

#### Arch Linux
```bash
sudo pacman -Syu --needed jdk21-openjdk git curl unzip coreutils
```

Verify Java 21 is active:
```bash
java -version
# Expected: openjdk version "21..."
```

---

### Step 2: Install Android SDK Command-Line Tools & Required Packages

> If you already have Android Studio installed on Linux, set `ANDROID_HOME="$HOME/Android/Sdk"` and skip downloading the Command-Line Tools ZIP.

1. Download the official **Android Command-Line Tools** (`commandlinetools-linux-*_latest.zip`) into `~/Android/Sdk/cmdline-tools/latest`:
   ```bash
   export ANDROID_HOME="$HOME/Android/Sdk"
   export ANDROID_SDK_ROOT="$ANDROID_HOME"
   mkdir -p "$ANDROID_HOME/cmdline-tools"

   # Download latest Linux cmdline-tools from developer.android.com/studio#command-line-tools-only
   # Replace URL below if a newer filename is listed on developer.android.com
   curl -fsSL -o /tmp/cmdline-tools.zip \
     "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"

   unzip -q /tmp/cmdline-tools.zip -d /tmp/cmdline-unpack
   mv /tmp/cmdline-unpack/cmdline-tools "$ANDROID_HOME/cmdline-tools/latest"
   rm -rf /tmp/cmdline-tools.zip /tmp/cmdline-unpack
   ```

2. Persist environment variables in `~/.bashrc` (or `~/.zshrc`):
   ```bash
   cat << 'EOF' >> ~/.bashrc
   export ANDROID_HOME="$HOME/Android/Sdk"
   export ANDROID_SDK_ROOT="$ANDROID_HOME"
   export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
   EOF
   source ~/.bashrc
   ```

3. Accept Android SDK licenses and install the **exact SDK packages** needed by LocalDrop:
   ```bash
   yes | sdkmanager --licenses
   sdkmanager "platform-tools" "platforms;android-36.1" "build-tools;36.0.0"
   ```
   > ⚠️ Never pass the deprecated `tools` package to `sdkmanager` — Google removed it.

---

### Step 3: Clone the Project & Decode `debug.keystore`

```bash
git clone <your-repository-url> LocalDrop
cd LocalDrop

# Required: decode the repository's base64 debug keystore into ./debug.keystore
base64 --decode debug.keystore.base64 > debug.keystore
```

*(Never create `local.properties` with hardcoded API keys — Gradle automatically reads `ANDROID_HOME` from your environment, or you can let Android Studio set `sdk.dir` if using the IDE.)*

---

### Step 4: Bootstrap Gradle Wrapper (Only If `gradlew` Is Missing)

Check if `./gradlew` exists in the project root:
- If **`./gradlew` already exists**, simply make it executable:
  ```bash
  chmod +x ./gradlew
  ```
- If **`./gradlew` is missing** (e.g., exported without wrapper scripts), install Gradle `9.3.1` (via [SDKMAN](https://sdkman.io/) or package manager) and either generate the wrapper once or run `gradle` directly:
  ```bash
  # Option A: Install Gradle 9.3.1 via SDKMAN and generate ./gradlew
  curl -s "https://get.sdkman.io" | bash
  source "$HOME/.sdkman/bin/sdkman-init.sh"
  sdk install gradle 9.3.1
  gradle wrapper --gradle-version 9.3.1 --distribution-type bin
  chmod +x ./gradlew
  ```

---

### Step 5: Build the Debug APK on Linux

```bash
./gradlew :app:assembleDebug
# (Or if using a system Gradle 9.3.1 installation directly: gradle :app:assembleDebug)
```

✅ **Output Location:**
```text
app/build/outputs/apk/debug/app-debug.apk
```

Verify the generated APK on Linux:
```bash
ls -lh app/build/outputs/apk/debug/app-debug.apk
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify app/build/outputs/apk/debug/app-debug.apk
```

---

## 🪟 How to Build the APK on Windows

You can build the APK on **Windows 10 / Windows 11** either using **PowerShell (CLI)** or **Android Studio**.

### Option A: Build via PowerShell (Command Line — Recommended for Lightweight Setup)

#### Step 1: Install JDK 21 & Git

Open **PowerShell** (as regular user or Administrator) and install **Eclipse Temurin JDK 21** and **Git** using `winget`:
```powershell
winget install --id EclipseAdoptium.Temurin.21.JDK -e
winget install --id Git.Git -e
```
Restart PowerShell so `PATH` refreshes, then confirm Java 21:
```powershell
java -version
# Expected: openjdk version "21..."
```

#### Step 2: Install Android SDK Command-Line Tools & Packages

1. Create the Android SDK directory and download the Windows Command-Line Tools ZIP from [developer.android.com/studio](https://developer.android.com/studio#command-line-tools-only):
   ```powershell
   $AndroidSdk = "$env:LOCALAPPDATA\Android\Sdk"
   New-Item -ItemType Directory -Force -Path "$AndroidSdk\cmdline-tools" | Out-Null

   Invoke-WebRequest `
     -Uri "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip" `
     -OutFile "$env:TEMP\cmdline-tools-win.zip"

   Expand-Archive -Path "$env:TEMP\cmdline-tools-win.zip" -DestinationPath "$env:TEMP\cmdline-unpack" -Force
   Move-Item -Path "$env:TEMP\cmdline-unpack\cmdline-tools" -Destination "$AndroidSdk\cmdline-tools\latest" -Force
   Remove-Item "$env:TEMP\cmdline-tools-win.zip", "$env:TEMP\cmdline-unpack" -Recurse -Force
   ```

2. Set persistent User Environment Variables (`ANDROID_HOME`, `ANDROID_SDK_ROOT`, and `PATH`):
   ```powershell
   $AndroidSdk = "$env:LOCALAPPDATA\Android\Sdk"
   [Environment]::SetEnvironmentVariable("ANDROID_HOME", $AndroidSdk, "User")
   [Environment]::SetEnvironmentVariable("ANDROID_SDK_ROOT", $AndroidSdk, "User")

   $CurrentPath = [Environment]::GetEnvironmentVariable("PATH", "User")
   $ToolsPaths = "$AndroidSdk\cmdline-tools\latest\bin;$AndroidSdk\platform-tools"
   if ($CurrentPath -notlike "*$AndroidSdk\cmdline-tools\latest\bin*") {
       [Environment]::SetEnvironmentVariable("PATH", "$CurrentPath;$ToolsPaths", "User")
   }
   ```
   **Close and reopen PowerShell**, then verify `sdkmanager` works:
   ```powershell
   sdkmanager --version
   ```

3. Accept licenses and install the required Android SDK packages:
   ```powershell
   # Press 'y' and Enter when prompted to accept each license
   sdkmanager --licenses
   sdkmanager "platform-tools" "platforms;android-36.1" "build-tools;36.0.0"
   ```

#### Step 3: Clone Project & Decode `debug.keystore`

```powershell
git clone <your-repository-url> LocalDrop
cd LocalDrop

# Required: decode debug.keystore.base64 into debug.keystore
$b64 = (Get-Content -Raw -Path ".\debug.keystore.base64") -replace '\s+', ''
[IO.File]::WriteAllBytes("$PWD\debug.keystore", [Convert]::FromBase64String($b64))
```

#### Step 4: Bootstrap Wrapper (Only If `gradlew.bat` Is Missing)

- If `.\gradlew.bat` is already in the repository root, skip this step.
- If `.\gradlew.bat` is missing, install Gradle `9.3.1` once (e.g. via Chocolatey `choco install gradle` or Scoop `scoop install gradle`) and run:
  ```powershell
  gradle wrapper --gradle-version 9.3.1 --distribution-type bin
  ```

#### Step 5: Build the Debug APK on Windows

```powershell
.\gradlew.bat :app:assembleDebug
# (Or if using a system Gradle 9.3.1 installation directly: gradle :app:assembleDebug)
```

✅ **Output Location:**
```text
app\build\outputs\apk\debug\app-debug.apk
```

Verify the generated APK on Windows:
```powershell
Get-Item .\app\build\outputs\apk\debug\app-debug.apk | Format-List Name, Length, LastWriteTime
& "$env:ANDROID_HOME\build-tools\36.0.0\apksigner.bat" verify .\app\build\outputs\apk\debug\app-debug.apk
```

---

### Option B: Build via Android Studio on Windows (GUI)

1. Install **Android Studio** (Meerkat / Narwhal or newer) and ensure **Android SDK Platform 36.1** + **Android SDK Build-Tools 36.0.0** are checked in **Settings → Languages & Frameworks → Android SDK**.
2. Set Project JDK to **JDK 21** under **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK**.
3. Open **Terminal** inside Android Studio and decode `debug.keystore`:
   ```powershell
   $b64 = (Get-Content -Raw -Path ".\debug.keystore.base64") -replace '\s+', ''
   [IO.File]::WriteAllBytes("$PWD\debug.keystore", [Convert]::FromBase64String($b64))
   ```
4. Click **Build → Build Bundle(s) / APK(s) → Build APK(s)** (or run `.\gradlew.bat :app:assembleDebug`).
5. Click **locate** in the bottom-right notification popup to open `app\build\outputs\apk\debug\app-debug.apk`.

---

## 🔐 Creating a Signed Release APK & App Bundle

Release builds enable R8 code & resource shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`) using [`app/proguard-rules.pro`](app/proguard-rules.pro) and read upload keystore credentials strictly from environment variables configured in [`app/build.gradle.kts`](app/build.gradle.kts):

| Environment Variable | Required Value |
|---|---|
| `KEYSTORE_PATH` | Path to your `.jks` keystore (defaults to `./my-upload-key.jks` if omitted) |
| `STORE_PASSWORD` | Password for your `.jks` keystore |
| `KEY_PASSWORD` | Password for the `upload` key alias |

> [!CAUTION]
> [`app/build.gradle.kts`](app/build.gradle.kts) enforces `keyAlias = "upload"`. When generating a new upload keystore, always use `-alias upload`. Never commit `.jks` files or passwords into Git!

### 1. Generate an Upload Keystore (First-Time Only)

```bash
keytool -genkeypair -v \
  -keystore my-upload-key.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias upload
```

### 2. Build Signed Release APK & AAB

#### Linux (bash/zsh)
```bash
export KEYSTORE_PATH="$PWD/my-upload-key.jks"
export STORE_PASSWORD="your-store-password"
export KEY_PASSWORD="your-key-password"

./gradlew :app:assembleRelease :app:bundleRelease
```

#### Windows (PowerShell)
```powershell
$env:KEYSTORE_PATH = "$PWD\my-upload-key.jks"
$env:STORE_PASSWORD = "your-store-password"
$env:KEY_PASSWORD = "your-key-password"

.\gradlew.bat :app:assembleRelease :app:bundleRelease
```

✅ **Release Outputs:**
- **Signed APK** (sideloading / GitHub Releases): `app/build/outputs/apk/release/app-release.apk`
- **Signed AAB** (Google Play Store upload): `app/build/outputs/bundle/release/app-release.aab`

---

## 📲 Installing the APK on Your Android Device

1. Enable **Developer options → USB debugging** on your Android phone and connect via USB (accept the RSA fingerprint prompt on your phone).
2. Install via **ADB** (`platform-tools`):

   **Linux:**
   ```bash
   adb devices
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

   **Windows (PowerShell):**
   ```powershell
   adb devices
   adb install -r .\app\build\outputs\apk\debug\app-debug.apk
   ```

Or transfer `app-debug.apk` directly to your phone and tap it to install (**Install unknown apps** enabled for your file manager).

---

## 🤖 Automatic APK Builds via GitHub Actions

**Workflow file:** [`.github/workflows/android-apk.yml`](.github/workflows/android-apk.yml)

Every push to `main` or `master`, pull request targeting `main` or `master`, `v*` tag push, or manual **Run workflow** dispatch automatically:

1. Sets up **JDK 21 (Temurin)** and caches Gradle via `gradle/actions/setup-gradle@v4`.
2. Dynamically discovers `sdkmanager` across `PATH`, `$ANDROID_HOME`, `$ANDROID_SDK_ROOT`, and `/usr/local/lib/android/sdk` (`cmdline-tools/*/bin/sdkmanager`), accepts licenses, and installs only missing SDK components (`platform-tools`, `platforms;android-36.1`, `build-tools;36.0.0`).
3. Restores `debug.keystore` from `debug.keystore.base64` on the runner and cleans it up afterwards.
4. Builds `:app:assembleDebug` and validates the discovered APK using Python `zipfile` (`AndroidManifest.xml`, `classes*.dex`, CRC integrity), `output-metadata.json`, `aapt2 dump badging`, and `apksigner verify`.
5. Uploads **`LocalSend-Android-APK`** (retained for **14 days**) containing `app-debug.apk` (plus `app-release.apk` if signing secrets are configured) and `BUILD_INFO.txt`.

### Optional: Configure Signed Releases & Automatic GitHub Releases

Debug builds require **no secrets**. To enable signed Release APKs and automatic **GitHub Releases** on `v*` tags (`git tag v2.2.0 && git push origin v2.2.0`), encode your `.jks` file to single-line Base64 and add these four **Repository Secrets** (**Settings → Secrets and variables → Actions**):

- **Encode on Linux:** `base64 -w 0 my-upload-key.jks`
- **Encode on Windows PowerShell:** `[Convert]::ToBase64String([IO.File]::ReadAllBytes("my-upload-key.jks")) | Set-Clipboard`

| Secret Name | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Single-line Base64 string of your `.jks` keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Upload keystore password |
| `ANDROID_KEY_ALIAS` | Key alias (e.g., `upload`) |
| `ANDROID_KEY_PASSWORD` | Key alias password |

---

## 🧪 Running Tests & Protocol Verification

```bash
# 1. Run independent Node.js v2 Reference Peer wire & JSON Schema tests
node --test protocol/tests/protocol_reference_peer.mjs

# 2. Run Android JVM & Robolectric unit test suite (Linux)
./gradlew :app:testDebugUnitTest

# 3. Compile Release Kotlin & run Release Lint checks (Linux)
./gradlew :app:compileReleaseKotlin :app:lintVitalAnalyzeRelease
```

On Windows PowerShell, replace `./gradlew` with `.\gradlew.bat`.

---

## 🛠️ Troubleshooting Common Build Errors

| Error | Cause | Fix |
|---|---|---|
| `File '.../debug.keystore' specified for property 'signingConfig.storeFile' does not exist` | `debug.keystore` was not decoded from `debug.keystore.base64` | Run `base64 --decode debug.keystore.base64 > debug.keystore` (Linux) or `[IO.File]::WriteAllBytes(...)` (Windows PowerShell) |
| `Warning: Failed to find package 'tools'` | Obsolete SDK package `tools` passed to `sdkmanager` | Install only `"platform-tools"`, `"platforms;android-36.1"`, `"build-tools;36.0.0"` |
| `Unsupported class file major version` / AGP JVM error | Running Gradle with JDK `< 17` or incompatible JDK | Switch `JAVA_HOME` / Gradle JDK to **JDK 21** |
| `./gradlew: No such file or directory` | Exported project lacks generated wrapper scripts | Run `gradle wrapper --gradle-version 9.3.1 --distribution-type bin` once (or use `gradle :app:assembleDebug` directly) |
| `SDK location not found` | `ANDROID_HOME` / `ANDROID_SDK_ROOT` is unset | Export `ANDROID_HOME` (and `ANDROID_SDK_ROOT`) pointing to your Android SDK folder and restart your terminal |
| `keyAlias 'upload' not found` during `:app:assembleRelease` | Keystore uses a different alias than `upload` | Keep `keyAlias = "upload"` in `app/build.gradle.kts` and create/alias your key as `upload` (`keytool -changealias`) |

---

## 📚 Additional Documentation

- 🏛️ [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — Layered MVVM design, threading, and data flow
- 🔌 [`PROTOCOL_SPECIFICATION.md`](PROTOCOL_SPECIFICATION.md) — LocalDrop `v1`/`v2` framing, discovery, and QR handshake spec
- 🤝 [`docs/COMPATIBILITY_MATRIX.md`](docs/COMPATIBILITY_MATRIX.md) & [`docs/INTEROP_TESTING.md`](docs/INTEROP_TESTING.md) — Android ↔ Tauri Desktop interoperability details
- 🛡️ [`docs/SECURITY.md`](docs/SECURITY.md) & [`docs/SECURITY_AUDIT_REPORT.md`](docs/SECURITY_AUDIT_REPORT.md) — TLS pinning, Keystore encryption, and audit findings
- 📦 [`docs/RELEASE_GUIDE.md`](docs/RELEASE_GUIDE.md) & [`docs/PLAY_STORE_LISTING.md`](docs/PLAY_STORE_LISTING.md) — Signing, shrinking, and Play Store metadata
- 🔒 [`docs/PRIVACY_POLICY.md`](docs/PRIVACY_POLICY.md) — Offline zero-collection privacy policy

# LocalDrop — Google Play Store Listing & Distribution Package

> **Submission Note:** AI Studio prepares release artifacts (`assembleRelease` / `bundleRelease`) and metadata templates cleanly, but **publishing to Google Play Console requires manual upload** of the signed `.aab`, privacy policy URL, graphic assets, and Data Safety declarations using your developer account and offline upload keystore.

---

## 1. Store Identity & Policy Compliance

- **App Title (9 / 30 chars):** `LocalDrop`
- **Alternative Subtitle-Style Title (29 / 30 chars):** `LocalDrop - Local File Share`
- **Launcher Label (`strings.xml`):** `LocalDrop`
- **Package / Application ID:** `com.aistudio.localdrop.wzkp`
- **Version:** `2.2.0` (`versionCode = 7`)
- **Primary Category:** `Tools` (Secondary tag: `Productivity`)
- **Play Policy Checks:**
  - Title ≤ 30 characters, no emojis, no ALL CAPS, no unverified claims ("#1", "Free", "Best").
  - Zero broad storage permissions (`READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`). Uses Android system file/folder pickers and Photo Picker.
  - Only `CAMERA`, `NEARBY_WIFI_DEVICES` (`neverForLocation`), `POST_NOTIFICATIONS`, and foreground `dataSync` service declared.

---

## 2. Short Description (78 / 80 chars)

`Share files and folders directly across local Wi-Fi with zero cloud uploads.`

---

## 3. Full Description

**LocalDrop** lets you send and receive files, photos, videos, documents, and entire folders directly between your Android device and compatible desktop or mobile devices over your local Wi-Fi or wired network—with no cloud servers, accounts, or internet uploads required.

### Key Features

- **Direct Local Network Transfers**  
  Discover nearby peers automatically on your Wi-Fi network using mDNS and stream files directly device-to-device.

- **Cross-Platform Desktop Interoperability**  
  Designed to communicate over your local network with companion desktop apps on Windows, macOS, and Linux.

- **Folders, Batches & Multi-Recipient Sending**  
  Send single files, multi-file selections, photos, or nested folders while preserving relative subfolder hierarchies. Send to one device or multiple recipients at once.

- **QR Code Device Pairing**  
  Connect quickly using a temporary, single-use QR code or pairing link. Paired device credentials are stored locally and protected with Android Keystore encryption, with TLS certificate fingerprint verification for supported peers.

- **Clear Consent & Integrity Verification**  
  Incoming transfers ask for explicit approval by default, validate filenames and destination paths, detect duplicate filename conflicts, verify SHA-256 checksums on every received file, and support reliable resume after interruptions.

- **Received Files Browser & Storage Management**  
  Inspect transfer history, browse received images, videos, audio, documents, and archives, choose a custom save folder via Android's folder picker, or free up cache storage anytime.

- **Diagnostics & Home Screen Widgets**  
  View local IP and Wi-Fi status, test peer connectivity, inspect readable local diagnostics logs, and monitor transfers from Material 3 Home Screen widgets.

### Built for Local Privacy

LocalDrop never uploads your files, contacts, or analytics to remote servers. All discovery, pairing, transfer records, and diagnostics stay strictly on your local network and device.

---

## 4. What's New (`v2.2.0` Release Notes)

- Enabled full R8 release minification and resource shrinking for leaner APK/AAB builds.
- Added collision-safe per-transfer notifications with Pause, Resume, and Cancel controls directly in the notification shade.
- Hardened TLS private key file permissions, backup/device-transfer exclusions, FileProvider path scoping, and symbolic-link guards.
- Improved NSD peer resolution reliability, concurrent peer heartbeats, and accessible 48dp touch targets with clear Online/Offline status indicators.

---

## 5. Data Safety Form Reference (Google Play Console)

| Question | Recommended Declaration | Notes |
|---|---|---|
| Does your app collect or share any of the required user data types? | **No** | LocalDrop has no backend, analytics SDK, crash-upload SDK, or third-party data sharing. |
| Is all data processed ephemerally or strictly on-device / LAN? | **Yes (Local Device & LAN Only)** | File transfers travel only directly between user-selected LAN peers. Room DB, preferences, Keystore tokens, and local crash diagnostics reside solely on the user's device and can be deleted in-app. |
| Does your app request Internet permission? | **Yes (Local LAN Sockets Only)** | Required by Android for local Wi-Fi TCP/TLS sockets (`TcpServer` / `TcpClient`) and mDNS (`NsdManager`). Outbound cleartext HTTP is blocked via `network_security_config.xml`. |
| Privacy Policy Reference | Host [`docs/PRIVACY_POLICY.md`](PRIVACY_POLICY.md) on your public HTTPS URL before Play submission. | Accessible offline inside the app under *Settings → About → Privacy Policy*. |

---

## 6. Screenshot & Graphic Checklist

Prepare screenshots (minimum 2 phone screenshots, ideally 1080×2340 px; plus 7-inch / 10-inch tablet screenshots showcasing adaptive NavigationRail / Two-Pane layouts):
1. **Home Screen** — Device identity badge, Receive status toggle, Quick Send peer carousel, and Send Files/Folders CTAs.
2. **Send & Folder Picker** — Multi-file selection preview with target peer selection.
3. **Transfers & History** — Active progress cards with speed/ETA and searchable History tab.
4. **QR Pairing Dialog / Scanner** — Ephemeral QR code pairing + TLS security indicator.
5. **Received Files Browser / Diagnostics** — Built-in categorized media/document preview & local network diagnostics.
6. **Feature Graphic** — `1024 × 500 px` PNG/JPEG clean banner matching Material 3 / LocalDrop icon palette.

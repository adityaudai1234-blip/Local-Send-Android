# LocalDrop — Phase 10 Security & Privacy Audit Report

**Application:** LocalDrop (`com.aistudio.localdrop.wzkp`, `versionCode = 7`, `versionName = "2.2.0"`)  
**Audit Scope:** Android application (`app/`) and Android ↔ Tauri v1/v2 wire contract (`protocol/`)  
**Target SDK / Min SDK:** Android 16 (API 36) / Android 7.0 (API 24)

---

## 1. Threat Model & Security Objectives

LocalDrop is designed for direct device-to-device file sharing over user-controlled Wi-Fi or wired Local Area Networks (LAN) without cloud relays, analytics SDKs, or user accounts. The threat model assumes:

1. **Untrusted Peers on Shared Networks:** Any host on the same subnet may attempt port `53317` TCP/TLS connections, malformed length headers, spoofed transfer metadata, path traversal strings, symlink attacks, or authentication replay.
2. **Untrusted Local Device Backup / Sharing Channels:** Cloud backup, USB/cable device transfer, or permissive `FileProvider` grants must never expose private TLS keys, Keystore credentials, Room databases, or unredacted crash logs.
3. **Host OS Policy & Privilege Minimization:** Avoid broad storage permissions (`READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`) and prevent arbitrary Intent/Broadcast spoofing across exported components.

---

## 2. Verified Cryptographic, Network & Data Safeguards

| Control Domain | Implementation | Verified Protection |
|---|---|---|
| **Zero-Cloud & Cleartext HTTP Prevention** | `res/xml/network_security_config.xml` | `cleartextTrafficPermitted="false"` globally; zero remote telemetry, analytics, or upload endpoints. |
| **Transport Encryption & Pinning (`v2`)** | `TlsTransport`, `TcpServer`, `TcpClient`, `TransferManager` | EC P-256 self-signed X.509 identity stored in `filesDir/tls/` (`localdrop_tls_cert.der`, `localdrop_tls_key.pk8`). Server detects TLS ClientHello prefix (`0x16 0x03`) seamlessly alongside v1 control JSON. Clients pin peer SHA-256 certificate fingerprints (`expectedCertFingerprint`), rejecting mismatches with handshake failure. |
| **Private Key File Permissions** | `TlsTransport.createAndPersistIdentity` | Enforces owner-only POSIX file permissions (`rw-------`: `setReadable(false, false)` + `setReadable(true, true)`, `setWritable(false, false)` + `setWritable(true, true)`) on `localdrop_tls_key.pk8`. |
| **Backup & Device-Transfer Exclusion** | `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` | Explicitly excludes `file/tls`, `file/security`, `file/localdrop_crash_diagnostics.log`, `database/localdrop.db`, `localdrop.db-wal`, and `localdrop.db-shm` from both `<cloud-backup>` and `<device-transfer>`. |
| **Restricted `FileProvider` Surface** | `res/xml/file_paths.xml`, `AndroidManifest.xml` | Removed broad `<files-path name="files" path="." />` export. Scopes internal cache exposure exclusively to `shared_qr/` alongside external received downloads/temp roots; provider remains `android:exported="false"` with `grantUriPermissions="true"`. |
| **Exported Component Hygiene** | `AndroidManifest.xml` | `FileTransferService` and `TransferNotificationReceiver` are strictly `android:exported="false"`. Only `MainActivity` is launcher/share-target exported. |
| **Credential Storage** | `SecurityKeyStore` | Wraps per-peer auth tokens using `AndroidKeyStore` `AES/GCM/NoPadding` (`256-bit`). Pairing QR tokens expire in `120s` and lock after single use (`consumedSessionIds`, `ERR_PAIRING_REPLAY`). |
| **Auth Replay & Brute-Force Lockout** | `PairingManager`, `ConnectionManager`, `SecurityValidator` | `AUTHENTICATION_REQUEST` carries per-request `nonce` + timestamp checked against a ±5 minute (`300,000 ms`) replay window (`ERR_REPLAY_DETECTED`), 5-failure/60s auth lockout (`ERR_AUTH_LOCKOUT`), and 30-conn/10s socket rate limits. |
| **Path Traversal & Symlink Defense** | `FileMetadata`, `SecurityValidator`, `StorageManager` | Strips control bytes and OS-illegal chars (`<>:"/|?*`), prefixes Windows DOS device names (`CON`, `NUL`, `COM1..9`, `LPT1..9`), validates `SecurityValidator.isCanonicalSubPath(target, baseDir)`, resolves case-insensitive sibling collisions, and explicitly rejects symbolic links (`Files.isSymbolicLink` / canonical fallback) across scan, resolve, list, open, share, and delete operations. |
| **Stream Integrity & Checksum Resume** | `FileStreamFraming`, `TransferManager` | Verifies full SHA-256 at `"LSEO"` EOF, binds partial `.tmp` resume offsets to SHA-256 prefix verification (`computeFilePrefixSha256`), and resets tampered partial state safely to offset `0`. |
| **Secret Redaction in Diagnostics** | `AppErrorSanitizer`, `LocalCrashReporter` | Redacts Bearer headers, tokens, secrets, and long hex keys before persisting local crash logs or surfacing UI diagnostics. |

---

## 3. Phase 10 Audit Fixes Applied

1. **Backup & FileProvider Hardening:** Excluded TLS certificates/keys, security token files, Room SQLite files, and crash logs in `backup_rules.xml` and `data_extraction_rules.xml`; removed overly broad `<files-path name="files" path="." />` from `file_paths.xml`.
2. **TLS Private Key Owner Permissions & Transfer Control Parity:** Applied owner-only permissions on `localdrop_tls_key.pk8` and ensured peer transfer pause/resume/cancel control frames reuse the active session's TLS & fingerprint configuration (`PeerEndpointSecurity`).
3. **Symlink Traversal Guards:** Added `isSymbolicLink()` validation across all `StorageManager` destination lookup, listing, open, share, and deletion paths.
4. **Notification Action Collisions & Pause/Resume Correctness:** Replaced `transferId.hashCode()` with collision-bounded positive `progressNotificationId(transferId)` and per-action `PendingIntent` request codes; added explicit Pause/Resume notification actions and guarded `NOTIFICATION_ID_GROUP_SUMMARY` cancellation on `remainingActiveCount == 0`; guarded paused `SocketTimeoutException` in `receiveIncomingFileStream`.
5. **Startup & Discovery Race Elimination:** Waited for `settingsRepository.isLoaded.first { it }` in `LocalDropApp` and `HomeViewModel` before binding `TcpServer` or starting NSD advertising; switched `NsdDiscoveryManager` self-filtering to exact service-name match and awaited `CompletableDeferred` inside `resolveSingleService` (`4s` timeout) before clearing `resolvingServices`; executed `ConnectionManager` heartbeats concurrently and registered newly paired devices immediately for heartbeat tracking.
6. **Release Build Hardening:** Enabled `isMinifyEnabled = true` and `isShrinkResources = true` in `app/build.gradle.kts` (`release` buildType) with complete R8 keep/dontwarn rules in `app/proguard-rules.pro` for Compose, Room, Serialization, Glance, CameraX, SplashScreen, and ZXing.

---

## 4. Residual Risks & Operational Boundaries

1. **Legacy `v1` Interoperability Fallback:** Unencrypted `v1` TCP control and stream sockets remain supported when communicating with legacy peers that do not advertise `v2` TLS (`tlsPreferred = true` prefers TLS whenever supported by the remote peer). Deployments requiring strict confidentiality should pair via `v2` TLS-capable builds and avoid trusting peers without TLS certificates.
2. **Transfer-by-Transfer User Approval on Public Networks:** Default-deny `autoAcceptTrusted = false` prevents unapproved writes from trusted hosts unless explicitly enabled by the user. Users should avoid enabling per-device `autoAccept` while connected to untrusted public Wi-Fi hotspots.
3. **Device-Level Keystore & App Private Storage Scope:** While app-private files (`filesDir/tls/`, SQLite Room DB) are sandboxed by Android UID isolation and excluded from backups, physical root compromise on a rooted device bypasses OS sandbox boundaries.
4. **Containerized Verification Boundary:** Automated JVM/Robolectric and Node.js Reference Peer wire tests verify protocol framing, TLS pinning, Room migrations, symlink rejection, and release compilation in this environment. Physical multi-device Wi-Fi LAN discovery (`_lsend._tcp.`), live CameraX scanning, battery-constrained screen-off background transfers, and live compiled Tauri desktop companion tests require physical hardware verification prior to public store rollout.

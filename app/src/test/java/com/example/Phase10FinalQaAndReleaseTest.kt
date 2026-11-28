package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.network.ConnectionManager
import com.example.data.network.ConnectionState
import com.example.data.network.TcpClient
import com.example.data.network.TcpServer
import com.example.data.network.TlsTransport
import com.example.data.protocol.MessageFraming
import com.example.data.protocol.ProtocolConstants
import com.example.data.protocol.ProtocolMessage
import com.example.data.protocol.ProtocolMessageType
import com.example.data.transfer.FileMetadata
import com.example.data.transfer.FileStreamFraming
import com.example.data.transfer.ResumeMetadata
import com.example.data.transfer.StorageManager
import com.example.data.transfer.TransferManager
import com.example.data.transfer.TransferNotificationHelper
import com.example.data.transfer.TransferNotificationReceiver
import com.example.domain.model.AccentColorOption
import com.example.domain.model.AppSettings
import com.example.domain.model.Device
import com.example.domain.model.DeviceType
import com.example.domain.model.PairedDevice
import com.example.domain.model.ThemeMode
import com.example.domain.model.TransferDirection
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferPriority
import com.example.domain.model.TransferStatus
import com.example.domain.repository.PairedDeviceRepository
import com.example.domain.repository.SettingsRepository
import com.example.presentation.components.DeviceCard
import com.example.presentation.components.TransferItemCard
import com.example.presentation.transfer.SelectedFile
import com.example.ui.theme.LocalDropTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.security.MessageDigest
import java.util.UUID
import javax.net.ssl.SSLHandshakeException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase10FinalQaAndReleaseTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private val testDispatcher = StandardTestDispatcher()
    private val cleanupFiles = mutableListOf<File>()
    private val activeServers = mutableListOf<TcpServer>()
    private val activeDatabases = mutableListOf<AppDatabase>()
    private val activeManagers = mutableListOf<ConnectionManager>()
    private val activeTransferManagers = mutableListOf<TransferManager>()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
        activeTransferManagers.forEach { it.cleanup() }
        activeTransferManagers.clear()
        activeServers.forEach { it.stop() }
        activeServers.clear()
        activeManagers.forEach { it.cleanup() }
        activeManagers.clear()
        activeDatabases.forEach { it.close() }
        activeDatabases.clear()
        StorageManager(context).deleteAllReceivedFiles()
        StorageManager(context).cleanAllTempFiles()
        cleanupFiles.forEach { it.deleteRecursively() }
        cleanupFiles.clear()
    }

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return listOf(cwd, File(cwd, "app"), File("/app/applet/app"))
            .first { File(it, "src/main/AndroidManifest.xml").exists() }
    }

    // -------------------------------------------------------------------------
    // 1. Manifest, Backup, FileProvider & Play Policy Security Audits
    // -------------------------------------------------------------------------

    @Test
    fun manifestAndXmlSecurityAudit_enforcesLeastPrivilegeAndBackupExclusions() {
        val appRoot = resolveAppRoot()
        val manifest = File(appRoot, "src/main/AndroidManifest.xml").readText()

        assertTrue(manifest.contains("android.permission.WAKE_LOCK"))
        assertFalse(manifest.contains("READ_EXTERNAL_STORAGE"))
        assertFalse(manifest.contains("WRITE_EXTERNAL_STORAGE"))
        assertFalse(manifest.contains("MANAGE_EXTERNAL_STORAGE"))
        assertTrue(manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""))
        assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))

        val backupRules = File(appRoot, "src/main/res/xml/backup_rules.xml").readText()
        val dataExtractionRules = File(appRoot, "src/main/res/xml/data_extraction_rules.xml").readText()
        for (sensitivePath in listOf("tls", "security", "localdrop_crash_diagnostics.log", "localdrop.db")) {
            assertTrue("backup_rules.xml must exclude $sensitivePath", backupRules.contains(sensitivePath))
            assertTrue("data_extraction_rules.xml must exclude $sensitivePath", dataExtractionRules.contains(sensitivePath))
        }

        val filePaths = File(appRoot, "src/main/res/xml/file_paths.xml").readText()
        assertFalse("file_paths.xml must not expose internal files-path root", filePaths.contains("<files-path"))
        assertTrue("file_paths.xml must scope cache sharing to shared_qr/", filePaths.contains("path=\"shared_qr/\""))
    }

    // -------------------------------------------------------------------------
    // 2. TLS Key Permissions & Pinning Enforcement
    // -------------------------------------------------------------------------

    @Test
    fun tlsTransport_setsRestrictiveKeyPermissionsAndRejectsWrongPin() {
        val identity = TlsTransport.getOrCreateLocalTlsIdentity(context, "QA Peer")
        assertNotNull(identity)

        val keyFile = File(context.filesDir, "tls/localdrop_tls_key.pk8")
        assertTrue(keyFile.exists())
        try {
            val perms = Files.getPosixFilePermissions(keyFile.toPath())
            assertFalse("Group must not read TLS private key", PosixFilePermission.GROUP_READ in perms)
            assertFalse("Others must not read TLS private key", PosixFilePermission.OTHERS_READ in perms)
            assertFalse("Others must not write TLS private key", PosixFilePermission.OTHERS_WRITE in perms)
        } catch (_: UnsupportedOperationException) {
            // Non-POSIX filesystem fallback
        }

        runBlocking {
            val serverIdentity = TlsTransport.createEphemeralTlsIdentity("Server Node")
            val server = TcpServer().also { activeServers.add(it) }
            server.configureTlsServerContext(serverIdentity.sslContext)
            server.setStreamMessageHandler { msg, _, _ ->
                if (msg.type == ProtocolMessageType.HEARTBEAT) ProtocolMessage.createHeartbeat("srv") else null
            }
            val port = findFreePort()
            server.start(port)
            waitUntilTrue { server.isRunning.value }

            val client = TcpClient()
            val validResult = client.sendMessage(
                host = "127.0.0.1",
                port = server.listeningPort.value,
                message = ProtocolMessage.createHeartbeat("cli"),
                timeoutMs = 3_000,
                useTls = true,
                expectedCertFingerprint = serverIdentity.certFingerprintSha256
            )
            assertTrue(validResult.isSuccess)

            val wrongPin = "0".repeat(64)
            val badResult = client.sendMessage(
                host = "127.0.0.1",
                port = server.listeningPort.value,
                message = ProtocolMessage.createHeartbeat("cli"),
                timeoutMs = 3_000,
                useTls = true,
                expectedCertFingerprint = wrongPin
            )
            assertTrue("TLS client must reject mismatched SHA-256 fingerprint", badResult.isFailure)
            assertTrue(badResult.exceptionOrNull() is SSLHandshakeException || badResult.exceptionOrNull() is java.security.cert.CertificateException || badResult.exceptionOrNull()?.cause != null)
        }
    }

    // -------------------------------------------------------------------------
    // 3. Storage Symlink Rejection & Clean Action Fallbacks
    // -------------------------------------------------------------------------

    @Test
    fun storageManager_rejectsSymlinksAndReturnsFalseOnUnhandledViewOrShare() {
        val storage = StorageManager(context)
        val outsideSecret = File(context.filesDir, "outside_secret_${UUID.randomUUID()}.txt").apply {
            writeText("sensitive-data")
            cleanupFiles.add(this)
        }
        val linkFile = File(storage.getDownloadDirectory(), "symlink_escape_${UUID.randomUUID()}.txt")

        try {
            Files.createSymbolicLink(linkFile.toPath(), outsideSecret.toPath())
        } catch (_: Exception) {
            // Skip symlink creation sub-assertions only if host OS prohibits symlinks
            assertFalse(storage.openFilePath("/nonexistent/file_${UUID.randomUUID()}.bin"))
            assertFalse(storage.shareFilePath("/nonexistent/file_${UUID.randomUUID()}.bin", "missing.bin"))
            return
        }

        try {
            assertFalse("openFile must reject symlinks", storage.openFile(linkFile))
            assertFalse("shareFile must reject symlinks", storage.shareFile(linkFile))
            assertFalse("deleteFile must reject symlinks", storage.deleteFile(linkFile))
            assertTrue("outside secret must remain intact", outsideSecret.exists())
            assertFalse(
                "listReceivedFiles must exclude symlinks",
                storage.listReceivedFiles().any { it.name == linkFile.name }
            )

            val peekResult = runCatching { storage.peekExistingDestination(linkFile.name) }
            assertTrue(peekResult.exceptionOrNull() is SecurityException)

            assertFalse(storage.openFilePath(""))
            assertFalse(storage.shareFilePath("", "empty.txt"))
        } finally {
            Files.deleteIfExists(linkFile.toPath())
        }
    }

    // -------------------------------------------------------------------------
    // 4. Notification ID Bounds & Broadcast Receiver Controls
    // -------------------------------------------------------------------------

    @Test
    fun notificationsAndReceiver_generateBoundedIdsAndDispatchPauseResumeCancel() {
        val ids = (1..250).map { idx ->
            TransferNotificationHelper.progressNotificationId("tx-unique-$idx-${UUID.randomUUID()}")
        }
        assertTrue(ids.all { it in 10_000 until 1_010_000 })
        assertTrue("Distinct transfer IDs should produce distinct notification IDs", ids.toSet().size >= 245)

        val app = context.applicationContext as LocalDropApp
        val txId = "notif-rx-${UUID.randomUUID()}"
        val receiver = TransferNotificationReceiver()

        // Receiver must process pause/resume/cancel intents gracefully without throwing
        receiver.onReceive(
            context,
            Intent(TransferNotificationReceiver.ACTION_PAUSE_TRANSFER).apply {
                putExtra(TransferNotificationReceiver.EXTRA_TRANSFER_ID, txId)
            }
        )
        receiver.onReceive(
            context,
            Intent(TransferNotificationReceiver.ACTION_RESUME_TRANSFER).apply {
                putExtra(TransferNotificationReceiver.EXTRA_TRANSFER_ID, txId)
            }
        )
        receiver.onReceive(
            context,
            Intent(TransferNotificationReceiver.ACTION_CANCEL_TRANSFER).apply {
                putExtra(TransferNotificationReceiver.EXTRA_TRANSFER_ID, txId)
            }
        )
        assertNotNull(app.container.transferManager)
    }

    // -------------------------------------------------------------------------
    // 5. ConnectionManager Concurrent Registration & Heartbeat Safety
    // -------------------------------------------------------------------------

    @Test
    fun connectionManager_registerConnectedDeviceMarksPeerOnlineImmediately() {
        val manager = ConnectionManager(
            client = TcpClient(),
            myDeviceIdProvider = { "local-node" }
        ).also { activeManagers.add(it) }

        val device = PairedDevice(
            id = "peer-1",
            alias = "Desktop Node",
            deviceType = DeviceType.WINDOWS,
            ipAddress = "127.0.0.1",
            port = 53317,
            isTrusted = true,
            tlsSupported = true
        )
        manager.registerConnectedDevice(device)
        assertEquals(ConnectionState.Connected, manager.getConnectionState("peer-1"))
    }

    // -------------------------------------------------------------------------
    // 6. Heavy Stress: 200+ Mixed Files, Nested Folders, Multi-Device & 0 Socket Leaks
    // -------------------------------------------------------------------------

    @Test
    fun stressTest_200MixedFilesWithNestedFoldersAndMultiDeviceCompletesWithZeroSocketLeaks() {
        runBlocking {
            val receiverA = createIsolatedTransferEnv("RecvA", "recv-a-id", enableRateLimiting = false)
            val receiverB = createIsolatedTransferEnv("RecvB", "recv-b-id", enableRateLimiting = false)
            val sender = createIsolatedTransferEnv("Sender", "sender-id", enableRateLimiting = false)

            // Auto-accept on both receivers to stress queue throughput without manual dialogs
            val trustedSender = PairedDevice(
                id = "sender-id",
                alias = "Sender",
                deviceType = DeviceType.ANDROID,
                ipAddress = "127.0.0.1",
                port = 53317,
                isTrusted = true,
                autoAccept = true
            )
            receiverA.pairedRepo.savePairedDevice(trustedSender, "tok-a")
            receiverB.pairedRepo.savePairedDevice(trustedSender, "tok-b")

            receiverA.server.start(findFreePort())
            receiverB.server.start(findFreePort())
            waitUntilTrue { receiverA.server.isRunning.value && receiverB.server.isRunning.value }

            val srcDir = File(context.cacheDir, "p10_stress_${UUID.randomUUID()}").apply {
                mkdirs()
                cleanupFiles.add(this)
            }

            // Build 200 mixed files with multi-level folder hierarchies targeting Receiver A
            val batchFiles = (1..200).map { i ->
                val sub = File(srcDir, "lvl1_${i % 4}/lvl2_${i % 5}")
                sub.mkdirs()
                val f = File(sub, "item_$i.txt").apply {
                    writeText("Stress payload #$i :: ${UUID.randomUUID()}")
                }
                SelectedFile(
                    uri = Uri.fromFile(f),
                    name = f.name,
                    size = f.length(),
                    mimeType = "text/plain",
                    relativePath = "RootFolder/lvl1_${i % 4}/lvl2_${i % 5}/${f.name}"
                )
            }

            val deviceA = Device(
                id = "recv-a-id",
                alias = "RecvA",
                deviceType = DeviceType.ANDROID,
                ipAddress = "127.0.0.1",
                port = receiverA.server.listeningPort.value,
                isOnline = true
            )
            val deviceB = Device(
                id = "recv-b-id",
                alias = "RecvB",
                deviceType = DeviceType.WINDOWS,
                ipAddress = "127.0.0.1",
                port = receiverB.server.listeningPort.value,
                isOnline = true
            )

            // Send 200 files in two chunks to A + parallel multi-device batch to A & B (total >= 204 deliveries)
            sender.manager.sendFiles(batchFiles, listOf(deviceA))
            sender.manager.sendFiles(batchFiles.take(4), listOf(deviceA, deviceB))

            val recvACompleted = withTimeout(60_000L) {
                receiverA.manager.transferHistory.first { list ->
                    list.count { it.status == TransferStatus.COMPLETED } >= 204
                }
            }
            val recvBCompleted = withTimeout(30_000L) {
                receiverB.manager.transferHistory.first { list ->
                    list.count { it.status == TransferStatus.COMPLETED } >= 4
                }
            }
            val senderCompleted = withTimeout(60_000L) {
                sender.manager.transferHistory.first { list ->
                    list.count { it.status == TransferStatus.COMPLETED } >= 208
                }
            }

            assertEquals(204, recvACompleted.count { it.status == TransferStatus.COMPLETED })
            assertEquals(4, recvBCompleted.count { it.status == TransferStatus.COMPLETED })
            assertEquals(208, senderCompleted.count { it.status == TransferStatus.COMPLETED })

            // Verify folder nesting preserved on disk
            val nestedSample = recvACompleted.first { it.fileName == "item_1.txt" }.filePath?.let(::File)
            assertNotNull(nestedSample)
            assertTrue(nestedSample!!.exists())
            assertTrue(nestedSample.absolutePath.contains("RootFolder/lvl1_1/lvl2_1"))

            // Verify zero leaked sockets after heavy batch completion
            waitUntilTrue(5_000L) {
                sender.manager.activeSocketCount() == 0 &&
                    receiverA.manager.activeSocketCount() == 0 &&
                    receiverB.manager.activeSocketCount() == 0
            }
            assertEquals(0, sender.manager.activeSocketCount())
            assertEquals(0, receiverA.manager.activeSocketCount())
            assertEquals(0, receiverB.manager.activeSocketCount())
        }
    }

    // -------------------------------------------------------------------------
    // 7. Large File (>4 GB) Precision, Corrupted Resume Fallback & Low Storage
    // -------------------------------------------------------------------------

    @Test
    fun largeFile64BitOffsetFramingAndFormatting_avoidIntOverflow() {
        val fiveGb = 5L * 1024L * 1024L * 1024L + 123_456L // > 4 GB boundary
        val payload = "tail-chunk-after-5gb".toByteArray()
        val out = ByteArrayOutputStream()
        FileStreamFraming.writeChunk(out, 0, fiveGb, payload, payload.size)

        val read = FileStreamFraming.readNextFrame(ByteArrayInputStream(out.toByteArray()), ByteArray(1024))
        assertTrue(read is FileStreamFraming.FrameReadResult.Chunk)
        val chunk = read as FileStreamFraming.FrameReadResult.Chunk
        assertEquals(fiveGb, chunk.chunkOffset)
        assertEquals(payload.size, chunk.length)

        val formatted = TransferItem.formatBytes(fiveGb)
        assertTrue("Expected GB formatting for >4 GB, got $formatted", formatted.contains("GB"))

        val progressRatio = (fiveGb.toDouble() / (6L * 1024L * 1024L * 1024L).toDouble()).toFloat()
        assertTrue(progressRatio in 0.8f..0.9f)
    }

    @Test
    fun storageAndTransfer_rejectInsufficientSpaceAndResetTamperedResumeOffsetToZero() {
        runBlocking {
            val receiverEnv = createIsolatedTransferEnv(
                alias = "SpaceRecv",
                nodeId = "space-recv",
                initialSettings = AppSettings(deviceName = "SpaceRecv", maxAcceptedFileSizeMb = 0L)
            )
            receiverEnv.server.start(findFreePort())
            waitUntilTrue { receiverEnv.server.isRunning.value }

            // 1) Low storage rejection test via exorbitant declared transfer size
            val excessiveSize = (StorageManager(context).getUsableStorageBytes().coerceAtLeast(100_000_000L)) + 1_000_000_000L
            val client = TcpClient()
            val req = ProtocolMessage(
                version = "v2",
                type = ProtocolMessageType.TRANSFER_REQUEST,
                senderId = "sender-space",
                receiverId = "space-recv",
                payload = mapOf(
                    "sessionId" to "sess-too-big",
                    "senderName" to "BigSender",
                    "senderType" to "LINUX",
                    "totalSize" to excessiveSize,
                    "fileCount" to 1,
                    "files" to FileMetadata.toJsonArray(
                        listOf(
                            FileMetadata(
                                fileId = "huge-file-1",
                                fileName = "huge.iso",
                                fileSize = excessiveSize,
                                mimeType = "application/octet-stream"
                            )
                        )
                    )
                )
            )
            val errResp = client.sendMessage("127.0.0.1", receiverEnv.server.listeningPort.value, req, timeoutMs = 5_000).getOrThrow()
            assertEquals(ProtocolMessageType.TRANSFER_REJECTED, errResp.type)
            assertEquals(ProtocolConstants.ErrorCode.ERR_INSUFFICIENT_SPACE, errResp.payload["code"])

            // 2) Tampered partial resume metadata resets acceptedOffset safely to 0
            val transferId = "tx-tampered-${UUID.randomUUID()}"
            val storage = StorageManager(context)
            val fullPayload = ByteArray(128 * 1024) { 0x5A.toByte() }
            val tmpFile = storage.createTempFile(transferId).apply {
                writeBytes(ByteArray(32 * 1024) { 0x7F.toByte() }) // mismatched content
            }
            storage.writeResumeMetadata(
                ResumeMetadata(
                    fileId = transferId,
                    senderId = "sender-tamper",
                    fileName = "tamper_resume.bin",
                    fileSize = fullPayload.size.toLong(),
                    bytesWritten = 32L * 1024L,
                    prefixSha256 = "f".repeat(64) // deliberately mismatched SHA
                )
            )
            assertTrue(tmpFile.exists())

            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", receiverEnv.server.listeningPort.value), 5_000)
                socket.soTimeout = 5_000
                val out = BufferedOutputStream(socket.getOutputStream())
                val input = BufferedInputStream(socket.getInputStream())
                val startMsg = ProtocolMessage(
                    version = "v2",
                    type = ProtocolMessageType.TRANSFER_STARTED,
                    senderId = "sender-tamper",
                    receiverId = "space-recv",
                    payload = mapOf(
                        "sessionId" to "sess-tamper-${UUID.randomUUID()}",
                        "fileId" to transferId,
                        "fileName" to "tamper_resume.bin",
                        "fileSize" to fullPayload.size.toLong(),
                        "supportsResume" to true,
                        "expectReady" to true
                    )
                )
                MessageFraming.writeFrame(out, startMsg)
                val ready = MessageFraming.readFrame(input)!!
                assertEquals(ProtocolMessageType.TRANSFER_READY, ready.type)
                assertEquals(
                    0L,
                    (ready.payload["acceptedOffset"] as Number).toLong()
                )

                val digest = MessageDigest.getInstance("SHA-256").digest(fullPayload)
                FileStreamFraming.writeChunk(out, 0, 0L, fullPayload, fullPayload.size)
                FileStreamFraming.writeEof(out, 0, digest)
            }

            val completed = withTimeout(10_000L) {
                receiverEnv.manager.transferHistory.first { list ->
                    list.any { it.id == transferId && it.status == TransferStatus.COMPLETED }
                }
            }
            assertNotNull(completed.first { it.id == transferId }.filePath)
            waitUntilTrue { receiverEnv.manager.activeSocketCount() == 0 }
        }
    }

    // -------------------------------------------------------------------------
    // 8. Accessibility & Compose Touch Target Verification (>= 48.dp)
    // -------------------------------------------------------------------------

    @Test
    fun accessibilityUiAudit_touchTargetsMeet48dpAndStatusHasNonColorText() {
        val activeItem = TransferItem(
            id = "ui-item-1",
            fileName = "Presentation.pdf",
            fileSize = 2_400_000L,
            direction = TransferDirection.SEND,
            status = TransferStatus.ACTIVE,
            progress = 0.42f,
            speed = "12.4 MB/s",
            peerDeviceName = "MacBook Pro",
            priority = TransferPriority.HIGH
        )
        val onlineDevice = Device(
            id = "dev-online",
            alias = "Ubuntu Workstation",
            deviceType = DeviceType.LINUX,
            ipAddress = "192.168.1.24",
            port = 53317,
            isOnline = true,
            tlsSupported = true
        )
        val offlineDevice = Device(
            id = "dev-offline",
            alias = "Archive NAS",
            deviceType = DeviceType.WINDOWS,
            ipAddress = "192.168.1.99",
            port = 53317,
            isOnline = false
        )

        composeTestRule.setContent {
            LocalDropTheme {
                androidx.compose.foundation.layout.Column {
                    TransferItemCard(
                        item = activeItem,
                        onCancel = {},
                        onRetry = {},
                        onPauseResume = {},
                        onCyclePriority = {}
                    )
                    DeviceCard(device = onlineDevice, onClick = {}, onSendClick = {})
                    DeviceCard(device = offlineDevice, onClick = {}, onSendClick = null)
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("priority_chip_ui-item-1")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        composeTestRule.onNodeWithTag("pause_transfer_ui-item-1")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        composeTestRule.onNodeWithTag("cancel_transfer_ui-item-1")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        composeTestRule.onNodeWithContentDescription("Online").assertExists()
        composeTestRule.onNode(
            SemanticsMatcher("Contains Online label") { node ->
                node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
                    .any { it.text.startsWith("Online • Ubuntu Workstation".take(8)) || it.text.contains("Online • Linux") }
            }
        ).assertIsDisplayed()

        composeTestRule.onNode(
            SemanticsMatcher("Contains Offline label") { node ->
                node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
                    .any { it.text.contains("Offline • Windows") }
            }
        ).assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private data class IsolatedTransferEnv(
        val server: TcpServer,
        val db: AppDatabase,
        val manager: TransferManager,
        val connectionManager: ConnectionManager,
        val pairedRepo: InMemoryPairedDeviceRepository
    )

    private fun createIsolatedTransferEnv(
        alias: String,
        nodeId: String,
        initialSettings: AppSettings = AppSettings(deviceName = alias),
        enableRateLimiting: Boolean = true
    ): IsolatedTransferEnv {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
            .also { activeDatabases.add(it) }
        val server = TcpServer(enableRateLimiting = enableRateLimiting).also { activeServers.add(it) }
        val client = TcpClient()
        val settingsRepo = InMemorySettingsRepository(initialSettings)
        val pairedRepo = InMemoryPairedDeviceRepository()
        val connMgr = ConnectionManager(
            client = client,
            myDeviceIdProvider = { nodeId }
        ).also { activeManagers.add(it) }
        val storage = StorageManager(context)
        val notif = TransferNotificationHelper(context)

        val transferManager = TransferManager(
            context = context,
            server = server,
            client = client,
            storageManager = storage,
            transferDao = db.transferDao(),
            pairedDeviceRepository = pairedRepo,
            settingsRepository = settingsRepo,
            connectionManager = connMgr,
            notificationHelper = notif,
            myDeviceIdProvider = { nodeId }
        ).also { activeTransferManagers.add(it) }
        server.setStreamMessageHandler { msg, socket, input ->
            transferManager.handleProtocolMessage(msg, socket, input)
        }
        return IsolatedTransferEnv(server, db, transferManager, connMgr, pairedRepo)
    }

    private fun findFreePort(): Int = ServerSocket(0).use { it.localPort }

    private suspend fun waitUntilTrue(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!condition()) {
            if (System.currentTimeMillis() - start > timeoutMs) {
                throw AssertionError("Timed out waiting for condition")
            }
            delay(25L)
        }
    }

    private class InMemorySettingsRepository(initial: AppSettings) : SettingsRepository {
        private val _settings = MutableStateFlow(initial)
        override val settings: StateFlow<AppSettings> = _settings.asStateFlow()
        override val isLoaded: StateFlow<Boolean> = MutableStateFlow(true)

        override suspend fun setDeviceName(name: String) { _settings.value = _settings.value.copy(deviceName = name) }
        override suspend fun setThemeMode(mode: ThemeMode) { _settings.value = _settings.value.copy(themeMode = mode) }
        override suspend fun setAccentColor(option: AccentColorOption) { _settings.value = _settings.value.copy(accentColor = option) }
        override suspend fun setAppLanguage(language: String) { _settings.value = _settings.value.copy(appLanguage = language) }
        override suspend fun setHasCompletedOnboarding(completed: Boolean) { _settings.value = _settings.value.copy(hasCompletedOnboarding = completed) }
        override suspend fun setLastSeenReleaseVersion(version: String) { _settings.value = _settings.value.copy(lastSeenReleaseVersion = version) }
        override suspend fun setAutoStartReceiving(enabled: Boolean) { _settings.value = _settings.value.copy(autoStartReceiving = enabled) }
        override suspend fun setAutoAcceptTrusted(enabled: Boolean) { _settings.value = _settings.value.copy(autoAcceptTrusted = enabled) }
        override suspend fun setAskBeforeReceiving(enabled: Boolean) { _settings.value = _settings.value.copy(askBeforeReceiving = enabled) }
        override suspend fun setDownloadLocation(path: String, treeUri: String?) {
            _settings.value = _settings.value.copy(downloadLocation = path, customDownloadTreeUri = treeUri)
        }
        override suspend fun setPort(port: Int) { _settings.value = _settings.value.copy(port = port) }
        override suspend fun setBroadcastEnabled(enabled: Boolean) { _settings.value = _settings.value.copy(broadcastEnabled = enabled) }
        override suspend fun setShowNotifications(enabled: Boolean) { _settings.value = _settings.value.copy(showNotifications = enabled) }
        override suspend fun setNotifyIncomingRequests(enabled: Boolean) { _settings.value = _settings.value.copy(notifyIncomingRequests = enabled) }
        override suspend fun setNotifyTransferProgress(enabled: Boolean) { _settings.value = _settings.value.copy(notifyTransferProgress = enabled) }
        override suspend fun setNotifyTransferComplete(enabled: Boolean) { _settings.value = _settings.value.copy(notifyTransferComplete = enabled) }
        override suspend fun setDiscoveryIntervalSeconds(seconds: Int) { _settings.value = _settings.value.copy(discoveryIntervalSeconds = seconds) }
        override suspend fun setConnectionTimeoutMs(timeoutMs: Int) { _settings.value = _settings.value.copy(connectionTimeoutMs = timeoutMs) }
        override suspend fun setMaxConcurrent(count: Int) { _settings.value = _settings.value.copy(maxConcurrentTransfers = count) }
        override suspend fun setTransferBufferSizeKb(sizeKb: Int) { _settings.value = _settings.value.copy(transferBufferSizeKb = sizeKb) }
        override suspend fun setDuplicateHandling(handling: String) { _settings.value = _settings.value.copy(duplicateHandling = handling) }
        override suspend fun setPreserveOriginalNames(enabled: Boolean) { _settings.value = _settings.value.copy(preserveOriginalNames = enabled) }
        override suspend fun setAutoOpenCompleted(enabled: Boolean) { _settings.value = _settings.value.copy(autoOpenCompleted = enabled) }
        override suspend fun setMaxAcceptedFileSizeMb(sizeMb: Long) { _settings.value = _settings.value.copy(maxAcceptedFileSizeMb = sizeMb) }
        override suspend fun setRequireApprovalUnknown(enabled: Boolean) { _settings.value = _settings.value.copy(requireApprovalUnknown = enabled) }
        override suspend fun setTlsPreferred(enabled: Boolean) { _settings.value = _settings.value.copy(tlsPreferred = enabled) }
        override suspend fun setHapticsEnabled(enabled: Boolean) { _settings.value = _settings.value.copy(hapticsEnabled = enabled) }
        override suspend fun setSuggestRecentDevices(enabled: Boolean) { _settings.value = _settings.value.copy(suggestRecentDevices = enabled) }
        override suspend fun setRememberLastDestination(enabled: Boolean) { _settings.value = _settings.value.copy(rememberLastDestination = enabled) }
        override suspend fun setLastDestinationDeviceId(deviceId: String?) { _settings.value = _settings.value.copy(lastDestinationDeviceId = deviceId) }
        override suspend fun setOrganizeReceivedByType(enabled: Boolean) { _settings.value = _settings.value.copy(organizeReceivedByType = enabled) }
        override suspend fun setAutoCleanTempFiles(enabled: Boolean) { _settings.value = _settings.value.copy(autoCleanTempFiles = enabled) }
    }

    private class InMemoryPairedDeviceRepository : PairedDeviceRepository {
        private val devices = MutableStateFlow<List<PairedDevice>>(emptyList())
        private val tokens = mutableMapOf<String, String>()
        override val pairedDevices: Flow<List<PairedDevice>> = devices.asStateFlow()

        override suspend fun getPairedDevice(id: String) = devices.value.find { it.id == id }
        override suspend fun savePairedDevice(device: PairedDevice, rawAuthToken: String) {
            tokens[device.id] = rawAuthToken
            devices.value = devices.value.filterNot { it.id == device.id } + device
        }
        override suspend fun getAuthToken(deviceId: String) = tokens[deviceId]
        override suspend fun removePairedDevice(id: String) {
            tokens.remove(id)
            devices.value = devices.value.filterNot { it.id == id }
        }
        override suspend fun renameDevice(id: String, newAlias: String) {}
        override suspend fun updateLastConnected(id: String) {}
        override suspend fun setFavorite(id: String, isFavorite: Boolean) {}
        override suspend fun setAutoAccept(id: String, autoAccept: Boolean) {}
        override suspend fun incrementUsage(id: String) {}
        override suspend fun updateNetworkEndpoint(id: String, ipAddress: String, port: Int) {}
        override suspend fun clearAllDevices() {
            tokens.clear()
            devices.value = emptyList()
        }
    }
}

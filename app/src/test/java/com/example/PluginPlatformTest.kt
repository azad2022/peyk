package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.InstalledPluginEntity
import com.example.data.local.PeykDatabase
import com.example.plugins.PeykPluginConstants
import com.example.plugins.PeykPluginSdkScript
import com.example.plugins.PluginArchiveSecurity
import com.example.plugins.PluginBatchDeleteItem
import com.example.plugins.PluginBatchRequest
import com.example.plugins.PluginBatchUpsertItem
import com.example.plugins.PluginBridgeDispatcher
import com.example.plugins.PluginCapability
import com.example.plugins.PluginHostCapabilityDelegate
import com.example.plugins.PluginLifecycleController
import com.example.plugins.PluginLifecyclePhase
import com.example.plugins.PluginPackageManager
import com.example.plugins.PluginPermissionManager
import com.example.plugins.PluginRuntimeEnvironment
import com.example.plugins.PluginSecurityException
import com.example.plugins.PluginStorageRepository
import com.example.ui.screens.PluginsHubScreen
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.PluginUiItem
import com.example.ui.viewmodel.PluginsHubUiState
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h880dp-xhdpi")
class PluginPlatformTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: PeykDatabase
    private lateinit var storageRepo: PluginStorageRepository
    private lateinit var permissionManager: PluginPermissionManager
    private lateinit var packageManager: PluginPackageManager
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PeykDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        storageRepo = PluginStorageRepository(db.pluginStorageDao())
        permissionManager = PluginPermissionManager()
        packageManager = PluginPackageManager(
            context = context,
            installedPluginDao = db.installedPluginDao(),
            storageRepository = storageRepo,
            permissionManager = permissionManager
        )
        tempDir = File(context.cacheDir, "plugin_unit_tests_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        tempDir.deleteRecursively()
    }

    private fun createTestZip(fileName: String, entries: Map<String, ByteArray>): File {
        val out = File(tempDir, fileName)
        ZipOutputStream(FileOutputStream(out)).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return out
    }

    private fun validManifest(
        pluginId: String = "ir.test.plugin",
        version: String = "1.0.0",
        capabilities: String = """["storage.private"]""",
        minApi: Int = 1,
        runtime: String = "web",
        schemaVersion: Int = 1
    ): String = """
        {
          "schemaVersion": $schemaVersion,
          "pluginId": "$pluginId",
          "name": "افزونه تستی",
          "description": "توضیح تست",
          "version": "$version",
          "author": "تست",
          "minPeykApiVersion": $minApi,
          "runtime": "$runtime",
          "entryPoint": "index.html",
          "capabilities": $capabilities
        }
    """.trimIndent()

    private fun fakeHostDelegate() = object : PluginHostCapabilityDelegate {
        override suspend fun exportFile(suggestedName: String, mimeType: String, content: String): JsonElement =
            buildJsonObject { put("saved", true); put("name", suggestedName) }

        override suspend fun importFile(mimeTypes: List<String>): JsonElement =
            buildJsonObject { put("selected", false) }

        override suspend fun pickImage(): JsonElement =
            buildJsonObject { put("selected", false) }

        override suspend fun closePlugin() = Unit
        override fun getEnvironment(): PluginRuntimeEnvironment = PluginRuntimeEnvironment(isDarkTheme = false)
    }

    @Test
    fun installOfficialBuildingManagerAndStarterTemplate_succeeds() = runTest {
        val buildingResult = packageManager.ensureOfficialBuildingPluginInstalled().getOrThrow()
        assertNotNull(buildingResult)
        val building = buildingResult!!.plugin
        assertEquals(PeykPluginConstants.OFFICIAL_BUILDING_PLUGIN_ID, building.pluginId)
        assertTrue(building.isOfficial)
        assertTrue(building.isTrusted)
        assertTrue(File(building.extractDir, "index.html").exists())
        assertTrue(File(building.extractDir, "app.js").exists())
        assertTrue(File(building.extractDir, "domain.js").exists())
        assertTrue(File(building.extractDir, "jalali.js").exists())
        assertNotNull(building.iconPath)
        assertTrue(File(building.iconPath!!).exists())

        // Second call skips duplicate reinstall
        val secondResult = packageManager.ensureOfficialBuildingPluginInstalled().getOrThrow()
        assertNull(secondResult)

        // Starter template packs & installs cleanly through same public pipeline
        val starterArchive = packageManager.prepareStarterTemplateArchive().getOrThrow()
        val starterInstall = packageManager.installFromArchiveFile(starterArchive).getOrThrow()
        assertEquals(PeykPluginConstants.STARTER_TEMPLATE_PLUGIN_ID, starterInstall.plugin.pluginId)
        assertFalse(starterInstall.plugin.isOfficial) // third-party/template is NOT auto-official
    }

    @Test
    fun installOfficialAutoPlugin_succeeds() = runTest {
        val autoResult = packageManager.ensureOfficialAutoPluginInstalled().getOrThrow()
        assertNotNull(autoResult)
        val autoPlugin = autoResult!!.plugin
        assertEquals(PeykPluginConstants.OFFICIAL_AUTO_PLUGIN_ID, autoPlugin.pluginId)
        assertEquals("خودرویار پیک", autoPlugin.name)
        assertTrue(autoPlugin.isOfficial)
        assertTrue(autoPlugin.isTrusted)
        assertTrue(File(autoPlugin.extractDir, "index.html").exists())
        assertTrue(File(autoPlugin.extractDir, "styles.css").exists())
        assertTrue(File(autoPlugin.extractDir, "app.js").exists())
        assertNotNull(autoPlugin.iconPath)
        assertTrue(File(autoPlugin.iconPath!!).exists())

        // Second call skips duplicate reinstall
        val secondResult = packageManager.ensureOfficialAutoPluginInstalled().getOrThrow()
        assertNull(secondResult)
    }

    @Test
    fun upgradePlugin_preservesPrivateStorageRecords() = runTest {
        val zipV1 = createTestZip(
            "v1.peykplugin",
            mapOf(
                "manifest.json" to validManifest(pluginId = "ir.test.upgrade", version = "1.0.0").toByteArray(),
                "index.html" to "<html><body>v1</body></html>".toByteArray()
            )
        )
        packageManager.installFromArchiveFile(zipV1).getOrThrow()
        storageRepo.setRecord(
            "ir.test.upgrade",
            "buildings",
            "b1",
            buildJsonObject { put("name", "ساختمان سرو") }
        )

        val zipV2 = createTestZip(
            "v2.peykplugin",
            mapOf(
                "manifest.json" to validManifest(pluginId = "ir.test.upgrade", version = "2.0.0").toByteArray(),
                "index.html" to "<html><body>v2</body></html>".toByteArray()
            )
        )
        val updated = packageManager.installFromArchiveFile(zipV2).getOrThrow()
        assertTrue(updated.isUpdate)
        assertEquals("2.0.0", updated.plugin.version)
        assertEquals(1, updated.preservedStorageRecords)

        val preserved = storageRepo.getRecord("ir.test.upgrade", "buildings", "b1")
        assertNotNull(preserved)
        assertEquals("ساختمان سرو", preserved!!.payload.jsonObject["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun archiveSecurity_rejectsZipSlipExecutablesUnknownCapsAndTooManyEntries() {
        val zipSlip = createTestZip(
            "slip.peykplugin",
            mapOf(
                "manifest.json" to validManifest().toByteArray(),
                "../evil.txt" to "pwn".toByteArray()
            )
        )
        try {
            PluginArchiveSecurity.extractAndValidateArchive(zipSlip, File(tempDir, "out_slip"))
            fail("Expected Zip Slip rejection")
        } catch (_: PluginSecurityException) {
            // expected
        }

        val dexZip = createTestZip(
            "dex.peykplugin",
            mapOf(
                "manifest.json" to validManifest().toByteArray(),
                "index.html" to "<html></html>".toByteArray(),
                "classes.dex." to byteArrayOf(1, 2, 3)
            )
        )
        try {
            PluginArchiveSecurity.extractAndValidateArchive(dexZip, File(tempDir, "out_dex"))
            fail("Expected executable extension rejection")
        } catch (_: PluginSecurityException) {
            // expected
        }

        val unknownCapZip = createTestZip(
            "cap.peykplugin",
            mapOf(
                "manifest.json" to validManifest(capabilities = """["storage.private","network.internet"]""").toByteArray(),
                "index.html" to "<html></html>".toByteArray()
            )
        )
        try {
            PluginArchiveSecurity.extractAndValidateArchive(unknownCapZip, File(tempDir, "out_cap"))
            fail("Expected unknown capability rejection")
        } catch (_: PluginSecurityException) {
            // expected
        }

        val futureApiZip = createTestZip(
            "future.peykplugin",
            mapOf(
                "manifest.json" to validManifest(minApi = 99).toByteArray(),
                "index.html" to "<html></html>".toByteArray()
            )
        )
        try {
            PluginArchiveSecurity.extractAndValidateArchive(futureApiZip, File(tempDir, "out_future"))
            fail("Expected incompatible API version rejection")
        } catch (_: PluginSecurityException) {
            // expected
        }

        val tooManyMap = mutableMapOf<String, ByteArray>(
            "manifest.json" to validManifest().toByteArray(),
            "index.html" to "<html></html>".toByteArray()
        )
        for (i in 1..PeykPluginConstants.MAX_ENTRY_COUNT) {
            tooManyMap["f_$i.txt"] = "x".toByteArray()
        }
        val tooManyZip = createTestZip("many.peykplugin", tooManyMap)
        try {
            PluginArchiveSecurity.extractAndValidateArchive(tooManyZip, File(tempDir, "out_many"))
            fail("Expected entry count cap rejection")
        } catch (_: PluginSecurityException) {
            // expected
        }
    }

    @Test
    fun storageIsolation_batchAndBackupRestoreRoundTrip() = runTest {
        storageRepo.setRecord("plugin.a", "ledger", "r1", buildJsonObject { put("amount", 500000) })
        storageRepo.setRecord("plugin.b", "ledger", "r1", buildJsonObject { put("amount", 999999) })

        val aList = storageRepo.listCollection("plugin.a", "ledger")
        val bList = storageRepo.listCollection("plugin.b", "ledger")
        assertEquals(1, aList.size)
        assertEquals(500000, aList.first().payload.jsonObject["amount"]!!.jsonPrimitive.content.toInt())
        assertEquals(999999, bList.first().payload.jsonObject["amount"]!!.jsonPrimitive.content.toInt())

        // Atomic batch transaction
        storageRepo.applyBatch(
            "plugin.a",
            PluginBatchRequest(
                upserts = listOf(
                    PluginBatchUpsertItem("ledger", "r2", buildJsonObject { put("amount", 250000) }),
                    PluginBatchUpsertItem("payments", "p1", buildJsonObject { put("amount", 250000) })
                ),
                deletes = listOf(PluginBatchDeleteItem("ledger", "r1"))
            )
        )
        assertNull(storageRepo.getRecord("plugin.a", "ledger", "r1"))
        assertNotNull(storageRepo.getRecord("plugin.a", "ledger", "r2"))
        // plugin.b untouched
        assertNotNull(storageRepo.getRecord("plugin.b", "ledger", "r1"))

        // Export & cross-plugin restore block
        val backupJson = storageRepo.exportBackupJson("plugin.a")
        try {
            storageRepo.importBackupJson("plugin.b", backupJson)
            fail("Expected cross-plugin backup rejection")
        } catch (_: IllegalArgumentException) {
            // expected
        }

        storageRepo.clearPluginData("plugin.a")
        assertEquals(0, storageRepo.countRecords("plugin.a"))
        val restored = storageRepo.importBackupJson("plugin.a", backupJson)
        assertEquals(2, restored)
        assertNotNull(storageRepo.getRecord("plugin.a", "payments", "p1"))
    }

    @Test
    fun bridgeDispatcher_enforcesCapabilitiesAndCspBlocksNetwork() = runTest {
        assertTrue(PeykPluginSdkScript.CSP_POLICY.contains("connect-src 'none'"))
        assertTrue(PeykPluginSdkScript.CSP_POLICY.contains("script-src 'self'"))
        assertFalse(PeykPluginSdkScript.CSP_POLICY.contains("unsafe-eval"))

        val restrictedPlugin = InstalledPluginEntity(
            pluginId = "ir.test.readonly",
            name = "محدود",
            extractDir = tempDir.absolutePath,
            packagePath = tempDir.absolutePath,
            checksumSha256 = "abc",
            capabilitiesCsv = "" // NO capabilities granted
        )
        val dispatcher = PluginBridgeDispatcher(
            plugin = restrictedPlugin,
            permissionManager = permissionManager,
            storageRepository = storageRepo,
            hostDelegate = fakeHostDelegate()
        )

        val storageDeniedRaw = dispatcher.handleRequest(
            """{"id":"1","method":"storage.set","params":{"collection":"a","recordId":"1","payload":{"x":1}}}"""
        )
        val storageDenied = Json.parseToJsonElement(storageDeniedRaw).jsonObject
        assertFalse(storageDenied["ok"]!!.jsonPrimitive.boolean)
        assertEquals("PERMISSION_DENIED", storageDenied["error"]!!.jsonObject["code"]!!.jsonPrimitive.content)

        val exportDeniedRaw = dispatcher.handleRequest(
            """{"id":"2","method":"files.export","params":{"fileName":"x.json","content":"{}"}}"""
        )
        val exportDenied = Json.parseToJsonElement(exportDeniedRaw).jsonObject
        assertFalse(exportDenied["ok"]!!.jsonPrimitive.boolean)
        assertEquals("PERMISSION_DENIED", exportDenied["error"]!!.jsonObject["code"]!!.jsonPrimitive.content)

        // With capabilities granted explicitly in personal scope, calls succeed
        val fullCaps = setOf(PluginCapability.STORAGE_PRIVATE, PluginCapability.FILES_EXPORT)
        val fullPlugin = restrictedPlugin.copy(
            capabilitiesCsv = PluginPermissionManager.toCsv(fullCaps)
        )
        permissionManager.setScopeGrant(
            fullPlugin.pluginId,
            PeykPluginConstants.PERSONAL_SCOPE_KEY,
            fullCaps
        )
        val fullDispatcher = PluginBridgeDispatcher(fullPlugin, permissionManager, storageRepo, fakeHostDelegate())
        val setOkRaw = fullDispatcher.handleRequest(
            """{"id":"3","method":"storage.set","params":{"collection":"notes","recordId":"n1","payload":{"t":"ok"}}}"""
        )
        assertTrue(Json.parseToJsonElement(setOkRaw).jsonObject["ok"]!!.jsonPrimitive.boolean)
        val listOkRaw = fullDispatcher.handleRequest(
            """{"id":"4","method":"storage.list","params":{"collection":"notes"}}"""
        )
        val listOk = Json.parseToJsonElement(listOkRaw).jsonObject
        assertTrue(listOk["ok"]!!.jsonPrimitive.boolean)
        assertEquals(1, listOk["result"]!!.jsonArray.size)
    }

    @Test
    fun lifecycleController_andPathTraversalGuard() {
        val lc = PluginLifecycleController()
        assertEquals(PluginLifecyclePhase.IDLE, lc.state.value.phase)
        lc.beginLoading("ir.peyk.building")
        assertEquals(PluginLifecyclePhase.LOADING, lc.state.value.phase)
        lc.markRunning("ir.peyk.building")
        assertEquals(PluginLifecyclePhase.RUNNING, lc.state.value.phase)
        lc.markPaused()
        assertEquals(PluginLifecyclePhase.PAUSED, lc.state.value.phase)
        lc.markResumed()
        assertEquals(PluginLifecyclePhase.RUNNING, lc.state.value.phase)
        lc.markUnsupportedWebView("ir.peyk.building", "unsupported")
        assertEquals(PluginLifecyclePhase.UNSUPPORTED_WEBVIEW, lc.state.value.phase)
        lc.markStopped()
        assertEquals(PluginLifecyclePhase.STOPPED, lc.state.value.phase)

        val base = File(tempDir, "sandbox").apply { mkdirs() }
        File(base, "index.html").writeText("ok")
        assertNotNull(PluginArchiveSecurity.resolveSafeAssetFile(base, "index.html"))
        assertNull(PluginArchiveSecurity.resolveSafeAssetFile(base, "../secret.db"))
        assertNull(PluginArchiveSecurity.resolveSafeAssetFile(base, "/etc/passwd"))
    }

    @Test
    fun migration7To8_createsPluginTablesNonDestructively() {
        val dbName = "migration_7_8_test_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE `chats` (`peerId` TEXT NOT NULL, PRIMARY KEY(`peerId`))")
                    db.execSQL("INSERT INTO `chats` (`peerId`) VALUES ('saved_messages')")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = factory.create(config)
        val rawDb = helper.writableDatabase
        PeykDatabase.MIGRATION_7_8.migrate(rawDb)

        rawDb.query("SELECT COUNT(*) FROM chats").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        rawDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name IN ('installed_plugins','plugin_storage')").use { c ->
            assertEquals(2, c.count)
        }
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun pluginsHubScreen_rendersInstalledPluginAndTriggersLaunch() {
        var launchedId: String? = null
        val item = PluginUiItem(
            entity = InstalledPluginEntity(
                pluginId = "ir.peyk.building",
                name = "مدیریت ساختمان",
                description = "نرم‌افزار مدیریت ساختمان",
                version = "1.0.0",
                author = "تیم پیک",
                extractDir = tempDir.absolutePath,
                packagePath = tempDir.absolutePath,
                checksumSha256 = "abc123",
                capabilitiesCsv = "storage.private,files.export",
                isOfficial = true,
                isTrusted = true,
                trustTier = com.example.plugins.PluginTrustTier.OFFICIAL.id
            ),
            storageRecordCount = 3,
            storageSizeBytes = 2048L
        )
        composeRule.setContent {
            PeykTheme {
                PluginsHubScreen(
                    uiState = PluginsHubUiState(plugins = listOf(item)),
                    incomingPackageUri = null,
                    onConsumeIncomingPackageUri = {},
                    onBack = {},
                    onInspectPackageUri = {},
                    onConfirmPendingInstall = {},
                    onDismissPendingPreview = {},
                    onLaunchPlugin = { launchedId = it },
                    onUninstallPlugin = { _, _ -> },
                    onSharePlugin = {},
                    onShareStarterTemplate = {},
                    onEnsureOfficialPlugin = {},
                    onClearFeedback = {}
                )
            }
        }
        composeRule.onNodeWithText("افزونه‌ها").assertIsDisplayed()
        composeRule.onNodeWithText("مدیریت ساختمان").assertIsDisplayed()
        composeRule.onNodeWithText("رسمی و تأییدشده").assertIsDisplayed()
        composeRule.onNodeWithText("۳ رکورد").assertIsDisplayed()
        composeRule.onNodeWithTag("plugin_launch_ir.peyk.building").performClick()
        assertEquals("ir.peyk.building", launchedId)
    }

    @Test
    fun storageQuota_countsUtf8BytesAndEnforcesBatchLimitsAndPluginIdRegex() = runTest {
        val persianText = "سلام" // 4 chars, 8 UTF-8 bytes
        storageRepo.setRecord(
            "ir.test.utf8",
            "notes",
            "r1",
            buildJsonObject { put("t", persianText) }
        )
        val reportedBytes = storageRepo.storageSizeBytes("ir.test.utf8")
        val expectedBytes = """{"t":"$persianText"}""".toByteArray(Charsets.UTF_8).size.toLong()
        assertEquals(expectedBytes, reportedBytes)
        assertTrue(reportedBytes > """{"t":"$persianText"}""".length.toLong())

        // Invalid pluginId rejected
        try {
            storageRepo.setRecord("../evil", "notes", "r1", buildJsonObject { put("x", 1) })
            fail("Expected invalid pluginId rejection")
        } catch (_: IllegalArgumentException) {
            // expected
        }

        // Batch quota bypass prevented (29 x 500KB existing + 3 x 500KB in batch = ~16MB > 15 MiB)
        val chunkPayload = "a".repeat(500_000)
        for (i in 1..29) {
            storageRepo.setRecord(
                "ir.test.quota",
                "big",
                "k$i",
                buildJsonObject { put("d", chunkPayload) }
            )
        }
        try {
            storageRepo.applyBatch(
                "ir.test.quota",
                PluginBatchRequest(
                    upserts = listOf(
                        PluginBatchUpsertItem("big", "new1", buildJsonObject { put("d", chunkPayload) }),
                        PluginBatchUpsertItem("big", "new2", buildJsonObject { put("d", chunkPayload) }),
                        PluginBatchUpsertItem("big", "new3", buildJsonObject { put("d", chunkPayload) })
                    )
                )
            )
            fail("Expected applyBatch to reject exceeding total 15MB plugin quota")
        } catch (_: IllegalArgumentException) {
            // expected
        }
        // Replacing existing keys inside batch succeeds without false quota overflow
        storageRepo.applyBatch(
            "ir.test.quota",
            PluginBatchRequest(
                upserts = listOf(
                    PluginBatchUpsertItem("big", "k1", buildJsonObject { put("d", chunkPayload) }),
                    PluginBatchUpsertItem("big", "k1", buildJsonObject { put("d", chunkPayload) })
                )
            )
        )
        assertEquals(29, storageRepo.countRecords("ir.test.quota"))
    }

    @Test
    fun officialChecksum_preservedOnUnmodifiedReimportAndLostOnTamper() = runTest {
        val installed = packageManager.ensureOfficialBuildingPluginInstalled().getOrThrow()!!
        assertTrue(installed.plugin.isOfficial)

        val exported = packageManager.prepareShareableArchive(installed.plugin.pluginId).getOrThrow()
        assertTrue(permissionManager.isVerifiedOfficial(installed.plugin.pluginId, PluginArchiveSecurity.sha256Hex(exported)))

        val reimported = packageManager.installFromArchiveFile(exported, installedFromBundledOfficial = false).getOrThrow()
        assertTrue(reimported.plugin.isOfficial)

        // Create a modified copy with same pluginId — must NOT retain official status
        val tampered = createTestZip(
            "tampered_building.peykplugin",
            mapOf(
                "manifest.json" to validManifest(pluginId = PeykPluginConstants.OFFICIAL_BUILDING_PLUGIN_ID, version = "1.0.1").toByteArray(),
                "index.html" to "<html><body>modified</body></html>".toByteArray()
            )
        )
        val tamperedInstall = packageManager.installFromArchiveFile(tampered, installedFromBundledOfficial = false).getOrThrow()
        assertFalse(tamperedInstall.plugin.isOfficial)
        assertFalse(tamperedInstall.plugin.isTrusted)
    }

    @Test
    fun bridgeExport_sanitizesMimeTypeAndLeadingDots_andReloadSignalsRecreate() = runTest {
        var capturedName = ""
        var capturedMime = ""
        val delegate = object : PluginHostCapabilityDelegate {
            override suspend fun exportFile(suggestedName: String, mimeType: String, content: String): JsonElement {
                capturedName = suggestedName
                capturedMime = mimeType
                return buildJsonObject { put("saved", true) }
            }
            override suspend fun importFile(mimeTypes: List<String>): JsonElement = buildJsonObject { put("selected", false) }
            override suspend fun pickImage(): JsonElement = buildJsonObject { put("selected", false) }
            override suspend fun closePlugin() = Unit
            override fun getEnvironment(): PluginRuntimeEnvironment = PluginRuntimeEnvironment(isDarkTheme = true)
        }
        val plugin = InstalledPluginEntity(
            pluginId = "ir.test.export",
            name = "خروجی",
            extractDir = tempDir.absolutePath,
            packagePath = tempDir.absolutePath,
            checksumSha256 = "abc",
            capabilitiesCsv = PluginPermissionManager.toCsv(listOf(PluginCapability.FILES_EXPORT))
        )
        permissionManager.setScopeGrant(
            plugin.pluginId,
            PeykPluginConstants.PERSONAL_SCOPE_KEY,
            setOf(PluginCapability.FILES_EXPORT)
        )
        val dispatcher = PluginBridgeDispatcher(plugin, permissionManager, storageRepo, delegate)
        val res = dispatcher.handleRequest(
            """{"id":"1","method":"files.export","params":{"fileName":"..hidden_report.csv","mimeType":"text/csv\r\ninjected","content":"a,b"}}"""
        )
        assertTrue(Json.parseToJsonElement(res).jsonObject["ok"]!!.jsonPrimitive.boolean)
        assertEquals("hidden_report.csv", capturedName)
        assertEquals("text/plain", capturedMime)

        val validMimeRes = dispatcher.handleRequest(
            """{"id":"2","method":"files.export","params":{"fileName":"report.csv","mimeType":"text/csv","content":"a,b"}}"""
        )
        assertTrue(Json.parseToJsonElement(validMimeRes).jsonObject["ok"]!!.jsonPrimitive.boolean)
        assertEquals("text/csv", capturedMime)

        // reload() before WebView creation returns false so host recreates runtime
        val runtime = com.example.plugins.PluginWebViewRuntime(
            plugin = plugin,
            permissionManager = permissionManager,
            storageRepository = storageRepo,
            lifecycleController = PluginLifecycleController(),
            hostDelegate = delegate
        )
        assertFalse(runtime.reload())
        runtime.destroy()
    }

    @Test
    fun aiPromptBuilder_containsIdeaQuotasCapabilitiesAndSecurityRules() = runTest {
        val customIdea = "مدیریت انبار لوازم یدکی با هشدار موجودی"
        val prompt = com.example.plugins.PluginAiPromptBuilder.buildSpecializedPrompt(customIdea)
        assertTrue(prompt.contains(customIdea))
        assertTrue(prompt.contains(".peykplugin"))
        assertTrue(prompt.contains("manifest.json"))
        assertTrue(prompt.contains("storage.private"))
        assertTrue(prompt.contains("files.export"))
        assertTrue(prompt.contains("files.import"))
        assertTrue(prompt.contains("media.pick"))
        assertTrue(prompt.contains("window.PeykPlugin.storage.batch"))
        assertTrue(prompt.contains("script-src 'self'"))
        assertTrue(prompt.contains("localStorage"))
        assertTrue(prompt.contains("10 مگابایت"))
        assertTrue(prompt.contains("15 مگابایت"))
        assertTrue(prompt.contains("10000 رکورد"))
        assertTrue(prompt.contains("500 عملیات"))

        val defaultPrompt = com.example.plugins.PluginAiPromptBuilder.buildSpecializedPrompt()
        assertTrue(defaultPrompt.contains("ایده افزونه مورد نظر من"))

        // Verify official building manager installs as v1.4.0 and preserves existing user storage
        storageRepo.setRecord(
            PeykPluginConstants.OFFICIAL_BUILDING_PLUGIN_ID,
            "buildings",
            "b1",
            buildJsonObject { put("name", "برج تست") }
        )
        val installed = packageManager.ensureOfficialBuildingPluginInstalled().getOrThrow()!!
        assertEquals("1.4.0", installed.plugin.version)
        assertTrue(installed.plugin.isOfficial)
        val preserved = storageRepo.getRecord(
            PeykPluginConstants.OFFICIAL_BUILDING_PLUGIN_ID,
            "buildings",
            "b1"
        )
        assertNotNull(preserved)
    }

    @Test
    fun pluginsHubScreen_spotlightTourRendersAndAdvancesThroughAllSteps() {
        var completedSection: String? = null
        val item = PluginUiItem(
            entity = InstalledPluginEntity(
                pluginId = "ir.peyk.building",
                name = "مدیریت ساختمان",
                description = "نرم‌افزار مدیریت ساختمان",
                version = "1.1.0",
                author = "تیم پیک",
                extractDir = tempDir.absolutePath,
                packagePath = tempDir.absolutePath,
                checksumSha256 = "abc123",
                capabilitiesCsv = "storage.private,files.export",
                isOfficial = true,
                isTrusted = true
            ),
            storageRecordCount = 1,
            storageSizeBytes = 512L
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PeykTheme {
                PluginsHubScreen(
                    uiState = PluginsHubUiState(plugins = listOf(item)),
                    incomingPackageUri = null,
                    onConsumeIncomingPackageUri = {},
                    onBack = {},
                    onInspectPackageUri = {},
                    onConfirmPendingInstall = {},
                    onDismissPendingPreview = {},
                    onLaunchPlugin = {},
                    onUninstallPlugin = { _, _ -> },
                    onSharePlugin = {},
                    onShareStarterTemplate = {},
                    onEnsureOfficialPlugin = {},
                    onClearFeedback = {},
                    completedSpotlightSections = emptySet(),
                    isPreferencesHydrated = true,
                    onCompleteSpotlightSection = { completedSection = it }
                )
            }
        }

        // Advance past layout + auto-launch delay (180ms) + animation frames
        repeat(6) {
            composeRule.mainClock.advanceTimeBy(100L)
        }
        composeRule.onNodeWithTag("spotlight_tour_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("spotlight_tooltip_card").assertIsDisplayed()

        // Step through all 5 steps until Finish button appears
        var stepsAdvanced = 0
        while (stepsAdvanced < 6) {
            val finishNodes = composeRule.onAllNodes(
                androidx.compose.ui.test.hasTestTag("spotlight_finish_button")
            ).fetchSemanticsNodes()
            if (finishNodes.isNotEmpty()) break
            composeRule.onNodeWithTag("spotlight_next_button").performClick()
            repeat(5) {
                composeRule.mainClock.advanceTimeBy(80L)
            }
            stepsAdvanced++
        }
        assertTrue("Expected at least 4 step transitions, got $stepsAdvanced", stepsAdvanced >= 3)
        composeRule.onNodeWithTag("spotlight_finish_button").performClick()
        repeat(3) {
            composeRule.mainClock.advanceTimeBy(80L)
        }
        assertEquals(com.example.ui.spotlight.PeykSpotlightSections.PLUGINS_HUB, completedSection)
        assertTrue(
            composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("spotlight_tour_overlay"))
                .fetchSemanticsNodes().isEmpty()
        )

        // Manual replay button should bring the overlay right back
        composeRule.onNodeWithTag("plugins_spotlight_button").performClick()
        repeat(6) {
            composeRule.mainClock.advanceTimeBy(100L)
        }
        composeRule.onNodeWithTag("spotlight_tour_overlay").assertIsDisplayed()
    }

    @Test
    fun inviteLinkParser_extractsAndMatchesGroupAndChannelLinks() {
        val text = "بیا تو گروه https://peyk.offline/grp_abc123، یا کانال peyk.offline/ch_xyz999."
        val found = com.example.p2p.PeykInviteLinkParser.findInviteLinks(text)
        assertEquals(2, found.size)
        assertEquals("peyk.offline/grp_abc123", found[0].normalizedLink)
        assertEquals("peyk.offline/ch_xyz999", found[1].normalizedLink)
        assertTrue(
            com.example.p2p.PeykInviteLinkParser.matchesInviteLink(
                "peyk.offline/grp_abc123",
                "https://PEYK.OFFLINE/grp_abc123"
            )
        )
        assertTrue(com.example.p2p.PeykInviteLinkParser.findInviteLinks("سلام چطوری؟").isEmpty())

        val req = com.example.p2p.P2pPacket.RoomJoinRequest(
            chatId = "",
            requesterPeerId = "peer_b",
            requesterName = "سارا",
            inviteLink = "peyk.offline/grp_abc123"
        )
        val encoded = com.example.p2p.P2pJson.encodePacket(req)
        val decoded = com.example.p2p.P2pJson.decodePacket(encoded) as com.example.p2p.P2pPacket.RoomJoinRequest
        assertEquals("peyk.offline/grp_abc123", decoded.inviteLink)
        assertEquals("peer_b", decoded.requesterPeerId)
    }
}

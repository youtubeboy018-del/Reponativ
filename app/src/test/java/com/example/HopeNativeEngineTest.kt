package com.example

import com.example.engine.AdminNotificationApi
import com.example.engine.AppSeason
import com.example.engine.BinaryManifestCompiler
import com.example.engine.DeviceQuotaGuard
import com.example.engine.HtmlToNativeParser
import com.example.engine.NativeCodeGenerator
import com.example.engine.NativeUiNode
import com.example.engine.PackageBuilderEngine
import com.example.engine.PhpRuntimePreprocessor
import com.example.engine.PremiumPlanManager
import com.example.engine.SeasonalIconManager
import com.example.engine.SubscriptionState
import com.example.engine.TemplateCatalog
import com.example.model.AppProject
import com.example.model.AutoSenderRoomSchedule
import com.example.model.CustomAssetItem
import com.example.model.CustomNotificationConfig
import com.example.model.CustomNotificationMessage
import com.example.model.NotificationScheduleMode
import com.example.model.PermissionCatalog
import com.example.model.ScreenOrientationMode
import com.example.model.SecurityCatalog
import com.example.model.SourceLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipFile

class HopeNativeEngineTest {

    @Test
    fun parserExtractsTitleCardsButtonsAndInputs() {
        val parsed = HtmlToNativeParser.parse(TemplateCatalog.starterHtmlDefault, "Fallback")
        assertEquals("My Native App", parsed.title)
        assertTrue(parsed.nodes.any { it is NativeUiNode.HeroBanner })
        assertTrue(parsed.cardCount >= 2)
        assertTrue(parsed.buttonCount >= 2)
        assertTrue(parsed.inputCount >= 2)
        assertTrue(parsed.navCount == 3)
    }

    @Test
    fun phpPreprocessorEvaluatesVariablesForeachAndShortEcho() {
        val phpTemplate = TemplateCatalog.templates.first { it.id == "php_dynamic_store" }
        val evaluated = PhpRuntimePreprocessor.evaluate(phpTemplate.htmlContent, phpTemplate.defaultAppName)
        assertFalse(evaluated.contains("<?php"))
        assertTrue(evaluated.contains("PHP Native Bazar"))
        assertTrue(evaluated.contains("Wireless Earbuds"))

        val parsed = HtmlToNativeParser.parse(phpTemplate.htmlContent, phpTemplate.defaultAppName)
        assertEquals("PHP Native Bazar", parsed.title)
    }

    @Test
    fun codeGeneratorIncludesPermissionsAndSecurityShields() {
        val project = AppProject(
            id = 1L,
            appName = "ShopNative",
            packageName = "com.test.shopnative",
            sourceLanguage = SourceLanguage.PHP_HYBRID,
            htmlContent = TemplateCatalog.starterHtmlDefault,
            enabledPermissions = setOf("INTERNET", "CAMERA", "POST_NOTIFICATIONS", "ACCESS_COARSE_LOCATION"),
            securityOptions = SecurityCatalog.allIds()
        )
        val manifest = NativeCodeGenerator.generateManifestXml(project)
        assertTrue(manifest.contains("android.permission.CAMERA"))
        assertTrue(manifest.contains("""android:allowBackup="false""""))
        assertTrue(manifest.contains("""android:usesCleartextTraffic="false""""))

        val shieldKt = NativeCodeGenerator.generateSecurityShieldKt(project)
        assertTrue(shieldKt.contains("WindowManager.LayoutParams.FLAG_SECURE"))
        assertTrue(shieldKt.contains("Debug.isDebuggerConnected()"))

        val proguard = NativeCodeGenerator.generateProguardRules(project)
        assertTrue(proguard.contains("-repackageclasses"))

        val parsed = HtmlToNativeParser.parse(project.htmlContent, project.appName)
        val mainKt = NativeCodeGenerator.generateMainActivityKt(project, parsed)
        assertTrue(mainKt.contains("SecurityShield.verifyEnvironment"))
        assertTrue(mainKt.contains("RequestMultiplePermissions"))
    }

    @Test
    fun packageBuilderCreatesInstallableSignedApkWithDexBinaryManifestAndCustomAssets() {
        val dexFile = File("src/main/assets/runtime_classes.dex").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_classes.dex")
        val arscFile = File("src/main/assets/runtime_resources.arsc").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_resources.arsc")
        val iconFile = File("src/main/assets/runtime_ic_launcher.png").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_ic_launcher.png")

        val outDir = File("/tmp/faysal_verify_apk").apply { mkdirs() }
        val customCss = File(outDir, "custom_style.css").apply {
            writeText("body { background: #121212; }")
        }
        val project = AppProject(
            id = 99L,
            appName = "Demo Native App",
            packageName = "com.faysalnative.demoapp",
            versionName = "1.2.0",
            versionCode = 2,
            orientationMode = ScreenOrientationMode.SENSOR,
            fullscreenMode = true,
            htmlContent = TemplateCatalog.starterHtmlDefault,
            enabledPermissions = setOf("INTERNET", "CAMERA", "POST_NOTIFICATIONS", "VIBRATE"),
            securityOptions = SecurityCatalog.defaultEnabledIds(),
            customAssets = listOf(
                CustomAssetItem(
                    id = "css1",
                    fileName = "css/style.css",
                    storedPath = customCss.absolutePath,
                    mimeType = "text/css",
                    sizeBytes = customCss.length()
                )
            ),
            notificationConfig = CustomNotificationConfig(
                enabled = true,
                senderName = "Faysal Alerts",
                scheduleMode = NotificationScheduleMode.RANDOM,
                randomMinMinutes = 30,
                randomMaxMinutes = 120,
                messages = listOf(
                    CustomNotificationMessage(id = "m1", title = "Special Deal", body = "Check new offers inside!"),
                    CustomNotificationMessage(id = "m2", title = "Daily Tip", body = "Open the app now!")
                )
            )
        )

        val result = PackageBuilderEngine.buildAllArtifactsFromTemplates(
            exportBaseDir = outDir,
            project = project,
            runtimeDex = dexFile.readBytes(),
            runtimeArsc = arscFile.readBytes(),
            defaultIconPng = iconFile.readBytes(),
            onLog = {}
        )

        assertTrue(result.apkFile.exists())
        assertTrue(result.apkFile.length() > 12_000L)
        ZipFile(result.apkFile).use { zip ->
            assertTrue(zip.getEntry("AndroidManifest.xml") != null)
            assertTrue(zip.getEntry("classes.dex") != null)
            assertTrue(zip.getEntry("resources.arsc") != null)
            assertTrue(zip.getEntry("META-INF/CERT.RSA") != null)
            assertTrue(zip.getEntry("assets/notif_logo.png") != null)
            assertTrue(zip.getEntry("assets/enc/css/style.css") != null)
            val cfgEntry = zip.getEntry("assets/app_config.json")
            assertTrue(cfgEntry != null)
            val cfgText = zip.getInputStream(cfgEntry).bufferedReader().use { it.readText() }
            assertTrue(cfgText.contains("\"fullscreenMode\": true"))
            assertTrue(cfgText.contains("\"notifEnabled\": true"))
            assertTrue(cfgText.contains("\"notifScheduleMode\": \"RANDOM\""))
            assertTrue(cfgText.contains("Faysal Alerts"))
            assertTrue(cfgText.contains("Special Deal"))

            // Verify FS2 encrypted envelope app_sec.dat & encrypted payload
            val secEntry = zip.getEntry("assets/app_sec.dat")
            assertTrue(secEntry != null)
            val secBytes = zip.getInputStream(secEntry).readBytes()
            assertEquals('F'.code.toByte(), secBytes[0])
            assertEquals('S'.code.toByte(), secBytes[1])
            assertEquals('2'.code.toByte(), secBytes[2])

            val xorKey = (project.packageName.hashCode() and 0x7F).coerceAtLeast(19)
            val secPlain = PackageBuilderEngine.fs2DecryptBytes(
                secBytes,
                "${project.packageName}|FaysalSecV2|$xorKey"
            )
            assertTrue(secPlain != null)
            val secJson = secPlain!!.toString(Charsets.UTF_8)
            assertTrue(secJson.contains("com.faysalnative.demoapp"))
            assertTrue(secJson.contains("\"certSha256\": \""))

            // Ensure repackaged package name CANNOT decrypt app_sec.dat
            val wrongPkgPlain = PackageBuilderEngine.fs2DecryptBytes(
                secBytes,
                "com.hacker.clone|FaysalSecV2|$xorKey"
            )
            assertTrue(wrongPkgPlain == null)

            // Ensure HTML payload is NOT stored as readable plaintext
            val payloadEntry = zip.getEntry("assets/app_payload.enc")
            assertTrue(payloadEntry != null)
            val encPayloadBytes = zip.getInputStream(payloadEntry).readBytes()
            assertFalse(encPayloadBytes.toString(Charsets.UTF_8).contains("Welcome to Faysal Native"))
        }

        val genManifest = NativeCodeGenerator.generateManifestXml(project)
        assertTrue(genManifest.contains("NativeNotificationReceiver"))
        assertTrue(genManifest.contains("RECEIVE_BOOT_COMPLETED"))
    }

    @Test
    fun webviewUrlPresetConfiguresLiveUrlAndNetworkManifest() {
        val project = AppProject(
            id = 55L,
            appName = "Tourney Web",
            packageName = "com.faysalnative.tourney",
            sourceLanguage = SourceLanguage.WEBVIEW_URL,
            phpEndpointUrl = "http://tournament.example.com",
            htmlContent = TemplateCatalog.webviewFallbackHtml("Tourney Web", "http://tournament.example.com"),
            securityOptions = SecurityCatalog.defaultEnabledIds()
        )
        val manifest = NativeCodeGenerator.generateManifestXml(project)
        assertTrue(manifest.contains("android.permission.INTERNET"))
        assertTrue(manifest.contains("""android:usesCleartextTraffic="true""""))
        val parsed = HtmlToNativeParser.parse(project.htmlContent, project.appName)
        val mainKt = NativeCodeGenerator.generateMainActivityKt(project, parsed)
        assertTrue(mainKt.contains("""loadUrl("http://tournament.example.com")"""))
    }

    @Test
    fun permissionCatalogHasComprehensivePermissions() {
        assertTrue(PermissionCatalog.allPermissions.size >= 30)
        assertTrue(PermissionCatalog.essentialIds().contains("INTERNET"))
        assertTrue(PermissionCatalog.allIds().contains("CAMERA"))
        assertTrue(PermissionCatalog.allIds().contains("BODY_SENSORS"))
        assertTrue(PermissionCatalog.allIds().contains("FOREGROUND_SERVICE"))
    }

    @Test
    fun packageSanitizationAndPersistentSigningRemainValidAcrossBuilds() {
        assertEquals(
            "com.faysalnative.app24live",
            com.example.engine.BinaryManifestCompiler.sanitizePackageName("", "24Live")
        )
        assertEquals(
            "com.test.a7star",
            com.example.engine.BinaryManifestCompiler.sanitizePackageName("com.test.7star", "7Star")
        )

        val keyDir = File("/tmp/faysal_verify_apk/test_keys").apply {
            deleteRecursively()
            mkdirs()
        }
        val id1 = com.example.engine.ApkSignerEngine.loadOrCreatePersistentIdentity(keyDir)
        val id2 = com.example.engine.ApkSignerEngine.loadOrCreatePersistentIdentity(keyDir)
        assertTrue(id1.certDer.contentEquals(id2.certDer))

        val arscFile = File("src/main/assets/runtime_resources.arsc").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_resources.arsc")
        val patched = PackageBuilderEngine.patchResourcesPackageName(arscFile.readBytes(), "com.faysalnative.demoapp")
        val utf16 = "com.faysalnative.demoapp".toByteArray(Charsets.UTF_16LE)
        assertTrue(patched.toList().windowed(utf16.size).any { it.toByteArray().contentEquals(utf16) })
    }

    @Test
    fun rebuildDeletesOldArtifactsAndUpdatesPermissionsVersionAndCode() {
        val dexFile = File("src/main/assets/runtime_classes.dex").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_classes.dex")
        val arscFile = File("src/main/assets/runtime_resources.arsc").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_resources.arsc")
        val iconFile = File("src/main/assets/runtime_ic_launcher.png").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_ic_launcher.png")

        val exportDir = File("/tmp/faysal_rebuild_test").apply {
            deleteRecursively()
            mkdirs()
        }

        val v1Project = AppProject(
            id = 77L,
            appName = "Tourney App",
            packageName = "com.faysalnative.tourneyapp",
            versionName = "1.0.0",
            versionCode = 1,
            htmlContent = "<html><body><h1>Version One</h1></body></html>",
            enabledPermissions = PermissionCatalog.essentialIds(),
            securityOptions = SecurityCatalog.defaultEnabledIds()
        )
        val v1Result = PackageBuilderEngine.buildAllArtifactsFromTemplates(
            exportBaseDir = exportDir,
            project = v1Project,
            runtimeDex = dexFile.readBytes(),
            runtimeArsc = arscFile.readBytes(),
            defaultIconPng = iconFile.readBytes(),
            onLog = {}
        )
        assertTrue(v1Result.apkFile.exists())
        assertTrue(v1Result.aabFile.exists())

        val v2Project = v1Project.copy(
            versionName = "2.0.0",
            versionCode = 2,
            htmlContent = "<html><body><h1>Version Two Updated</h1></body></html>",
            enabledPermissions = PermissionCatalog.allIds(),
            notificationConfig = CustomNotificationConfig(
                enabled = true,
                senderName = "Tourney Alerts",
                messages = listOf(CustomNotificationMessage(id = "n1", title = "Match Live", body = "Join now!"))
            )
        )
        val v2Result = PackageBuilderEngine.buildAllArtifactsFromTemplates(
            exportBaseDir = exportDir,
            project = v2Project,
            runtimeDex = dexFile.readBytes(),
            runtimeArsc = arscFile.readBytes(),
            defaultIconPng = iconFile.readBytes(),
            onLog = {}
        )

        // Old v1 artifacts must be deleted; only latest v2 artifacts exist
        assertFalse(v1Result.apkFile.exists())
        assertFalse(v1Result.aabFile.exists())
        assertTrue(v2Result.apkFile.exists())
        assertTrue(v2Result.aabFile.exists())
        assertTrue(v2Result.apkFile.name.contains("v2.0.0"))
        val remainingApks = exportDir.listFiles { f -> f.extension == "apk" }.orEmpty()
        assertEquals(1, remainingApks.size)

        ZipFile(v2Result.apkFile).use { zip ->
            val cfgText = zip.getInputStream(zip.getEntry("assets/app_config.json")).bufferedReader().use { it.readText() }
            assertTrue(cfgText.contains("\"notifEnabled\": true"))
            assertTrue(cfgText.contains("Match Live"))

            val xorKey = (v2Project.packageName.hashCode() and 0x7F).coerceAtLeast(19)
            val secBytes = zip.getInputStream(zip.getEntry("assets/app_sec.dat")).readBytes()
            val secPlain = PackageBuilderEngine.fs2DecryptBytes(
                secBytes,
                "${v2Project.packageName}|FaysalSecV2|$xorKey"
            )!!.toString(Charsets.UTF_8)
            val appSecret = Regex(""""appSecret"\s*:\s*"([^"]+)"""").find(secPlain)!!.groupValues[1]
            val encPayload = zip.getInputStream(zip.getEntry("assets/app_payload.enc")).readBytes()
            val plainPayload = PackageBuilderEngine.fs2DecryptBytes(
                encPayload,
                "${v2Project.packageName}|FaysalAssetV2|$appSecret|$xorKey"
            )!!.toString(Charsets.UTF_8)
            assertTrue(plainPayload.contains("Version Two Updated"))
            assertFalse(plainPayload.contains("Version One"))
        }
        val manifestV2 = NativeCodeGenerator.generateManifestXml(v2Project)
        assertTrue(manifestV2.contains("android.permission.CAMERA"))
        assertTrue(manifestV2.contains("android.permission.POST_NOTIFICATIONS"))
    }

    @Test
    fun notificationSpecSupportsAndroid10Plus() {
        val notifSpec = PermissionCatalog.findById("POST_NOTIFICATIONS")!!
        assertTrue(notifSpec.titleEn.contains("Android 10+"))
        assertTrue(notifSpec.titleBn.contains("Android 10+"))
        assertFalse(notifSpec.titleEn.contains("Android 13+"))

        val project = AppProject(
            id = 88L,
            appName = "CompatApp",
            packageName = "com.faysalnative.compatapp",
            htmlContent = TemplateCatalog.starterHtmlDefault,
            enabledPermissions = setOf("INTERNET", "POST_NOTIFICATIONS")
        )
        val mainKt = NativeCodeGenerator.generateMainActivityKt(project, HtmlToNativeParser.parse(project.htmlContent, project.appName))
        assertTrue(mainKt.contains("SDK_INT >= 33"))
    }

    @Test
    fun adminNotificationPacketCryptoAndEndpointSecurity() {
        val ensured = AdminNotificationApi.ensureCredentials(CustomNotificationConfig(adminPushEnabled = true))
        assertTrue(ensured.adminChannelId.startsWith("fsn_"))
        assertTrue(ensured.adminApiSecret.startsWith("fsk_"))

        val now = 1_750_000_000_000L
        val packet = AdminNotificationApi.encryptAndSignPacket(
            apiSecret = ensured.adminApiSecret,
            sender = "Tournament HQ",
            title = "Final Match Live!",
            body = "Join Room #402 immediately.",
            timestampMs = now
        )
        assertTrue(packet.startsWith("FSN1."))

        val decrypted = AdminNotificationApi.verifyAndDecryptPacket(
            rawPacket = packet,
            apiSecret = ensured.adminApiSecret,
            nowMs = now + 5_000L
        )
        assertNotNull(decrypted)
        assertEquals("Tournament HQ", decrypted!!.sender)
        assertEquals("Final Match Live!", decrypted.title)
        assertEquals("Join Room #402 immediately.", decrypted.body)

        // Wrong secret fails HMAC
        assertNull(
            AdminNotificationApi.verifyAndDecryptPacket(
                rawPacket = packet,
                apiSecret = "fsk_wrongsecretkey0000000000",
                nowMs = now + 5_000L
            )
        )

        // Tampered packet fails HMAC
        val tampered = packet.dropLast(2) + if (packet.endsWith("00")) "ff" else "00"
        assertNull(
            AdminNotificationApi.verifyAndDecryptPacket(
                rawPacket = tampered,
                apiSecret = ensured.adminApiSecret,
                nowMs = now + 5_000L
            )
        )

        // Expired packet (> 24h) fails anti-replay check
        assertNull(
            AdminNotificationApi.verifyAndDecryptPacket(
                rawPacket = packet,
                apiSecret = ensured.adminApiSecret,
                nowMs = now + 25L * 60L * 60L * 1000L
            )
        )

        // Custom HTTPS endpoint validation blocks HTTP & SSRF targets
        assertTrue(AdminNotificationApi.validateCustomEndpoint("https://push.myhost.example/notify").isSuccess)
        assertTrue(AdminNotificationApi.validateCustomEndpoint("http://push.myhost.example/notify").isFailure)
        assertTrue(AdminNotificationApi.validateCustomEndpoint("https://localhost/notify").isFailure)
        assertTrue(AdminNotificationApi.validateCustomEndpoint("https://127.0.0.1/notify").isFailure)
        assertTrue(AdminNotificationApi.validateCustomEndpoint("https://192.168.0.10/notify").isFailure)
        assertTrue(AdminNotificationApi.validateCustomEndpoint("https://user:pass@push.myhost.example/notify").isFailure)

        val project = AppProject(
            id = 101L,
            appName = "Tourney Pro",
            packageName = "com.faysalnative.tourneypro",
            htmlContent = TemplateCatalog.starterHtmlDefault,
            notificationConfig = ensured
        )
        val adminHtml = AdminNotificationApi.generateAdminPanelHtml(project, ensured, isBn = true)
        val userHtml = AdminNotificationApi.generateUserPanelHtmlSnippet(project, ensured, isBn = true)
        assertTrue(adminHtml.contains("fsnEncryptAndSign"))
        assertTrue(adminHtml.contains("statusEl.textContent"))
        assertTrue(userHtml.contains("fsnVerifyAndDecrypt"))
        assertTrue(userHtml.contains("HopeNative.notifyWithId"))
    }

    @Test
    fun adminNotificationApkPackagingKeepsSecretsEncryptedInSecDat() {
        val dexFile = File("src/main/assets/runtime_classes.dex").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_classes.dex")
        val arscFile = File("src/main/assets/runtime_resources.arsc").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_resources.arsc")
        val iconFile = File("src/main/assets/runtime_ic_launcher.png").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_ic_launcher.png")

        val exportDir = File("/tmp/faysal_admin_push_apk_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val adminCfg = AdminNotificationApi.ensureCredentials(
            CustomNotificationConfig(
                adminPushEnabled = true,
                senderName = "Tourney Admin"
            )
        )
        val project = AppProject(
            id = 123L,
            appName = "AdminPush Demo",
            packageName = "com.faysalnative.adminpushdemo",
            htmlContent = TemplateCatalog.starterHtmlDefault,
            enabledPermissions = emptySet(),
            securityOptions = SecurityCatalog.defaultEnabledIds(),
            notificationConfig = adminCfg
        )

        val result = PackageBuilderEngine.buildAllArtifactsFromTemplates(
            exportBaseDir = exportDir,
            project = project,
            runtimeDex = dexFile.readBytes(),
            runtimeArsc = arscFile.readBytes(),
            defaultIconPng = iconFile.readBytes(),
            onLog = {}
        )

        assertTrue(result.apkFile.exists())
        ZipFile(result.apkFile).use { zip ->
            val cfgText = zip.getInputStream(zip.getEntry("assets/app_config.json")).bufferedReader().use { it.readText() }
            assertTrue(cfgText.contains("\"adminPushEnabled\": true"))
            assertFalse(cfgText.contains("adminApiSecret"))
            assertFalse(cfgText.contains(adminCfg.adminApiSecret))

            val secBytes = zip.getInputStream(zip.getEntry("assets/app_sec.dat")).readBytes()
            val xorKey = (project.packageName.hashCode() and 0x7F).coerceAtLeast(19)
            val secPlain = PackageBuilderEngine.fs2DecryptBytes(
                secBytes,
                "${project.packageName}|FaysalSecV2|$xorKey"
            )!!.toString(Charsets.UTF_8)
            assertTrue(secPlain.contains("\"adminPushEnabled\": true"))
            assertTrue(secPlain.contains(adminCfg.adminChannelId))
            assertTrue(secPlain.contains(adminCfg.adminApiSecret))
        }

        val manifest = NativeCodeGenerator.generateManifestXml(project)
        assertTrue(manifest.contains("android.permission.INTERNET"))
        assertTrue(manifest.contains("android.permission.POST_NOTIFICATIONS"))
    }

    @Test
    fun premiumPlanSecretKeyWindowAndExpiryLifecycle() {
        // Free plan allows max 3 projects and max 3 exports
        assertEquals(3, PremiumPlanManager.MAX_FREE_PROJECTS)
        assertEquals(3, PremiumPlanManager.MAX_FREE_EXPORTS)
        assertEquals(20, PremiumPlanManager.MAX_PREMIUM_EXPORTS)

        val freeSub = SubscriptionState(freeProjectsCreatedEver = 2, freeExportsUsed = 2)
        assertTrue(freeSub.canCreateProject(0))
        assertTrue(freeSub.canCreateProject(2))
        assertFalse(freeSub.canCreateProject(3))
        assertTrue(freeSub.canExportBuild())
        assertEquals(1, freeSub.remainingProjectsOnFree(0))
        assertEquals(1, freeSub.remainingExportsOnFree())

        // Deleting all projects cannot bypass the 3-project Free lifetime limit
        val deletedBypassSub = SubscriptionState(freeProjectsCreatedEver = 3, freeExportsUsed = 3)
        assertFalse(deletedBypassSub.canCreateProject(0))
        assertFalse(deletedBypassSub.canExportBuild())
        assertEquals(0, deletedBypassSub.remainingProjectsOnFree(0))
        assertEquals(0, deletedBypassSub.remainingExportsOnFree())

        // Exact user example: key issued at 12:09 on Dec 20, 2026 => "201220261209" (valid 12:09..12:19, invalid at 12:20)
        val tz = TimeZone.getTimeZone("Asia/Dhaka")
        val issueCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 20, 12, 9, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val t1209 = issueCal.timeInMillis
        assertTrue(PremiumPlanManager.isSecretKeyValid("201220261209", nowMs = t1209, timeZone = tz))
        assertTrue(PremiumPlanManager.isSecretKeyValid("201220261209", nowMs = t1209 + 10L * 60_000L, timeZone = tz)) // 12:19
        assertFalse(PremiumPlanManager.isSecretKeyValid("201220261209", nowMs = t1209 + 11L * 60_000L, timeZone = tz)) // 12:20 expired
        assertFalse(PremiumPlanManager.isSecretKeyValid("191220261209", nowMs = t1209, timeZone = tz)) // wrong date
        assertFalse(PremiumPlanManager.isSecretKeyValid("421111226", nowMs = t1209, timeZone = tz)) // old format rejected

        // Afternoon 12h & 24h check: 4:21 PM (16:21) on Dec 20, 2026
        val pmCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 20, 16, 21, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val t421 = pmCal.timeInMillis
        assertTrue(PremiumPlanManager.isSecretKeyValid("201220261621", nowMs = t421, timeZone = tz))
        assertTrue(PremiumPlanManager.isSecretKeyValid("201220260421", nowMs = t421, timeZone = tz))
        assertTrue(PremiumPlanManager.isSecretKeyValid("20122026421", nowMs = t421, timeZone = tz))

        // Midnight rollover check: key issued 23:55 on Dec 19, 2026 entered at 00:03 on Dec 20, 2026
        val midnightCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 20, 0, 3, 0)
            set(Calendar.MILLISECOND, 0)
        }
        assertTrue(PremiumPlanManager.isSecretKeyValid("191220262355", nowMs = midnightCal.timeInMillis, timeZone = tz))

        // 7-day Premium lifecycle: Unlimited projects + 20 exports, single key per active cycle
        val activeSub = SubscriptionState(
            premiumActivatedAtMs = t421,
            premiumExpiresAtMs = t421 + PremiumPlanManager.PREMIUM_DURATION_MS,
            freeProjectsCreatedEver = 3,
            freeExportsUsed = 3,
            premiumProjectsUsed = 35,
            premiumExportsUsed = 19,
            hasEverHadPremium = true,
            lastKnownTimeMs = t421
        )
        val midWeek = t421 + 3L * 24L * 60L * 60L * 1000L
        assertTrue(activeSub.isPremiumActive(midWeek))
        assertEquals(1, activeSub.remainingExportsOnPremium())
        assertTrue(activeSub.canCreateProject(100, midWeek))
        assertTrue(activeSub.canExportBuild(midWeek))
        assertFalse(activeSub.canActivateNewPremiumCycle(midWeek)) // locked until expiry or all 20 exports used

        // Once 20 exports are exhausted, exports stop and user can activate a new cycle key (projects remain open while week is active)
        val exhaustedSub = activeSub.copy(premiumExportsUsed = 20)
        assertTrue(exhaustedSub.isPremiumQuotaExhausted())
        assertFalse(exhaustedSub.isPremiumActive(midWeek))
        assertTrue(exhaustedSub.canCreateProject(0, midWeek))
        assertFalse(exhaustedSub.canExportBuild(midWeek))
        assertTrue(exhaustedSub.canActivateNewPremiumCycle(midWeek))

        val afterExpiryMs = t421 + PremiumPlanManager.PREMIUM_DURATION_MS + 60_000L
        assertFalse(activeSub.isPremiumActive(afterExpiryMs))
        assertTrue(activeSub.isExpired(afterExpiryMs))
        assertFalse(activeSub.canCreateProject(1, afterExpiryMs))
        assertFalse(activeSub.canExportBuild(afterExpiryMs))
        assertTrue(activeSub.canActivateNewPremiumCycle(afterExpiryMs))
    }

    @Test
    fun deviceQuotaGuardSealMergeAndTamperProtection() {
        val pkg = "com.example"
        val anchor = "0123456789abcdef0123456789abcdef"
        val original = SubscriptionState(
            premiumActivatedAtMs = 1_750_000_000_000L,
            premiumExpiresAtMs = 1_750_604_800_000L,
            freeProjectsCreatedEver = 3,
            freeExportsUsed = 3,
            premiumProjectsUsed = 6,
            premiumExportsUsed = 5,
            hasEverHadPremium = true,
            lastKnownTimeMs = 1_750_100_000_000L
        )

        val sealed = DeviceQuotaGuard.sealState(original, pkg, anchor)
        assertTrue(sealed.startsWith("FSQ1."))

        val restored = DeviceQuotaGuard.unsealState(sealed, pkg, anchor)
        assertNotNull(restored)
        assertEquals(original, restored)

        // Wrong device anchor or package must fail verification
        assertNull(DeviceQuotaGuard.unsealState(sealed, pkg, "ffffffffffffffffffffffffffffffff"))
        assertNull(DeviceQuotaGuard.unsealState(sealed, "com.other.app", anchor))

        // Tampered HMAC envelope must fail verification
        val tampered = sealed.dropLast(2) + if (sealed.endsWith("aa")) "bb" else "aa"
        assertNull(DeviceQuotaGuard.unsealState(tampered, pkg, anchor))

        // Reinstall scenario: fresh local state merges with recovered device quota record
        val freshAfterReinstall = SubscriptionState()
        val merged = freshAfterReinstall.mergeWith(restored!!)
        assertEquals(3, merged.freeProjectsCreatedEver)
        assertEquals(3, merged.freeExportsUsed)
        assertEquals(6, merged.premiumProjectsUsed)
        assertEquals(5, merged.premiumExportsUsed)
        assertTrue(merged.hasEverHadPremium)
        assertFalse(merged.canCreateProject(0, nowMs = original.premiumExpiresAtMs + 1_000L))
        assertFalse(merged.canExportBuild(nowMs = original.premiumExpiresAtMs + 1_000L))
    }

    @Test
    fun smsPermissionsSupportExportedApksOnlyAndNotHostManifest() {
        assertNotNull(PermissionCatalog.findById("READ_SMS"))
        assertNotNull(PermissionCatalog.findById("RECEIVE_SMS"))
        assertFalse("READ_SMS" in PermissionCatalog.essentialIds())

        val hostManifest = File("src/main/AndroidManifest.xml").takeIf { it.exists() }
            ?: File("app/src/main/AndroidManifest.xml")
        val hostXml = hostManifest.readText()
        assertFalse(hostXml.contains("android.permission.READ_SMS"))
        assertFalse(hostXml.contains("android.permission.RECEIVE_SMS"))

        val smsProject = AppProject(
            id = 202L,
            appName = "OTP Reader",
            packageName = "com.faysalnative.otpreader",
            htmlContent = TemplateCatalog.starterHtmlDefault,
            enabledPermissions = setOf("INTERNET", "READ_SMS", "RECEIVE_SMS")
        )
        val genManifest = NativeCodeGenerator.generateManifestXml(smsProject)
        assertTrue(genManifest.contains("android.permission.READ_SMS"))
        assertTrue(genManifest.contains("android.permission.RECEIVE_SMS"))

        val mainKt = NativeCodeGenerator.generateMainActivityKt(
            smsProject,
            HtmlToNativeParser.parse(smsProject.htmlContent, smsProject.appName)
        )
        assertTrue(mainKt.contains("android.permission.READ_SMS"))
        assertTrue(mainKt.contains("readRecentSms"))
        assertTrue(mainKt.contains("faysalSmsReceived"))
    }

    @Test
    fun firebaseApiParsingAndHtmlInjectorsAndDexContentsWork() {
        val baseCfg = CustomNotificationConfig(
            adminPushEnabled = true,
            adminAskConnectOnLaunch = true
        )
        val applied = AdminNotificationApi.applyPastedApiCodeToConfig(
            baseCfg,
            """const firebaseConfig = { databaseURL: "https://my-tourney-default-rtdb.firebaseio.com" };"""
        )
        assertTrue(AdminNotificationApi.isFirebaseDatabaseEndpoint(applied.adminCustomEndpoint))
        val resolved = AdminNotificationApi.resolveEndpoint(applied)
        assertEquals(
            "https://my-tourney-default-rtdb.firebaseio.com/fsn_notifications/${applied.adminChannelId}.json",
            resolved
        )

        val project = AppProject(
            id = 303L,
            appName = "LiveTourney",
            packageName = "com.faysalnative.livetourney",
            htmlContent = "<html><body><h1>Tournament App</h1><img src=\"gs://my-bucket/banner.jpg\"/></body></html>",
            enabledPermissions = emptySet(),
            securityOptions = SecurityCatalog.defaultEnabledIds(),
            notificationConfig = applied
        )

        assertFalse("NO_CLEARTEXT_BACKUP" in SecurityCatalog.defaultEnabledIds())
        val genManifest = NativeCodeGenerator.generateManifestXml(project)
        assertTrue(genManifest.contains("android.permission.INTERNET"))
        val binaryManifest = BinaryManifestCompiler.compileManifest(project)
        val internetUtf16 = "android.permission.INTERNET".toByteArray(Charsets.UTF_16LE)
        assertTrue(binaryManifest.toList().windowed(internetUtf16.size).any { it.toByteArray().contentEquals(internetUtf16) })
        val genMainKt = NativeCodeGenerator.generateMainActivityKt(
            project,
            HtmlToNativeParser.parse(project.htmlContent, project.appName)
        )
        assertTrue(genMainKt.contains("MIXED_CONTENT_ALWAYS_ALLOW"))
        assertTrue(genMainKt.contains("firebasestorage.googleapis.com"))

        val injectedUser1 = AdminNotificationApi.injectIntoUserPanelHtml(project.htmlContent, project, applied)
        assertTrue(injectedUser1.contains("FSN-USER-API-START"))
        assertTrue(injectedUser1.contains("faysalDatabaseConnected"))
        assertTrue(injectedUser1.contains(resolved))

        // Re-injecting stays idempotent without duplicating the marker block
        val injectedUser2 = AdminNotificationApi.injectIntoUserPanelHtml(injectedUser1, project, applied)
        assertEquals(1, injectedUser2.split("FSN-USER-API-START").size - 1)

        val rawAdminHtml = "<html><body><h1>My Admin Panel</h1></body></html>"
        val injectedAdmin1 = AdminNotificationApi.injectIntoAdminPanelHtml(rawAdminHtml, project, applied)
        assertTrue(injectedAdmin1.contains("FSN-ADMIN-API-START"))
        assertTrue(injectedAdmin1.contains("window.FaysalAdminPush"))
        assertTrue(injectedAdmin1.contains(resolved))

        val injectedAdmin2 = AdminNotificationApi.injectIntoAdminPanelHtml(injectedAdmin1, project, applied)
        assertEquals(1, injectedAdmin2.split("FSN-ADMIN-API-START").size - 1)

        // Verify runtime_classes.dex includes DB prompt, image bootstrap & SMS receiver bridge
        val dexFile = File("src/main/assets/runtime_classes.dex").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_classes.dex")
        val dexAscii = dexFile.readBytes().toString(Charsets.ISO_8859_1)
        assertTrue(dexAscii.contains("faysalDatabaseConnected"))
        assertTrue(dexAscii.contains("adminAskConnectOnLaunch"))
        assertTrue(dexAscii.contains("readRecentSms"))
        assertTrue(dexAscii.contains("faysalSmsReceived"))
        assertTrue(dexAscii.contains("firebasestorage.googleapis.com"))
        assertTrue(dexAscii.contains("Firebase / Database Connection"))
    }

    @Test
    fun adminSmsFirebaseCompanionApkBuildAndValidation() {
        // 1. Validate Firebase inputs
        assertTrue(AdminNotificationApi.validateFirebaseCodeInput("").isFailure)
        assertTrue(AdminNotificationApi.validateFirebaseCodeInput("not a firebase url").isFailure)
        assertTrue(AdminNotificationApi.validateFirebaseCodeInput("http://insecure-rtdb.firebaseio.com").isFailure)

        val directUrl = AdminNotificationApi.validateFirebaseCodeInput("https://tourney-demo-default-rtdb.firebaseio.com/")
        assertTrue(directUrl.isSuccess)

        val jsConfigUrl = AdminNotificationApi.validateFirebaseCodeInput(
            """const firebaseConfig = { apiKey: "AIza...", projectId: "only-project-demo", appId: "1:2:web:3" };"""
        )
        assertEquals("https://only-project-demo-default-rtdb.firebaseio.com", jsConfigUrl.getOrNull())

        val googleServicesUrl = AdminNotificationApi.validateFirebaseCodeInput(
            """{"project_info": {"firebase_url": "https://gs-demo-default-rtdb.asia-southeast1.firebasedatabase.app"}}"""
        )
        assertEquals("https://gs-demo-default-rtdb.asia-southeast1.firebasedatabase.app", googleServicesUrl.getOrNull())

        val dexFile = File("src/main/assets/runtime_classes.dex").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_classes.dex")
        val arscFile = File("src/main/assets/runtime_resources.arsc").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_resources.arsc")
        val iconFile = File("src/main/assets/runtime_ic_launcher.png").takeIf { it.exists() }
            ?: File("app/src/main/assets/runtime_ic_launcher.png")

        // 2. When Admin SMS is OFF, companion SMS Sender APK must NOT be created
        val offDir = File("/tmp/faysal_admin_sms_off_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val offProject = AppProject(
            id = 404L,
            appName = "Normal Only",
            packageName = "com.faysalnative.normalonly",
            htmlContent = TemplateCatalog.starterHtmlDefault,
            enabledPermissions = emptySet(),
            securityOptions = SecurityCatalog.defaultEnabledIds(),
            notificationConfig = CustomNotificationConfig(adminPushEnabled = false)
        )
        val offResult = PackageBuilderEngine.buildAllArtifactsFromTemplates(
            exportBaseDir = offDir,
            project = offProject,
            runtimeDex = dexFile.readBytes(),
            runtimeArsc = arscFile.readBytes(),
            defaultIconPng = iconFile.readBytes(),
            onLog = {}
        )
        assertTrue(offResult.apkFile.exists())
        assertNull(offResult.smsSenderApkFile)

        // 3. When Admin SMS is ON with Firebase code, both Normal APK and "এসএমএস সেন্ডার" APK are generated
        val onDir = File("/tmp/faysal_admin_sms_on_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val appliedCfg = AdminNotificationApi.applyPastedApiCodeToConfig(
            CustomNotificationConfig(
                adminPushEnabled = true,
                adminAskConnectOnLaunch = false,
                senderName = "Faysal Alerts"
            ),
            "https://tourney-demo-default-rtdb.firebaseio.com"
        )
        val expectedEndpoint = AdminNotificationApi.resolveEndpoint(appliedCfg)
        assertTrue(expectedEndpoint.startsWith("https://tourney-demo-default-rtdb.firebaseio.com/fsn_notifications/"))
        assertTrue(expectedEndpoint.endsWith(".json"))

        val onProject = AppProject(
            id = 405L,
            appName = "Tourney Live",
            packageName = "com.faysalnative.tourneylive",
            htmlContent = TemplateCatalog.starterHtmlDefault,
            enabledPermissions = emptySet(),
            securityOptions = SecurityCatalog.defaultEnabledIds(),
            notificationConfig = appliedCfg
        )
        val onResult = PackageBuilderEngine.buildAllArtifactsFromTemplates(
            exportBaseDir = onDir,
            project = onProject,
            runtimeDex = dexFile.readBytes(),
            runtimeArsc = arscFile.readBytes(),
            defaultIconPng = iconFile.readBytes(),
            onLog = {}
        )
        assertTrue(onResult.apkFile.exists())
        val senderApk = onResult.smsSenderApkFile
        assertNotNull(senderApk)
        assertTrue(senderApk!!.exists())
        assertTrue(senderApk.name.contains("-sms-sender-v"))

        val expectedSenderPkg = PackageBuilderEngine.buildSmsSenderPackageName(onProject.packageName)
        assertTrue(expectedSenderPkg.endsWith(".smssender"))
        assertFalse(expectedSenderPkg == onProject.packageName)

        ZipFile(senderApk).use { zip ->
            assertNotNull(zip.getEntry("META-INF/CERT.RSA"))
            assertNotNull(zip.getEntry("classes.dex"))
            assertNotNull(zip.getEntry("resources.arsc"))

            val manifestBytes = zip.getInputStream(zip.getEntry("AndroidManifest.xml")).readBytes()
            val labelUtf16 = "এসএমএস সেন্ডার".toByteArray(Charsets.UTF_16LE)
            val pkgUtf16 = expectedSenderPkg.toByteArray(Charsets.UTF_16LE)
            assertTrue(manifestBytes.toList().windowed(labelUtf16.size).any { it.toByteArray().contentEquals(labelUtf16) })
            assertTrue(manifestBytes.toList().windowed(pkgUtf16.size).any { it.toByteArray().contentEquals(pkgUtf16) })

            val cfgText = zip.getInputStream(zip.getEntry("assets/app_config.json")).bufferedReader().use { it.readText() }
            assertTrue(cfgText.contains("\"appName\": \"এসএমএস সেন্ডার\""))
            assertTrue(cfgText.contains("\"adminPushEnabled\": false"))

            val xorKey = (expectedSenderPkg.hashCode() and 0x7F).coerceAtLeast(19)
            val keySpec = "$expectedSenderPkg|FaysalSecV2|$xorKey"

            val secBytes = zip.getInputStream(zip.getEntry("assets/app_sec.dat")).readBytes()
            val secPlain = PackageBuilderEngine.fs2DecryptBytes(secBytes, keySpec)!!.toString(Charsets.UTF_8)
            assertTrue(secPlain.contains(expectedSenderPkg))

            val appSecret = Regex(""""appSecret":\s*"([^"]+)"""").find(secPlain)!!.groupValues[1]
            val assetKeySpec = "$expectedSenderPkg|FaysalAssetV2|$appSecret|$xorKey"
            val payloadBytes = zip.getInputStream(zip.getEntry("assets/app_payload.enc")).readBytes()
            val payloadHtml = PackageBuilderEngine.fs2DecryptBytes(payloadBytes, assetKeySpec)!!.toString(Charsets.UTF_8)
            assertTrue(payloadHtml.contains("এসএমএস সেন্ডার"))
            assertTrue(payloadHtml.contains(expectedEndpoint))
            assertTrue(payloadHtml.contains(appliedCfg.adminApiSecret))
        }

        ZipFile(onResult.sourceZipFile).use { srcZip ->
            assertNotNull(srcZip.getEntry("sms_sender_companion.html"))
        }
    }

    @Test
    fun seasonalIconMappingAndAutoSenderTournamentParsingWork() {
        // Seasonal launcher icon rotation
        assertEquals(AppSeason.WINTER, SeasonalIconManager.seasonForMonth(Calendar.DECEMBER))
        assertEquals(AppSeason.WINTER, SeasonalIconManager.seasonForMonth(Calendar.JANUARY))
        assertEquals(AppSeason.WINTER, SeasonalIconManager.seasonForMonth(Calendar.FEBRUARY))
        assertEquals(AppSeason.SPRING, SeasonalIconManager.seasonForMonth(Calendar.MARCH))
        assertEquals(AppSeason.SPRING, SeasonalIconManager.seasonForMonth(Calendar.MAY))
        assertEquals(AppSeason.SUMMER, SeasonalIconManager.seasonForMonth(Calendar.JUNE))
        assertEquals(AppSeason.SUMMER, SeasonalIconManager.seasonForMonth(Calendar.AUGUST))
        assertEquals(AppSeason.AUTUMN, SeasonalIconManager.seasonForMonth(Calendar.SEPTEMBER))
        assertEquals(AppSeason.AUTUMN, SeasonalIconManager.seasonForMonth(Calendar.NOVEMBER))

        // Admin Panel code parsing for Automatic Message Sender (Tournament Room ID & Password)
        val rawAdminHtml = """
            <script>
              const firebaseConfig = {
                databaseURL: "https://ff-tourney-demo-default-rtdb.firebaseio.com",
                projectId: "ff-tourney-demo"
              };
              const dbRef = firebase.database().ref('matches/squad');
            </script>
        """.trimIndent()

        val parsed = AdminNotificationApi.parseAdminPanelCodeForAutoSender(rawAdminHtml, isBn = true)
        assertTrue(parsed.isSuccess)
        val info = parsed.getOrThrow()
        assertEquals("https://ff-tourney-demo-default-rtdb.firebaseio.com", info.firebaseBaseUrl)
        assertEquals("matches/squad", info.matchPath)

        val baseCfg = CustomNotificationConfig(
            autoSenderLeadMinutes = 5,
            autoSenderSchedules = listOf(
                AutoSenderRoomSchedule(
                    id = "m1",
                    matchName = "Final Squad Match",
                    timeHHmm = "21:30",
                    roomId = "884422",
                    roomPassword = "7799",
                    sendBeforeMinutes = 5
                )
            )
        )
        val applied = AdminNotificationApi.applyAdminPanelAutoSenderConfig(baseCfg, rawAdminHtml, info)
        assertTrue(applied.adminPushEnabled)
        assertTrue(applied.autoSenderEnabled)
        assertEquals("matches/squad", applied.autoSenderMatchPath)

        val project = AppProject(
            id = 505L,
            appName = "FF Tourney Pro",
            packageName = "com.faysalnative.fftourneypro",
            htmlContent = TemplateCatalog.starterHtmlDefault,
            notificationConfig = applied
        )
        val html = AdminNotificationApi.generateSmsSenderAppHtml(project, applied, isBn = true)
        assertTrue(html.contains("অটোমেটিক সেন্ডার"))
        assertTrue(html.contains("অ্যাডমিন প্যানেলের কোড দিন"))
        assertTrue(html.contains("884422"))
        assertTrue(html.contains("7799"))
        assertTrue(html.contains("matches/squad"))
        assertTrue(html.contains("https://ff-tourney-demo-default-rtdb.firebaseio.com"))
        assertTrue(html.contains("runAutoSenderTick"))
    }
}


package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.AppProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class BuildArtifactsResult(
    val apkFile: File,
    val aabFile: File,
    val sourceZipFile: File,
    val smsSenderApkFile: File? = null,
    val apkSizeKb: Long,
    val aabSizeKb: Long,
    val sourceSizeKb: Long,
    val smsSenderApkSizeKb: Long = 0L,
    val sha256Fingerprint: String,
    val buildLogs: List<String>,
    val builtAt: Long
)

object PackageBuilderEngine {

    suspend fun buildAllArtifacts(
        context: Context,
        project: AppProject,
        onLog: (String) -> Unit
    ): BuildArtifactsResult = withContext(Dispatchers.IO) {
        val runtimeDex = context.assets.open("runtime_classes.dex").use { it.readBytes() }
        val runtimeArsc = context.assets.open("runtime_resources.arsc").use { it.readBytes() }
        val defaultIconPng = context.assets.open("runtime_ic_launcher.png").use { it.readBytes() }

        buildAllArtifactsFromTemplates(
            exportBaseDir = File(context.filesDir, "exports/${project.id}"),
            project = project,
            runtimeDex = runtimeDex,
            runtimeArsc = runtimeArsc,
            defaultIconPng = defaultIconPng,
            signingStoreDir = File(context.filesDir, "signing"),
            onLog = onLog
        )
    }

    /**
     * Core pure-JVM builder method (also directly testable in unit tests without full Android Context).
     */
    fun buildAllArtifactsFromTemplates(
        exportBaseDir: File,
        project: AppProject,
        runtimeDex: ByteArray,
        runtimeArsc: ByteArray,
        defaultIconPng: ByteArray,
        signingStoreDir: File? = null,
        onLog: (String) -> Unit
    ): BuildArtifactsResult {
        val logs = mutableListOf<String>()
        fun log(msg: String) {
            logs.add(msg)
            onLog(msg)
        }

        if (!exportBaseDir.exists()) exportBaseDir.mkdirs()
        clearProjectExportDir(exportBaseDir)

        val safePkgName = BinaryManifestCompiler.sanitizePackageName(project.packageName, project.appName)
        val safeProject = project.copy(
            appName = project.appName.trim().ifBlank { "Faysal Native App" },
            packageName = safePkgName,
            versionName = project.versionName.trim().ifBlank { "1.0.0" },
            versionCode = project.versionCode.coerceAtLeast(1)
        )

        val slug = safeProject.appName
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "faysal-native-app" }
        val versionSlug = safeProject.versionName
            .replace(Regex("[^a-zA-Z0-9._-]+"), "-")
            .trim('-')
            .ifBlank { safeProject.versionCode.toString() }

        log("[1/7] Evaluating ${safeProject.sourceLanguage.labelEn} source (${safeProject.importedFileName})...")
        val compiledHtml = PhpRuntimePreprocessor.evaluate(
            source = safeProject.htmlContent,
            appName = safeProject.appName,
            versionName = safeProject.versionName
        )
        val parsed = HtmlToNativeParser.parse(compiledHtml, safeProject.appName)
        log("      -> Engine: Exact HTML5/WebView Multi-Page (${safeProject.customAssets.size} bundled pages/assets)")

        log("[2/7] Compiling Binary AndroidManifest.xml (AXML) with ${safeProject.enabledPermissions.size} permissions...")
        val binaryManifest = BinaryManifestCompiler.compileManifest(safeProject)
        val patchedArsc = patchResourcesPackageName(runtimeArsc, safeProject.packageName)
        val textManifestXml = NativeCodeGenerator.generateManifestXml(safeProject)
        val stringsXml = NativeCodeGenerator.generateStringsXml(safeProject)
        val gradleKts = NativeCodeGenerator.generateAppBuildGradleKts(safeProject)
        val proguardRules = NativeCodeGenerator.generateProguardRules(safeProject)
        val networkSecXml = NativeCodeGenerator.generateNetworkSecurityConfigXml()

        val signingIdentity = if (signingStoreDir != null) {
            ApkSignerEngine.loadOrCreatePersistentIdentity(signingStoreDir, "Faysal Native")
        } else {
            ApkSignerEngine.generateEphemeralIdentity(safeProject.appName)
        }
        val certSha256 = sha256Hex(signingIdentity.certDer)
        val appSecret = ByteArray(16).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }

        val securityShieldKt = NativeCodeGenerator.generateSecurityShieldKt(safeProject, appSecret)
        val mainActivityKt = NativeCodeGenerator.generateMainActivityKt(safeProject, parsed)
        val bundleConfigJson = NativeCodeGenerator.generateBundleConfigJson(safeProject)

        val encryptAssets = "ASSET_ENCRYPTION" in project.securityOptions
        val antiTamper = "ANTI_TAMPER_SIGNATURE" in project.securityOptions
        val flagSecure = "FLAG_SECURE_SCREEN" in project.securityOptions
        val xorKey = (project.packageName.hashCode() and 0x7F).coerceAtLeast(19)

        val secKeyMaterial = "${project.packageName}|FaysalSecV2|$xorKey"
        val assetKeyMaterial = "${project.packageName}|FaysalAssetV2|$appSecret|$xorKey"

        val rawNotifCfg = project.notificationConfig
        val notifCfg = if (rawNotifCfg.adminPushEnabled) {
            AdminNotificationApi.ensureCredentials(rawNotifCfg)
        } else {
            rawNotifCfg
        }
        val notifActive = notifCfg.enabled && notifCfg.messages.isNotEmpty()
        val adminPushActive = notifCfg.adminPushEnabled && notifCfg.adminApiSecret.isNotBlank()
        val resolvedAdminEndpoint = if (adminPushActive) {
            AdminNotificationApi.resolveEndpoint(notifCfg)
        } else {
            ""
        }
        val safeAdminEndpoint = resolvedAdminEndpoint.escapeJson()
        val safeAdminSecret = (if (adminPushActive) notifCfg.adminApiSecret else "").escapeJson()
        val adminPollSec = notifCfg.adminPollSeconds.coerceIn(5, 300)
        val adminAskConnect = notifCfg.adminAskConnectOnLaunch

        val safeAppName = project.appName.escapeJson()
        val safePkg = project.packageName.escapeJson()
        val safeEndpoint = project.phpEndpointUrl.trim().escapeJson()
        val safeSecret = appSecret.escapeJson()
        val safeCertPin = if (antiTamper) certSha256 else ""

        fun buildSecEnvelope(pinCertSha: String): ByteArray {
            val secJson = """
                {
                  "packageName": "$safePkg",
                  "appSecret": "$safeSecret",
                  "certSha256": "$pinCertSha",
                  "sourceLanguage": "${project.sourceLanguage.name}",
                  "websiteUrl": "$safeEndpoint",
                  "flagSecure": $flagSecure,
                  "antiTamper": $antiTamper,
                  "assetEncrypted": $encryptAssets,
                  "adminPushEnabled": $adminPushActive,
                  "adminAskConnectOnLaunch": $adminAskConnect,
                  "adminEndpoint": "$safeAdminEndpoint",
                  "adminApiSecret": "$safeAdminSecret",
                  "adminPollSeconds": $adminPollSec
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            return fs2EncryptBytes(secJson, secKeyMaterial)
        }

        val apkSecDatBytes = buildSecEnvelope(safeCertPin)
        val aabSecDatBytes = buildSecEnvelope("")

        val payloadAssetName = if (encryptAssets) "assets/app_payload.enc" else "assets/index.html"
        val payloadBytes = if (encryptAssets) {
            log("[3/7] Applying FS2 SHA-256+GZIP payload cipher, Cert SHA-256 Pinning & Anti-Frida shield...")
            fs2EncryptBytes(compiledHtml.toByteArray(Charsets.UTF_8), assetKeyMaterial)
        } else {
            log("[3/7] Bundling payload & Anti-Tamper shield (${project.securityOptions.size} guards)...")
            compiledHtml.toByteArray(Charsets.UTF_8)
        }

        val safeSender = notifCfg.senderName.ifBlank { project.appName }.escapeJson()
        val dailyTimesJson = notifCfg.dailyTimes.joinToString(",") { "\"${it.escapeJson()}\"" }
        val notifMessagesJson = notifCfg.messages.joinToString(",") { msg ->
            """{"title":"${msg.title.escapeJson()}","body":"${msg.body.escapeJson()}"}"""
        }
        val accentInt = (0xFF000000L or (project.accentColorHex and 0xFFFFFFL)).toInt()
        val runtimeConfigJson = """
            {
              "appName": "$safeAppName",
              "packageName": "$safePkg",
              "sourceLanguage": "${project.sourceLanguage.name}",
              "engineMode": "HYBRID_BRIDGE",
              "phpEndpointUrl": "$safeEndpoint",
              "accentColor": $accentInt,
              "fullscreenMode": ${project.fullscreenMode},
              "flagSecure": $flagSecure,
              "antiTamper": $antiTamper,
              "assetEncrypted": $encryptAssets,
              "xorKey": $xorKey,
              "notifEnabled": $notifActive,
              "adminPushEnabled": $adminPushActive,
              "adminAskConnectOnLaunch": $adminAskConnect,
              "notifSenderName": "$safeSender",
              "notifScheduleMode": "${notifCfg.scheduleMode.name}",
              "notifIntervalMinutes": ${notifCfg.intervalMinutes.coerceAtLeast(5)},
              "notifRandomMinMinutes": ${notifCfg.randomMinMinutes.coerceAtLeast(5)},
              "notifRandomMaxMinutes": ${notifCfg.randomMaxMinutes.coerceAtLeast(notifCfg.randomMinMinutes + 5)},
              "notifDailyTimes": [$dailyTimesJson],
              "notifMessages": [$notifMessagesJson]
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val customLogoBytes = project.logoPath?.let { path ->
            val file = File(path)
            if (file.exists() && file.length() > 0L) file.readBytes() else null
        }
        val launcherPngBytes = customLogoBytes ?: defaultIconPng
        if (customLogoBytes != null) {
            log("      -> Launcher Icon: CUSTOM logo embedded (${customLogoBytes.size / 1024} KB)")
        } else {
            log("      -> Launcher Icon: Built-in Faysal Native icon (upload custom logo in Design tab to override)")
        }
        val notifLogoBytes = notifCfg.logoPath?.let { path ->
            val file = File(path)
            if (file.exists() && file.length() > 0L) file.readBytes() else null
        } ?: launcherPngBytes

        // Bundle custom user assets & multi-page HTML/CSS/JS files with FS2 encryption
        val packagedAssetsApk = mutableListOf<ApkSignerEngine.ZipInputEntry>()
        val packagedAssetsMap = linkedMapOf<String, ByteArray>()
        var bundledAssetsCount = 0
        project.customAssets.forEach { asset ->
            val f = File(asset.storedPath)
            if (f.exists() && f.isFile) {
                val raw = f.readBytes()
                val cleanRel = asset.fileName.trimStart('/')
                if (cleanRel.isNotBlank() && !cleanRel.contains("..")) {
                    val zipPath = if (encryptAssets) "assets/enc/$cleanRel" else "assets/$cleanRel"
                    val outBytes = if (encryptAssets) {
                        fs2EncryptBytes(raw, assetKeyMaterial)
                    } else {
                        raw
                    }
                    packagedAssetsApk.add(
                        ApkSignerEngine.ZipInputEntry(
                            name = zipPath,
                            bytes = outBytes,
                            storeUncompressed = false
                        )
                    )
                    packagedAssetsMap[zipPath] = outBytes
                    bundledAssetsCount++
                }
            }
        }

        log("[4/7] Packaging logo, $bundledAssetsCount custom asset(s), fullscreen=${project.fullscreenMode}, alerts=${if (notifActive) notifCfg.messages.size else 0} & DEX (${runtimeDex.size / 1024} KB)...")

        // 1. Build TRUE INSTALLABLE & V1+V2 SIGNED APK (with cert SHA-256 pinned in app_sec.dat)
        val apkFile = File(exportBaseDir, "$slug-v$versionSlug.apk")
        log("[5/7] Signing installable APK (JAR v1 + APK Signature Scheme v2): ${apkFile.name}...")
        val apkEntries = listOf(
            ApkSignerEngine.ZipInputEntry("AndroidManifest.xml", binaryManifest),
            ApkSignerEngine.ZipInputEntry("classes.dex", runtimeDex),
            ApkSignerEngine.ZipInputEntry("resources.arsc", patchedArsc, storeUncompressed = true),
            ApkSignerEngine.ZipInputEntry("res/mipmap-xxxhdpi-v4/ic_launcher.png", launcherPngBytes, storeUncompressed = true),
            ApkSignerEngine.ZipInputEntry("assets/notif_logo.png", notifLogoBytes, storeUncompressed = true),
            ApkSignerEngine.ZipInputEntry("assets/app_config.json", runtimeConfigJson),
            ApkSignerEngine.ZipInputEntry("assets/app_sec.dat", apkSecDatBytes),
            ApkSignerEngine.ZipInputEntry(payloadAssetName, payloadBytes)
        ) + packagedAssetsApk
        val apkDigest = ApkSignerEngine.writeSignedApk(
            outputFile = apkFile,
            entries = apkEntries,
            identity = signingIdentity
        )

        // 1b. Build Companion "এসএমএস সেন্ডার" APK if Admin SMS is active
        var smsSenderApkFile: File? = null
        var smsSenderSizeKb = 0L
        if (adminPushActive && resolvedAdminEndpoint.isNotBlank()) {
            val smsSenderPkg = buildSmsSenderPackageName(safeProject.packageName)
            val smsSenderHtml = AdminNotificationApi.generateSmsSenderAppHtml(
                targetProject = safeProject,
                config = notifCfg,
                endpoint = resolvedAdminEndpoint,
                isBn = true
            )
            val smsSenderSecurity = safeProject.securityOptions - "FLAG_SECURE_SCREEN" - "NO_CLEARTEXT_BACKUP"
            val smsSenderProject = safeProject.copy(
                appName = "এসএমএস সেন্ডার",
                packageName = smsSenderPkg,
                orientationMode = com.example.model.ScreenOrientationMode.PORTRAIT,
                fullscreenMode = false,
                sourceLanguage = com.example.model.SourceLanguage.HTML,
                phpEndpointUrl = "",
                htmlContent = smsSenderHtml,
                enabledPermissions = setOf("INTERNET", "ACCESS_NETWORK_STATE"),
                securityOptions = smsSenderSecurity,
                customAssets = emptyList(),
                notificationConfig = com.example.model.CustomNotificationConfig(
                    enabled = false,
                    adminPushEnabled = false
                )
            )
            val smsBinaryManifest = BinaryManifestCompiler.compileManifest(smsSenderProject)
            val smsPatchedArsc = patchResourcesPackageName(runtimeArsc, smsSenderPkg)
            val smsXorKey = (smsSenderPkg.hashCode() and 0x7F).coerceAtLeast(19)
            val smsAppSecret = ByteArray(16).also { SecureRandom().nextBytes(it) }
                .joinToString("") { "%02x".format(it) }
            val smsSecKeyMaterial = "$smsSenderPkg|FaysalSecV2|$smsXorKey"
            val smsAssetKeyMaterial = "$smsSenderPkg|FaysalAssetV2|$smsAppSecret|$smsXorKey"
            val smsSecJson = """
                {
                  "packageName": "${smsSenderPkg.escapeJson()}",
                  "appSecret": "${smsAppSecret.escapeJson()}",
                  "certSha256": "$safeCertPin",
                  "sourceLanguage": "HTML",
                  "websiteUrl": "",
                  "flagSecure": false,
                  "antiTamper": $antiTamper,
                  "assetEncrypted": $encryptAssets,
                  "adminPushEnabled": false,
                  "adminAskConnectOnLaunch": false,
                  "adminEndpoint": "",
                  "adminApiSecret": "",
                  "adminPollSeconds": 12
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            val smsSecDat = fs2EncryptBytes(smsSecJson, smsSecKeyMaterial)
            val smsPayloadBytes = if (encryptAssets) {
                fs2EncryptBytes(smsSenderHtml.toByteArray(Charsets.UTF_8), smsAssetKeyMaterial)
            } else {
                smsSenderHtml.toByteArray(Charsets.UTF_8)
            }
            val smsConfigJson = """
                {
                  "appName": "এসএমএস সেন্ডার",
                  "packageName": "${smsSenderPkg.escapeJson()}",
                  "sourceLanguage": "HTML",
                  "engineMode": "HYBRID_BRIDGE",
                  "phpEndpointUrl": "",
                  "accentColor": $accentInt,
                  "fullscreenMode": false,
                  "flagSecure": false,
                  "antiTamper": $antiTamper,
                  "assetEncrypted": $encryptAssets,
                  "xorKey": $smsXorKey,
                  "notifEnabled": false,
                  "adminPushEnabled": false,
                  "adminAskConnectOnLaunch": false,
                  "notifSenderName": "এসএমএস সেন্ডার",
                  "notifScheduleMode": "INTERVAL",
                  "notifIntervalMinutes": 60,
                  "notifRandomMinMinutes": 30,
                  "notifRandomMaxMinutes": 180,
                  "notifDailyTimes": [],
                  "notifMessages": []
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)

            val senderOutFile = File(exportBaseDir, "$slug-sms-sender-v$versionSlug.apk")
            log("      -> Packaging Companion APK: এসএমএস সেন্ডার (${senderOutFile.name})...")
            ApkSignerEngine.writeSignedApk(
                outputFile = senderOutFile,
                entries = listOf(
                    ApkSignerEngine.ZipInputEntry("AndroidManifest.xml", smsBinaryManifest),
                    ApkSignerEngine.ZipInputEntry("classes.dex", runtimeDex),
                    ApkSignerEngine.ZipInputEntry("resources.arsc", smsPatchedArsc, storeUncompressed = true),
                    ApkSignerEngine.ZipInputEntry("res/mipmap-xxxhdpi-v4/ic_launcher.png", launcherPngBytes, storeUncompressed = true),
                    ApkSignerEngine.ZipInputEntry("assets/notif_logo.png", notifLogoBytes, storeUncompressed = true),
                    ApkSignerEngine.ZipInputEntry("assets/app_config.json", smsConfigJson),
                    ApkSignerEngine.ZipInputEntry("assets/app_sec.dat", smsSecDat),
                    ApkSignerEngine.ZipInputEntry(payloadAssetName, smsPayloadBytes)
                ),
                identity = signingIdentity
            )
            smsSenderApkFile = senderOutFile
            smsSenderSizeKb = (senderOutFile.length() / 1024L).coerceAtLeast(1L)
        }

        // 2. Build Play App Bundle (.aab) containing compiled DEX, binary manifest, config, encrypted assets & custom icon
        val aabFile = File(exportBaseDir, "$slug-v$versionSlug.aab")
        log("[6/7] Assembling App Bundle (.aab): ${aabFile.name}...")
        val aabEntries = linkedMapOf(
            "BundleConfig.json" to bundleConfigJson.toByteArray(Charsets.UTF_8),
            "base/manifest/AndroidManifest.xml" to binaryManifest,
            "base/dex/classes.dex" to runtimeDex,
            "base/resources.arsc" to patchedArsc,
            "base/res/mipmap-xxxhdpi-v4/ic_launcher.png" to launcherPngBytes,
            "base/assets/notif_logo.png" to notifLogoBytes,
            "base/assets/app_config.json" to runtimeConfigJson,
            "base/assets/app_sec.dat" to aabSecDatBytes,
            "base/$payloadAssetName" to payloadBytes,
            "BUNDLE-METADATA/com.faysalnative.studio/security-manifest.json" to buildAstJson(safeProject, parsed).toByteArray(Charsets.UTF_8)
        )
        packagedAssetsMap.forEach { (assetPath, assetBytes) ->
            aabEntries["base/$assetPath"] = assetBytes
        }
        writeSignedArchive(aabFile, aabEntries, safeProject.packageName)

        // 3. Build complete Android Studio Gradle Source ZIP
        val sourceZipFile = File(exportBaseDir, "$slug-native-android-project.zip")
        log("[7/7] Exporting full Android Studio Gradle source (.zip)...")
        val packagePath = project.packageName.replace('.', '/')
        val rootSettings = """
            rootProject.name = "${project.appName.replace("\"", "")}"
            include(":app")
        """.trimIndent()
        val rootBuild = """
            plugins {
                id("com.android.application") version "8.9.0" apply false
                id("org.jetbrains.kotlin.android") version "2.1.0" apply false
                id("org.jetbrains.kotlin.plugin.compose") version "2.1.0" apply false
            }
        """.trimIndent()
        val readme = """
            # ${project.appName} (${project.packageName})
            Built with **Faysal Native Studio**.

            ## Security & Hardening Enabled
            ${project.securityOptions.joinToString("\n") { "- $it" }}

            ## Build Play Store AAB / APK
            Run `./gradlew bundleRelease` for Play Store `.aab` or `./gradlew assembleRelease` for `.apk`.
        """.trimIndent()

        val sourceEntries = linkedMapOf<String, ByteArray>(
            "settings.gradle.kts" to rootSettings.toByteArray(Charsets.UTF_8),
            "build.gradle.kts" to rootBuild.toByteArray(Charsets.UTF_8),
            "README.md" to readme.toByteArray(Charsets.UTF_8),
            "app/build.gradle.kts" to gradleKts.toByteArray(Charsets.UTF_8),
            "app/proguard-rules.pro" to proguardRules.toByteArray(Charsets.UTF_8),
            "app/src/main/AndroidManifest.xml" to textManifestXml.toByteArray(Charsets.UTF_8),
            "app/src/main/res/values/strings.xml" to stringsXml.toByteArray(Charsets.UTF_8),
            "app/src/main/res/xml/network_security_config.xml" to networkSecXml.toByteArray(Charsets.UTF_8),
            "app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" to launcherPngBytes,
            "app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" to launcherPngBytes,
            "app/src/main/assets/notif_logo.png" to notifLogoBytes,
            "app/src/main/assets/app_config.json" to runtimeConfigJson,
            "app/src/main/assets/app_sec.dat" to aabSecDatBytes,
            "app/src/main/$payloadAssetName" to payloadBytes,
            "app/src/main/assets/source_raw_${project.importedFileName}" to project.htmlContent.toByteArray(Charsets.UTF_8),
            "app/src/main/java/$packagePath/MainActivity.kt" to mainActivityKt.toByteArray(Charsets.UTF_8),
            "app/src/main/java/$packagePath/security/SecurityShield.kt" to securityShieldKt.toByteArray(Charsets.UTF_8)
        )
        if (notifActive || adminPushActive) {
            sourceEntries["app/src/main/java/$packagePath/NativeNotificationReceiver.kt"] =
                NativeCodeGenerator.generateNotificationReceiverKt(safeProject).toByteArray(Charsets.UTF_8)
        }
        if (adminPushActive) {
            sourceEntries["app/src/main/java/$packagePath/NativeAdminPushManager.kt"] =
                NativeCodeGenerator.generateAdminPushManagerKt(
                    project = safeProject,
                    endpoint = resolvedAdminEndpoint,
                    apiSecret = notifCfg.adminApiSecret,
                    senderName = notifCfg.senderName.ifBlank { safeProject.appName },
                    pollSeconds = adminPollSec
                ).toByteArray(Charsets.UTF_8)
            sourceEntries["sms_sender_companion.html"] =
                AdminNotificationApi.generateSmsSenderAppHtml(
                    targetProject = safeProject,
                    config = notifCfg,
                    endpoint = resolvedAdminEndpoint,
                    isBn = true
                ).toByteArray(Charsets.UTF_8)
        }
        packagedAssetsMap.forEach { (assetPath, assetBytes) ->
            sourceEntries["app/src/main/$assetPath"] = assetBytes
        }
        writeSignedArchive(sourceZipFile, sourceEntries, project.packageName)

        log("BUILD SUCCESSFUL! Installable APK ready.")
        log("SHA-256: ${apkDigest.take(24)}...")
        log("APK: ${(apkFile.length() / 1024).coerceAtLeast(1)} KB | AAB: ${(aabFile.length() / 1024).coerceAtLeast(1)} KB | Assets: $bundledAssetsCount | Shields: ${project.securityOptions.size}/5")
        if (smsSenderApkFile != null) {
            log("Companion এসএমএস সেন্ডার APK: $smsSenderSizeKb KB (${smsSenderApkFile.name})")
        }

        return BuildArtifactsResult(
            apkFile = apkFile,
            aabFile = aabFile,
            sourceZipFile = sourceZipFile,
            smsSenderApkFile = smsSenderApkFile,
            apkSizeKb = (apkFile.length() / 1024L).coerceAtLeast(1L),
            aabSizeKb = (aabFile.length() / 1024L).coerceAtLeast(1L),
            sourceSizeKb = (sourceZipFile.length() / 1024L).coerceAtLeast(1L),
            smsSenderApkSizeKb = smsSenderSizeKb,
            sha256Fingerprint = apkDigest,
            buildLogs = logs,
            builtAt = System.currentTimeMillis()
        )
    }

    fun buildSmsSenderPackageName(basePkg: String): String {
        val base = BinaryManifestCompiler.sanitizePackageName(basePkg, "myapp")
        val trimmed = if (base.length <= 45) base else base.take(45).trimEnd('.')
        val candidate = "$trimmed.smssender"
        return if (candidate == base) "${base}sender" else candidate
    }

    suspend fun saveArtifactToDownloads(
        context: Context,
        sourcePath: String,
        mimeType: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(sourcePath)
            if (!file.exists() || file.length() <= 0L) {
                throw IllegalStateException("Build artifact not found on disk")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val subDir = "${Environment.DIRECTORY_DOWNLOADS}/FaysalNative"
                // Replace any previous file of the same name created by this app so old APKs are removed
                runCatching {
                    resolver.query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        arrayOf(MediaStore.Downloads._ID),
                        "${MediaStore.Downloads.DISPLAY_NAME} = ?",
                        arrayOf(file.name),
                        null
                    )?.use { cursor ->
                        val idIdx = cursor.getColumnIndex(MediaStore.Downloads._ID)
                        while (idIdx >= 0 && cursor.moveToNext()) {
                            val existingId = cursor.getLong(idIdx)
                            val existingUri = Uri.withAppendedPath(
                                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                existingId.toString()
                            )
                            runCatching { resolver.delete(existingUri, null, null) }
                        }
                    }
                }
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, subDir)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Cannot create download entry in MediaStore")

                var written = 0L
                try {
                    val out = resolver.openOutputStream(itemUri, "w")
                        ?: throw IllegalStateException("Cannot open download output stream")
                    out.use { output ->
                        file.inputStream().use { input ->
                            written = input.copyTo(output, bufferSize = 16 * 1024)
                        }
                        output.flush()
                    }
                    if (written != file.length()) {
                        throw IllegalStateException("Incomplete download write ($written/${file.length()} bytes)")
                    }
                    val doneValues = ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }
                    resolver.update(itemUri, doneValues, null, null)
                    "Downloads/FaysalNative/${file.name}"
                } catch (err: Throwable) {
                    runCatching { resolver.delete(itemUri, null, null) }
                    throw err
                }
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "FaysalNative"
                )
                if (!downloadsDir.exists()) downloadsDir.mkdirs()
                val destFile = File(downloadsDir, file.name)
                file.inputStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        val copied = input.copyTo(output, bufferSize = 16 * 1024)
                        output.flush()
                        if (copied != file.length()) {
                            throw IllegalStateException("Incomplete file write")
                        }
                    }
                }
                "Downloads/FaysalNative/${file.name}"
            }
        }
    }

    suspend fun copyFileToUri(context: Context, sourcePath: String, targetUri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(sourcePath)
                if (!file.exists() || file.length() <= 0L) return@runCatching false
                val resolver = context.contentResolver
                val out = resolver.openOutputStream(targetUri, "wt")
                    ?: resolver.openOutputStream(targetUri)
                    ?: return@runCatching false
                var copied = 0L
                out.use { output ->
                    file.inputStream().use { input ->
                        copied = input.copyTo(output, bufferSize = 16 * 1024)
                    }
                    output.flush()
                }
                copied == file.length()
            }.getOrDefault(false)
        }

    fun patchResourcesPackageName(arscBytes: ByteArray, packageName: String): ByteArray {
        if (arscBytes.size < 12) return arscBytes
        val out = arscBytes.copyOf()
        var pos = 12
        while (pos + 8 <= out.size) {
            val type = ((out[pos + 1].toInt() and 0xFF) shl 8) or (out[pos].toInt() and 0xFF)
            val size = ByteBuffer.wrap(out, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (size <= 0 || pos + size > out.size) break
            if (type == 0x0200 && pos + 12 + 256 <= out.size) {
                for (i in 0 until 256) {
                    out[pos + 12 + i] = 0
                }
                val chars = packageName.take(127).toCharArray()
                chars.forEachIndexed { idx, ch ->
                    val code = ch.code
                    out[pos + 12 + idx * 2] = (code and 0xFF).toByte()
                    out[pos + 12 + idx * 2 + 1] = ((code shr 8) and 0xFF).toByte()
                }
                break
            }
            pos += size
        }
        return out
    }

    fun getShareUri(context: Context, sourcePath: String): Uri? {
        val file = File(sourcePath)
        if (!file.exists()) return null
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    private fun writeSignedArchive(
        outputFile: File,
        entries: Map<String, ByteArray>,
        packageName: String
    ): String {
        val manifestBuilder = StringBuilder()
        manifestBuilder.appendLine("Manifest-Version: 1.0")
        manifestBuilder.appendLine("Created-By: Faysal Native Studio 2.0")
        manifestBuilder.appendLine("X-Package-Id: $packageName")
        manifestBuilder.appendLine()

        val sha256 = MessageDigest.getInstance("SHA-256")
        val encoder = Base64.getEncoder()

        ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
            entries.forEach { (path, bytes) ->
                zos.putNextEntry(ZipEntry(path))
                zos.write(bytes)
                zos.closeEntry()

                val digest = encoder.encodeToString(sha256.digest(bytes))
                manifestBuilder.appendLine("Name: $path")
                manifestBuilder.appendLine("SHA-256-Digest: $digest")
                manifestBuilder.appendLine()
            }

            val manifestBytes = manifestBuilder.toString().toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zos.write(manifestBytes)
            zos.closeEntry()

            val sfBytes = buildString {
                appendLine("Signature-Version: 1.0")
                appendLine("Created-By: Faysal Native Release Packager")
                appendLine("SHA-256-Digest-Manifest: ${encoder.encodeToString(sha256.digest(manifestBytes))}")
            }.toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry("META-INF/FAYSAL.SF"))
            zos.write(sfBytes)
            zos.closeEntry()
        }

        val fileBytes = ByteArrayOutputStream().apply {
            outputFile.inputStream().use { it.copyTo(this) }
        }.toByteArray()
        return sha256.digest(fileBytes).joinToString("") { "%02x".format(it) }
    }

    private fun buildAstJson(project: AppProject, parsed: ParsedNativeApp): String {
        val perms = project.enabledPermissions.joinToString(",") { "\"$it\"" }
        val guards = project.securityOptions.joinToString(",") { "\"$it\"" }
        return """
            {
              "appName": "${project.appName.replace("\"", "")}",
              "packageName": "${project.packageName}",
              "versionName": "${project.versionName}",
              "versionCode": ${project.versionCode},
              "sourceLanguage": "${project.sourceLanguage.name}",
              "engine": "${project.engineMode.name}",
              "orientation": "${project.orientationMode.manifestValue}",
              "fullscreenMode": ${project.fullscreenMode},
              "customNotificationsCount": ${if (project.notificationConfig.enabled) project.notificationConfig.messages.size else 0},
              "hasCustomLogo": ${project.logoPath != null},
              "parsedTitle": "${parsed.title.escapeJson()}",
              "nativeNodesCount": ${parsed.nodes.size},
              "permissions": [$perms],
              "securityShields": [$guards]
            }
        """.trimIndent()
    }

    fun fs2EncryptBytes(plain: ByteArray, keyMaterial: String, customSalt: ByteArray? = null): ByteArray {
        val gz = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write(plain) }
        }.toByteArray()
        val salt = customSalt?.copyOf(16) ?: ByteArray(16).also { SecureRandom().nextBytes(it) }
        val keyBytes = keyMaterial.toByteArray(Charsets.UTF_8)
        val md = MessageDigest.getInstance("SHA-256")

        md.update(keyBytes)
        md.update(salt)
        md.update(gz)
        val macFull = md.digest()

        md.reset()
        md.update(keyBytes)
        md.update(salt)
        val baseKey = md.digest()

        val enc = ByteArray(gz.size)
        var offset = 0
        var blockIdx = 0
        while (offset < gz.size) {
            md.reset()
            md.update(baseKey)
            md.update((blockIdx and 0xFF).toByte())
            md.update(((blockIdx shr 8) and 0xFF).toByte())
            md.update(((blockIdx shr 16) and 0xFF).toByte())
            md.update(((blockIdx shr 24) and 0xFF).toByte())
            md.update(salt)
            val blockKey = md.digest()
            val chunk = minOf(32, gz.size - offset)
            for (j in 0 until chunk) {
                val idx = offset + j
                val prev = if (idx == 0) (salt[0].toInt() and 0xFF) else (enc[idx - 1].toInt() and 0xFF)
                val stream = (blockKey[j].toInt() and 0xFF) xor ((prev * 131 + idx) and 0xFF)
                enc[idx] = ((gz[idx].toInt() and 0xFF) xor stream).toByte()
            }
            offset += chunk
            blockIdx++
        }

        return ByteArrayOutputStream(28 + enc.size).apply {
            write('F'.code)
            write('S'.code)
            write('2'.code)
            write(1)
            write(salt)
            write(macFull, 0, 8)
            write(enc)
        }.toByteArray()
    }

    fun fs2DecryptBytes(data: ByteArray, keyMaterial: String): ByteArray? = runCatching {
        if (data.size < 28) return null
        if (data[0] != 'F'.code.toByte() || data[1] != 'S'.code.toByte() || data[2] != '2'.code.toByte() || data[3] != 1.toByte()) {
            return null
        }
        val salt = data.copyOfRange(4, 20)
        val expectedMac = data.copyOfRange(20, 28)
        val encLen = data.size - 28
        val gz = ByteArray(encLen)
        val keyBytes = keyMaterial.toByteArray(Charsets.UTF_8)
        val md = MessageDigest.getInstance("SHA-256")
        md.update(keyBytes)
        md.update(salt)
        val baseKey = md.digest()

        var offset = 0
        var blockIdx = 0
        while (offset < encLen) {
            md.reset()
            md.update(baseKey)
            md.update((blockIdx and 0xFF).toByte())
            md.update(((blockIdx shr 8) and 0xFF).toByte())
            md.update(((blockIdx shr 16) and 0xFF).toByte())
            md.update(((blockIdx shr 24) and 0xFF).toByte())
            md.update(salt)
            val blockKey = md.digest()
            val chunk = minOf(32, encLen - offset)
            for (j in 0 until chunk) {
                val idx = offset + j
                val prev = if (idx == 0) (salt[0].toInt() and 0xFF) else (data[28 + idx - 1].toInt() and 0xFF)
                val cipherByte = data[28 + idx].toInt() and 0xFF
                val stream = (blockKey[j].toInt() and 0xFF) xor ((prev * 131 + idx) and 0xFF)
                gz[idx] = (cipherByte xor stream).toByte()
            }
            offset += chunk
            blockIdx++
        }

        md.reset()
        md.update(keyBytes)
        md.update(salt)
        md.update(gz)
        val actualMac = md.digest()
        var diff = 0
        for (i in 0 until 8) {
            diff = diff or (actualMac[i].toInt() xor expectedMac[i].toInt())
        }
        if (diff != 0) return null
        GZIPInputStream(java.io.ByteArrayInputStream(gz)).use { it.readBytes() }
    }.getOrNull()

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun clearProjectExportDir(exportBaseDir: File) {
        if (!exportBaseDir.exists()) return
        exportBaseDir.listFiles()?.forEach { file ->
            if (file.isFile && file.extension.lowercase() in setOf("apk", "aab", "zip")) {
                runCatching { file.delete() }
            }
        }
    }

    private fun String.escapeJson(): String = buildString(length) {
        this@escapeJson.forEach { ch ->
            when {
                ch == '\\' -> append("\\\\")
                ch == '"' -> append("\\\"")
                ch == '\n' -> append("\\n")
                ch == '\r' -> append("\\r")
                ch == '\t' -> append("\\t")
                ch.code < 0x20 -> append("\\u%04x".format(ch.code))
                else -> append(ch)
            }
        }
    }
}

package com.example.model

import kotlinx.serialization.Serializable

enum class RenderEngineMode(val label: String) {
    NATIVE_COMPOSE("Native Compose"),
    HYBRID_BRIDGE("Exact HTML5 Native")
}

enum class ScreenOrientationMode(
    val manifestValue: String,
    val label: String,
    val labelBn: String
) {
    PORTRAIT("portrait", "Portrait", "পোর্ট্রেট"),
    LANDSCAPE("landscape", "Landscape", "ল্যান্ডস্কেপ"),
    SENSOR("unspecified", "Both (Auto)", "দুই রকমই (অটো)")
}

@Serializable
data class CustomAssetItem(
    val id: String,
    val fileName: String,
    val storedPath: String,
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L
)

enum class SourceLanguage(val labelEn: String, val labelBn: String, val defaultFileName: String) {
    HTML("HTML5 Multi-Page", "HTML5 মাল্টি-পেজ", "index.html"),
    WEBVIEW_URL("WebView Preset (URL)", "ওয়েবসাইট লিংক (WebView)", "index.html"),
    PHP_HYBRID("PHP + HTML", "PHP + HTML", "index.php")
}

data class SecurityOptionSpec(
    val id: String,
    val titleEn: String,
    val titleBn: String,
    val descriptionEn: String,
    val descriptionBn: String,
    val defaultEnabled: Boolean
)

object SecurityCatalog {
    val allOptions: List<SecurityOptionSpec> = listOf(
        SecurityOptionSpec(
            id = "OBFUSCATE_R8",
            titleEn = "R8 / ProGuard Code Obfuscation",
            titleBn = "R8 / ProGuard কোড অবফাসকেশন",
            descriptionEn = "Scrambles class/method names and strips debug logs in release APK & AAB.",
            descriptionBn = "রিলিজ APK ও AAB থেকে ক্লাস/মেথডের নাম গোপন করে ও ডিবাগ লগ মুছে ফেলে।",
            defaultEnabled = true
        ),
        SecurityOptionSpec(
            id = "ANTI_TAMPER_SIGNATURE",
            titleEn = "Anti-Tamper & Debugger Shield",
            titleBn = "অ্যান্টি-ট্যাম্পার ও ডিবাগার প্রটেকশন",
            descriptionEn = "Embeds signing-certificate SHA-256 check and blocks attached debuggers at runtime.",
            descriptionBn = "অ্যাপ মডিফাই বা রি-প্যাকেজিং শনাক্ত করে এবং ডিবাগার সংযুক্ত হলে ব্লক করে।",
            defaultEnabled = true
        ),
        SecurityOptionSpec(
            id = "ASSET_ENCRYPTION",
            titleEn = "Encrypted HTML / PHP & Assets",
            titleBn = "এনক্রিপ্টেড HTML / PHP ও অ্যাসেট",
            descriptionEn = "Encrypts bundled HTML/PHP and custom asset files inside the APK so source code cannot be unzipped.",
            descriptionBn = "APK আনজিপ করে কেউ যাতে আপনার HTML, PHP বা অ্যাসেট ফাইল চুরি করতে না পারে।",
            defaultEnabled = true
        ),
        SecurityOptionSpec(
            id = "NO_CLEARTEXT_BACKUP",
            titleEn = "Disable Backup & Cleartext HTTP",
            titleBn = "ব্যাকআপ ও অনিরাপদ HTTP বন্ধ",
            descriptionEn = "Sets allowBackup=false and enforces strict HTTPS-only traffic (enable only if all images & links use HTTPS).",
            descriptionBn = "ADB ব্যাকআপ বন্ধ করে ও শুধু HTTPS অনুমোদন করে (সব ছবি ও লিংক HTTPS হলে চালু করুন)।",
            defaultEnabled = false
        ),
        SecurityOptionSpec(
            id = "FLAG_SECURE_SCREEN",
            titleEn = "Block Screenshots & Screen Recording",
            titleBn = "স্ক্রিনশট ও স্ক্রিন-রেকর্ড ব্লক",
            descriptionEn = "Applies FLAG_SECURE to prevent unauthorized screenshots on sensitive screens.",
            descriptionBn = "গোপন স্ক্রিনের স্ক্রিনশট বা স্ক্রিন রেকর্ডিং নেওয়া থেকে বিরত রাখে।",
            defaultEnabled = false
        )
    )

    fun defaultEnabledIds(): Set<String> =
        allOptions.filter { it.defaultEnabled }.map { it.id }.toSet()

    fun allIds(): Set<String> =
        allOptions.map { it.id }.toSet()
}

@Serializable
enum class NotificationScheduleMode {
    INTERVAL,
    SPECIFIC_TIMES,
    RANDOM
}

@Serializable
data class CustomNotificationMessage(
    val id: String,
    val title: String,
    val body: String
)

@Serializable
data class AutoSenderRoomSchedule(
    val id: String,
    val matchName: String,
    val timeHHmm: String,
    val roomId: String,
    val roomPassword: String,
    val sendBeforeMinutes: Int = 0
)

@Serializable
data class CustomNotificationConfig(
    val enabled: Boolean = false,
    val senderName: String = "",
    val logoPath: String? = null,
    val scheduleMode: NotificationScheduleMode = NotificationScheduleMode.INTERVAL,
    val intervalMinutes: Int = 60,
    val randomMinMinutes: Int = 30,
    val randomMaxMinutes: Int = 180,
    val dailyTimes: List<String> = listOf("09:00", "20:00"),
    val messages: List<CustomNotificationMessage> = emptyList(),
    val adminPushEnabled: Boolean = false,
    val adminChannelId: String = "",
    val adminApiSecret: String = "",
    val adminCustomEndpoint: String = "",
    val adminPollSeconds: Int = 6,
    val adminAskConnectOnLaunch: Boolean = false,
    val adminDatabaseUrlOrCode: String = "",
    val autoSenderEnabled: Boolean = false,
    val autoSenderAdminPanelCode: String = "",
    val autoSenderFirebaseBaseUrl: String = "",
    val autoSenderMatchPath: String = "tournaments",
    val autoSenderLeadMinutes: Int = 0,
    val autoSenderTemplate: String = "🏆 {match} শুরু হতে যাচ্ছে!\n🆔 রুম আইডি: {roomId}\n🔑 পাসওয়ার্ড: {password}\n⏰ সময়: {time}",
    val autoSenderSchedules: List<AutoSenderRoomSchedule> = emptyList()
)

data class AppProject(
    val id: Long = 0L,
    val appName: String,
    val packageName: String,
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val htmlContent: String,
    val enabledPermissions: Set<String> = PermissionCatalog.essentialIds(),
    val accentColorHex: Long = 0xFF00DFAA,
    val engineMode: RenderEngineMode = RenderEngineMode.HYBRID_BRIDGE,
    val orientationMode: ScreenOrientationMode = ScreenOrientationMode.PORTRAIT,
    val fullscreenMode: Boolean = true,
    val importedFileName: String = "index.html",
    val logoPath: String? = null,
    val sourceLanguage: SourceLanguage = SourceLanguage.HTML,
    val phpEndpointUrl: String = "",
    val securityOptions: Set<String> = SecurityCatalog.defaultEnabledIds(),
    val customAssets: List<CustomAssetItem> = emptyList(),
    val notificationConfig: CustomNotificationConfig = CustomNotificationConfig(),
    val lastApkPath: String? = null,
    val lastAabPath: String? = null,
    val lastSourceZipPath: String? = null,
    val lastSmsSenderApkPath: String? = null,
    val lastBuildTimestamp: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class StarterTemplate(
    val id: String,
    val titleEn: String,
    val titleBn: String,
    val subtitleEn: String,
    val subtitleBn: String,
    val defaultAppName: String,
    val defaultPackageName: String,
    val accentColorHex: Long,
    val recommendedPermissions: Set<String>,
    val engineMode: RenderEngineMode,
    val sourceLanguage: SourceLanguage = SourceLanguage.HTML,
    val htmlContent: String
)

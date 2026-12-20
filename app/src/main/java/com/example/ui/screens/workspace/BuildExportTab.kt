package com.example.ui.screens.workspace

import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.LogoStorageHelper
import com.example.engine.PackageBuilderEngine
import com.example.engine.PremiumPlanManager
import com.example.engine.SubscriptionState
import com.example.model.AppProject
import com.example.model.ScreenOrientationMode
import com.example.model.SecurityCatalog
import com.example.ui.BuildUiState
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun BuildExportTab(
    project: AppProject,
    buildState: BuildUiState,
    subscription: SubscriptionState,
    strings: StudioStrings,
    language: AppLanguage,
    onOpenPremiumPlan: () -> Unit,
    onToggleSecurity: (String) -> Unit,
    onOrientationChange: (ScreenOrientationMode) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onBuildClick: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingSavePath by rememberSaveable { mutableStateOf<String?>(null) }
    val isBn = language == AppLanguage.BN

    fun handleUriPicked(uri: android.net.Uri?) {
        val path = pendingSavePath
        pendingSavePath = null
        if (uri != null && path != null) {
            scope.launch {
                val ok = PackageBuilderEngine.copyFileToUri(context, path, uri)
                val name = File(path).name
                onFeedback(
                    if (ok) {
                        if (isBn) "$name সফলভাবে সেভ হয়েছে!" else "Saved $name to device!"
                    } else {
                        if (isBn) "ফাইল সেভ করা যায়নি, আবার চেষ্টা করুন" else "Failed to save file"
                    }
                )
            }
        }
    }

    val createApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { handleUriPicked(it) }

    val createAabLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { handleUriPicked(it) }

    val createZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { handleUriPicked(it) }

    fun saveArtifact(path: String, mime: String, fallbackLauncher: androidx.activity.result.ActivityResultLauncher<String>) {
        val file = File(path)
        if (!file.exists()) {
            onFeedback(if (isBn) "আগে APK/AAB বিল্ড করুন" else "Build the package first")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            scope.launch {
                val res = PackageBuilderEngine.saveArtifactToDownloads(context, path, mime)
                res.onSuccess { savedRelPath ->
                    onFeedback(
                        if (isBn) "ডাউনলোড সম্পন্ন: $savedRelPath"
                        else "Downloaded to $savedRelPath"
                    )
                }.onFailure {
                    pendingSavePath = path
                    fallbackLauncher.launch(file.name)
                }
            }
        } else {
            pendingSavePath = path
            fallbackLauncher.launch(file.name)
        }
    }

    fun shareArtifact(path: String, mime: String) {
        val uri = PackageBuilderEngine.getShareUri(context, path)
        if (uri == null) {
            onFeedback(if (isBn) "আগে APK/AAB বিল্ড করুন" else "Build the package first")
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${File(path).name}"))
    }

    val isBuilding = buildState is BuildUiState.Building
    val matchingSuccess = (buildState as? BuildUiState.Success)?.takeIf { it.projectId == project.id }
    val apkPath = if (isBuilding || buildState is BuildUiState.Error) null else matchingSuccess?.result?.apkFile?.absolutePath ?: project.lastApkPath
    val smsSenderApkPath = if (isBuilding || buildState is BuildUiState.Error) null else matchingSuccess?.result?.smsSenderApkFile?.absolutePath ?: project.lastSmsSenderApkPath
    val aabPath = if (isBuilding || buildState is BuildUiState.Error) null else matchingSuccess?.result?.aabFile?.absolutePath ?: project.lastAabPath
    val zipPath = if (isBuilding || buildState is BuildUiState.Error) null else matchingSuccess?.result?.sourceZipFile?.absolutePath ?: project.lastSourceZipPath

    val logs = when (buildState) {
        is BuildUiState.Building -> buildState.logs
        is BuildUiState.Success -> buildState.result.buildLogs
        is BuildUiState.Error -> buildState.logs + "ERROR: ${buildState.message}"
        BuildUiState.Idle -> emptyList()
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // APK Security & Anti-Tamper Shield Card
            item(key = "security_shield") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${strings.securityShieldTitle} (${project.securityOptions.size}/${SecurityCatalog.allOptions.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = strings.securityShieldSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        SecurityCatalog.allOptions.forEach { sec ->
                            val enabled = sec.id in project.securityOptions
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onToggleSecurity(sec.id) }
                                    .padding(vertical = 6.dp, horizontal = 4.dp)
                                    .testTag("security_row_${sec.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isBn) sec.titleBn else sec.titleEn,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (isBn) sec.descriptionBn else sec.descriptionEn,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = enabled,
                                    onCheckedChange = { onToggleSecurity(sec.id) },
                                    modifier = Modifier.testTag("security_switch_${sec.id}")
                                )
                            }
                        }
                    }
                }
            }

            item(key = "build_header") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val customLogoBitmap = remember(project.logoPath) { LogoStorageHelper.loadBitmap(project.logoPath) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(project.accentColorHex).copy(alpha = 0.14f))
                                    .border(
                                        1.dp,
                                        if (customLogoBitmap != null) Color(0xFF00DFAA) else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(12.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (customLogoBitmap != null) {
                                    Image(
                                        bitmap = customLogoBitmap.asImageBitmap(),
                                        contentDescription = stringResource(R.string.cd_project_logo),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Android,
                                        contentDescription = null,
                                        tint = Color(project.accentColorHex),
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.buildAndExportTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (customLogoBitmap != null) {
                                        if (isBn) "কাস্টম লোগো APK-তে যুক্ত হবে ✓" else "Custom logo will be embedded in APK ✓"
                                    } else {
                                        if (isBn) "Design ট্যাব থেকে নিজের লোগো দিন" else "Upload a custom logo in Design tab"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (customLogoBitmap != null) Color(0xFF00DFAA) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = strings.buildAndExportSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val isPremiumActive = subscription.isPremiumActive()
                        val isTimeActiveOnly = subscription.isPremiumTimeActive()
                        val isQuotaExhausted = isTimeActiveOnly && subscription.isPremiumQuotaExhausted()
                        val isExpired = subscription.isExpired()
                        val planPillColor = when {
                            isPremiumActive -> Color(0xFF00DFAA)
                            isQuotaExhausted || isExpired -> MaterialTheme.colorScheme.error
                            else -> Color(0xFFFFC107)
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = planPillColor.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, planPillColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onOpenPremiumPlan)
                                .testTag("build_plan_status_pill")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WorkspacePremium,
                                    contentDescription = stringResource(R.string.cd_premium_plan),
                                    tint = planPillColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        isPremiumActive -> "${strings.planPremiumTitle} • ${subscription.remainingExportsOnPremium()}/${PremiumPlanManager.MAX_PREMIUM_EXPORTS} ${if (isBn) "এক্সপোর্ট বাকি" else "left"} • ${PremiumPlanManager.formatRemainingDuration(subscription.remainingMillis(), isBn)}"
                                        isQuotaExhausted -> if (isBn) {
                                            "প্রিমিয়াম ২০ এক্সপোর্ট শেষ (${subscription.premiumExportsUsed}/২০) — নতুন কী দিন"
                                        } else {
                                            "Premium 20-export limit finished (${subscription.premiumExportsUsed}/20) — Tap to renew"
                                        }
                                        isExpired -> if (isBn) "${strings.planExpiredTitle} — নতুন কী দিয়ে প্রিমিয়াম চালু করুন" else "${strings.planExpiredTitle} — Tap to renew Premium"
                                        else -> if (isBn) {
                                            "ফ্রি প্ল্যান: ${subscription.remainingExportsOnFree()}/${PremiumPlanManager.MAX_FREE_EXPORTS} এক্সপোর্ট বাকি • প্রিমিয়াম চালু করুন"
                                        } else {
                                            "Free Plan: ${subscription.remainingExportsOnFree()}/${PremiumPlanManager.MAX_FREE_EXPORTS} Exports Left • Upgrade"
                                        }
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = planPillColor
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${project.appName} v${project.versionName} (${project.versionCode}) • ${project.packageName}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${project.sourceLanguage.labelEn} • ${project.customAssets.size} Assets • ${project.enabledPermissions.size} Perms • ${project.notificationConfig.messages.size} Alerts • ${project.securityOptions.size} Shields",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (project.notificationConfig.adminPushEnabled) {
                                    Text(
                                        text = if (isBn) {
                                            "অ্যাডমিন এসএমএস চালু: নরমাল অ্যাপের সাথে 'এসএমএস সেন্ডার' APK-ও তৈরি হবে"
                                        } else {
                                            "Admin SMS active: Companion 'এসএমএস সেন্ডার' APK will also be built"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF00DFAA)
                                    )
                                }
                            }
                        }

                        Text(
                            text = strings.orientationLabel,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ScreenOrientationMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = project.orientationMode == mode,
                                    onClick = { onOrientationChange(mode) },
                                    label = {
                                        Text(if (isBn) mode.labelBn else mode.label, maxLines = 1)
                                    },
                                    modifier = Modifier.testTag("build_orientation_${mode.name}")
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onFullscreenChange(!project.fullscreenMode) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Fullscreen,
                                    contentDescription = stringResource(R.string.cd_fullscreen_toggle),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.fullscreenModeLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = strings.fullscreenModeHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = project.fullscreenMode,
                                    onCheckedChange = onFullscreenChange,
                                    modifier = Modifier.testTag("build_fullscreen_switch")
                                )
                            }
                        }

                        Button(
                            onClick = onBuildClick,
                            enabled = !isBuilding,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("build_export_button")
                        ) {
                            if (isBuilding) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(strings.buildingBtn)
                            } else {
                                Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(strings.startBuildBtn)
                            }
                        }
                    }
                }
            }

            if (logs.isNotEmpty()) {
                item(key = "build_logs") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A0F17)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Terminal, contentDescription = null, tint = Color(0xFF00DFAA), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = strings.buildLogsTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFF00DFAA)
                                )
                            }
                            logs.forEach { line ->
                                Text(
                                    text = line,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFD5E3F0)
                                )
                            }
                        }
                    }
                }
            }

            if (!apkPath.isNullOrBlank() && File(apkPath).exists()) {
                item(key = "export_apk") {
                    ExportArtifactCard(
                        icon = Icons.Filled.Android,
                        title = strings.downloadApk,
                        file = File(apkPath),
                        badgeText = "Installable Signed APK (DEX + v1/v2) • ${project.securityOptions.size} Shields",
                        accent = MaterialTheme.colorScheme.primary,
                        saveLabel = strings.saveToDevice,
                        shareLabel = strings.shareFile,
                        testTagPrefix = "apk",
                        onSave = {
                            saveArtifact(apkPath, "application/vnd.android.package-archive", createApkLauncher)
                        },
                        onShare = {
                            shareArtifact(apkPath, "application/vnd.android.package-archive")
                        }
                    )
                }
            }

            if (!smsSenderApkPath.isNullOrBlank() && File(smsSenderApkPath).exists()) {
                item(key = "export_sms_sender_apk") {
                    ExportArtifactCard(
                        icon = Icons.Filled.Android,
                        title = strings.downloadSmsSenderApk,
                        file = File(smsSenderApkPath),
                        badgeText = if (isBn) {
                            "অ্যাডমিন এসএমএস সেন্ডার • ইনস্টল করে এসএমএস লিখে Send দিন"
                        } else {
                            "Companion এসএমএস সেন্ডার • Open & tap Send to message all users"
                        },
                        accent = Color(0xFF00DFAA),
                        saveLabel = strings.saveToDevice,
                        shareLabel = strings.shareFile,
                        testTagPrefix = "sms_sender_apk",
                        onSave = {
                            saveArtifact(smsSenderApkPath, "application/vnd.android.package-archive", createApkLauncher)
                        },
                        onShare = {
                            shareArtifact(smsSenderApkPath, "application/vnd.android.package-archive")
                        }
                    )
                }
            }

            if (!aabPath.isNullOrBlank() && File(aabPath).exists()) {
                item(key = "export_aab") {
                    ExportArtifactCard(
                        icon = Icons.Filled.Inventory2,
                        title = strings.downloadAab,
                        file = File(aabPath),
                        badgeText = "Google Play Console AAB",
                        accent = MaterialTheme.colorScheme.tertiary,
                        saveLabel = strings.saveToDevice,
                        shareLabel = strings.shareFile,
                        testTagPrefix = "aab",
                        onSave = {
                            saveArtifact(aabPath, "application/octet-stream", createAabLauncher)
                        },
                        onShare = {
                            shareArtifact(aabPath, "application/octet-stream")
                        }
                    )
                }
            }

            if (!zipPath.isNullOrBlank() && File(zipPath).exists()) {
                item(key = "export_zip") {
                    ExportArtifactCard(
                        icon = Icons.Filled.FolderZip,
                        title = strings.exportGradleZip,
                        file = File(zipPath),
                        badgeText = "Kotlin + SecurityShield + ProGuard",
                        accent = MaterialTheme.colorScheme.secondary,
                        saveLabel = strings.saveToDevice,
                        shareLabel = strings.shareFile,
                        testTagPrefix = "zip",
                        onSave = {
                            saveArtifact(zipPath, "application/zip", createZipLauncher)
                        },
                        onShare = {
                            shareArtifact(zipPath, "application/zip")
                        }
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ExportArtifactCard(
    icon: ImageVector,
    title: String,
    file: File,
    badgeText: String,
    accent: Color,
    saveLabel: String,
    shareLabel: String,
    testTagPrefix: String,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    val sizeKb = (file.length() / 1024L).coerceAtLeast(1L)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${file.name} • $sizeKb KB",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = accent)
            }

            Surface(shape = RoundedCornerShape(8.dp), color = accent.copy(alpha = 0.16f)) {
                Text(
                    text = badgeText,
                    color = accent,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = onSave,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("${testTagPrefix}_save_button")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.cd_download_file), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(saveLabel)
                }
                OutlinedButton(
                    onClick = onShare,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("${testTagPrefix}_share_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.cd_share_file), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(shareLabel)
                }
            }
        }
    }
}

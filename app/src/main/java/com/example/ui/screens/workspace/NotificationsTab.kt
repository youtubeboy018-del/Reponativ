package com.example.ui.screens.workspace

import android.Manifest
import android.app.TimePickerDialog
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.AdminNotificationApi
import com.example.engine.LogoStorageHelper
import com.example.engine.NativeHardwareBridge
import com.example.model.AppProject
import com.example.model.CustomNotificationConfig
import com.example.model.CustomNotificationMessage
import com.example.model.NotificationScheduleMode
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationsTab(
    project: AppProject,
    strings: StudioStrings,
    language: AppLanguage,
    onUpdateConfig: (CustomNotificationConfig) -> Unit,
    onRegenerateAdminKeys: () -> Unit,
    onSendAdminPush: (title: String, body: String, onDone: (Result<String>) -> Unit) -> Unit,
    onPickNotifLogo: (Uri) -> Unit,
    onClearNotifLogo: () -> Unit,
    onInjectUserHtml: (String) -> Unit = {},
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val isBn = language == AppLanguage.BN
    val config = project.notificationConfig

    var senderDraft by remember(project.id) { mutableStateOf(config.senderName) }
    LaunchedEffect(config.senderName) {
        if (senderDraft != config.senderName) {
            senderDraft = config.senderName
        }
    }

    var intervalDraft by remember(project.id) { mutableStateOf(config.intervalMinutes.toString()) }
    LaunchedEffect(config.intervalMinutes) {
        val txt = config.intervalMinutes.toString()
        if (intervalDraft != txt) intervalDraft = txt
    }

    var randMinDraft by remember(project.id) { mutableStateOf(config.randomMinMinutes.toString()) }
    var randMaxDraft by remember(project.id) { mutableStateOf(config.randomMaxMinutes.toString()) }
    LaunchedEffect(config.randomMinMinutes, config.randomMaxMinutes) {
        randMinDraft = config.randomMinMinutes.toString()
        randMaxDraft = config.randomMaxMinutes.toString()
    }

    var msgTitleDraft by remember(project.id) { mutableStateOf("") }
    var msgBodyDraft by remember(project.id) { mutableStateOf("") }
    var previewIndex by remember(project.id) { mutableIntStateOf(0) }

    var showAdminSecret by remember(project.id) { mutableStateOf(false) }
    var customEndpointDraft by remember(project.id) { mutableStateOf(config.adminCustomEndpoint) }
    var lastSavedEndpoint by remember(project.id) { mutableStateOf(config.adminCustomEndpoint) }
    var pastedApiCodeDraft by remember(project.id) { mutableStateOf(config.adminDatabaseUrlOrCode) }
    var userAdminHtmlDraft by remember(project.id) { mutableStateOf("") }
    var livePushTitleDraft by remember(project.id) { mutableStateOf("") }
    var livePushBodyDraft by remember(project.id) { mutableStateOf("") }
    var isSendingLive by remember(project.id) { mutableStateOf(false) }
    var showFirebaseCodeDialog by remember(project.id) { mutableStateOf(false) }
    var firebaseCodeInputDraft by remember(project.id) { mutableStateOf("") }
    var firebaseDialogError by remember(project.id) { mutableStateOf<String?>(null) }
    var showAdvancedAdminTools by remember(project.id) { mutableStateOf(false) }
    var showAutoSenderDialog by remember(project.id) { mutableStateOf(false) }
    var showAutoGeneratedCodeDialog by remember(project.id) { mutableStateOf(false) }

    LaunchedEffect(config.adminCustomEndpoint) {
        if (config.adminCustomEndpoint != lastSavedEndpoint) {
            customEndpointDraft = config.adminCustomEndpoint
            lastSavedEndpoint = config.adminCustomEndpoint
        }
    }
    LaunchedEffect(config.adminDatabaseUrlOrCode) {
        if (config.adminDatabaseUrlOrCode.isNotEmpty() && pastedApiCodeDraft.isEmpty()) {
            pastedApiCodeDraft = config.adminDatabaseUrlOrCode
        }
    }
    val customEndpointCheck = remember(customEndpointDraft) {
        AdminNotificationApi.validateCustomEndpoint(customEndpointDraft)
    }
    LaunchedEffect(customEndpointDraft) {
        val trimmed = customEndpointDraft.trim()
        if (trimmed != lastSavedEndpoint && customEndpointCheck.isSuccess) {
            delay(350L)
            lastSavedEndpoint = trimmed
            onUpdateConfig(config.copy(adminCustomEndpoint = trimmed))
        }
    }

    val effectiveLogoPath = config.logoPath ?: project.logoPath
    val effectiveLogoBitmap = remember(effectiveLogoPath) { LogoStorageHelper.loadBitmap(effectiveLogoPath) }
    val accent = Color(project.accentColorHex)

    val notifLogoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickNotifLogo(uri)
    }

    val adminHtmlOpenLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.onSuccess { loaded ->
                if (loaded.isNotBlank()) {
                    userAdminHtmlDraft = AdminNotificationApi.injectIntoAdminPanelHtml(
                        existingAdminHtml = loaded,
                        project = project,
                        config = config,
                        customApiInput = pastedApiCodeDraft,
                        isBn = isBn
                    )
                    onFeedback(if (isBn) "অ্যাডমিন HTML আপলোড ও API কানেক্ট সম্পন্ন!" else "Admin HTML loaded & connected to API!")
                }
            }.onFailure {
                onFeedback(if (isBn) "ফাইল পড়া যায়নি" else "Failed to read HTML file")
            }
        }
    }

    val adminHtmlSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null && userAdminHtmlDraft.isNotBlank()) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(userAdminHtmlDraft.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                onFeedback(if (isBn) "অ্যাডমিন HTML সেভ হয়েছে!" else "Connected Admin HTML saved!")
            }.onFailure {
                onFeedback(if (isBn) "সেভ করা যায়নি" else "Failed to save HTML file")
            }
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val previewMsg = config.messages.getOrNull(previewIndex % config.messages.size.coerceAtLeast(1))
            val sender = config.senderName.ifBlank { project.appName }
            NativeHardwareBridge.sendNotification(
                context = context,
                title = previewMsg?.title ?: sender,
                message = previewMsg?.body ?: (if (isBn) "টেস্ট নোটিফিকেশন সফল!" else "Test custom notification works!"),
                largeIcon = effectiveLogoBitmap,
                subText = sender
            )
            onFeedback(if (isBn) "টেস্ট নোটিফিকেশন পাঠানো হয়েছে!" else "Test notification dispatched!")
        } else {
            onFeedback(if (isBn) "নোটিফিকেশন পারমিশন দিন" else "Please allow Notifications permission")
        }
    }

    fun sendTestNotificationNow() {
        val sender = config.senderName.ifBlank { project.appName }
        val previewMsg = if (config.messages.isNotEmpty()) {
            config.messages[previewIndex % config.messages.size]
        } else null
        val title = previewMsg?.title?.ifBlank { sender } ?: sender
        val body = previewMsg?.body?.ifBlank {
            if (isBn) "হ্যালো! আপনার অ্যাপ থেকে কাস্টম নোটিফিকেশন।" else "Hello! Custom alert from your native app."
        } ?: (if (isBn) "হ্যালো! আপনার অ্যাপ থেকে কাস্টম নোটিফিকেশন।" else "Hello! Custom alert from your native app.")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NativeHardwareBridge.hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        val ok = NativeHardwareBridge.sendNotification(
            context = context,
            title = title,
            message = body,
            largeIcon = effectiveLogoBitmap,
            subText = sender
        )
        onFeedback(
            if (ok) {
                if (isBn) "টেস্ট নোটিফিকেশন পাঠানো হয়েছে!" else "Test notification dispatched!"
            } else {
                if (isBn) "নোটিফিকেশন পাঠানো যায়নি" else "Unable to dispatch notification"
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Enable & Hero Card
            item(key = "notif_enable_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (config.enabled) accent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(18.dp)
                        )
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    tint = accent
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.notifHeaderTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${config.messages.size} ${if (isBn) "টি মেসেজ" else "messages"} • ${config.scheduleMode.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                            }
                            Switch(
                                checked = config.enabled,
                                onCheckedChange = { enabled ->
                                    onUpdateConfig(config.copy(enabled = enabled))
                                    onFeedback(
                                        if (enabled) {
                                            if (isBn) "কাস্টম নোটিফিকেশন চালু হয়েছে" else "Custom notifications enabled"
                                        } else {
                                            if (isBn) "নোটিফিকেশন বন্ধ করা হয়েছে" else "Custom notifications paused"
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("notif_master_switch")
                            )
                        }

                        Text(
                            text = strings.notifHeaderSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        AnimatedVisibility(visible = config.enabled) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = accent.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.VerifiedUser,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = strings.notifAutoPermHint,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Live Online Admin Notification Card ("অ্যাডমিন নোটিফিকেশন")
            item(key = "notif_admin_push_card") {
                val ensuredAdmin = remember(config) { AdminNotificationApi.ensureCredentials(config) }
                val activeEndpoint = remember(ensuredAdmin, customEndpointDraft, customEndpointCheck.isSuccess) {
                    val draftTrimmed = customEndpointDraft.trim()
                    if (draftTrimmed.isNotEmpty() && customEndpointCheck.isSuccess) {
                        draftTrimmed
                    } else {
                        AdminNotificationApi.resolveEndpoint(ensuredAdmin)
                    }
                }
                val maskedSecret = if (showAdminSecret) {
                    ensuredAdmin.adminApiSecret
                } else {
                    val raw = ensuredAdmin.adminApiSecret
                    if (raw.length > 10) "${raw.take(8)}••••••••••••••••${raw.takeLast(4)}" else "••••••••••••"
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (config.adminPushEnabled) accent else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(18.dp)
                        )
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Campaign,
                                    contentDescription = null,
                                    tint = accent
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.notifAdminTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = strings.notifAdminSecurityBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                            }
                            Switch(
                                checked = config.adminPushEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        firebaseCodeInputDraft = config.adminDatabaseUrlOrCode.ifBlank { config.adminCustomEndpoint }
                                        firebaseDialogError = null
                                        showFirebaseCodeDialog = true
                                    } else {
                                        onUpdateConfig(config.copy(adminPushEnabled = false))
                                        onFeedback(
                                            if (isBn) "অ্যাডমিন এসএমএস বন্ধ করা হয়েছে" else "Admin SMS paused"
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("notif_admin_switch")
                            )
                        }

                        Text(
                            text = strings.notifAdminSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (!config.adminPushEnabled) {
                            Button(
                                onClick = {
                                    firebaseCodeInputDraft = config.adminDatabaseUrlOrCode.ifBlank { config.adminCustomEndpoint }
                                    firebaseDialogError = null
                                    showFirebaseCodeDialog = true
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("admin_sms_setup_button")
                            ) {
                                Icon(Icons.Filled.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (isBn) "অ্যাডমিন এসএমএস চালু করুন (Firebase কোড দিন)"
                                    else "Enable Admin SMS (Enter Firebase Code)"
                                )
                            }
                        }

                        AnimatedVisibility(visible = config.adminPushEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                // Clean Connected Firebase + Companion "এসএমএস সেন্ডার" Summary Card
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color(0xFF00DFAA).copy(alpha = 0.12f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, Color(0xFF00DFAA).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = null,
                                                tint = Color(0xFF00DFAA),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = if (isBn) {
                                                    "Firebase কানেক্টেড • এক্সপোর্ট করলে 'এসএমএস সেন্ডার' অ্যাপ পাবেন"
                                                } else {
                                                    "Firebase Connected • 'এসএমএস সেন্ডার' APK Ready on Export"
                                                },
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Text(
                                            text = activeEndpoint,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "ধাপ: 'APK ও AAB' ট্যাব থেকে বিল্ড করলে আপনার মূল অ্যাপের সাথে 'এসএমএস সেন্ডার' অ্যাপও পাবেন। সেটি ইনস্টল করে এসএমএস লিখে Send দিলেই সবার কাছে চলে যাবে।"
                                            } else {
                                                "Next: Build in 'APK & AAB' tab to download both your main APK and the companion 'এসএমএস সেন্ডার' APK."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                firebaseCodeInputDraft = config.adminDatabaseUrlOrCode.ifBlank { config.adminCustomEndpoint }
                                                firebaseDialogError = null
                                                showFirebaseCodeDialog = true
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("admin_sms_edit_firebase_button")
                                        ) {
                                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (isBn) "Firebase কোড পরিবর্তন করুন" else "Change Firebase Code")
                                        }
                                    }
                                }

                                // Expandable Advanced & Optional Web HTML Tools
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { showAdvancedAdminTools = !showAdvancedAdminTools }
                                        .testTag("admin_sms_advanced_toggle")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (isBn) "অ্যাডভান্সড সেটিংস ও ওয়েব HTML (ঐচ্ছিক)" else "Advanced Settings & Web HTML (Optional)",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Icon(
                                            imageVector = if (showAdvancedAdminTools) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                            contentDescription = null
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = showAdvancedAdminTools) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                // Endpoint Card
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = strings.notifAdminEndpointLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = accent,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = activeEndpoint,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                clipboardManager.setText(AnnotatedString(activeEndpoint))
                                                onFeedback(if (isBn) "API এন্ডপয়েন্ট কপি হয়েছে!" else "API endpoint copied!")
                                            },
                                            modifier = Modifier.testTag("admin_copy_endpoint_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentCopy,
                                                contentDescription = stringResource(R.string.cd_copy_api_endpoint),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                // Channel ID & Secret Key Card
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${strings.notifAdminChannelLabel}: ${ensuredAdmin.adminChannelId}",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Icon(
                                                imageVector = Icons.Filled.Lock,
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = strings.notifAdminSecretLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = maskedSecret,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = { showAdminSecret = !showAdminSecret },
                                                modifier = Modifier.testTag("admin_toggle_secret_button")
                                            ) {
                                                Icon(
                                                    imageVector = if (showAdminSecret) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                    contentDescription = stringResource(R.string.cd_toggle_secret_visibility),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    clipboardManager.setText(AnnotatedString(ensuredAdmin.adminApiSecret))
                                                    onFeedback(if (isBn) "সিক্রেট API কী কপি হয়েছে!" else "Secret API key copied!")
                                                },
                                                modifier = Modifier.testTag("admin_copy_secret_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.ContentCopy,
                                                    contentDescription = stringResource(R.string.cd_copy_api_secret),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    onRegenerateAdminKeys()
                                                    onFeedback(if (isBn) "নতুন API কী তৈরি হয়েছে! পরিবর্তন সেভ রাখতে APK আবার বিল্ড করুন।" else "New API keys generated! Rebuild APK to sync.")
                                                },
                                                modifier = Modifier.testTag("admin_regenerate_keys_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Refresh,
                                                    contentDescription = stringResource(R.string.cd_regenerate_api_keys),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Startup Database / Firebase Yes/No Confirmation Switch
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Storage,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (isBn) "অ্যাপ চালুর সময় Firebase / ডাটাবেস জিজ্ঞাসা" else "Ask Firebase / Database Connect on Launch",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = if (isBn) {
                                                    "অ্যাপ ওপেন করলে Yes/No দেখাবে — Yes দিলে ডাটাবেস ও পুশ চালু হবে"
                                                } else {
                                                    "Shows a Yes/No popup at startup; database & push activate after Yes"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Switch(
                                            checked = config.adminAskConnectOnLaunch,
                                            onCheckedChange = { ask ->
                                                onUpdateConfig(config.copy(adminAskConnectOnLaunch = ask))
                                                onFeedback(
                                                    if (ask) {
                                                        if (isBn) "লঞ্চের সময় ডাটাবেস কানেক্ট Yes/No চালু" else "Startup DB connect prompt enabled"
                                                    } else {
                                                        if (isBn) "লঞ্চে অটো-কানেক্ট চালু" else "Auto-connect on launch enabled"
                                                    }
                                                )
                                            },
                                            modifier = Modifier.testTag("admin_ask_connect_switch")
                                        )
                                    }
                                }

                                // Optional Custom HTTPS / Firebase URL
                                OutlinedTextField(
                                    value = customEndpointDraft,
                                    onValueChange = { customEndpointDraft = it },
                                    label = { Text(strings.notifAdminCustomServerLabel) },
                                    placeholder = { Text(strings.notifAdminCustomServerHint) },
                                    isError = customEndpointDraft.isNotBlank() && customEndpointCheck.isFailure,
                                    supportingText = customEndpointCheck.exceptionOrNull()?.let { err ->
                                        { Text(err.message ?: "HTTPS URL required", color = MaterialTheme.colorScheme.error) }
                                    },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("admin_custom_endpoint_input")
                                )

                                // Paste Firebase URL / API Code / Config Snippet Box
                                OutlinedTextField(
                                    value = pastedApiCodeDraft,
                                    onValueChange = { pastedApiCodeDraft = it },
                                    label = {
                                        Text(
                                            if (isBn) "Firebase কনফিগ বা API কোড পেস্ট করুন (ঐচ্ছিক)" else "Paste Firebase Config or API Code (Optional)"
                                        )
                                    },
                                    placeholder = {
                                        Text(
                                            if (isBn) "https://your-db.firebaseio.com বা API JSON কোড পেস্ট করে Apply চাপুন" else "Paste Firebase databaseURL or API JSON snippet & tap Apply"
                                        )
                                    },
                                    minLines = 2,
                                    maxLines = 4,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("admin_api_code_paste_input")
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            val updated = AdminNotificationApi.applyPastedApiCodeToConfig(config, pastedApiCodeDraft)
                                                .copy(adminPushEnabled = true)
                                            onUpdateConfig(updated)
                                            customEndpointDraft = updated.adminCustomEndpoint
                                            lastSavedEndpoint = updated.adminCustomEndpoint
                                            onFeedback(if (isBn) "API কোড / Firebase URL সেট হয়েছে!" else "API code / Firebase URL applied!")
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("admin_apply_api_code_button")
                                    ) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isBn) "API কোড সেট করুন" else "Apply API Code", maxLines = 1)
                                    }

                                    Button(
                                        onClick = {
                                            val synced = if (pastedApiCodeDraft.isNotBlank()) {
                                                AdminNotificationApi.applyPastedApiCodeToConfig(config, pastedApiCodeDraft)
                                                    .copy(adminPushEnabled = true)
                                            } else {
                                                ensuredAdmin.copy(adminPushEnabled = true)
                                            }
                                            onUpdateConfig(synced)
                                            val injected = AdminNotificationApi.injectIntoUserPanelHtml(
                                                existingHtml = project.htmlContent,
                                                project = project,
                                                config = synced,
                                                customApiInput = pastedApiCodeDraft,
                                                isBn = isBn
                                            )
                                            onInjectUserHtml(injected)
                                            onFeedback(
                                                if (isBn) "আপনার ইউজার HTML-এ পুশ নোটিফিকেশন API যুক্ত হয়েছে!" else "Push notification API added to your User HTML!"
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("admin_inject_user_html_button")
                                    ) {
                                        Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isBn) "ইউজার HTML-এ বসান" else "Add to User HTML", maxLines = 1)
                                    }
                                }

                                // Auto built-in receiver info
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = accent.copy(alpha = 0.12f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.VerifiedUser,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = strings.notifAdminAutoBuiltNote,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                // Copy Admin Panel HTML, User Panel HTML, API JSON Buttons
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Button(
                                        onClick = {
                                            val adminHtml = AdminNotificationApi.generateAdminPanelHtml(project, ensuredAdmin, isBn)
                                            clipboardManager.setText(AnnotatedString(adminHtml))
                                            onFeedback(if (isBn) "অ্যাডমিন প্যানেল HTML কপি হয়েছে!" else "Admin Panel HTML copied!")
                                        },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("admin_copy_admin_html_button")
                                    ) {
                                        Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.notifAdminCopyAdminHtmlBtn, maxLines = 1)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            val userHtml = AdminNotificationApi.generateUserPanelHtmlSnippet(project, ensuredAdmin, isBn)
                                            clipboardManager.setText(AnnotatedString(userHtml))
                                            onFeedback(if (isBn) "ইউজার প্যানেল HTML কোড কপি হয়েছে!" else "User Panel HTML code copied!")
                                        },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("admin_copy_user_html_button")
                                    ) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.notifAdminCopyUserHtmlBtn, maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val jsonCfg = AdminNotificationApi.generateRawApiConfigJson(ensuredAdmin)
                                            clipboardManager.setText(AnnotatedString(jsonCfg))
                                            onFeedback(if (isBn) "API JSON কনফিগ কপি হয়েছে!" else "API JSON config copied!")
                                        },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("admin_copy_json_button")
                                    ) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.notifAdminCopyJsonBtn, maxLines = 1)
                                    }
                                }

                                // Connect User's Own Admin Panel HTML File / Snippet
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = if (isBn) "আপনার নিজের অ্যাডমিন প্যানেল HTML কানেক্ট করুন" else "Connect Your Own Admin Panel HTML",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = accent
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "অ্যাডমিন প্যানেল HTML আপলোড বা পেস্ট করলে ডাটাবেস/API অটো যুক্ত হবে—ওখান থেকে ডাটা বা নোটিফিকেশন দিলে ইউজার অ্যাপে চলে যাবে।"
                                            } else {
                                                "Upload or paste your Admin Panel HTML to auto-connect the encrypted push & database broadcast widget."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    adminHtmlOpenLauncher.launch(arrayOf("text/html", "text/plain", "*/*"))
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("admin_upload_admin_html_button")
                                            ) {
                                                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(17.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (isBn) "HTML আপলোড" else "Upload HTML", maxLines = 1)
                                            }
                                            FilledTonalButton(
                                                onClick = {
                                                    userAdminHtmlDraft = AdminNotificationApi.injectIntoAdminPanelHtml(
                                                        existingAdminHtml = userAdminHtmlDraft,
                                                        project = project,
                                                        config = ensuredAdmin,
                                                        customApiInput = pastedApiCodeDraft,
                                                        isBn = isBn
                                                    )
                                                    onFeedback(if (isBn) "অ্যাডমিন HTML-এ API কানেক্ট হয়েছে!" else "Admin HTML connected to API!")
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("admin_inject_admin_html_button")
                                            ) {
                                                Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(17.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (isBn) "API কানেক্ট" else "Connect API", maxLines = 1)
                                            }
                                        }
                                        OutlinedTextField(
                                            value = userAdminHtmlDraft,
                                            onValueChange = { userAdminHtmlDraft = it },
                                            label = { Text(if (isBn) "অ্যাডমিন প্যানেল HTML কোড" else "Admin Panel HTML Code") },
                                            placeholder = { Text(if (isBn) "আপনার অ্যাডমিন HTML কোড এখানে পেস্ট বা আপলোড করুন..." else "Paste or upload your Admin Panel HTML here...") },
                                            minLines = 2,
                                            maxLines = 4,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("admin_html_connector_input")
                                        )
                                        AnimatedVisibility(visible = userAdminHtmlDraft.isNotBlank()) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        clipboardManager.setText(AnnotatedString(userAdminHtmlDraft))
                                                        onFeedback(if (isBn) "কানেক্টেড অ্যাডমিন HTML কপি হয়েছে!" else "Connected Admin HTML copied!")
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("admin_copy_connected_html_button")
                                                ) {
                                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(if (isBn) "কপি HTML" else "Copy HTML", maxLines = 1)
                                                }
                                                Button(
                                                    onClick = {
                                                        adminHtmlSaveLauncher.launch("${project.appName.replace(" ", "_")}_admin_connected.html")
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("admin_save_connected_html_button")
                                                ) {
                                                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(17.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(if (isBn) "সেভ .html" else "Save .html", maxLines = 1)
                                                }
                                            }
                                        }
                                    }
                                }

                                // Direct Live Broadcast Composer
                                Text(
                                    text = strings.notifAdminLiveSendHeader,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                OutlinedTextField(
                                    value = livePushTitleDraft,
                                    onValueChange = { livePushTitleDraft = it },
                                    label = { Text(strings.notifTitleHint) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("admin_live_title_input")
                                )
                                OutlinedTextField(
                                    value = livePushBodyDraft,
                                    onValueChange = { livePushBodyDraft = it },
                                    label = { Text(strings.notifBodyHint) },
                                    minLines = 2,
                                    maxLines = 4,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("admin_live_body_input")
                                )
                                Button(
                                    enabled = !isSendingLive,
                                    onClick = {
                                        val cleanTitle = livePushTitleDraft.trim().ifBlank { senderDraft.ifBlank { project.appName } }
                                        val cleanBody = livePushBodyDraft.trim()
                                        if (cleanBody.isBlank() && livePushTitleDraft.isBlank()) {
                                            onFeedback(if (isBn) "লাইভ নোটিফিকেশনের লেখা দিন" else "Enter title or message text")
                                            return@Button
                                        }
                                        isSendingLive = true
                                        onSendAdminPush(cleanTitle, cleanBody) { res ->
                                            isSendingLive = false
                                            res.onSuccess { status ->
                                                livePushTitleDraft = ""
                                                livePushBodyDraft = ""
                                                onFeedback(
                                                    if (isBn) "সব অনলাইন ইউজারের কাছে পাঠানো হয়েছে ($status)!"
                                                    else "Broadcast sent to online users ($status)!"
                                                )
                                            }.onFailure { err ->
                                                onFeedback(
                                                    if (isBn) "পাঠানো যায়নি: ${err.message}"
                                                    else "Send failed: ${err.message}"
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("admin_live_send_button")
                                ) {
                                    if (isSendingLive) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(strings.notifAdminSendNowBtn)
                                }
                                    } // end AnimatedVisibility(showAdvancedAdminTools) Column
                                } // end AnimatedVisibility(showAdvancedAdminTools)
                            }
                        }
                    }
                }
            }

            // Automatic Message Custom Code Generator Card (Targeted Admin & AI-friendly SDK)
            item(key = "notif_auto_sender_card") {
                AutoSenderCard(
                    project = project,
                    config = config,
                    projectId = project.id,
                    accent = accent,
                    isBn = isBn,
                    onOpenCodeDialog = { showAutoSenderDialog = true },
                    onOpenGeneratedCodeDialog = { showAutoGeneratedCodeDialog = true },
                    onInjectUserHtml = onInjectUserHtml,
                    onUpdateConfig = onUpdateConfig,
                    onFeedback = onFeedback
                )
            }

            // Realistic Live Notification Preview Card
            item(key = "notif_preview_card") {
                val senderDisplay = senderDraft.ifBlank { project.appName }
                val activeMsg = if (config.messages.isNotEmpty()) {
                    config.messages[previewIndex % config.messages.size]
                } else null
                val previewTitle = activeMsg?.title?.ifBlank { senderDisplay }
                    ?: (if (isBn) "$senderDisplay থেকে নতুন আপডেট" else "New update from $senderDisplay")
                val previewBody = activeMsg?.body?.ifBlank { strings.notifEmptyMessagesHint }
                    ?: (if (isBn) "নিচে আপনার মেসেজ লিখলে এখানে হুবহু অ্যান্ড্রয়েড প্রিভিউ দেখতে পাবেন।"
                    else "Add your messages below to preview how users will see them.")

                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141A24)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFF283345), RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.notifPreviewTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = accent,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (config.messages.size > 1) {
                                    OutlinedButton(
                                        onClick = { previewIndex = (previewIndex + 1) % config.messages.size },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("${(previewIndex % config.messages.size) + 1}/${config.messages.size}", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                FilledTonalButton(
                                    onClick = ::sendTestNotificationNow,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("notif_test_now_button")
                                ) {
                                    Icon(
                                        Icons.Filled.NotificationsActive,
                                        contentDescription = stringResource(R.string.cd_test_notification),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.notifTestNowBtn, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        // Simulated System Notification Banner
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF1E2634),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color(0xFF334157), RoundedCornerShape(16.dp))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(accent),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.NotificationsActive,
                                                contentDescription = null,
                                                tint = Color(0xFF002219),
                                                modifier = Modifier.size(10.dp)
                                            )
                                        }
                                        Text(
                                            text = "$senderDisplay • now",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFB4C2D6),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = previewTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = previewBody,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFD2DCEB),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(accent.copy(alpha = 0.2f))
                                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (effectiveLogoBitmap != null) {
                                        Image(
                                            bitmap = effectiveLogoBitmap.asImageBitmap(),
                                            contentDescription = strings.notifLogoLabel,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.NotificationsActive,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Notification Logo & Sender Name Card
            item(key = "notif_identity_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = strings.notifLogoLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(accent.copy(alpha = 0.15f))
                                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (effectiveLogoBitmap != null) {
                                    Image(
                                        bitmap = effectiveLogoBitmap.asImageBitmap(),
                                        contentDescription = strings.notifLogoLabel,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.NotificationsActive,
                                        contentDescription = null,
                                        tint = accent
                                    )
                                }
                            }

                            Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        notifLogoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("notif_pick_logo_button")
                                ) {
                                    Icon(
                                        Icons.Filled.AddPhotoAlternate,
                                        contentDescription = stringResource(R.string.cd_pick_notif_logo),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.notifPickLogo, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                if (config.logoPath != null) {
                                    OutlinedButton(
                                        onClick = {
                                            onClearNotifLogo()
                                            onFeedback(if (isBn) "অ্যাপ লোগো ব্যবহার হচ্ছে" else "Using app launcher logo")
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Filled.Restore, contentDescription = strings.notifUseAppLogo, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = senderDraft,
                            onValueChange = {
                                senderDraft = it.take(36)
                                onUpdateConfig(config.copy(senderName = senderDraft))
                            },
                            label = { Text(strings.notifSenderLabel) },
                            placeholder = { Text(project.appName) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notif_sender_name_input")
                        )
                    }
                }
            }

            // Timing & Schedule Mode Card
            item(key = "notif_schedule_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = strings.notifScheduleTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = config.scheduleMode == NotificationScheduleMode.INTERVAL,
                                onClick = { onUpdateConfig(config.copy(scheduleMode = NotificationScheduleMode.INTERVAL)) },
                                leadingIcon = { Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(strings.notifModeInterval) },
                                modifier = Modifier.testTag("notif_mode_interval")
                            )
                            FilterChip(
                                selected = config.scheduleMode == NotificationScheduleMode.SPECIFIC_TIMES,
                                onClick = { onUpdateConfig(config.copy(scheduleMode = NotificationScheduleMode.SPECIFIC_TIMES)) },
                                leadingIcon = { Icon(Icons.Filled.AccessTime, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(strings.notifModeTimes) },
                                modifier = Modifier.testTag("notif_mode_times")
                            )
                            FilterChip(
                                selected = config.scheduleMode == NotificationScheduleMode.RANDOM,
                                onClick = { onUpdateConfig(config.copy(scheduleMode = NotificationScheduleMode.RANDOM)) },
                                leadingIcon = { Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(strings.notifModeRandom) },
                                modifier = Modifier.testTag("notif_mode_random")
                            )
                        }

                        when (config.scheduleMode) {
                            NotificationScheduleMode.INTERVAL -> {
                                val presets = listOf(
                                    15 to "15m",
                                    30 to "30m",
                                    60 to "1h",
                                    120 to "2h",
                                    240 to "4h",
                                    360 to "6h",
                                    720 to "12h",
                                    1440 to "24h"
                                )
                                Text(strings.notifIntervalLabel, style = MaterialTheme.typography.labelLarge)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    presets.forEach { (mins, label) ->
                                        FilterChip(
                                            selected = config.intervalMinutes == mins,
                                            onClick = {
                                                intervalDraft = mins.toString()
                                                onUpdateConfig(config.copy(intervalMinutes = mins))
                                            },
                                            label = { Text(label) }
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = intervalDraft,
                                    onValueChange = { raw ->
                                        val digits = raw.filter { it.isDigit() }.take(5)
                                        intervalDraft = digits
                                        val parsed = digits.toIntOrNull()
                                        if (parsed != null && parsed >= 5) {
                                            onUpdateConfig(config.copy(intervalMinutes = parsed))
                                        }
                                    },
                                    label = { Text(strings.notifIntervalLabel) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            NotificationScheduleMode.SPECIFIC_TIMES -> {
                                Text(strings.notifDailyTimesLabel, style = MaterialTheme.typography.labelLarge)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    config.dailyTimes.sorted().forEach { timeStr ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    val next = config.dailyTimes.filterNot { it == timeStr }
                                                    onUpdateConfig(config.copy(dailyTimes = next))
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = timeStr,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = strings.deleteBtn,
                                                    modifier = Modifier.size(14.dp),
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }

                                    FilledTonalButton(
                                        onClick = {
                                            TimePickerDialog(
                                                context,
                                                { _, hour, minute ->
                                                    val formatted = String.format(Locale.US, "%02d:%02d", hour, minute)
                                                    val updated = (config.dailyTimes + formatted).distinct().sorted()
                                                    onUpdateConfig(config.copy(dailyTimes = updated))
                                                },
                                                9,
                                                0,
                                                true
                                            ).show()
                                        },
                                        modifier = Modifier.height(38.dp)
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(strings.notifAddTimeBtn)
                                    }
                                }

                                val quickTimes = listOf("08:00", "12:00", "16:00", "20:00", "22:00")
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    quickTimes.forEach { preset ->
                                        val exists = preset in config.dailyTimes
                                        FilterChip(
                                            selected = exists,
                                            onClick = {
                                                val updated = if (exists) {
                                                    config.dailyTimes.filterNot { it == preset }
                                                } else {
                                                    (config.dailyTimes + preset).distinct().sorted()
                                                }
                                                onUpdateConfig(config.copy(dailyTimes = updated))
                                            },
                                            label = { Text(preset, fontFamily = JetBrainsMonoFontFamily) }
                                        )
                                    }
                                }
                            }

                            NotificationScheduleMode.RANDOM -> {
                                Text(strings.notifRandomRangeLabel, style = MaterialTheme.typography.labelLarge)
                                val randPresets = listOf(
                                    (15 to 60) to "15m – 1h",
                                    (30 to 180) to "30m – 3h",
                                    (60 to 360) to "1h – 6h",
                                    (120 to 720) to "2h – 12h"
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    randPresets.forEach { (pair, label) ->
                                        FilterChip(
                                            selected = config.randomMinMinutes == pair.first && config.randomMaxMinutes == pair.second,
                                            onClick = {
                                                randMinDraft = pair.first.toString()
                                                randMaxDraft = pair.second.toString()
                                                onUpdateConfig(
                                                    config.copy(
                                                        randomMinMinutes = pair.first,
                                                        randomMaxMinutes = pair.second
                                                    )
                                                )
                                            },
                                            label = { Text(label) }
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = randMinDraft,
                                        onValueChange = { raw ->
                                            val digits = raw.filter { it.isDigit() }.take(5)
                                            randMinDraft = digits
                                            val minVal = digits.toIntOrNull()
                                            if (minVal != null && minVal >= 5) {
                                                onUpdateConfig(
                                                    config.copy(
                                                        randomMinMinutes = minVal,
                                                        randomMaxMinutes = maxOf(minVal + 5, config.randomMaxMinutes)
                                                    )
                                                )
                                            }
                                        },
                                        label = { Text(if (isBn) "সর্বনিম্ন (মিনিট)" else "Min (Minutes)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = randMaxDraft,
                                        onValueChange = { raw ->
                                            val digits = raw.filter { it.isDigit() }.take(5)
                                            randMaxDraft = digits
                                            val maxVal = digits.toIntOrNull()
                                            if (maxVal != null && maxVal > config.randomMinMinutes) {
                                                onUpdateConfig(config.copy(randomMaxMinutes = maxVal))
                                            }
                                        },
                                        label = { Text(if (isBn) "সর্বোচ্চ (মিনিট)" else "Max (Minutes)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Text(
                                    text = if (isBn) {
                                        "র‍্যান্ডম মোড চালু: প্রতি ${config.randomMinMinutes} থেকে ${config.randomMaxMinutes} মিনিটের মধ্যে যেকোনো সময়ে নিচের মেসেজগুলো র‍্যান্ডমলি ইউজারের কাছে যাবে।"
                                    } else {
                                        "Random Auto: picks a random delay between ${config.randomMinMinutes}–${config.randomMaxMinutes} min and rotates randomly through all messages below."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // Message Composer & List Card
            item(key = "notif_messages_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.notifMessagesTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            NodeCountChip("${config.messages.size}")
                        }

                        // Quick sample starter templates
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val samples = if (isBn) {
                                listOf(
                                    "নতুন আপডেট!" to "আজকের বিশেষ ফিচার ও আপডেটগুলো এক্ষুনি দেখে নিন।",
                                    "দৈনিক রিমাইন্ডার" to "অ্যাপে ফিরে এসে আপনার আজকের কাজগুলো সম্পূর্ণ করুন!",
                                    "স্পেশাল অফার 🎉" to "আপনার জন্য রয়েছে দারুণ সুযোগ—মিস করবেন না!"
                                )
                            } else {
                                listOf(
                                    "New Update!" to "Check out today's fresh content inside the app.",
                                    "Daily Reminder" to "Tap to open and continue right where you left off!",
                                    "Special Offer 🎉" to "Exclusive deal waiting for you right now!"
                                )
                            }
                            samples.forEach { (sTitle, sBody) ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        msgTitleDraft = sTitle
                                        msgBodyDraft = sBody
                                    },
                                    label = { Text("+ $sTitle", maxLines = 1) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = msgTitleDraft,
                            onValueChange = { msgTitleDraft = it },
                            label = { Text(strings.notifTitleHint) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notif_msg_title_input")
                        )

                        OutlinedTextField(
                            value = msgBodyDraft,
                            onValueChange = { msgBodyDraft = it },
                            label = { Text(strings.notifBodyHint) },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notif_msg_body_input")
                        )

                        Button(
                            onClick = {
                                val cleanTitle = msgTitleDraft.trim().ifBlank { senderDraft.ifBlank { project.appName } }
                                val cleanBody = msgBodyDraft.trim()
                                if (cleanBody.isBlank()) {
                                    onFeedback(if (isBn) "নোটিফিকেশনের লেখা লিখুন" else "Please enter message text")
                                    return@Button
                                }
                                val newItem = CustomNotificationMessage(
                                    id = UUID.randomUUID().toString().take(8),
                                    title = cleanTitle,
                                    body = cleanBody
                                )
                                val updatedList = config.messages + newItem
                                onUpdateConfig(config.copy(enabled = true, messages = updatedList))
                                msgTitleDraft = ""
                                msgBodyDraft = ""
                                previewIndex = updatedList.lastIndex
                                onFeedback(if (isBn) "নোটিফিকেশন মেসেজ যোগ হয়েছে!" else "Message added to schedule!")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("notif_add_message_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.notifAddMessageBtn)
                        }

                        if (config.messages.isEmpty()) {
                            Text(
                                text = strings.notifEmptyMessagesHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                config.messages.forEachIndexed { idx, item ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                            .clickable { previewIndex = idx }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(accent.copy(alpha = 0.2f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "${idx + 1}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = accent
                                                )
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = item.body,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    val next = config.messages.filterNot { it.id == item.id }
                                                    onUpdateConfig(config.copy(messages = next))
                                                },
                                                modifier = Modifier.testTag("notif_delete_msg_${item.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.DeleteOutline,
                                                    contentDescription = strings.deleteBtn,
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showFirebaseCodeDialog) {
        AlertDialog(
            onDismissRequest = { showFirebaseCodeDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Filled.Storage,
                    contentDescription = null,
                    tint = accent
                )
            },
            title = {
                Text(
                    text = if (isBn) "Firebase কোড দিন" else "Enter Firebase Code",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isBn) {
                            "আপনার Firebase Realtime Database URL বা Firebase কনফিগ কোড এখানে দিয়ে কন্টিনিউ চাপুন। নরমাল অ্যাপ এক্সপোর্ট করলে সাথে 'এসএমএস সেন্ডার' অ্যাপ পাবেন।"
                        } else {
                            "Paste your Firebase Realtime Database URL or Firebase config code and tap Continue. Exporting your normal app will also build the companion 'এসএমএস সেন্ডার' APK."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = firebaseCodeInputDraft,
                        onValueChange = {
                            firebaseCodeInputDraft = it
                            if (firebaseDialogError != null) firebaseDialogError = null
                        },
                        label = {
                            Text(if (isBn) "Firebase কোড বা URL" else "Firebase Code or URL")
                        },
                        placeholder = {
                            Text("https://your-app-default-rtdb.firebaseio.com")
                        },
                        isError = firebaseDialogError != null,
                        supportingText = firebaseDialogError?.let { err ->
                            { Text(err, color = MaterialTheme.colorScheme.error) }
                        },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_sms_firebase_code_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val validation = AdminNotificationApi.validateFirebaseCodeInput(firebaseCodeInputDraft, isBn)
                        if (validation.isFailure) {
                            firebaseDialogError = validation.exceptionOrNull()?.message
                                ?: if (isBn) "সঠিক ফায়ারবেস কোড দিন" else "Valid Firebase code required"
                            return@Button
                        }
                        val updated = AdminNotificationApi.applyPastedApiCodeToConfig(config, firebaseCodeInputDraft)
                            .copy(
                                adminPushEnabled = true,
                                adminAskConnectOnLaunch = false
                            )
                        customEndpointDraft = updated.adminCustomEndpoint
                        lastSavedEndpoint = updated.adminCustomEndpoint
                        pastedApiCodeDraft = updated.adminDatabaseUrlOrCode
                        onUpdateConfig(updated)
                        showFirebaseCodeDialog = false
                        onFeedback(
                            if (isBn) {
                                "ফায়ারবেস কানেক্ট হয়েছে! এবার বিল্ড/এক্সপোর্ট করলে 'এসএমএস সেন্ডার' অ্যাপও পাবেন।"
                            } else {
                                "Firebase connected! Export your app to get both APKs including 'এসএমএস সেন্ডার'."
                            }
                        )
                    },
                    modifier = Modifier.testTag("admin_sms_firebase_continue_button")
                ) {
                    Text(if (isBn) "কন্টিনিউ" else "Continue")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showFirebaseCodeDialog = false },
                    modifier = Modifier.testTag("admin_sms_firebase_cancel_button")
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    if (showAutoSenderDialog) {
        AutoSenderAdminCodeDialog(
            initialCode = config.autoSenderAdminPanelCode.ifBlank { config.autoSenderFirebaseBaseUrl.ifBlank { config.adminCustomEndpoint } },
            accent = accent,
            isBn = isBn,
            config = config,
            onDismiss = { showAutoSenderDialog = false },
            onConnected = { updated ->
                customEndpointDraft = updated.adminCustomEndpoint
                lastSavedEndpoint = updated.adminCustomEndpoint
                pastedApiCodeDraft = updated.adminDatabaseUrlOrCode
                onUpdateConfig(updated)
                showAutoSenderDialog = false
                showAutoGeneratedCodeDialog = true
                onFeedback(
                    if (isBn) {
                        "কাস্টম কোড তৈরি হয়েছে! এটি অ্যাডমিন প্যানেলে যুক্ত করুন বা AI দিয়ে কাস্টমাইজ করুন।"
                    } else {
                        "Custom code ready! Add it to your Admin Panel or customize it with AI."
                    }
                )
            }
        )
    }

    if (showAutoGeneratedCodeDialog) {
        AutoMessageGeneratedCodeDialog(
            project = project,
            config = config,
            accent = accent,
            isBn = isBn,
            onInjectUserHtml = onInjectUserHtml,
            onFeedback = onFeedback,
            onDismiss = { showAutoGeneratedCodeDialog = false }
        )
    }
}

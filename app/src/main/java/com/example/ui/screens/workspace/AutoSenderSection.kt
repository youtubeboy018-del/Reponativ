package com.example.ui.screens.workspace

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.IntegrationInstructions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.AdminNotificationApi
import com.example.engine.AutoMessageCodeKit
import com.example.model.AppProject
import com.example.model.AutoSenderRoomSchedule
import com.example.model.CustomNotificationConfig
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoSenderCard(
    project: AppProject,
    config: CustomNotificationConfig,
    projectId: Long,
    accent: Color,
    isBn: Boolean,
    onOpenCodeDialog: () -> Unit,
    onOpenGeneratedCodeDialog: () -> Unit,
    onInjectUserHtml: (String) -> Unit,
    onUpdateConfig: (CustomNotificationConfig) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var matchNameDraft by remember(projectId) { mutableStateOf("") }
    var matchTimeDraft by remember(projectId) { mutableStateOf("20:00") }
    var roomIdDraft by remember(projectId) { mutableStateOf("") }
    var roomPassDraft by remember(projectId) { mutableStateOf("") }
    var showScheduleSection by remember(projectId) { mutableStateOf(false) }

    val highlight = if (config.autoSenderEnabled) Color(0xFF00DFAA) else MaterialTheme.colorScheme.outlineVariant
    val codeBundle = remember(project.appName, config.autoSenderFirebaseBaseUrl, config.adminCustomEndpoint, config.adminChannelId, config.autoSenderMatchPath, isBn) {
        AutoMessageCodeKit.generateBundle(project, config, isBn)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, highlight, RoundedCornerShape(18.dp))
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
                        imageVector = Icons.Filled.AutoMode,
                        contentDescription = null,
                        tint = accent
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "অটোমেটিক মেসেজ (কাস্টম কোড)" else "Auto Message (Custom Code)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isBn) {
                            "ফায়ারবেস দিন → অ্যাডমিন ও AI-ফ্রেন্ডলি কোড নিন"
                        } else {
                            "Enter Firebase → Get Admin & AI-ready SDK code"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }
                Switch(
                    checked = config.autoSenderEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            onOpenCodeDialog()
                        } else {
                            onUpdateConfig(config.copy(autoSenderEnabled = false))
                            onFeedback(
                                if (isBn) "অটোমেটিক মেসেজ বন্ধ হয়েছে"
                                else "Auto Message paused"
                            )
                        }
                    },
                    modifier = Modifier.testTag("auto_sender_switch")
                )
            }

            Text(
                text = if (isBn) {
                    "চালু করে আপনার Firebase কোড দিলেই সিস্টেম নিজে থেকে একটি কাস্টমাইজেবল কোড বানিয়ে দেবে। সেটি অ্যাডমিন প্যানেলে যুক্ত করে অথবা যেকোনো AI-কে দিয়ে নিজের মতো কাস্টমাইজ করতে পারবেন (সব ইউজার, নির্দিষ্ট ৩ জন প্লেয়ার, বা ম্যাচ গ্রুপে মেসেজ)।"
                } else {
                    "Turn ON and enter your Firebase code to generate a ready-to-use Admin & User SDK code. Drop it in your Admin Panel or hand it to any AI to customize targeted delivery (all users, specific joined players, or match groups)."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!config.autoSenderEnabled) {
                Button(
                    onClick = onOpenCodeDialog,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("auto_sender_setup_button")
                ) {
                    Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isBn) "Firebase কোড দিয়ে কাস্টম কোড বানান"
                        else "Generate Code with Firebase"
                    )
                }
            }

            AnimatedVisibility(visible = config.autoSenderEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Connected summary + Generated Code actions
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
                                    text = if (isBn) "আপনার কাস্টম কোড তৈরি হয়েছে!"
                                    else "Your Custom Code is Ready!",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = codeBundle.messagesEndpoint,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isBn) {
                                    "এই কোডটি অ্যাডমিন প্যানেলে যুক্ত করলে হবে — অথবা AI-কে দিয়ে নির্দিষ্ট জয়েন করা ইউজার (যেমন ৩ জন প্লেয়ার) কিংবা ম্যাচ গ্রুপে মেসেজ পাঠানোর জন্য কাস্টমাইজ করে নিন।"
                                } else {
                                    "Paste this code into your Admin Panel — or give the AI prompt to any AI assistant to customize targeted messages (e.g., only the 3 joined players)."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(codeBundle.adminSnippet))
                                        onFeedback(
                                            if (isBn) "অ্যাডমিন প্যানেল কোড কপি হয়েছে!"
                                            else "Admin Panel code copied!"
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("auto_sender_copy_admin_code")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isBn) "অ্যাডমিন কোড" else "Admin Code", maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(codeBundle.aiPrompt))
                                        onFeedback(
                                            if (isBn) "AI কাস্টমাইজেশন প্রম্পট কপি হয়েছে!"
                                            else "AI customization prompt copied!"
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("auto_sender_copy_ai_prompt")
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isBn) "AI প্রম্পট কপি" else "AI Prompt", maxLines = 1)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOpenGeneratedCodeDialog,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("auto_sender_view_code_button")
                                ) {
                                    Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isBn) "সম্পূর্ণ কোড দেখুন" else "View Code", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val updatedHtml = AutoMessageCodeKit.injectUserAutoMessageIntoHtml(
                                            existingHtml = project.htmlContent,
                                            project = project,
                                            config = config
                                        )
                                        onInjectUserHtml(updatedHtml)
                                        onFeedback(
                                            if (isBn) "ইউজার অ্যাপ HTML-এ টার্গেটেড লিসেনার যুক্ত হয়েছে!"
                                            else "Targeted push listener added to index.html!"
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("auto_sender_inject_user_button")
                                ) {
                                    Icon(Icons.Filled.IntegrationInstructions, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isBn) "ইউজার HTML" else "Inject User", maxLines = 1)
                                }
                            }

                            OutlinedButton(
                                onClick = onOpenCodeDialog,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("auto_sender_edit_code_button")
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (isBn) "Firebase কোড পরিবর্তন করুন"
                                    else "Change Firebase Code"
                                )
                            }
                        }
                    }

                    // Expandable built-in Room ID/Password schedule helper (optional)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                            .testTag("auto_sender_schedule_toggle")
                    ) {
                        Column {
                            TextButton(
                                onClick = { showScheduleSection = !showScheduleSection },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text(
                                    text = if (isBn) "টুর্নামেন্ট রুম শিডিউল (ঐচ্ছিক)"
                                    else "Tournament Room Schedule (Optional)",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = if (showScheduleSection) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = null
                                )
                            }

                            AnimatedVisibility(visible = showScheduleSection) {
                                Column(
                                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (isBn) "ম্যাচ নোড পাথ (Firebase)" else "Firebase Match Node Path",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf("tournaments", "matches", "rooms", "custom_rooms").forEach { path ->
                                            FilterChip(
                                                selected = config.autoSenderMatchPath.equals(path, ignoreCase = true),
                                                onClick = { onUpdateConfig(config.copy(autoSenderMatchPath = path)) },
                                                label = { Text(path, fontFamily = JetBrainsMonoFontFamily) },
                                                modifier = Modifier.testTag("auto_sender_path_$path")
                                            )
                                        }
                                    }

                                    Text(
                                        text = if (isBn) "কখন যাবে?" else "Lead Time",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(0, 5, 10, 15).forEach { mins ->
                                            val label = if (isBn) {
                                                if (mins == 0) "ঠিক সময়ে" else "$mins মিঃ আগে"
                                            } else {
                                                if (mins == 0) "On Time" else "${mins}m before"
                                            }
                                            FilterChip(
                                                selected = config.autoSenderLeadMinutes == mins,
                                                onClick = { onUpdateConfig(config.copy(autoSenderLeadMinutes = mins)) },
                                                label = { Text(label) },
                                                modifier = Modifier.testTag("auto_sender_lead_$mins")
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = matchNameDraft,
                                            onValueChange = { matchNameDraft = it },
                                            label = { Text(if (isBn) "ম্যাচের নাম" else "Match Name") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("auto_sender_match_name_input")
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                val parts = matchTimeDraft.split(":")
                                                val initH = parts.getOrNull(0)?.toIntOrNull() ?: 20
                                                val initM = parts.getOrNull(1)?.toIntOrNull() ?: 0
                                                TimePickerDialog(
                                                    context,
                                                    { _, h, m ->
                                                        matchTimeDraft = String.format(Locale.US, "%02d:%02d", h, m)
                                                    },
                                                    initH,
                                                    initM,
                                                    true
                                                ).show()
                                            },
                                            modifier = Modifier
                                                .height(52.dp)
                                                .testTag("auto_sender_time_picker_button")
                                        ) {
                                            Icon(Icons.Filled.AccessTime, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(matchTimeDraft, fontFamily = JetBrainsMonoFontFamily)
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = roomIdDraft,
                                            onValueChange = { roomIdDraft = it },
                                            label = { Text(if (isBn) "রুম আইডি" else "Room ID") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("auto_sender_room_id_input")
                                        )
                                        OutlinedTextField(
                                            value = roomPassDraft,
                                            onValueChange = { roomPassDraft = it },
                                            label = { Text(if (isBn) "পাসওয়ার্ড" else "Password") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("auto_sender_room_pass_input")
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            if (roomIdDraft.isBlank() || roomPassDraft.isBlank()) {
                                                onFeedback(
                                                    if (isBn) "রুম আইডি ও পাসওয়ার্ড লিখুন"
                                                    else "Enter Room ID and Password"
                                                )
                                                return@Button
                                            }
                                            val entry = AutoSenderRoomSchedule(
                                                id = UUID.randomUUID().toString().take(8),
                                                matchName = matchNameDraft.trim().ifBlank { "Tournament Match" },
                                                timeHHmm = matchTimeDraft,
                                                roomId = roomIdDraft.trim(),
                                                roomPassword = roomPassDraft.trim(),
                                                sendBeforeMinutes = config.autoSenderLeadMinutes
                                            )
                                            onUpdateConfig(
                                                config.copy(autoSenderSchedules = config.autoSenderSchedules + entry)
                                            )
                                            matchNameDraft = ""
                                            roomIdDraft = ""
                                            roomPassDraft = ""
                                            onFeedback(
                                                if (isBn) "রুম শিডিউল যোগ হয়েছে!" else "Room schedule added!"
                                            )
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("auto_sender_add_schedule_button")
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isBn) "শিডিউল যোগ করুন" else "Add Match Schedule")
                                    }

                                    config.autoSenderSchedules.forEach { sch ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${sch.matchName} • ${sch.timeHHmm}",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        text = "ID: ${sch.roomId}  |  Pass: ${sch.roomPassword}",
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        onUpdateConfig(
                                                            config.copy(
                                                                autoSenderSchedules = config.autoSenderSchedules.filterNot { it.id == sch.id }
                                                            )
                                                        )
                                                    },
                                                    modifier = Modifier.testTag("auto_sender_del_${sch.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.DeleteOutline,
                                                        contentDescription = if (isBn) "মুছুন" else "Delete",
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
            }
        }
    }
}

@Composable
fun AutoSenderAdminCodeDialog(
    initialCode: String,
    accent: Color,
    isBn: Boolean,
    config: CustomNotificationConfig,
    onDismiss: () -> Unit,
    onConnected: (CustomNotificationConfig) -> Unit
) {
    var codeDraft by remember { mutableStateOf(initialCode) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.AutoMode,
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
                        "আপনার Firebase Realtime Database URL বা firebaseConfig কোড দিয়ে কন্টিনিউ চাপুন। আমরা সাথে সাথে আপনাকে একটি কাস্টমাইজেবল কোড ও AI প্রম্পট বানিয়ে দেবো — যেটা অ্যাডমিন প্যানেলে যুক্ত করে সব ইউজার বা শুধু জয়েন করা প্লেয়ারদের মেসেজ পাঠাতে পারবেন।"
                    } else {
                        "Paste your Firebase Database URL or firebaseConfig code and tap Continue. We'll instantly generate a customizable Admin & User SDK plus an AI prompt for targeted messaging (all users, specific joined players, or match groups)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = codeDraft,
                    onValueChange = {
                        codeDraft = it
                        if (errorMsg != null) errorMsg = null
                    },
                    label = {
                        Text(if (isBn) "Firebase কোড / URL" else "Firebase Code / URL")
                    },
                    placeholder = {
                        Text("https://your-project-default-rtdb.firebaseio.com")
                    },
                    isError = errorMsg != null,
                    supportingText = errorMsg?.let { err ->
                        { Text(err, color = MaterialTheme.colorScheme.error) }
                    },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auto_sender_code_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = AdminNotificationApi.parseAdminPanelCodeForAutoSender(codeDraft, isBn)
                    if (parsed.isFailure) {
                        errorMsg = parsed.exceptionOrNull()?.message
                            ?: if (isBn) "সঠিক Firebase কোড বা URL দিন" else "Enter valid Firebase code or URL"
                        return@Button
                    }
                    val updated = AdminNotificationApi.applyAdminPanelAutoSenderConfig(
                        config = config,
                        rawAdminPanelCode = codeDraft,
                        parsed = parsed.getOrThrow()
                    )
                    onConnected(updated)
                },
                modifier = Modifier.testTag("auto_sender_continue_button")
            ) {
                Text(if (isBn) "কোড তৈরি করুন" else "Generate Code")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("auto_sender_cancel_button")
            ) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
fun AutoMessageGeneratedCodeDialog(
    project: AppProject,
    config: CustomNotificationConfig,
    accent: Color,
    isBn: Boolean,
    onInjectUserHtml: (String) -> Unit,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val bundle = remember(project.appName, config.autoSenderFirebaseBaseUrl, config.adminCustomEndpoint, config.adminChannelId, config.autoSenderMatchPath, isBn) {
        AutoMessageCodeKit.generateBundle(project, config, isBn)
    }

    val activeText = when (selectedTab) {
        0 -> bundle.adminSnippet
        1 -> bundle.aiPrompt
        else -> bundle.userSnippet
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = null,
                tint = accent
            )
        },
        title = {
            Text(
                text = if (isBn) "আপনার কাস্টম কোড তৈরি!" else "Custom Code Generated!",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) {
                        "এই কোডটা আপনার অ্যাডমিন প্যানেলে যুক্ত করলেই কাজ করবে। চাইলে 'AI প্রম্পট' কপি করে যেকোনো AI-কে দিয়ে নিজের মতো (যেমন শুধু ৩ জন জয়েন করা প্লেয়ারকে মেসেজ) কাস্টমাইজ করে নিতে পারবেন।"
                    } else {
                        "Add the Admin Code to your Admin Panel, or copy the AI Prompt to customize it with any AI (e.g., send only to the 3 players who joined a match)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        if (isBn) "অ্যাডমিন" else "Admin",
                        if (isBn) "AI প্রম্পট" else "AI Prompt",
                        if (isBn) "ইউজার" else "User"
                    ).forEachIndexed { idx, label ->
                        FilterChip(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier.testTag("auto_code_tab_$idx")
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 260.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                ) {
                    Text(
                        text = activeText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp)
                            .testTag("auto_code_preview_text")
                    )
                }

                if (selectedTab == 2) {
                    FilledTonalButton(
                        onClick = {
                            val updatedHtml = AutoMessageCodeKit.injectUserAutoMessageIntoHtml(
                                existingHtml = project.htmlContent,
                                project = project,
                                config = config
                            )
                            onInjectUserHtml(updatedHtml)
                            onFeedback(
                                if (isBn) "ইউজার কোড index.html-এ যুক্ত হয়েছে!"
                                else "User listener injected into index.html!"
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("auto_code_dialog_inject_user")
                    ) {
                        Icon(Icons.Filled.IntegrationInstructions, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isBn) "index.html এ যুক্ত করুন" else "Inject into index.html")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    clipboard.setText(AnnotatedString(activeText))
                    val msg = when (selectedTab) {
                        0 -> if (isBn) "অ্যাডমিন প্যানেল কোড কপি হয়েছে!" else "Admin code copied!"
                        1 -> if (isBn) "AI প্রম্পট কপি হয়েছে!" else "AI prompt copied!"
                        else -> if (isBn) "ইউজার কোড কপি হয়েছে!" else "User code copied!"
                    }
                    onFeedback(msg)
                },
                modifier = Modifier.testTag("auto_code_dialog_copy_button")
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isBn) "কপি করুন" else "Copy")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("auto_code_dialog_close_button")
            ) {
                Text(if (isBn) "বন্ধ করুন" else "Close")
            }
        }
    )
}

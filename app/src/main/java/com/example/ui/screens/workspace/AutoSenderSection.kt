package com.example.ui.screens.workspace

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.AdminNotificationApi
import com.example.model.AutoSenderRoomSchedule
import com.example.model.CustomNotificationConfig
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoSenderCard(
    config: CustomNotificationConfig,
    projectId: Long,
    accent: Color,
    isBn: Boolean,
    onOpenCodeDialog: () -> Unit,
    onUpdateConfig: (CustomNotificationConfig) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    var matchNameDraft by remember(projectId) { mutableStateOf("") }
    var matchTimeDraft by remember(projectId) { mutableStateOf("20:00") }
    var roomIdDraft by remember(projectId) { mutableStateOf("") }
    var roomPassDraft by remember(projectId) { mutableStateOf("") }

    val highlight = if (config.autoSenderEnabled) Color(0xFF00DFAA) else MaterialTheme.colorScheme.outlineVariant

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
                        text = if (isBn) "অটোমেটিক মেসেজ সেন্ডার" else "Automatic Message Sender",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isBn) {
                            "টুর্নামেন্ট রুম আইডি ও পাসওয়ার্ড অটো ডেলিভারি"
                        } else {
                            "Auto Tournament Room ID & Password Delivery"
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
                                if (isBn) "অটোমেটিক মেসেজ সেন্ডার বন্ধ হয়েছে"
                                else "Automatic Message Sender paused"
                            )
                        }
                    },
                    modifier = Modifier.testTag("auto_sender_switch")
                )
            }

            Text(
                text = if (isBn) {
                    "চালু করলে আপনার অ্যাডমিন প্যানেলের কোড চাইবে। এরপর ম্যাচের সময় হলেই সবার ফোনে রুম আইডি ও পাসওয়ার্ড অটোমেটিক মেসেজ হিসেবে যাবে (এসএমএস সেন্ডার অ্যাপে যুক্ত থাকবে)।"
                } else {
                    "Turn ON to connect your Admin Panel code. Room ID & Password will be sent automatically to all players when match time arrives."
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
                        if (isBn) "অ্যাডমিন প্যানেল কোড দিয়ে চালু করুন"
                        else "Enable with Admin Panel Code"
                    )
                }
            }

            AnimatedVisibility(visible = config.autoSenderEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF00DFAA).copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF00DFAA).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                    text = if (isBn) "অ্যাডমিন প্যানেল কানেক্টেড • অটো সেন্ড রেডি"
                                    else "Admin Panel Connected • Auto Send Ready",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "${config.autoSenderFirebaseBaseUrl}  •  /${config.autoSenderMatchPath.ifBlank { "tournaments" }}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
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
                                    if (isBn) "অ্যাডমিন প্যানেল কোড পরিবর্তন"
                                    else "Change Admin Panel Code"
                                )
                            }
                        }
                    }

                    Text(
                        text = if (isBn) "ম্যাচ নোড পাথ (Firebase)" else "Firebase Match Node Path",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("tournaments", "matches", "rooms", "custom_rooms").forEach { path ->
                            FilterChip(
                                selected = config.autoSenderMatchPath.equals(path, ignoreCase = true),
                                onClick = {
                                    onUpdateConfig(config.copy(autoSenderMatchPath = path))
                                },
                                label = { Text(path, fontFamily = JetBrainsMonoFontFamily) },
                                modifier = Modifier.testTag("auto_sender_path_$path")
                            )
                        }
                    }

                    Text(
                        text = if (isBn) "কখন রুম আইডি/পাসওয়ার্ড যাবে?" else "When to send Room ID & Password?",
                        style = MaterialTheme.typography.labelLarge,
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
                                onClick = {
                                    onUpdateConfig(config.copy(autoSenderLeadMinutes = mins))
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("auto_sender_lead_$mins")
                            )
                        }
                    }

                    // Quick Tournament Schedule Entry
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
                                text = if (isBn) "কুইক রুম আইডি ও পাসওয়ার্ড শিডিউল (ঐচ্ছিক)"
                                else "Quick Room ID & Password Schedule (Optional)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = matchNameDraft,
                                    onValueChange = { matchNameDraft = it },
                                    label = { Text(if (isBn) "ম্যাচের নাম" else "Match Name") },
                                    placeholder = { Text(if (isBn) "স্কোয়াড ম্যাচ ১" else "Squad Match 1") },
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

                            if (config.autoSenderSchedules.isNotEmpty()) {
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
                text = if (isBn) "অ্যাডমিন প্যানেলের কোড দিন" else "Enter Admin Panel Code",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) {
                        "আপনার টুর্নামেন্ট অ্যাডমিন প্যানেলের HTML/JS কোড অথবা Firebase Database URL এখানে পেস্ট করে কন্টিনিউ চাপুন। সিস্টেম নিজে থেকেই ম্যাচের সময়, রুম আইডি ও পাসওয়ার্ড চিনে অটো পাঠাবে।"
                    } else {
                        "Paste your Tournament Admin Panel HTML/JS code or Firebase Database URL and tap Continue. Auto Sender will detect match times, Room IDs & Passwords automatically."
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
                        Text(if (isBn) "অ্যাডমিন প্যানেল কোড / Firebase URL" else "Admin Panel Code / Firebase URL")
                    },
                    placeholder = {
                        Text("https://your-tournament-default-rtdb.firebaseio.com")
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
                            ?: if (isBn) "সঠিক অ্যাডমিন প্যানেল কোড দিন" else "Enter valid Admin Panel code"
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
                Text(if (isBn) "কন্টিনিউ" else "Continue")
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

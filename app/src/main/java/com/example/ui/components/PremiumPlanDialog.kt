package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.PremiumActivationResult
import com.example.engine.PremiumBlockReason
import com.example.engine.PremiumPlanManager
import com.example.engine.SubscriptionState
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun PremiumPlanDialog(
    subscription: SubscriptionState,
    projectCount: Int,
    blockReason: PremiumBlockReason?,
    strings: StudioStrings,
    language: AppLanguage,
    onActivateKey: (String, (PremiumActivationResult) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val isBn = language == AppLanguage.BN
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    var keyDraft by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val isActive = subscription.isPremiumActive()
    val isExpired = subscription.isExpired()
    val remainingLabel = remember(subscription, isBn) {
        PremiumPlanManager.formatRemainingDuration(subscription.remainingMillis(), isBn)
    }
    val premiumGold = Color(0xFFFFC107)
    val premiumEmerald = Color(0xFF00DFAA)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                colors = if (isActive) {
                                    listOf(premiumEmerald, Color(0xFF0EA5E9))
                                } else {
                                    listOf(premiumGold, Color(0xFFFF8F00))
                                }
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.WorkspacePremium,
                        contentDescription = null,
                        tint = Color(0xFF0A1016)
                    )
                }
                Column {
                    Text(
                        text = when {
                            isActive -> strings.planPremiumTitle
                            isExpired -> strings.planExpiredTitle
                            else -> strings.planUpgradeCta
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            isActive -> remainingLabel
                            isExpired -> if (isBn) "ফ্রি মোডে ফিরে এসেছে" else "Reverted to Free mode"
                            else -> "${strings.planFreeTitle} • ${subscription.effectiveFreeProjectsUsed(projectCount)}/${PremiumPlanManager.MAX_FREE_PROJECTS} • ${subscription.freeExportsUsed}/${PremiumPlanManager.MAX_FREE_EXPORTS}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isActive) premiumEmerald else premiumGold
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (blockReason != null && !isActive) {
                    val reasonText = when (blockReason) {
                        PremiumBlockReason.FREE_PROJECT_LIMIT -> if (isBn) {
                            "ফ্রি প্ল্যানে সর্বোচ্চ ৫টি প্রজেক্ট তৈরি করা যায়। আনলিমিটেড প্রজেক্ট বানাতে প্রিমিয়াম প্ল্যান চালু করুন।"
                        } else {
                            "Free plan is limited to 5 projects. Activate Premium to create unlimited projects."
                        }
                        PremiumBlockReason.FREE_EXPORT_LIMIT -> if (isBn) {
                            "ফ্রি প্ল্যানে সর্বোচ্চ ৫টি APK/AAB এক্সপোর্ট করা যায়। আরও এক্সপোর্ট করতে প্রিমিয়াম কী দিন।"
                        } else {
                            "Free plan allows up to 5 APK/AAB exports total. Activate Premium for unlimited exports."
                        }
                        PremiumBlockReason.PREMIUM_EXPIRED -> if (isBn) {
                            "আপনার ৭ দিনের প্রিমিয়াম মেয়াদ শেষ হয়ে ফ্রি মোডে এসেছে। আগের প্রজেক্টগুলো ঠিকই থাকবে—তবে নতুন প্রজেক্ট বা APK বানাতে আবার প্রিমিয়াম কী দিতে হবে।"
                        } else {
                            "Your 7-day Premium expired and reverted to Free mode. Your existing projects remain safe, but a new key is required to create or export."
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = reasonText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Current Plan Summary Card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (isActive) premiumEmerald.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(14.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isActive) Icons.Filled.CheckCircle else Icons.Filled.Lock,
                                contentDescription = null,
                                tint = if (isActive) premiumEmerald else premiumGold,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isActive) {
                                    if (isBn) "আনলিমিটেড প্রজেক্ট + আনলিমিটেড APK/AAB চালু" else "Unlimited Projects + Unlimited APK/AAB Active"
                                } else {
                                    if (isBn) "প্রিমিয়াম সুবিধাসমূহ (৭ দিনের মেয়াদ)" else "Premium Benefits (7 Days Access)"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = if (isBn) {
                                "• আনলিমিটেড প্রজেক্ট তৈরি\n• আনলিমিটেড APK ও Play Store AAB এক্সপোর্ট\n• ১টি কী ৭ দিনের জন্য সক্রিয় থাকবে (মেয়াদ শেষে প্রজেক্টগুলো সেভ থাকবে)"
                            } else {
                                "• Create unlimited projects\n• Unlimited APK & Play Store AAB exports\n• 1 key unlocks 7 days (existing projects stay safe after expiry)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!isActive) {
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = {
                            keyDraft = it
                            errorMsg = null
                        },
                        label = { Text(strings.planKeyLabel) },
                        placeholder = { Text(strings.planKeyPlaceholder) },
                        leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = errorMsg != null,
                        supportingText = errorMsg?.let { msg ->
                            { Text(msg, color = MaterialTheme.colorScheme.error) }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("premium_key_input")
                    )

                    Button(
                        onClick = {
                            if (keyDraft.isBlank()) {
                                errorMsg = strings.planInvalidKeyError
                                return@Button
                            }
                            onActivateKey(keyDraft) { result ->
                                when (result) {
                                    is PremiumActivationResult.Activated -> {
                                        onFeedback(strings.planActivatedSuccess)
                                    }
                                    PremiumActivationResult.InvalidOrExpiredKey -> {
                                        errorMsg = strings.planInvalidKeyError
                                    }
                                    PremiumActivationResult.KeyAlreadyUsed -> {
                                        errorMsg = strings.planUsedKeyError
                                    }
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = premiumGold,
                            contentColor = Color(0xFF1A1200)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("premium_activate_button")
                    ) {
                        Icon(Icons.Filled.WorkspacePremium, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.planActivateBtn, fontWeight = FontWeight.Bold)
                    }

                    // Telegram Contact Box ("t.me/developerfaysal20")
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0F1B2B),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF2AABEE).copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                val opened = runCatching {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(PremiumPlanManager.TELEGRAM_URL)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(intent)
                                }.isSuccess
                                if (!opened) {
                                    clipboardManager.setText(AnnotatedString(PremiumPlanManager.TELEGRAM_URL))
                                    onFeedback("Telegram link copied: ${PremiumPlanManager.TELEGRAM_DISPLAY}")
                                }
                            }
                            .testTag("premium_telegram_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.planTelegramPrompt,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFD5E3F5)
                                )
                                Text(
                                    text = PremiumPlanManager.TELEGRAM_DISPLAY,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF38BDF8)
                                )
                            }
                            IconButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(PremiumPlanManager.TELEGRAM_URL))
                                    onFeedback(if (isBn) "টেলিগ্রাম লিংক কপি হয়েছে!" else "Telegram link copied!")
                                },
                                modifier = Modifier.testTag("premium_copy_telegram_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = stringResource(R.string.cd_copy_telegram),
                                    tint = Color(0xFF38BDF8),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = strings.planOpenTelegramBtn,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isActive) {
                Button(onClick = onDismiss) {
                    Text("OK")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelBtn)
            }
        }
    )
}

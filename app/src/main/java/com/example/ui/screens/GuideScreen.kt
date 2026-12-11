package com.example.ui.screens

import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ThemeMode

@Composable
fun GuideScreen(
    strings: StudioStrings,
    language: AppLanguage,
    themeMode: ThemeMode,
    onSetLanguage: (AppLanguage) -> Unit,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isBn = language == AppLanguage.BN

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "title") {
                Text(
                    text = strings.guideTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item(key = "prefs") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (isBn) "স্টুডিও সেটিংস (ভাষা ও থিম)" else "Studio Preferences",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = language == AppLanguage.EN,
                                onClick = { onSetLanguage(AppLanguage.EN) },
                                label = { Text("English") },
                                modifier = Modifier.testTag("guide_lang_en")
                            )
                            FilterChip(
                                selected = language == AppLanguage.BN,
                                onClick = { onSetLanguage(AppLanguage.BN) },
                                label = { Text("বাংলা") },
                                modifier = Modifier.testTag("guide_lang_bn")
                            )
                            FilterChip(
                                selected = themeMode == ThemeMode.DARK,
                                onClick = onToggleTheme,
                                label = { Text(if (themeMode == ThemeMode.DARK) "Dark Studio" else "Light Studio") },
                                modifier = Modifier.testTag("guide_theme_chip")
                            )
                        }
                    }
                }
            }

            item(key = "html_php_mapping") {
                GuideCard(
                    icon = Icons.Filled.Code,
                    title = if (isBn) "১. HTML ও PHP থেকে নেটিভ অ্যাপ" else "1. HTML & PHP to Native Android",
                    body = if (isBn) {
                        "আপনি index.html অথবা index.php দুটোই আপলোড বা এডিট করতে পারবেন। স্টুডিওর বিল্ট-ইন PHP প্রিপ্রসেসর <?php ... ?> ও <?= ... ?> কোড চালিয়ে নেটিভ Material 3 UI তৈরি করে—তাই লো-এন্ড ফোনেও দ্রুত চলে।"
                    } else {
                        "Upload or edit either index.html or index.php. Faysal Native evaluates embedded <?php ... ?> blocks offline or connects to your HTTPS PHP API and renders native Material 3 Compose widgets."
                    }
                )
            }

            item(key = "security_shield_guide") {
                GuideCard(
                    icon = Icons.Filled.Shield,
                    title = if (isBn) "২. APK সিকিউরিটি ও অ্যান্টি-হ্যাক সুরক্ষা" else "2. APK Security & Anti-Tamper Shield",
                    body = if (isBn) {
                        "APK ও AAB বানানোর সময় R8 কোড অবফাসকেশন, পে-লোড এনক্রিপশন, ডিবাগার ব্লকিং, সিগনেচার যাচাই (SecurityShield.kt), allowBackup=false এবং স্ক্রিনশট সুরক্ষা যুক্ত হয় যাতে কেউ সহজে অ্যাপ ডিকম্পাইল বা হ্যাক করতে না পারে।"
                    } else {
                        "Every exported build can enable R8 obfuscation, XOR-encrypted HTML/PHP assets, APK signature verification, debugger blocking, allowBackup=false, and FLAG_SECURE screenshot protection."
                    }
                )
            }

            item(key = "bridge_api") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Android, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isBn) "৩. Faysal Native JS ব্রিজ API" else "3. Native JS Bridge API",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = """
HopeNative.vibrate(120)
HopeNative.notify("Title", "Message")
HopeNative.toast("Saved!")
HopeNative.getDeviceInfo()
HopeNative.getLocation()
                                """.trimIndent(),
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            item(key = "apk_aab") {
                GuideCard(
                    icon = Icons.Filled.Inventory2,
                    title = if (isBn) "৪. লোগো, APK ও প্লে-স্টোর AAB" else "4. Custom Logo, APK & Play Store AAB",
                    body = if (isBn) {
                        "প্রজেক্ট থেকে গ্যালারির যেকোনো লোগো সিলেক্ট করলে সেটি APK, AAB ও সোর্স প্রজেক্টের ic_launcher হিসেবে যুক্ত হবে। বিল্ড শেষে ডিভাইসে Save বা Share করতে পারবেন।"
                    } else {
                        "Pick any custom app logo from your gallery (zero-permission Photo Picker) and Faysal Native packages it into your APK, Play Store AAB, and Gradle source export."
                    }
                )
            }

            item(key = "permissions_guide") {
                GuideCard(
                    icon = Icons.Filled.Security,
                    title = if (isBn) "৫. রানটাইম পারমিশন কন্ট্রোল" else "5. Runtime Permissions Control",
                    body = if (isBn) {
                        "Permissions ট্যাব থেকে ক্যামেরা, মাইক, লোকেশন, নোটিফিকেশন, ব্লুটুথ ইত্যাদি চালু করলে অ্যাপ ওপেন হওয়ার সাথে সাথেই পারমিশন চাইবে এবং কাজ করবে।"
                    } else {
                        "Enabled runtime permissions automatically prompt the user on app launch inside both the live runner and generated MainActivity.kt."
                    }
                )
            }

            item(key = "play_badge") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Faysal Native Studio • Protected Native Engine",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun GuideCard(
    icon: ImageVector,
    title: String,
    body: String
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

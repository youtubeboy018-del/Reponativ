package com.example.ui.screens.workspace

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.NativeCodeGenerator
import com.example.model.AndroidPermissionSpec
import com.example.model.AppProject
import com.example.model.PermissionCatalog
import com.example.model.PermissionCategory
import com.example.model.ProtectionLevel
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PermissionsTab(
    project: AppProject,
    strings: StudioStrings,
    language: AppLanguage,
    onTogglePermission: (String) -> Unit,
    onBulkSetPermissions: (Set<String>) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var showManifestPreview by remember { mutableStateOf(false) }
    val isBn = language == AppLanguage.BN

    val filteredPerms = remember(search) {
        if (search.isBlank()) {
            PermissionCatalog.allPermissions
        } else {
            PermissionCatalog.allPermissions.filter {
                it.id.contains(search, true) ||
                    it.titleEn.contains(search, true) ||
                    it.titleBn.contains(search, true) ||
                    it.descriptionEn.contains(search, true) ||
                    it.descriptionBn.contains(search, true) ||
                    it.category.labelEn.contains(search, true) ||
                    it.category.labelBn.contains(search, true) ||
                    it.bridgeHook.contains(search, true) ||
                    it.manifestName.contains(search, true)
            }
        }
    }

    val grouped = remember(filteredPerms) {
        filteredPerms.groupBy { it.category }
    }

    val manifestPreview = remember(project.enabledPermissions, project.packageName, project.appName, project.orientationMode) {
        NativeCodeGenerator.generateManifestXml(project)
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${strings.permissionsHeader} (${project.enabledPermissions.size}/${PermissionCatalog.allPermissions.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = strings.permissionsSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssistChip(
                                onClick = { onBulkSetPermissions(PermissionCatalog.essentialIds()) },
                                label = { Text(strings.enableRecommended) },
                                modifier = Modifier.testTag("perms_essential_chip")
                            )
                            AssistChip(
                                onClick = {
                                    onBulkSetPermissions(
                                        project.enabledPermissions + setOf(
                                            "INTERNET",
                                            "ACCESS_NETWORK_STATE",
                                            "READ_SMS",
                                            "RECEIVE_SMS",
                                            "POST_NOTIFICATIONS"
                                        )
                                    )
                                },
                                label = { Text(if (isBn) "SMS রিডার চালু" else "SMS Reader") },
                                modifier = Modifier.testTag("perms_sms_preset_chip")
                            )
                            AssistChip(
                                onClick = { onBulkSetPermissions(PermissionCatalog.standardSafeIds()) },
                                label = { Text(if (isBn) "সব নিরাপদ" else "All Play-Safe") },
                                modifier = Modifier.testTag("perms_safe_chip")
                            )
                            AssistChip(
                                onClick = { onBulkSetPermissions(PermissionCatalog.allIds()) },
                                label = { Text(strings.enableAllPerms) },
                                modifier = Modifier.testTag("perms_enable_all_chip")
                            )
                            AssistChip(
                                onClick = { onBulkSetPermissions(emptySet()) },
                                label = { Text(strings.clearAllPerms) },
                                modifier = Modifier.testTag("perms_clear_chip")
                            )
                        }

                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            placeholder = { Text(if (isBn) "পারমিশন খুঁজুন (Camera, GPS, SMS)..." else "Filter permissions (Camera, GPS, SMS)...") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Expandable AndroidManifest.xml live preview
            item(key = "manifest_preview") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showManifestPreview = !showManifestPreview }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Code, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = strings.manifestPreviewTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Icon(
                                imageVector = if (showManifestPreview) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null
                            )
                        }

                        AnimatedVisibility(visible = showManifestPreview) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                            ) {
                                Text(
                                    text = manifestPreview,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Grouped Permission Cards
            PermissionCategory.entries.forEach { category ->
                val list = grouped[category].orEmpty()
                if (list.isNotEmpty()) {
                    item(key = "cat_${category.name}") {
                        Text(
                            text = if (isBn) category.labelBn else category.labelEn,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                    }
                    items(items = list, key = { it.id }) { spec ->
                        PermissionItemCard(
                            spec = spec,
                            checked = spec.id in project.enabledPermissions,
                            isBn = isBn,
                            onToggle = { onTogglePermission(spec.id) }
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun PermissionItemCard(
    spec: AndroidPermissionSpec,
    checked: Boolean,
    isBn: Boolean,
    onToggle: () -> Unit
) {
    val badgeBg: Color
    val badgeFg: Color
    when (spec.protectionLevel) {
        ProtectionLevel.NORMAL -> {
            badgeBg = MaterialTheme.colorScheme.surfaceVariant
            badgeFg = MaterialTheme.colorScheme.onSurfaceVariant
        }
        ProtectionLevel.RUNTIME -> {
            badgeBg = MaterialTheme.colorScheme.primaryContainer
            badgeFg = MaterialTheme.colorScheme.onPrimaryContainer
        }
        ProtectionLevel.PLAY_SENSITIVE -> {
            badgeBg = MaterialTheme.colorScheme.tertiaryContainer
            badgeFg = MaterialTheme.colorScheme.onTertiaryContainer
        }
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (checked) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
            }
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onToggle)
            .testTag("perm_card_${spec.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isBn) spec.titleBn else spec.titleEn,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(shape = RoundedCornerShape(6.dp), color = badgeBg) {
                        Text(
                            text = if (isBn) spec.protectionLevel.badgeBn else spec.protectionLevel.badgeEn,
                            color = badgeFg,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = spec.manifestName,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = if (isBn) spec.descriptionBn else spec.descriptionEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Bridge: ${spec.bridgeHook}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(10.dp))
            Switch(
                checked = checked,
                onCheckedChange = { onToggle() },
                modifier = Modifier.testTag("perm_switch_${spec.id}")
            )
        }
    }
}

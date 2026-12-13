package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.LogoStorageHelper
import com.example.engine.PremiumPlanManager
import com.example.engine.SubscriptionState
import com.example.model.AppProject
import com.example.model.RenderEngineMode
import com.example.model.SourceLanguage
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ThemeMode

private val studioAccentSwatches = listOf(
    0xFF00DFAA,
    0xFF7C8CFF,
    0xFFFFB74D,
    0xFF38BDF8,
    0xFFF472B6
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectsScreen(
    projects: List<AppProject>,
    subscription: SubscriptionState,
    strings: StudioStrings,
    language: AppLanguage,
    themeMode: ThemeMode,
    onToggleLanguage: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenPremiumPlan: () -> Unit,
    onRequestCreateProject: (onAllowed: () -> Unit) -> Unit,
    onCreateProject: (name: String, packageId: String, engine: RenderEngineMode, sourceLang: SourceLanguage, websiteUrl: String, accent: Long, logoUri: Uri?) -> Unit,
    onImportHtmlClick: () -> Unit,
    onOpenWorkspace: (Long, Int) -> Unit,
    onRunApp: (Long) -> Unit,
    onDeleteProject: (Long) -> Unit,
    onOpenTemplates: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var filterLang by remember { mutableStateOf<SourceLanguage?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<AppProject?>(null) }

    val filteredProjects = remember(projects, searchQuery, filterLang) {
        projects.filter { p ->
            val matchesQuery = searchQuery.isBlank() ||
                p.appName.contains(searchQuery, ignoreCase = true) ||
                p.packageName.contains(searchQuery, ignoreCase = true)
            val matchesLang = filterLang == null || p.sourceLanguage == filterLang
            matchesQuery && matchesLang
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Android,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = strings.appTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = strings.studioSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(onClick = onToggleLanguage)
                                .testTag("language_toggle_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Translate,
                                    contentDescription = stringResource(R.string.cd_toggle_language),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (language == AppLanguage.EN) "EN" else "বাং",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        IconButton(
                            onClick = onToggleTheme,
                            modifier = Modifier.testTag("theme_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (themeMode == ThemeMode.DARK) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                contentDescription = stringResource(R.string.cd_toggle_theme),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "premium_banner") {
                val isBn = language == AppLanguage.BN
                val isPremiumActive = subscription.isPremiumActive()
                val isTimeActiveOnly = subscription.isPremiumTimeActive()
                val isQuotaExhausted = isTimeActiveOnly && subscription.isPremiumQuotaExhausted()
                val isExpired = subscription.isExpired()
                val accentColor = when {
                    isPremiumActive -> Color(0xFF00DFAA)
                    isQuotaExhausted || isExpired -> MaterialTheme.colorScheme.error
                    else -> Color(0xFFFFC107)
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenPremiumPlan)
                        .testTag("open_premium_plan_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(accentColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WorkspacePremium,
                                contentDescription = stringResource(R.string.cd_premium_plan),
                                tint = accentColor
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    isPremiumActive -> strings.planPremiumTitle
                                    isQuotaExhausted -> if (isBn) "১০টি লিমিট শেষ" else "10-Limit Complete"
                                    isExpired -> strings.planExpiredTitle
                                    else -> strings.planFreeTitle
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when {
                                    isPremiumActive -> PremiumPlanManager.formatRemainingDuration(subscription.remainingMillis(), isBn) +
                                        (if (isBn) {
                                            " • প্রজেক্ট ${subscription.premiumProjectsUsed}/${PremiumPlanManager.MAX_PREMIUM_PROJECTS} • এক্সপোর্ট ${subscription.premiumExportsUsed}/${PremiumPlanManager.MAX_PREMIUM_EXPORTS}"
                                        } else {
                                            " • ${subscription.premiumProjectsUsed}/${PremiumPlanManager.MAX_PREMIUM_PROJECTS} • ${subscription.premiumExportsUsed}/${PremiumPlanManager.MAX_PREMIUM_EXPORTS}"
                                        })
                                    isQuotaExhausted -> if (isBn) {
                                        "প্রজেক্ট ${subscription.premiumProjectsUsed}/১০, এক্সপোর্ট ${subscription.premiumExportsUsed}/১০ • নতুন কী দিন"
                                    } else {
                                        "10-limit complete (${subscription.premiumProjectsUsed}/10 • ${subscription.premiumExportsUsed}/10) • Renew"
                                    }
                                    isExpired -> if (isBn) {
                                        "ফ্রি মোড (আগের প্রজেক্ট সেভ আছে) • রিনিউ করুন"
                                    } else {
                                        "Free mode (projects saved) • Tap to renew"
                                    }
                                    else -> {
                                        val usedProj = subscription.effectiveFreeProjectsUsed(projects.size)
                                        if (isBn) {
                                            "প্রজেক্ট: $usedProj/${PremiumPlanManager.MAX_FREE_PROJECTS} • এক্সপোর্ট: ${subscription.freeExportsUsed}/${PremiumPlanManager.MAX_FREE_EXPORTS}"
                                        } else {
                                            "Projects: $usedProj/${PremiumPlanManager.MAX_FREE_PROJECTS} • Exports: ${subscription.freeExportsUsed}/${PremiumPlanManager.MAX_FREE_EXPORTS}"
                                        }
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = accentColor
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = accentColor.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = if (isPremiumActive) "PRO" else strings.planUpgradeCta,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = accentColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            item(key = "hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_studio_hero),
                        contentDescription = stringResource(R.string.cd_studio_hero),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xEE0B0F14),
                                        Color(0xCC0B0F14),
                                        Color(0x770B0F14)
                                    )
                                )
                            )
                    )

                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StudioStatPill(
                                label = "${projects.size} ${strings.projectsCountLabel}",
                                color = Color(0xFF00DFAA)
                            )
                            StudioStatPill(
                                label = "HTML + ZIP + URL",
                                color = Color(0xFF7C8CFF)
                            )
                            StudioStatPill(
                                label = "${projects.count { it.lastAabPath != null }} ${strings.aabReadyLabel}",
                                color = Color(0xFFFFB74D)
                            )
                        }

                        Text(
                            text = if (language == AppLanguage.EN) {
                                "HTML5, WebView URL & PHP to APK"
                            } else {
                                "HTML5, WebView লিংক ও PHP থেকে APK"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onRequestCreateProject { showCreateDialog = true } },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("new_project_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF00DFAA),
                                    contentColor = Color(0xFF00281E)
                                )
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.newProject, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            OutlinedButton(
                                onClick = onImportHtmlClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("import_html_button"),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Color.White,
                                    containerColor = Color(0x55121821)
                                )
                            ) {
                                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.importHtml, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            if (projects.isNotEmpty()) {
                item(key = "filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(strings.searchProjectsHint) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_projects_input")
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = filterLang == null,
                                onClick = { filterLang = null },
                                label = { Text(strings.filterAll) }
                            )
                            FilterChip(
                                selected = filterLang == SourceLanguage.HTML,
                                onClick = {
                                    filterLang = if (filterLang == SourceLanguage.HTML) null else SourceLanguage.HTML
                                },
                                label = { Text(strings.filterHybrid) }
                            )
                            FilterChip(
                                selected = filterLang == SourceLanguage.WEBVIEW_URL,
                                onClick = {
                                    filterLang = if (filterLang == SourceLanguage.WEBVIEW_URL) null else SourceLanguage.WEBVIEW_URL
                                },
                                label = { Text(strings.filterNative) }
                            )
                            FilterChip(
                                selected = filterLang == SourceLanguage.PHP_HYBRID,
                                onClick = {
                                    filterLang = if (filterLang == SourceLanguage.PHP_HYBRID) null else SourceLanguage.PHP_HYBRID
                                },
                                label = { Text("PHP") }
                            )
                        }
                    }
                }
            }

            if (filteredProjects.isEmpty()) {
                item(key = "empty_state") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_projects),
                                contentDescription = stringResource(R.string.cd_empty_projects),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(175.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            Text(
                                text = strings.emptyTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = strings.emptySubtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = onOpenTemplates,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("empty_browse_templates_button")
                                ) {
                                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.navTemplates)
                                }
                                Button(
                                    onClick = { onRequestCreateProject { showCreateDialog = true } },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("empty_create_project_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.newProject)
                                }
                            }
                        }
                    }
                }
            } else {
                items(items = filteredProjects, key = { it.id }) { project ->
                    ProjectCard(
                        project = project,
                        strings = strings,
                        onOpen = { onOpenWorkspace(project.id, 0) },
                        onOpenPerms = { onOpenWorkspace(project.id, 1) },
                        onOpenAlerts = { onOpenWorkspace(project.id, 2) },
                        onRun = { onRunApp(project.id) },
                        onExport = { onOpenWorkspace(project.id, 4) },
                        onDelete = { pendingDelete = project }
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showCreateDialog) {
        CreateProjectDialog(
            strings = strings,
            language = language,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, pkg, engine, sourceLang, websiteUrl, accent, logoUri ->
                showCreateDialog = false
                onCreateProject(name, pkg, engine, sourceLang, websiteUrl, accent, logoUri)
            }
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("${strings.deleteBtn} ${target.appName}?") },
            text = {
                Text(
                    text = target.packageName,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteProject(target.id)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(strings.deleteBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(strings.cancelBtn)
                }
            }
        )
    }
}

@Composable
private fun StudioStatPill(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.18f),
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
    ) {
        Text(
            text = label,
            color = color,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ProjectCard(
    project: AppProject,
    strings: StudioStrings,
    onOpen: () -> Unit,
    onOpenPerms: () -> Unit,
    onOpenAlerts: () -> Unit,
    onRun: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = Color(project.accentColorHex)
    val logoBitmap = remember(project.logoPath) { LogoStorageHelper.loadBitmap(project.logoPath) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .testTag("project_card_${project.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (logoBitmap != null) {
                        Image(
                            bitmap = logoBitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.cd_project_logo),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Code,
                            contentDescription = null,
                            tint = accent
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.appName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = project.packageName,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_project),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BadgeChip(
                    text = project.sourceLanguage.labelEn,
                    bg = MaterialTheme.colorScheme.primaryContainer,
                    fg = MaterialTheme.colorScheme.onPrimaryContainer
                )
                BadgeChip(
                    text = "v${project.versionName}",
                    bg = MaterialTheme.colorScheme.surfaceVariant,
                    fg = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenPerms)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "${project.enabledPermissions.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "${project.securityOptions.size}",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
                if (project.fullscreenMode) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fullscreen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
                if (project.notificationConfig.enabled) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenAlerts)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "${project.notificationConfig.messages.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                AnimatedVisibility(visible = project.lastAabPath != null) {
                    BadgeChip(
                        text = "APK+AAB",
                        bg = MaterialTheme.colorScheme.tertiaryContainer,
                        fg = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpen,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("open_studio_${project.id}")
                ) {
                    Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(strings.openStudio, maxLines = 1)
                }
                Button(
                    onClick = onRun,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("run_app_${project.id}")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(strings.launchApp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onExport,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_build_${project.id}")
                ) {
                    Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(strings.exportBuild, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun BadgeChip(text: String, bg: Color, fg: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = bg) {
        Text(
            text = text,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateProjectDialog(
    strings: StudioStrings,
    language: AppLanguage,
    onDismiss: () -> Unit,
    onConfirm: (String, String, RenderEngineMode, SourceLanguage, String, Long, Uri?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var pkg by remember { mutableStateOf("com.faysalnative.myapp") }
    var sourceLang by remember { mutableStateOf(SourceLanguage.HTML) }
    var websiteUrl by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(studioAccentSwatches.first()) }
    var pickedLogoUri by remember { mutableStateOf<Uri?>(null) }

    val logoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) pickedLogoUri = uri
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.createProjectTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(strings.presetPickerLabel, style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SourceLanguage.entries.forEach { langOpt ->
                        FilterChip(
                            selected = sourceLang == langOpt,
                            onClick = { sourceLang = langOpt },
                            label = { Text(if (language == AppLanguage.BN) langOpt.labelBn else langOpt.labelEn) },
                            modifier = Modifier.testTag("dialog_preset_${langOpt.name.lowercase()}")
                        )
                    }
                }

                if (sourceLang == SourceLanguage.WEBVIEW_URL) {
                    OutlinedTextField(
                        value = websiteUrl,
                        onValueChange = { websiteUrl = it },
                        label = { Text(strings.websiteUrlLabel) },
                        placeholder = { Text(strings.websiteUrlHint) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialog_website_url_input")
                    )
                    Text(
                        text = strings.websitePresetHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(30)
                        val slug = it.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "myapp" }
                        pkg = "com.faysalnative.$slug"
                    },
                    label = { Text(strings.appNameLabel) },
                    placeholder = { Text("My Native App") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_app_name_input")
                )

                OutlinedTextField(
                    value = pkg,
                    onValueChange = { pkg = it },
                    label = { Text(strings.packageNameLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_package_input")
                )

                FilledTonalButton(
                    onClick = {
                        logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("dialog_pick_logo_button")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (pickedLogoUri != null) {
                            "${strings.appLogoLabel}: Selected"
                        } else {
                            strings.pickLogoBtn
                        }
                    )
                }

                Text(strings.accentColorLabel, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    studioAccentSwatches.forEach { hex ->
                        val isSelected = selectedColor == hex
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val resolvedUrl = if (sourceLang == SourceLanguage.WEBVIEW_URL) {
                        websiteUrl.trim().ifBlank { "https://example.com" }
                    } else {
                        ""
                    }
                    onConfirm(
                        name.ifBlank { "My Native App" },
                        pkg,
                        RenderEngineMode.HYBRID_BRIDGE,
                        sourceLang,
                        resolvedUrl,
                        selectedColor,
                        pickedLogoUri
                    )
                },
                modifier = Modifier.testTag("dialog_create_confirm_button")
            ) {
                Text(strings.createBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelBtn)
            }
        }
    )
}

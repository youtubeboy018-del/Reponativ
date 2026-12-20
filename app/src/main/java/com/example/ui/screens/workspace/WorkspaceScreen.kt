package com.example.ui.screens.workspace

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.SubscriptionState
import com.example.model.AppProject
import com.example.model.CustomNotificationConfig
import com.example.model.RenderEngineMode
import com.example.model.ScreenOrientationMode
import com.example.model.SourceLanguage
import com.example.ui.BuildUiState
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    project: AppProject?,
    initialTab: Int,
    buildState: BuildUiState,
    subscription: SubscriptionState,
    strings: StudioStrings,
    language: AppLanguage,
    onOpenPremiumPlan: () -> Unit,
    onBack: () -> Unit,
    onUploadHtmlClick: () -> Unit,
    onPickLogoUri: (AppProject, Uri, (Boolean) -> Unit) -> Unit,
    onRemoveLogo: (AppProject) -> Unit,
    onHtmlChanged: (AppProject, String) -> Unit,
    onIdentitySave: (AppProject, String, String, String, Int, RenderEngineMode, SourceLanguage, String, ScreenOrientationMode, Long) -> Unit,
    onAddCustomAssets: (AppProject, List<Uri>) -> Unit,
    onRenameCustomAsset: (AppProject, String, String) -> Unit,
    onRemoveCustomAsset: (AppProject, String) -> Unit,
    onTogglePermission: (AppProject, String) -> Unit,
    onBulkSetPermissions: (AppProject, Set<String>) -> Unit,
    onUpdateNotificationConfig: (AppProject, CustomNotificationConfig) -> Unit,
    onRegenerateAdminKeys: (AppProject) -> Unit,
    onSendAdminPush: (AppProject, String, String, (Result<String>) -> Unit) -> Unit,
    onPickNotificationLogoUri: (AppProject, Uri, (Boolean) -> Unit) -> Unit,
    onClearNotificationLogo: (AppProject) -> Unit,
    onToggleSecurity: (AppProject, String) -> Unit,
    onOrientationChange: (AppProject, ScreenOrientationMode) -> Unit,
    onFullscreenChange: (AppProject, Boolean) -> Unit,
    onBuildClick: (AppProject, String?) -> Unit,
    onRunFullscreen: (Long) -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 4)) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun showFeedback(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val tabs = listOf(
        strings.tabHtmlDesign to Icons.Filled.Code,
        strings.tabPermissions to Icons.Filled.Security,
        strings.tabNotifications to Icons.Filled.NotificationsActive,
        strings.tabPreview to Icons.Filled.PhoneAndroid,
        strings.tabBuildExport to Icons.Filled.Build
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("workspace_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = project?.appName ?: strings.appTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (project != null) {
                            Text(
                                text = project.packageName,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (project != null) {
                        IconButton(
                            onClick = { onRunFullscreen(project.id) },
                            modifier = Modifier.testTag("workspace_run_icon_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_run_app),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (project == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                PrimaryScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    edgePadding = 8.dp
                ) {
                    tabs.forEachIndexed { index, (title, icon) ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("workspace_tab_$index")
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedTab) {
                        0 -> HtmlDesignTab(
                            project = project,
                            strings = strings,
                            language = language,
                            onUploadHtmlClick = onUploadHtmlClick,
                            onPickLogoUri = { uri ->
                                onPickLogoUri(project, uri) { ok ->
                                    showFeedback(
                                        if (ok) {
                                            if (language == AppLanguage.BN) "কাস্টম লোগো সেভ হয়েছে! এবার বিল্ড করুন।"
                                            else "Custom logo saved! Rebuild to apply to APK."
                                        } else {
                                            if (language == AppLanguage.BN) "লোগো পড়া যায়নি, PNG বা JPG ছবি দিন।"
                                            else "Could not read logo image. Try a PNG or JPG."
                                        }
                                    )
                                }
                            },
                            onRemoveLogo = {
                                onRemoveLogo(project)
                                showFeedback(
                                    if (language == AppLanguage.BN) "কাস্টম লোগো মুছে ফেলা হয়েছে"
                                    else "Custom logo removed"
                                )
                            },
                            onAddCustomAssets = { uris ->
                                onAddCustomAssets(project, uris)
                                showFeedback("Added ${uris.size} asset(s)!")
                            },
                            onRenameCustomAsset = { assetId, newName ->
                                onRenameCustomAsset(project, assetId, newName)
                                showFeedback("Asset renamed!")
                            },
                            onRemoveCustomAsset = { assetId ->
                                onRemoveCustomAsset(project, assetId)
                                showFeedback("Asset removed")
                            },
                            onQuickBuildClick = { flushedHtml ->
                                selectedTab = 4
                                onBuildClick(project, flushedHtml)
                            },
                            onHtmlChanged = { html -> onHtmlChanged(project, html) },
                            onIdentitySave = { name, pkg, vName, vCode, engine, srcLang, phpUrl, orient, accent ->
                                onIdentitySave(project, name, pkg, vName, vCode, engine, srcLang, phpUrl, orient, accent)
                                showFeedback(strings.savedSuccess)
                            },
                            onFullscreenChange = { enabled ->
                                onFullscreenChange(project, enabled)
                                showFeedback("${strings.fullscreenModeLabel}: ${if (enabled) "ON" else "OFF"}")
                            },
                            onFeedback = ::showFeedback
                        )
                        1 -> PermissionsTab(
                            project = project,
                            strings = strings,
                            language = language,
                            onTogglePermission = { permId -> onTogglePermission(project, permId) },
                            onBulkSetPermissions = { perms -> onBulkSetPermissions(project, perms) }
                        )
                        2 -> NotificationsTab(
                            project = project,
                            strings = strings,
                            language = language,
                            onUpdateConfig = { cfg -> onUpdateNotificationConfig(project, cfg) },
                            onRegenerateAdminKeys = { onRegenerateAdminKeys(project) },
                            onSendAdminPush = { title, body, onDone ->
                                onSendAdminPush(project, title, body, onDone)
                            },
                            onPickNotifLogo = { uri ->
                                onPickNotificationLogoUri(project, uri) { ok ->
                                    showFeedback(
                                        if (ok) {
                                            if (language == AppLanguage.BN) "নোটিফিকেশন লোগো আপডেট হয়েছে!"
                                            else "Notification logo updated!"
                                        } else {
                                            if (language == AppLanguage.BN) "নোটিফিকেশন লোগো পড়া যায়নি"
                                            else "Failed to read notification logo"
                                        }
                                    )
                                }
                            },
                            onClearNotifLogo = { onClearNotificationLogo(project) },
                            onInjectUserHtml = { updatedHtml -> onHtmlChanged(project, updatedHtml) },
                            onFeedback = ::showFeedback
                        )
                        3 -> PreviewTab(
                            project = project,
                            strings = strings,
                            onLaunchFullscreen = { onRunFullscreen(project.id) },
                            onFeedback = ::showFeedback
                        )
                        4 -> BuildExportTab(
                            project = project,
                            buildState = buildState,
                            subscription = subscription,
                            strings = strings,
                            language = language,
                            onOpenPremiumPlan = onOpenPremiumPlan,
                            onToggleSecurity = { secId -> onToggleSecurity(project, secId) },
                            onOrientationChange = { mode ->
                                onOrientationChange(project, mode)
                                showFeedback("${strings.orientationLabel}: ${if (language == AppLanguage.BN) mode.labelBn else mode.label}")
                            },
                            onFullscreenChange = { enabled ->
                                onFullscreenChange(project, enabled)
                                showFeedback("${strings.fullscreenModeLabel}: ${if (enabled) "ON" else "OFF"}")
                            },
                            onBuildClick = { onBuildClick(project, null) },
                            onFeedback = ::showFeedback
                        )
                    }
                }
            }
        }
    }
}

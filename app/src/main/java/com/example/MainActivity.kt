package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.engine.SeasonalIconManager
import com.example.engine.SubscriptionState
import com.example.ui.PremiumModalState
import com.example.ui.StudioViewModel
import com.example.ui.components.PremiumPlanDialog
import com.example.ui.i18n.getStudioStrings
import com.example.ui.navigation.GuideRoute
import com.example.ui.navigation.ProjectsRoute
import com.example.ui.navigation.RunnerRoute
import com.example.ui.navigation.TemplatesRoute
import com.example.ui.navigation.WorkspaceRoute
import com.example.ui.screens.GuideScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.RunnerScreen
import com.example.ui.screens.TemplatesScreen
import com.example.ui.screens.workspace.WorkspaceScreen
import com.example.ui.theme.HopeNativeTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SeasonalIconManager.syncLauncherIconWithSeason(this)
        enableEdgeToEdge()
        setContent {
            val vm: StudioViewModel = viewModel(factory = StudioViewModel.Factory(application))
            val themeMode by vm.themeMode.collectAsStateWithLifecycle()
            val language by vm.language.collectAsStateWithLifecycle()
            val projects by vm.projects.collectAsStateWithLifecycle()
            val buildState by vm.buildState.collectAsStateWithLifecycle()
            val subscription by vm.subscriptionState.collectAsStateWithLifecycle()
            val premiumModal by vm.premiumModal.collectAsStateWithLifecycle()
            val strings = remember(language) { getStudioStrings(language) }

            HopeNativeTheme(themeMode = themeMode) {
                FaysalNativeAppShell(
                    vm = vm,
                    projects = projects,
                    buildState = buildState,
                    subscription = subscription,
                    premiumModal = premiumModal,
                    strings = strings,
                    language = language,
                    themeMode = themeMode
                )
            }
        }
    }
}

@Composable
private fun FaysalNativeAppShell(
    vm: StudioViewModel,
    projects: List<com.example.model.AppProject>,
    buildState: com.example.ui.BuildUiState,
    subscription: SubscriptionState,
    premiumModal: PremiumModalState,
    strings: com.example.ui.i18n.StudioStrings,
    language: com.example.ui.i18n.AppLanguage,
    themeMode: com.example.ui.theme.ThemeMode
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var pendingImportTargetProjectId by remember { mutableStateOf<Long?>(null) }

    val openSourceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val targetId = pendingImportTargetProjectId
            vm.importHtmlFromUri(uri, targetId) { projectId, fileName ->
                scope.launch {
                    snackbarHostState.showSnackbar("${strings.htmlImportedMsg} ($fileName)")
                }
                if (targetId == null) {
                    navController.navigate(WorkspaceRoute(projectId = projectId, initialTab = 0))
                }
            }
        }
        pendingImportTargetProjectId = null
    }

    val isTopLevelRoute = currentDest?.let { dest ->
        dest.hasRoute<ProjectsRoute>() || dest.hasRoute<TemplatesRoute>() || dest.hasRoute<GuideRoute>()
    } ?: true
    val isRunnerRoute = currentDest?.hasRoute<RunnerRoute>() == true

    val navItems = listOf(
        Triple(ProjectsRoute, strings.navProjects, Icons.Filled.FolderCopy),
        Triple(TemplatesRoute, strings.navTemplates, Icons.Filled.AutoAwesome),
        Triple(GuideRoute, strings.navGuide, Icons.Filled.MenuBook)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = if (isRunnerRoute) WindowInsets(0, 0, 0, 0) else WindowInsets.navigationBars,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (isTopLevelRoute && !useNavRail) {
                    NavigationBar {
                        navItems.forEachIndexed { idx, (route, label, icon) ->
                            val selected = currentDest?.hasRoute(route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(route) {
                                        popUpTo<ProjectsRoute> { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(icon, contentDescription = null) },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("bottom_nav_$idx")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isTopLevelRoute && useNavRail) {
                    NavigationRail(modifier = Modifier.statusBarsPadding()) {
                        navItems.forEachIndexed { idx, (route, label, icon) ->
                            val selected = currentDest?.hasRoute(route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(route) {
                                        popUpTo<ProjectsRoute> { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(icon, contentDescription = null) },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("rail_nav_$idx")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ProjectsRoute,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    composable<ProjectsRoute> {
                        ProjectsScreen(
                            projects = projects,
                            subscription = subscription,
                            strings = strings,
                            language = language,
                            themeMode = themeMode,
                            onToggleLanguage = vm::toggleLanguage,
                            onToggleTheme = vm::toggleThemeMode,
                            onOpenPremiumPlan = { vm.openPremiumDialog(null) },
                            onRequestCreateProject = vm::requestNewProjectAccess,
                            onCreateProject = { name, pkg, engine, sourceLang, websiteUrl, accent, logoUri ->
                                vm.createProject(
                                    appName = name,
                                    packageName = pkg,
                                    engineMode = engine,
                                    sourceLanguage = sourceLang,
                                    websiteUrl = websiteUrl,
                                    accentColorHex = accent,
                                    logoUri = logoUri
                                ) { createdId ->
                                    navController.navigate(WorkspaceRoute(projectId = createdId, initialTab = 0))
                                }
                            },
                            onImportHtmlClick = {
                                vm.requestNewProjectAccess {
                                    pendingImportTargetProjectId = null
                                    openSourceLauncher.launch(arrayOf("text/html", "application/zip", "text/plain", "application/x-httpd-php", "*/*"))
                                }
                            },
                            onOpenWorkspace = { projectId, tab ->
                                vm.resetBuildState()
                                navController.navigate(WorkspaceRoute(projectId = projectId, initialTab = tab))
                            },
                            onRunApp = { projectId ->
                                navController.navigate(RunnerRoute(projectId = projectId))
                            },
                            onDeleteProject = vm::deleteProject,
                            onOpenTemplates = {
                                navController.navigate(TemplatesRoute) {
                                    popUpTo<ProjectsRoute> { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }

                    composable<TemplatesRoute> {
                        TemplatesScreen(
                            strings = strings,
                            language = language,
                            onUseTemplate = { template ->
                                vm.createFromTemplate(template) { createdId ->
                                    navController.navigate(WorkspaceRoute(projectId = createdId, initialTab = 0))
                                }
                            },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }

                    composable<GuideRoute> {
                        GuideScreen(
                            strings = strings,
                            language = language,
                            themeMode = themeMode,
                            onSetLanguage = vm::setLanguage,
                            onToggleTheme = vm::toggleThemeMode,
                            modifier = Modifier.statusBarsPadding()
                        )
                    }

                    composable<WorkspaceRoute> { entry ->
                        val args = entry.toRoute<WorkspaceRoute>()
                        val project by vm.observeProject(args.projectId).collectAsStateWithLifecycle(initialValue = null)
                        WorkspaceScreen(
                            project = project,
                            initialTab = args.initialTab,
                            buildState = buildState,
                            subscription = subscription,
                            strings = strings,
                            language = language,
                            onOpenPremiumPlan = { vm.openPremiumDialog(null) },
                            onBack = { navController.popBackStack() },
                            onUploadHtmlClick = {
                                pendingImportTargetProjectId = args.projectId
                                openSourceLauncher.launch(arrayOf("text/html", "application/zip", "text/plain", "application/x-httpd-php", "*/*"))
                            },
                            onPickLogoUri = { targetProject, uri, onDone ->
                                vm.updateProjectLogo(targetProject, uri, onDone)
                            },
                            onRemoveLogo = vm::clearProjectLogo,
                            onHtmlChanged = vm::updateProjectHtml,
                            onIdentitySave = vm::updateProjectIdentity,
                            onAddCustomAssets = { target, uris -> vm.addCustomAssetsFromUris(target, uris) },
                            onRenameCustomAsset = vm::renameCustomAsset,
                            onRemoveCustomAsset = vm::removeCustomAsset,
                            onTogglePermission = vm::togglePermission,
                            onBulkSetPermissions = vm::setPermissionsBulk,
                            onUpdateNotificationConfig = vm::updateNotificationConfig,
                            onRegenerateAdminKeys = { target -> vm.regenerateAdminApiKeys(target) },
                            onSendAdminPush = vm::sendAdminLiveNotification,
                            onPickNotificationLogoUri = { targetProject, uri, onDone ->
                                vm.updateNotificationLogo(targetProject, uri, onDone)
                            },
                            onClearNotificationLogo = vm::clearNotificationLogo,
                            onToggleSecurity = vm::toggleSecurityOption,
                            onOrientationChange = vm::updateProjectOrientation,
                            onFullscreenChange = vm::updateFullscreenMode,
                            onBuildClick = { target, overrideHtml ->
                                vm.buildArtifacts(target, overrideHtml)
                            },
                            onRunFullscreen = { id ->
                                navController.navigate(RunnerRoute(projectId = id))
                            }
                        )
                    }

                    composable<RunnerRoute> { entry ->
                        val args = entry.toRoute<RunnerRoute>()
                        val project by vm.observeProject(args.projectId).collectAsStateWithLifecycle(initialValue = null)
                        RunnerScreen(
                            project = project,
                            strings = strings,
                            language = language,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }

        if (premiumModal.visible) {
            PremiumPlanDialog(
                subscription = subscription,
                projectCount = projects.size,
                blockReason = premiumModal.blockReason,
                strings = strings,
                language = language,
                onActivateKey = vm::activatePremiumKey,
                onDismiss = vm::dismissPremiumDialog,
                onFeedback = { msg ->
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(msg)
                    }
                }
            )
        }
    }
}

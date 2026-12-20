package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.HopeNativeDatabase
import com.example.data.preferences.StudioPreferences
import com.example.data.repository.ProjectRepository
import com.example.engine.AdminNotificationApi
import com.example.engine.AssetStorageHelper
import com.example.engine.BinaryManifestCompiler
import com.example.engine.BuildArtifactsResult
import com.example.engine.HtmlToNativeParser
import com.example.engine.LogoStorageHelper
import com.example.engine.PackageBuilderEngine
import com.example.engine.PhpRuntimePreprocessor
import com.example.engine.PremiumActivationResult
import com.example.engine.PremiumBlockReason
import com.example.engine.SubscriptionState
import com.example.engine.TemplateCatalog
import com.example.model.AppProject
import com.example.model.CustomAssetItem
import com.example.model.CustomNotificationConfig
import com.example.model.PermissionCatalog
import com.example.model.RenderEngineMode
import com.example.model.ScreenOrientationMode
import com.example.model.SecurityCatalog
import com.example.model.SourceLanguage
import com.example.model.StarterTemplate
import com.example.ui.i18n.AppLanguage
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

sealed class BuildUiState {
    data object Idle : BuildUiState()
    data class Building(val logs: List<String>) : BuildUiState()
    data class Success(val projectId: Long, val result: BuildArtifactsResult) : BuildUiState()
    data class Error(val message: String, val logs: List<String>) : BuildUiState()
}

data class PremiumModalState(
    val visible: Boolean = false,
    val blockReason: PremiumBlockReason? = null
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val db = HopeNativeDatabase.getInstance(application)
    private val repository = ProjectRepository(db.projectDao())
    private val preferences = StudioPreferences(application)

    val projects: StateFlow<List<AppProject>> = repository.projects.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val language: StateFlow<AppLanguage> = preferences.languageFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppLanguage.EN
    )

    val themeMode: StateFlow<ThemeMode> = preferences.themeModeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ThemeMode.DARK
    )

    val subscriptionState: StateFlow<SubscriptionState> = preferences.subscriptionFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SubscriptionState()
    )

    private val _premiumModal = MutableStateFlow(PremiumModalState())
    val premiumModal: StateFlow<PremiumModalState> = _premiumModal.asStateFlow()

    private val _buildState = MutableStateFlow<BuildUiState>(BuildUiState.Idle)
    val buildState: StateFlow<BuildUiState> = _buildState.asStateFlow()
    private val projectMutationMutex = Mutex()
    @Volatile
    private var initialDeviceSyncDone = false

    init {
        com.example.data.local.ProjectHtmlStore.init(application)
        viewModelScope.launch {
            try {
                preferences.syncWithRemoteDeviceLedger()
            } finally {
                initialDeviceSyncDone = true
            }
        }
    }

    fun openPremiumDialog(reason: PremiumBlockReason? = null) {
        _premiumModal.value = PremiumModalState(visible = true, blockReason = reason)
    }

    fun dismissPremiumDialog() {
        _premiumModal.value = PremiumModalState(visible = false, blockReason = null)
    }

    fun activatePremiumKey(rawKey: String, onDone: (PremiumActivationResult) -> Unit) {
        viewModelScope.launch {
            val result = preferences.activateWithSecretKey(rawKey)
            if (result is PremiumActivationResult.Activated) {
                _premiumModal.value = PremiumModalState(visible = false, blockReason = null)
            }
            onDone(result)
        }
    }

    fun requestNewProjectAccess(onAllowed: () -> Unit) {
        viewModelScope.launch {
            val block = checkCanCreateProject()
            if (block != null) {
                openPremiumDialog(block)
            } else {
                onAllowed()
            }
        }
    }

    private suspend fun checkCanCreateProject(): PremiumBlockReason? {
        if (!initialDeviceSyncDone) {
            withTimeoutOrNull(2500L) { preferences.syncWithRemoteDeviceLedger() }
            initialDeviceSyncDone = true
        } else {
            preferences.recordMonotonicClock()
        }
        val sub = preferences.getSubscriptionSnapshot()
        val count = repository.getProjectCount()
        if (sub.canCreateProject(count)) return null
        return when {
            sub.isExpired() -> PremiumBlockReason.PREMIUM_EXPIRED
            sub.isPremiumTimeActive() -> PremiumBlockReason.PREMIUM_QUOTA_EXHAUSTED
            else -> PremiumBlockReason.FREE_PROJECT_LIMIT
        }
    }

    private suspend fun checkCanExportBuild(): PremiumBlockReason? {
        if (!initialDeviceSyncDone) {
            withTimeoutOrNull(2500L) { preferences.syncWithRemoteDeviceLedger() }
            initialDeviceSyncDone = true
        } else {
            preferences.recordMonotonicClock()
        }
        val sub = preferences.getSubscriptionSnapshot()
        if (sub.canExportBuild()) return null
        return when {
            sub.isExpired() -> PremiumBlockReason.PREMIUM_EXPIRED
            sub.isPremiumTimeActive() -> PremiumBlockReason.PREMIUM_QUOTA_EXHAUSTED
            else -> PremiumBlockReason.FREE_EXPORT_LIMIT
        }
    }

    fun observeProject(projectId: Long) = repository.observeProject(projectId)

    private fun deleteProjectExports(projectId: Long) {
        val dir = File(getApplication<Application>().filesDir, "exports/$projectId")
        PackageBuilderEngine.clearProjectExportDir(dir)
    }

    private suspend fun mutateProject(
        projectId: Long,
        invalidateBuild: Boolean = true,
        transform: (AppProject) -> AppProject
    ): AppProject? = projectMutationMutex.withLock {
        val current = repository.getProject(projectId) ?: return@withLock null
        val transformed = transform(current)
        val finalProject = if (invalidateBuild) {
            deleteProjectExports(projectId)
            if (_buildState.value !is BuildUiState.Building) {
                _buildState.value = BuildUiState.Idle
            }
            transformed.copy(
                lastApkPath = null,
                lastAabPath = null,
                lastSourceZipPath = null,
                lastSmsSenderApkPath = null
            )
        } else {
            transformed
        }
        repository.updateProject(finalProject)
        finalProject
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { preferences.setLanguage(lang) }
    }

    fun toggleLanguage() {
        val next = if (language.value == AppLanguage.EN) AppLanguage.BN else AppLanguage.EN
        setLanguage(next)
    }

    fun toggleThemeMode() {
        val next = if (themeMode.value == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
        viewModelScope.launch { preferences.setThemeMode(next) }
    }

    fun createProject(
        appName: String,
        packageName: String,
        htmlContent: String? = null,
        importedFileName: String? = null,
        engineMode: RenderEngineMode = RenderEngineMode.HYBRID_BRIDGE,
        sourceLanguage: SourceLanguage = SourceLanguage.HTML,
        websiteUrl: String = "",
        accentColorHex: Long = 0xFF00DFAA,
        permissions: Set<String> = PermissionCatalog.essentialIds(),
        logoUri: Uri? = null,
        onCreated: (Long) -> Unit
    ) {
        viewModelScope.launch {
            val block = checkCanCreateProject()
            if (block != null) {
                openPremiumDialog(block)
                return@launch
            }
            val cleanName = appName.trim().ifBlank { "My Native App" }
            val cleanPkg = sanitizePackageName(packageName, cleanName)
            val cleanUrl = websiteUrl.trim()
            val finalPermissions = if (sourceLanguage == SourceLanguage.WEBVIEW_URL || cleanUrl.isNotEmpty()) {
                permissions + "INTERNET" + "ACCESS_NETWORK_STATE"
            } else {
                permissions
            }
            val defaultSource = when (sourceLanguage) {
                SourceLanguage.PHP_HYBRID ->
                    TemplateCatalog.templates.firstOrNull { it.sourceLanguage == SourceLanguage.PHP_HYBRID }?.htmlContent
                        ?: TemplateCatalog.starterHtmlDefault
                SourceLanguage.WEBVIEW_URL ->
                    TemplateCatalog.webviewFallbackHtml(cleanName, cleanUrl.ifBlank { "https://example.com" })
                SourceLanguage.HTML -> TemplateCatalog.starterHtmlDefault
            }
            val project = AppProject(
                appName = cleanName,
                packageName = cleanPkg,
                htmlContent = htmlContent ?: defaultSource,
                enabledPermissions = finalPermissions,
                accentColorHex = accentColorHex,
                engineMode = RenderEngineMode.HYBRID_BRIDGE,
                sourceLanguage = sourceLanguage,
                phpEndpointUrl = cleanUrl,
                importedFileName = importedFileName ?: sourceLanguage.defaultFileName,
                securityOptions = SecurityCatalog.defaultEnabledIds()
            )
            val id = repository.createProject(project)
            preferences.incrementProjectsCreated(repository.getProjectCount())
            if (logoUri != null) {
                projectMutationMutex.withLock {
                    val savedLogo = LogoStorageHelper.saveLogoFromUri(getApplication(), logoUri, id)
                    if (savedLogo != null) {
                        val current = repository.getProject(id) ?: project.copy(id = id)
                        repository.updateProject(current.copy(logoPath = savedLogo))
                    }
                }
            }
            _buildState.value = BuildUiState.Idle
            onCreated(id)
        }
    }

    fun createFromTemplate(template: StarterTemplate, onCreated: (Long) -> Unit) {
        val defaultUrl = if (template.sourceLanguage == SourceLanguage.WEBVIEW_URL) {
            "https://example.com"
        } else {
            ""
        }
        createProject(
            appName = template.defaultAppName,
            packageName = template.defaultPackageName,
            htmlContent = template.htmlContent,
            importedFileName = template.sourceLanguage.defaultFileName,
            engineMode = RenderEngineMode.HYBRID_BRIDGE,
            sourceLanguage = template.sourceLanguage,
            websiteUrl = defaultUrl,
            accentColorHex = template.accentColorHex,
            permissions = template.recommendedPermissions,
            onCreated = onCreated
        )
    }

    fun importHtmlFromUri(uri: Uri, targetProjectId: Long? = null, onDone: (Long, String) -> Unit) {
        viewModelScope.launch {
            if (targetProjectId == null) {
                val block = checkCanCreateProject()
                if (block != null) {
                    openPremiumDialog(block)
                    return@launch
                }
            }
            val meta = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = getApplication<Application>().contentResolver
                    val fileName = resolveFileName(uri) ?: "index.html"
                    val header = ByteArray(4)
                    val readLen = resolver.openInputStream(uri)?.use { it.read(header) } ?: -1
                    val isZipHeader = readLen >= 4 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()
                    val isZip = fileName.endsWith(".zip", ignoreCase = true) || isZipHeader
                    fileName to isZip
                }
            }
            meta.onSuccess { (fileName, isZip) ->
                if (isZip) {
                    val tempExtractId = targetProjectId ?: System.currentTimeMillis()
                    val bundle = AssetStorageHelper.importWebsiteZipFromUri(
                        context = getApplication(),
                        uri = uri,
                        projectId = tempExtractId
                    )
                    if (bundle == null) {
                        if (targetProjectId == null) {
                            AssetStorageHelper.deleteProjectAssetsDir(getApplication(), tempExtractId)
                        }
                        return@onSuccess
                    }
                    val parsed = withContext(Dispatchers.Default) {
                        HtmlToNativeParser.parse(bundle.entryContent, fileName.substringBeforeLast('.'))
                    }
                    val resolvedProjectId = if (targetProjectId != null) {
                        targetProjectId
                    } else {
                        val cleanTitle = parsed.title.take(26).ifBlank {
                            fileName.substringBeforeLast('.').take(26).ifBlank { "Web Site App" }
                        }
                        val createdId = repository.createProject(
                            AppProject(
                                appName = cleanTitle,
                                packageName = sanitizePackageName("", cleanTitle),
                                htmlContent = bundle.entryContent,
                                importedFileName = bundle.entryFileName,
                                engineMode = RenderEngineMode.HYBRID_BRIDGE,
                                sourceLanguage = if (bundle.isPhp) SourceLanguage.PHP_HYBRID else SourceLanguage.HTML,
                                securityOptions = SecurityCatalog.defaultEnabledIds()
                            )
                        )
                        // Relocate extracted asset files to the real DB project ID folder cleanly
                        val realAssetDir = File(getApplication<Application>().filesDir, "project_assets/$createdId")
                        val movedAssets = withContext(Dispatchers.IO) {
                            if (!realAssetDir.exists()) realAssetDir.mkdirs()
                            bundle.assets.map { asset ->
                                val src = File(asset.storedPath)
                                val dst = File(realAssetDir, src.name)
                                if (src.exists() && src.absolutePath != dst.absolutePath) {
                                    if (!src.renameTo(dst)) {
                                        runCatching {
                                            src.copyTo(dst, overwrite = true)
                                            src.delete()
                                        }
                                    }
                                    asset.copy(storedPath = dst.absolutePath)
                                } else {
                                    asset
                                }
                            }
                        }
                        AssetStorageHelper.deleteProjectAssetsDir(getApplication(), tempExtractId)
                        mutateProject(createdId) { existing ->
                            existing.copy(customAssets = movedAssets)
                        }
                        preferences.incrementProjectsCreated(repository.getProjectCount())
                        onDone(createdId, "${bundle.entryFileName} + ${movedAssets.size} files")
                        return@onSuccess
                    }

                    mutateProject(resolvedProjectId) { existing ->
                        existing.copy(
                            htmlContent = bundle.entryContent,
                            importedFileName = bundle.entryFileName,
                            engineMode = RenderEngineMode.HYBRID_BRIDGE,
                            sourceLanguage = if (bundle.isPhp) SourceLanguage.PHP_HYBRID else SourceLanguage.HTML,
                            customAssets = (existing.customAssets + bundle.assets)
                                .distinctBy { it.fileName.lowercase() }
                        )
                    }
                    onDone(resolvedProjectId, "${bundle.entryFileName} + ${bundle.assets.size} files")
                    return@onSuccess
                }

                // Stream single HTML / PHP file up to 10 MB safely off the main thread
                val sourceText = withContext(Dispatchers.IO) {
                    runCatching {
                        val maxBytes = 10 * 1024 * 1024
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        getApplication<Application>().contentResolver.openInputStream(uri)?.use { inp ->
                            while (true) {
                                val n = inp.read(buf)
                                if (n <= 0) break
                                if (out.size() + n > maxBytes) {
                                    throw IllegalStateException("HTML file exceeds 10 MB limit")
                                }
                                out.write(buf, 0, n)
                            }
                        }
                        out.toString(Charsets.UTF_8.name())
                    }.getOrNull()
                } ?: return@onSuccess

                val isPhp = withContext(Dispatchers.Default) {
                    fileName.endsWith(".php", ignoreCase = true) || PhpRuntimePreprocessor.containsPhp(sourceText)
                }
                val detectedLang = if (isPhp) SourceLanguage.PHP_HYBRID else SourceLanguage.HTML
                val parsed = withContext(Dispatchers.Default) {
                    HtmlToNativeParser.parse(sourceText, fileName.substringBeforeLast('.'))
                }
                if (targetProjectId != null) {
                    val updated = mutateProject(targetProjectId) { existing ->
                        existing.copy(
                            htmlContent = sourceText,
                            importedFileName = fileName,
                            engineMode = RenderEngineMode.HYBRID_BRIDGE,
                            sourceLanguage = detectedLang
                        )
                    }
                    if (updated != null) {
                        onDone(targetProjectId, fileName)
                        return@onSuccess
                    }
                }
                val newName = parsed.title.take(26).ifBlank { "Imported App" }
                createProject(
                    appName = newName,
                    packageName = sanitizePackageName("", newName),
                    htmlContent = sourceText,
                    importedFileName = fileName,
                    engineMode = RenderEngineMode.HYBRID_BRIDGE,
                    sourceLanguage = detectedLang,
                    onCreated = { id -> onDone(id, fileName) }
                )
            }
        }
    }

    fun updateProjectLogo(project: AppProject, uri: Uri, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val savedPath = projectMutationMutex.withLock {
                val newPath = LogoStorageHelper.saveLogoFromUri(getApplication(), uri, project.id)
                if (newPath != null) {
                    val current = repository.getProject(project.id)
                    if (current != null) {
                        val oldPath = current.logoPath
                        repository.updateProject(
                            current.copy(
                                logoPath = newPath,
                                lastApkPath = null,
                                lastAabPath = null,
                                lastSourceZipPath = null,
                                lastSmsSenderApkPath = null
                            )
                        )
                        if (oldPath != null && oldPath != newPath) {
                            LogoStorageHelper.deleteLogoFile(oldPath)
                        }
                    }
                }
                newPath
            }
            onDone(savedPath != null)
        }
    }

    fun clearProjectLogo(project: AppProject) {
        viewModelScope.launch {
            mutateProject(project.id) { latest ->
                LogoStorageHelper.deleteLogoFile(latest.logoPath)
                latest.copy(logoPath = null)
            }
        }
    }

    fun updateProjectHtml(project: AppProject, html: String) {
        viewModelScope.launch {
            mutateProject(project.id) { latest -> latest.copy(htmlContent = html) }
        }
    }

    fun updateProjectIdentity(
        project: AppProject,
        appName: String,
        packageName: String,
        versionName: String,
        versionCode: Int,
        engineMode: RenderEngineMode,
        sourceLanguage: SourceLanguage,
        phpEndpointUrl: String,
        orientationMode: ScreenOrientationMode,
        accentColorHex: Long
    ) {
        viewModelScope.launch {
            val cleanUrl = phpEndpointUrl.trim()
            mutateProject(project.id) { latest ->
                val updatedPerms = if (sourceLanguage == SourceLanguage.WEBVIEW_URL || cleanUrl.isNotEmpty()) {
                    latest.enabledPermissions + "INTERNET" + "ACCESS_NETWORK_STATE"
                } else {
                    latest.enabledPermissions
                }
                latest.copy(
                    appName = appName.trim().ifBlank { latest.appName }.take(30),
                    packageName = sanitizePackageName(packageName, appName),
                    versionName = versionName.trim().ifBlank { "1.0.0" },
                    versionCode = versionCode.coerceAtLeast(1),
                    engineMode = RenderEngineMode.HYBRID_BRIDGE,
                    sourceLanguage = sourceLanguage,
                    phpEndpointUrl = cleanUrl,
                    enabledPermissions = updatedPerms,
                    orientationMode = orientationMode,
                    accentColorHex = accentColorHex
                )
            }
        }
    }

    fun togglePermission(project: AppProject, permissionId: String) {
        viewModelScope.launch {
            mutateProject(project.id) { latest ->
                val next = latest.enabledPermissions.toMutableSet()
                if (permissionId in next) next.remove(permissionId) else next.add(permissionId)
                latest.copy(enabledPermissions = next)
            }
        }
    }

    fun setPermissionsBulk(project: AppProject, permissions: Set<String>) {
        viewModelScope.launch {
            mutateProject(project.id) { latest ->
                latest.copy(enabledPermissions = permissions)
            }
        }
    }

    fun toggleSecurityOption(project: AppProject, optionId: String) {
        viewModelScope.launch {
            mutateProject(project.id) { latest ->
                val next = latest.securityOptions.toMutableSet()
                if (optionId in next) next.remove(optionId) else next.add(optionId)
                latest.copy(securityOptions = next)
            }
        }
    }

    fun updateProjectOrientation(project: AppProject, orientation: ScreenOrientationMode) {
        viewModelScope.launch {
            mutateProject(project.id) { latest ->
                latest.copy(orientationMode = orientation)
            }
        }
    }

    fun updateFullscreenMode(project: AppProject, enabled: Boolean) {
        viewModelScope.launch {
            mutateProject(project.id) { latest ->
                latest.copy(fullscreenMode = enabled)
            }
        }
    }

    fun updateNotificationConfig(project: AppProject, config: CustomNotificationConfig) {
        viewModelScope.launch {
            mutateProject(project.id) { latest ->
                val normalizedConfig = if (config.adminPushEnabled) {
                    AdminNotificationApi.ensureCredentials(config)
                } else {
                    config
                }
                val nextPerms = latest.enabledPermissions.toMutableSet()
                if (normalizedConfig.enabled) {
                    nextPerms.add("POST_NOTIFICATIONS")
                    nextPerms.add("RECEIVE_BOOT_COMPLETED")
                }
                if (normalizedConfig.adminPushEnabled) {
                    nextPerms.add("INTERNET")
                    nextPerms.add("ACCESS_NETWORK_STATE")
                    nextPerms.add("POST_NOTIFICATIONS")
                }
                latest.copy(
                    notificationConfig = normalizedConfig,
                    enabledPermissions = nextPerms
                )
            }
        }
    }

    fun regenerateAdminApiKeys(project: AppProject, onDone: (CustomNotificationConfig) -> Unit = {}) {
        viewModelScope.launch {
            val updated = mutateProject(project.id) { latest ->
                val regenerated = latest.notificationConfig.copy(
                    adminChannelId = AdminNotificationApi.generateChannelId(),
                    adminApiSecret = AdminNotificationApi.generateApiSecret()
                )
                latest.copy(notificationConfig = regenerated)
            }
            if (updated != null) {
                onDone(updated.notificationConfig)
            }
        }
    }

    fun sendAdminLiveNotification(
        project: AppProject,
        title: String,
        body: String,
        onDone: (Result<String>) -> Unit
    ) {
        viewModelScope.launch {
            val latest = mutateProject(project.id, invalidateBuild = false) { current ->
                val cfg = current.notificationConfig
                if (cfg.adminChannelId.isBlank() || cfg.adminApiSecret.isBlank()) {
                    current.copy(notificationConfig = AdminNotificationApi.ensureCredentials(cfg))
                } else {
                    current
                }
            } ?: project
            val sender = latest.notificationConfig.senderName.ifBlank { latest.appName }
            val result = AdminNotificationApi.sendLiveNotification(
                config = latest.notificationConfig,
                senderName = sender,
                title = title,
                body = body
            )
            onDone(result)
        }
    }

    fun updateNotificationLogo(project: AppProject, uri: Uri, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val savedPath = projectMutationMutex.withLock {
                val newPath = LogoStorageHelper.saveNotificationLogoFromUri(getApplication(), uri, project.id)
                if (newPath != null) {
                    val current = repository.getProject(project.id)
                    if (current != null) {
                        val oldPath = current.notificationConfig.logoPath
                        repository.updateProject(
                            current.copy(
                                notificationConfig = current.notificationConfig.copy(logoPath = newPath),
                                lastApkPath = null,
                                lastAabPath = null,
                                lastSourceZipPath = null,
                                lastSmsSenderApkPath = null
                            )
                        )
                        if (oldPath != null && oldPath != newPath) {
                            LogoStorageHelper.deleteLogoFile(oldPath)
                        }
                    }
                }
                newPath
            }
            onDone(savedPath != null)
        }
    }

    fun clearNotificationLogo(project: AppProject) {
        viewModelScope.launch {
            mutateProject(project.id) { latest ->
                LogoStorageHelper.deleteLogoFile(latest.notificationConfig.logoPath)
                latest.copy(
                    notificationConfig = latest.notificationConfig.copy(logoPath = null)
                )
            }
        }
    }

    fun addCustomAssetsFromUris(project: AppProject, uris: List<Uri>, onDone: (Int) -> Unit = {}) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val added = mutableListOf<CustomAssetItem>()
            for (uri in uris) {
                val item = AssetStorageHelper.saveAssetFromUri(getApplication(), uri, project.id)
                if (item != null) added.add(item)
            }
            if (added.isNotEmpty()) {
                mutateProject(project.id) { latest ->
                    latest.copy(customAssets = latest.customAssets + added)
                }
            }
            onDone(added.size)
        }
    }

    fun renameCustomAsset(project: AppProject, assetId: String, newName: String) {
        val cleanName = AssetStorageHelper.sanitizeAssetName(newName)
        viewModelScope.launch {
            mutateProject(project.id) { latest ->
                val updatedList = latest.customAssets.map { item ->
                    if (item.id == assetId) {
                        item.copy(
                            fileName = cleanName,
                            mimeType = AssetStorageHelper.guessMimeType(cleanName)
                        )
                    } else {
                        item
                    }
                }
                latest.copy(customAssets = updatedList)
            }
        }
    }

    fun removeCustomAsset(project: AppProject, assetId: String) {
        viewModelScope.launch {
            mutateProject(project.id) { latest ->
                val target = latest.customAssets.firstOrNull { it.id == assetId }
                if (target != null) {
                    AssetStorageHelper.deleteAssetFile(target.storedPath)
                }
                val updatedList = latest.customAssets.filterNot { it.id == assetId }
                latest.copy(customAssets = updatedList)
            }
        }
    }

    fun deleteProject(projectId: Long) {
        viewModelScope.launch {
            projectMutationMutex.withLock {
                val existing = repository.getProject(projectId)
                LogoStorageHelper.deleteLogoFile(existing?.logoPath)
                LogoStorageHelper.deleteLogoFile(existing?.notificationConfig?.logoPath)
                AssetStorageHelper.deleteProjectAssetsDir(getApplication(), projectId)
                runCatching {
                    File(getApplication<Application>().filesDir, "exports/$projectId").deleteRecursively()
                }
                repository.deleteProject(projectId)
                _buildState.value = BuildUiState.Idle
            }
        }
    }

    fun resetBuildState() {
        _buildState.value = BuildUiState.Idle
    }

    fun buildArtifacts(project: AppProject, overrideHtml: String? = null) {
        if (_buildState.value is BuildUiState.Building) return
        viewModelScope.launch {
            val block = checkCanExportBuild()
            if (block != null) {
                openPremiumDialog(block)
                return@launch
            }
            val liveLogs = mutableListOf<String>()
            _buildState.value = BuildUiState.Building(listOf("Starting Faysal Native Compiler..."))

            // Flush any queued mutations, overrideHtml, & clear old APK/AAB/ZIP before compiling latest snapshot
            val latestProject = projectMutationMutex.withLock {
                deleteProjectExports(project.id)
                val current = repository.getProject(project.id) ?: project
                val cleared = current.copy(
                    htmlContent = overrideHtml ?: current.htmlContent,
                    lastApkPath = null,
                    lastAabPath = null,
                    lastSourceZipPath = null,
                    lastSmsSenderApkPath = null
                )
                repository.updateProject(cleared)
                cleared
            }

            runCatching {
                PackageBuilderEngine.buildAllArtifacts(
                    context = getApplication(),
                    project = latestProject,
                    onLog = { line ->
                        liveLogs.add(line)
                        _buildState.value = BuildUiState.Building(liveLogs.toList())
                    }
                )
            }.onSuccess { result ->
                preferences.incrementExportsUsed()
                projectMutationMutex.withLock {
                    val fresh = repository.getProject(latestProject.id) ?: latestProject
                    repository.updateProject(
                        fresh.copy(
                            lastApkPath = result.apkFile.absolutePath,
                            lastAabPath = result.aabFile.absolutePath,
                            lastSourceZipPath = result.sourceZipFile.absolutePath,
                            lastSmsSenderApkPath = result.smsSenderApkFile?.absolutePath,
                            lastBuildTimestamp = result.builtAt
                        )
                    )
                }
                _buildState.value = BuildUiState.Success(latestProject.id, result)
            }.onFailure { err ->
                _buildState.value = BuildUiState.Error(
                    message = err.localizedMessage ?: "Build failed",
                    logs = liveLogs
                )
            }
        }
    }

    private fun resolveFileName(uri: Uri): String? {
        return runCatching {
            val cursor = getApplication<Application>().contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                val idx = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && it.moveToFirst()) it.getString(idx) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun sanitizePackageName(rawPkg: String, appName: String): String =
        BinaryManifestCompiler.sanitizePackageName(rawPkg, appName)

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return StudioViewModel(application) as T
        }
    }
}

package com.example.data.repository

import com.example.data.local.ProjectDao
import com.example.data.local.ProjectEntity
import com.example.model.AppProject
import com.example.model.CustomAssetItem
import com.example.model.CustomNotificationConfig
import com.example.model.RenderEngineMode
import com.example.model.ScreenOrientationMode
import com.example.model.SecurityCatalog
import com.example.model.SourceLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ProjectRepository(private val projectDao: ProjectDao) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val projects: Flow<List<AppProject>> = projectDao.observeAllProjects().map { list ->
        list.map { it.toDomain() }
    }

    fun observeProject(projectId: Long): Flow<AppProject?> =
        projectDao.observeProjectById(projectId).map { it?.toDomain() }

    suspend fun getProject(projectId: Long): AppProject? =
        projectDao.getProjectById(projectId)?.toDomain()

    suspend fun createProject(project: AppProject): Long {
        val now = System.currentTimeMillis()
        val entity = project.copy(createdAt = now, updatedAt = now).toEntity(existing = null)
        return projectDao.insertProject(entity)
    }

    suspend fun updateProject(project: AppProject) {
        val existing = projectDao.getProjectById(project.id)
        val entity = project.copy(updatedAt = System.currentTimeMillis()).toEntity(existing = existing)
        projectDao.updateProject(entity)
    }

    suspend fun getProjectCount(): Int = projectDao.getProjectCount()

    suspend fun deleteProject(projectId: Long) {
        val existing = projectDao.getProjectById(projectId)
        com.example.data.local.ProjectHtmlStore.deleteBlobsFor(
            htmlRef = existing?.htmlContent,
            assetsRef = existing?.customAssetsJson
        )
        projectDao.deleteProjectById(projectId)
    }

    private fun ProjectEntity.toDomain(): AppProject {
        val perms = enabledPermissionsCsv
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        val sec = securityOptionsCsv
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        val rawAssetsJson = com.example.data.local.ProjectHtmlStore.decodeAssetsJsonFromDb(customAssetsJson)
        val assets = runCatching {
            json.decodeFromString<List<CustomAssetItem>>(rawAssetsJson)
        }.getOrDefault(emptyList())
        val notifConfig = runCatching {
            json.decodeFromString<CustomNotificationConfig>(notificationConfigJson)
        }.getOrDefault(CustomNotificationConfig())
        val resolvedHtml = com.example.data.local.ProjectHtmlStore.decodeHtmlFromDb(htmlContent)
        return AppProject(
            id = id,
            appName = appName,
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            htmlContent = resolvedHtml,
            enabledPermissions = perms,
            accentColorHex = accentColorHex,
            engineMode = runCatching { RenderEngineMode.valueOf(engineMode) }
                .getOrDefault(RenderEngineMode.HYBRID_BRIDGE),
            orientationMode = runCatching { ScreenOrientationMode.valueOf(orientationMode) }
                .getOrDefault(ScreenOrientationMode.PORTRAIT),
            fullscreenMode = fullscreenMode,
            importedFileName = importedFileName,
            logoPath = logoPath,
            sourceLanguage = runCatching { SourceLanguage.valueOf(sourceLanguage) }
                .getOrDefault(SourceLanguage.HTML),
            phpEndpointUrl = phpEndpointUrl,
            securityOptions = if (sec.isEmpty()) SecurityCatalog.defaultEnabledIds() else sec,
            customAssets = assets,
            notificationConfig = notifConfig,
            lastApkPath = lastApkPath,
            lastAabPath = lastAabPath,
            lastSourceZipPath = lastSourceZipPath,
            lastSmsSenderApkPath = lastSmsSenderApkPath,
            lastBuildTimestamp = lastBuildTimestamp,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun AppProject.toEntity(existing: ProjectEntity?): ProjectEntity {
        val rawAssetsJson = runCatching { json.encodeToString(customAssets) }.getOrDefault("[]")
        val encodedAssetsJson = com.example.data.local.ProjectHtmlStore.encodeAssetsJsonForDb(
            projectId = id,
            rawJson = rawAssetsJson,
            existingDbRef = existing?.customAssetsJson
        )
        val encodedHtml = com.example.data.local.ProjectHtmlStore.encodeHtmlForDb(
            projectId = id,
            rawHtml = htmlContent,
            existingDbRef = existing?.htmlContent
        )
        val notifJson = runCatching { json.encodeToString(notificationConfig) }.getOrDefault("{}")
        return ProjectEntity(
            id = id,
            appName = appName,
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            htmlContent = encodedHtml,
            enabledPermissionsCsv = enabledPermissions.joinToString(","),
            accentColorHex = accentColorHex,
            engineMode = engineMode.name,
            orientationMode = orientationMode.name,
            fullscreenMode = fullscreenMode,
            importedFileName = importedFileName,
            logoPath = logoPath,
            sourceLanguage = sourceLanguage.name,
            phpEndpointUrl = phpEndpointUrl,
            securityOptionsCsv = securityOptions.joinToString(","),
            customAssetsJson = encodedAssetsJson,
            notificationConfigJson = notifJson,
            lastApkPath = lastApkPath,
            lastAabPath = lastAabPath,
            lastSourceZipPath = lastSourceZipPath,
            lastSmsSenderApkPath = lastSmsSenderApkPath,
            lastBuildTimestamp = lastBuildTimestamp,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }
}

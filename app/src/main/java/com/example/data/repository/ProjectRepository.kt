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
        val entity = project.copy(createdAt = now, updatedAt = now).toEntity()
        return projectDao.insertProject(entity)
    }

    suspend fun updateProject(project: AppProject) {
        val entity = project.copy(updatedAt = System.currentTimeMillis()).toEntity()
        projectDao.updateProject(entity)
    }

    suspend fun getProjectCount(): Int = projectDao.getProjectCount()

    suspend fun deleteProject(projectId: Long) {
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
        val assets = runCatching {
            json.decodeFromString<List<CustomAssetItem>>(customAssetsJson)
        }.getOrDefault(emptyList())
        val notifConfig = runCatching {
            json.decodeFromString<CustomNotificationConfig>(notificationConfigJson)
        }.getOrDefault(CustomNotificationConfig())
        return AppProject(
            id = id,
            appName = appName,
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            htmlContent = htmlContent,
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

    private fun AppProject.toEntity(): ProjectEntity {
        val assetsJson = runCatching { json.encodeToString(customAssets) }.getOrDefault("[]")
        val notifJson = runCatching { json.encodeToString(notificationConfig) }.getOrDefault("{}")
        return ProjectEntity(
            id = id,
            appName = appName,
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            htmlContent = htmlContent,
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
            customAssetsJson = assetsJson,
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

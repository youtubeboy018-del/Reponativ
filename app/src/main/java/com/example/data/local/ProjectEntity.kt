package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val htmlContent: String,
    val enabledPermissionsCsv: String,
    val accentColorHex: Long,
    val engineMode: String,
    val orientationMode: String,
    val fullscreenMode: Boolean = true,
    val importedFileName: String,
    val logoPath: String? = null,
    val sourceLanguage: String = "HTML",
    val phpEndpointUrl: String = "",
    val securityOptionsCsv: String = "OBFUSCATE_R8,ANTI_TAMPER_SIGNATURE,ASSET_ENCRYPTION,NO_CLEARTEXT_BACKUP",
    val customAssetsJson: String = "[]",
    val notificationConfigJson: String = "{}",
    val lastApkPath: String?,
    val lastAabPath: String?,
    val lastSourceZipPath: String?,
    val lastSmsSenderApkPath: String? = null,
    val lastBuildTimestamp: Long?,
    val createdAt: Long,
    val updatedAt: Long
)

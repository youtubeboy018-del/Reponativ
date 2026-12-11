package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
object ProjectsRoute

@Serializable
object TemplatesRoute

@Serializable
object GuideRoute

@Serializable
data class WorkspaceRoute(
    val projectId: Long,
    val initialTab: Int = 0
)

@Serializable
data class RunnerRoute(
    val projectId: Long
)

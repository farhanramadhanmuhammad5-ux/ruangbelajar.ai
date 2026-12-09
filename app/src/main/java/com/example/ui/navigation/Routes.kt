package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable data object RouteHome
@Serializable data object RouteCourses
@Serializable data object RouteRecord
@Serializable data object RouteMaterials
@Serializable data object RouteSettings

@Serializable data class RouteCourseDetail(val courseId: Long)
@Serializable data class RouteLectureWorkspace(val sessionId: Long)
@Serializable data class RouteSpeakerSelection(val sessionId: Long)

@Serializable data object RouteSearchAssistant
@Serializable data object RouteModelManager
@Serializable data object RouteDictionary
@Serializable data object RouteStudyTools

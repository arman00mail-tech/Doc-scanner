package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface AppRoute {
    @Serializable data object Home : AppRoute
    @Serializable data object Documents : AppRoute
    @Serializable data object Tools : AppRoute
    @Serializable data object Settings : AppRoute
    @Serializable data class CameraScanner(
        val targetDocId: Long = -1L,
        val replacePageId: Long = -1L,
        val folderId: Long = -1L,
        val isSecure: Boolean = false
    ) : AppRoute
    @Serializable data class DocumentEditor(val documentId: Long) : AppRoute
    @Serializable data class PdfViewer(val documentId: Long) : AppRoute
    @Serializable data class OcrViewer(val documentId: Long) : AppRoute
    @Serializable data class PdfTools(val initialTool: String = "merge") : AppRoute
    @Serializable data object ImageTools : AppRoute
    @Serializable data class QrTools(val startTab: Int = 0) : AppRoute
    @Serializable data object CloudBackup : AppRoute
    @Serializable data object SecureVault : AppRoute
}

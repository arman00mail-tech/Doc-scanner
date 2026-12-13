package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val parentId: Long? = null,
    val isSecure: Boolean = false,
    val colorIndex: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val folderId: Long? = null,
    val filePath: String,
    val thumbnailPath: String? = null,
    val mimeType: String = "application/pdf",
    val fileSize: Long = 0L,
    val pageCount: Int = 1,
    val isFavorite: Boolean = false,
    val isPinned: Boolean = false,
    val isSecure: Boolean = false,
    val isPasswordProtected: Boolean = false,
    val extractedText: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "scanned_pages")
data class ScannedPageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentId: Long,
    val pageIndex: Int,
    val originalImagePath: String,
    val processedImagePath: String,
    val filterMode: String = FilterMode.ORIGINAL.name,
    val rotationDegrees: Int = 0,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val sharpness: Float = 0f,
    val saturation: Float = 1f,
    val noiseReduction: Boolean = false,
    val shadowRemoval: Boolean = false,
    val backgroundCleanup: Boolean = false,
    val qualityEnhance: Boolean = false,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val cornersJson: String? = null
)

@Entity(tableName = "qr_history")
data class QrHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val content: String,
    val formatLabel: String,
    val isGenerated: Boolean = false,
    val imagePath: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

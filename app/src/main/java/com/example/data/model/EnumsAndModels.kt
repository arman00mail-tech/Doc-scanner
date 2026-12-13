package com.example.data.model

import kotlinx.serialization.Serializable

enum class PdfPageSize(val label: String, val widthPt: Float, val heightPt: Float) {
    A1("A1", 1684f, 2384f),
    A2("A2", 1191f, 1684f),
    A3("A3", 842f, 1191f),
    A4("A4", 595f, 842f),
    A5("A5", 420f, 595f),
    A6("A6", 298f, 420f),
    LETTER("Letter", 612f, 792f),
    LEGAL("Legal", 612f, 1008f),
    EXECUTIVE("Executive", 522f, 756f),
    CUSTOM("Custom", 595f, 842f)
}

enum class PageOrientation { PORTRAIT, LANDSCAPE }

enum class FilterMode(val displayName: String) {
    ORIGINAL("Original"),
    BLACK_AND_WHITE("B&W"),
    GRAYSCALE("Grayscale"),
    COLOR("Color"),
    MAGIC_COLOR("Magic Color"),
    LIGHTEN("Lighten"),
    DARKEN("Darken"),
    DOCUMENT_ENHANCE("Doc Enhance")
}

enum class SortOption { NAME_ASC, NAME_DESC, DATE_DESC, DATE_ASC, SIZE_DESC, SIZE_ASC }

enum class ViewMode { GRID, LIST }

enum class AppThemeMode { SYSTEM, LIGHT, DARK }

enum class AppLanguage(val code: String, val label: String) {
    ENGLISH("en", "English"),
    BANGLA("bn", "বাংলা")
}

enum class ImageFormatOption(val ext: String, val mimeType: String) {
    JPG("jpg", "image/jpeg"),
    JPEG("jpeg", "image/jpeg"),
    PNG("png", "image/png"),
    WEBP("webp", "image/webp")
}

enum class OcrLanguageMode(val label: String) {
    ENGLISH("English"),
    BANGLA("বাংলা (Bangla)"),
    BILINGUAL("English + বাংলা")
}

@Serializable
data class NormalizedPoint(val x: Float, val y: Float)

@Serializable
data class QuadPoints(
    val topLeft: NormalizedPoint = NormalizedPoint(0.06f, 0.08f),
    val topRight: NormalizedPoint = NormalizedPoint(0.94f, 0.08f),
    val bottomRight: NormalizedPoint = NormalizedPoint(0.94f, 0.92f),
    val bottomLeft: NormalizedPoint = NormalizedPoint(0.06f, 0.92f)
)

data class PageAdjustmentSettings(
    val filterMode: FilterMode = FilterMode.ORIGINAL,
    val rotationDegrees: Int = 0,
    val brightness: Float = 0f,      // -100..100
    val contrast: Float = 1f,        // 0.5..2.0
    val sharpness: Float = 0f,       // 0..100
    val saturation: Float = 1f,      // 0..2.0
    val noiseReduction: Boolean = false,
    val shadowRemoval: Boolean = false,
    val backgroundCleanup: Boolean = false,
    val qualityEnhance: Boolean = false,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val corners: QuadPoints? = null
)

data class PdfExportConfig(
    val fileName: String = "DocuScan_${System.currentTimeMillis()}",
    val pageSize: PdfPageSize = PdfPageSize.A4,
    val customWidthMm: Float = 210f,
    val customHeightMm: Float = 297f,
    val orientation: PageOrientation = PageOrientation.PORTRAIT,
    val marginDp: Float = 24f,
    val qualityPercent: Int = 85,
    val compress: Boolean = true,
    val password: String = "",
    val title: String = "",
    val author: String = "",
    val subject: String = "",
    val keywords: String = ""
)

data class StorageStats(
    val totalBytes: Long = 0L,
    val documentsBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val documentCount: Int = 0,
    val folderCount: Int = 0
)

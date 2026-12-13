package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.DocuScanApp
import com.example.data.model.DocumentEntity
import com.example.data.model.FilterMode
import com.example.data.model.ImageFormatOption
import com.example.data.model.OcrLanguageMode
import com.example.data.model.PageAdjustmentSettings
import com.example.data.model.PdfExportConfig
import com.example.data.model.QuadPoints
import com.example.data.model.ScannedPageEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as DocuScanApp
    val repo = app.container.documentRepository
    val imageProcessor = app.container.imageProcessorEngine
    val pdfEngine = app.container.pdfEngine
    val ocrEngine = app.container.ocrEngine

    private val _docId = MutableStateFlow<Long?>(null)

    val document: StateFlow<DocumentEntity?> = _docId
        .filterNotNull()
        .flatMapLatest { repo.observeDocumentById(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val pages: StateFlow<List<ScannedPageEntity>> = _docId
        .filterNotNull()
        .flatMapLatest { repo.observePagesForDocument(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activePageIndex = MutableStateFlow(0)
    val activePageIndex: StateFlow<Int> = _activePageIndex.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _ocrText = MutableStateFlow("")
    val ocrText: StateFlow<String> = _ocrText.asStateFlow()

    private val _ocrLanguage = MutableStateFlow(OcrLanguageMode.BILINGUAL)
    val ocrLanguage: StateFlow<OcrLanguageMode> = _ocrLanguage.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _previewTick = MutableStateFlow(0)
    val previewTick: StateFlow<Int> = _previewTick.asStateFlow()

    fun loadDocument(documentId: Long) {
        if (_docId.value != documentId) {
            _docId.value = documentId
            _activePageIndex.value = 0
            viewModelScope.launch {
                repo.markOpened(documentId)
                val doc = repo.getDocumentById(documentId)
                if (doc != null) {
                    _ocrText.value = doc.extractedText
                }
            }
        }
    }

    fun selectPage(index: Int) {
        _activePageIndex.value = index.coerceAtLeast(0)
    }

    fun clearMessage() { _message.value = null }

    fun settingsFromPage(page: ScannedPageEntity): PageAdjustmentSettings {
        return PageAdjustmentSettings(
            filterMode = runCatching { FilterMode.valueOf(page.filterMode) }.getOrDefault(FilterMode.ORIGINAL),
            rotationDegrees = page.rotationDegrees,
            brightness = page.brightness,
            contrast = page.contrast,
            sharpness = page.sharpness,
            saturation = page.saturation,
            noiseReduction = page.noiseReduction,
            shadowRemoval = page.shadowRemoval,
            backgroundCleanup = page.backgroundCleanup,
            qualityEnhance = page.qualityEnhance,
            cropLeft = page.cropLeft,
            cropTop = page.cropTop,
            cropRight = page.cropRight,
            cropBottom = page.cropBottom,
            corners = repo.parseQuad(page.cornersJson)
        )
    }

    fun applyPageSettings(page: ScannedPageEntity, newSettings: PageAdjustmentSettings) {
        viewModelScope.launch {
            _isProcessing.value = true
            repo.updatePageProcessing(page, newSettings)
            _previewTick.value++
            _isProcessing.value = false
        }
    }

    fun rotateActivePage(page: ScannedPageEntity, deltaDegrees: Int = 90) {
        val curr = settingsFromPage(page)
        applyPageSettings(page, curr.copy(rotationDegrees = (curr.rotationDegrees + deltaDegrees) % 360))
    }

    fun updatePageCorners(page: ScannedPageEntity, quad: QuadPoints) {
        val curr = settingsFromPage(page)
        applyPageSettings(page, curr.copy(corners = quad))
    }

    fun addImagesAsPages(uris: List<Uri>) {
        val id = _docId.value ?: return
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isProcessing.value = true
            val bitmaps = uris.mapNotNull { imageProcessor.decodeSampledBitmapFromUri(app, it, 2200) }
            if (bitmaps.isNotEmpty()) {
                repo.addPagesToDocument(id, bitmaps)
                bitmaps.forEach { it.recycle() }
                _previewTick.value++
            }
            _isProcessing.value = false
        }
    }

    fun deletePage(page: ScannedPageEntity) {
        viewModelScope.launch {
            if (pages.value.size <= 1) {
                _message.value = "Document must keep at least 1 page"
                return@launch
            }
            _isProcessing.value = true
            repo.deletePage(page)
            _activePageIndex.value = _activePageIndex.value.coerceAtMost((pages.value.size - 2).coerceAtLeast(0))
            _previewTick.value++
            _isProcessing.value = false
        }
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        val id = _docId.value ?: return
        val list = pages.value.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices) return
        val moved = list.removeAt(fromIndex)
        list.add(toIndex, moved)
        _activePageIndex.value = toIndex
        viewModelScope.launch {
            _isProcessing.value = true
            repo.reorderPages(id, list.map { it.id })
            _previewTick.value++
            _isProcessing.value = false
        }
    }

    fun exportPdf(config: PdfExportConfig, onComplete: (File) -> Unit) {
        val id = _docId.value ?: return
        viewModelScope.launch {
            _isProcessing.value = true
            val out = repo.exportDocumentPdf(id, config)
            _isProcessing.value = false
            if (out != null) {
                _message.value = "Saved ${config.fileName}.pdf"
                onComplete(out)
            } else {
                _message.value = "PDF export failed"
            }
        }
    }

    fun exportActivePageImage(page: ScannedPageEntity, format: ImageFormatOption): File? {
        val bmp = imageProcessor.decodeSampledBitmap(page.processedImagePath, 2400) ?: return null
        val out = File(repo.exportsDir, "page_${page.pageIndex + 1}_${System.currentTimeMillis()}.${format.ext}")
        imageProcessor.saveBitmapFormatted(bmp, out, format, 92)
        bmp.recycle()
        return out
    }

    fun runOcrOnCurrentDocument(languageMode: OcrLanguageMode) {
        val id = _docId.value ?: return
        _ocrLanguage.value = languageMode
        viewModelScope.launch {
            _isProcessing.value = true
            val pageList = repo.getPagesForDocumentOnce(id)
            val doc = repo.getDocumentById(id)
            val resultBuilder = StringBuilder()

            if (pageList.isNotEmpty()) {
                pageList.forEachIndexed { idx, p ->
                    val bmp = imageProcessor.decodeSampledBitmap(p.processedImagePath, 2000)
                    if (bmp != null) {
                        val text = ocrEngine.recognizeText(bmp, languageMode)
                        bmp.recycle()
                        if (text.isNotBlank()) {
                            if (resultBuilder.isNotEmpty()) resultBuilder.append("\n\n--- Page ${idx + 1} ---\n\n")
                            resultBuilder.append(text)
                        }
                    }
                }
            } else if (doc != null && File(doc.filePath).exists() && !doc.isPasswordProtected) {
                val pageCount = pdfEngine.getPdfPageCount(File(doc.filePath))
                for (i in 0 until pageCount) {
                    val bmp = pdfEngine.renderSinglePagePreview(File(doc.filePath), i, 1600)
                    if (bmp != null) {
                        val text = ocrEngine.recognizeText(bmp, languageMode)
                        bmp.recycle()
                        if (text.isNotBlank()) {
                            if (resultBuilder.isNotEmpty()) resultBuilder.append("\n\n--- Page ${i + 1} ---\n\n")
                            resultBuilder.append(text)
                        }
                    }
                }
            }

            val finalText = resultBuilder.toString().trim()
            _ocrText.value = finalText
            repo.updateExtractedText(id, finalText)
            _isProcessing.value = false
            if (finalText.isBlank()) {
                _message.value = "No text detected. Try enhancing contrast or switching OCR language."
            }
        }
    }

    fun updateEditedOcrText(newText: String) {
        _ocrText.value = newText
        val id = _docId.value ?: return
        viewModelScope.launch {
            repo.updateExtractedText(id, newText)
        }
    }

    fun unlockPdfDocument(password: String, onResult: (Boolean) -> Unit) {
        val doc = document.value ?: return
        viewModelScope.launch {
            _isProcessing.value = true
            val ok = repo.unlockStoredDocument(doc, password)
            _isProcessing.value = false
            if (!ok) _message.value = "Incorrect PDF password"
            onResult(ok)
        }
    }

    suspend fun renderPdfPreviewPage(pageIndex: Int): Bitmap? {
        val doc = document.value ?: return null
        val file = File(doc.filePath)
        if (!file.exists()) return null
        return pdfEngine.renderSinglePagePreview(file, pageIndex, 1200)
    }
}

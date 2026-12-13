package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.DocuScanApp
import com.example.data.model.DocumentEntity
import com.example.data.model.ImageFormatOption
import com.example.data.model.PageAdjustmentSettings
import com.example.data.model.PdfExportConfig
import com.example.data.model.QrHistoryEntity
import com.example.engine.CloudSyncResult
import com.example.engine.ScannedBarcodeResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class ToolsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as DocuScanApp
    val repo = app.container.documentRepository
    val pdfEngine = app.container.pdfEngine
    val imageProcessor = app.container.imageProcessorEngine
    val qrEngine = app.container.qrEngine
    val cloudBackup = app.container.cloudBackupEngine
    val settingsRepo = app.container.settingsRepository

    val allDocuments: StateFlow<List<DocumentEntity>> = repo.observeDocuments(isSecure = false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val qrHistory: StateFlow<List<QrHistoryEntity>> = repo.observeQrHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _resultMessage = MutableStateFlow<String?>(null)
    val resultMessage: StateFlow<String?> = _resultMessage.asStateFlow()

    private val _lastGeneratedQr = MutableStateFlow<Bitmap?>(null)
    val lastGeneratedQr: StateFlow<Bitmap?> = _lastGeneratedQr.asStateFlow()

    private val _lastGeneratedQrFile = MutableStateFlow<File?>(null)
    val lastGeneratedQrFile: StateFlow<File?> = _lastGeneratedQrFile.asStateFlow()

    private val _scannedBarcode = MutableStateFlow<ScannedBarcodeResult?>(null)
    val scannedBarcode: StateFlow<ScannedBarcodeResult?> = _scannedBarcode.asStateFlow()

    fun clearMessage() { _resultMessage.value = null }

    // PDF Tools
    fun mergePdfs(docs: List<DocumentEntity>, outputName: String, onDone: (Long) -> Unit) {
        if (docs.size < 2) {
            _resultMessage.value = "Select at least 2 PDFs to merge"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val outFile = File(repo.exportsDir, "merge_${System.currentTimeMillis()}.pdf")
                pdfEngine.mergePdfs(docs.map { File(it.filePath) }, outFile)
                val id = repo.saveGeneratedPdfAsDocument(outFile, outputName)
                _resultMessage.value = "Merged ${docs.size} PDFs into $outputName"
                onDone(id)
            }.onFailure { _resultMessage.value = it.message ?: "Merge failed" }
            _isBusy.value = false
        }
    }

    fun splitPdf(doc: DocumentEntity, onDone: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val tempDir = File(repo.exportsDir, "split_${System.currentTimeMillis()}").apply { mkdirs() }
                val files = pdfEngine.splitPdfIntoFiles(File(doc.filePath), tempDir, doc.name)
                files.forEachIndexed { idx, file ->
                    repo.saveGeneratedPdfAsDocument(file, "${doc.name}_Page_${idx + 1}")
                }
                _resultMessage.value = "Split into ${files.size} separate PDF files"
                onDone()
            }.onFailure { _resultMessage.value = it.message ?: "Split failed" }
            _isBusy.value = false
        }
    }

    fun extractPdfPages(doc: DocumentEntity, oneBasedPagesSpec: String, outputName: String, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val total = pdfEngine.getPdfPageCount(File(doc.filePath))
                val indices = parsePageSpec(oneBasedPagesSpec, total)
                require(indices.isNotEmpty()) { "No valid page numbers specified (1..$total)" }
                val outFile = File(repo.exportsDir, "extract_${System.currentTimeMillis()}.pdf")
                pdfEngine.extractPages(File(doc.filePath), indices, outFile)
                val id = repo.saveGeneratedPdfAsDocument(outFile, outputName)
                _resultMessage.value = "Extracted ${indices.size} page(s)"
                onDone(id)
            }.onFailure { _resultMessage.value = it.message ?: "Extract failed" }
            _isBusy.value = false
        }
    }

    fun deletePdfPages(doc: DocumentEntity, oneBasedPagesSpec: String, outputName: String, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val total = pdfEngine.getPdfPageCount(File(doc.filePath))
                val toDelete = parsePageSpec(oneBasedPagesSpec, total).toSet()
                require(toDelete.isNotEmpty() && toDelete.size < total) { "Select valid pages to remove (must keep at least 1 page)" }
                val outFile = File(repo.exportsDir, "trimmed_${System.currentTimeMillis()}.pdf")
                pdfEngine.deletePages(File(doc.filePath), toDelete, outFile)
                val id = repo.saveGeneratedPdfAsDocument(outFile, outputName)
                _resultMessage.value = "Removed ${toDelete.size} page(s)"
                onDone(id)
            }.onFailure { _resultMessage.value = it.message ?: "Delete pages failed" }
            _isBusy.value = false
        }
    }

    fun rearrangePdfPages(doc: DocumentEntity, newOrderSpec: String, outputName: String, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val total = pdfEngine.getPdfPageCount(File(doc.filePath))
                val order = parsePageSpec(newOrderSpec, total)
                require(order.isNotEmpty()) { "Enter page order like 3,1,2" }
                val outFile = File(repo.exportsDir, "reordered_${System.currentTimeMillis()}.pdf")
                pdfEngine.rearrangePages(File(doc.filePath), order, outFile)
                val id = repo.saveGeneratedPdfAsDocument(outFile, outputName)
                _resultMessage.value = "Rearranged pages into $outputName"
                onDone(id)
            }.onFailure { _resultMessage.value = it.message ?: "Rearrange failed" }
            _isBusy.value = false
        }
    }

    fun rotatePdf(doc: DocumentEntity, degrees: Int, outputName: String, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val outFile = File(repo.exportsDir, "rotated_${System.currentTimeMillis()}.pdf")
                pdfEngine.rotatePdfPages(File(doc.filePath), null, degrees, outFile)
                val id = repo.saveGeneratedPdfAsDocument(outFile, outputName)
                _resultMessage.value = "Rotated PDF by $degrees°"
                onDone(id)
            }.onFailure { _resultMessage.value = it.message ?: "Rotate failed" }
            _isBusy.value = false
        }
    }

    fun addWatermarkToPdf(doc: DocumentEntity, watermark: String, outputName: String, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val outFile = File(repo.exportsDir, "wm_${System.currentTimeMillis()}.pdf")
                pdfEngine.addWatermarkToPdf(File(doc.filePath), watermark, 0.25f, outFile)
                val id = repo.saveGeneratedPdfAsDocument(outFile, outputName)
                _resultMessage.value = "Watermark added to $outputName"
                onDone(id)
            }.onFailure { _resultMessage.value = it.message ?: "Watermark failed" }
            _isBusy.value = false
        }
    }

    fun addPageNumbersToPdf(doc: DocumentEntity, outputName: String, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val outFile = File(repo.exportsDir, "numbered_${System.currentTimeMillis()}.pdf")
                pdfEngine.addPageNumbersToPdf(File(doc.filePath), "Page ", outFile)
                val id = repo.saveGeneratedPdfAsDocument(outFile, outputName)
                _resultMessage.value = "Added page numbers to $outputName"
                onDone(id)
            }.onFailure { _resultMessage.value = it.message ?: "Failed to add page numbers" }
            _isBusy.value = false
        }
    }

    fun addTextOverlayToPdf(doc: DocumentEntity, text: String, pageNumber1Based: Int, outputName: String, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val outFile = File(repo.exportsDir, "textpdf_${System.currentTimeMillis()}.pdf")
                pdfEngine.addTextToPdf(File(doc.filePath), (pageNumber1Based - 1).coerceAtLeast(0), text, destFile = outFile)
                val id = repo.saveGeneratedPdfAsDocument(outFile, outputName)
                _resultMessage.value = "Added text to $outputName"
                onDone(id)
            }.onFailure { _resultMessage.value = it.message ?: "Add text failed" }
            _isBusy.value = false
        }
    }

    fun addImageOverlayToPdf(doc: DocumentEntity, imageUri: Uri, pageNumber1Based: Int, outputName: String, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val bmp = imageProcessor.decodeSampledBitmapFromUri(app, imageUri, 1200) ?: error("Invalid image")
                val outFile = File(repo.exportsDir, "imgpdf_${System.currentTimeMillis()}.pdf")
                pdfEngine.addImageToPdf(File(doc.filePath), (pageNumber1Based - 1).coerceAtLeast(0), bmp, destFile = outFile)
                bmp.recycle()
                val id = repo.saveGeneratedPdfAsDocument(outFile, outputName)
                _resultMessage.value = "Inserted image into $outputName"
                onDone(id)
            }.onFailure { _resultMessage.value = it.message ?: "Add image failed" }
            _isBusy.value = false
        }
    }

    fun compressPdf(doc: DocumentEntity, qualityPercent: Int, outputName: String, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val outFile = File(repo.exportsDir, "comp_${System.currentTimeMillis()}.pdf")
                pdfEngine.compressPdf(File(doc.filePath), qualityPercent, outFile)
                val id = repo.saveGeneratedPdfAsDocument(outFile, outputName)
                val origKb = (File(doc.filePath).length() / 1024).coerceAtLeast(1)
                val newKb = (outFile.length() / 1024).coerceAtLeast(1)
                _resultMessage.value = "Compressed: ${origKb}KB → ${newKb}KB"
                onDone(id)
            }.onFailure { _resultMessage.value = it.message ?: "Compression failed" }
            _isBusy.value = false
        }
    }

    fun convertPdfToImages(doc: DocumentEntity, format: ImageFormatOption, onFilesReady: (List<File>) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val outDir = File(repo.exportsDir, "pdf2img_${System.currentTimeMillis()}").apply { mkdirs() }
                val files = pdfEngine.convertPdfToImages(File(doc.filePath), outDir, format, 90)
                _resultMessage.value = "Converted ${files.size} page(s) to ${format.ext.uppercase()}"
                onFilesReady(files)
            }.onFailure { _resultMessage.value = it.message ?: "Conversion failed" }
            _isBusy.value = false
        }
    }

    fun unlockPdf(doc: DocumentEntity, password: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val ok = repo.unlockStoredDocument(doc, password)
            _isBusy.value = false
            _resultMessage.value = if (ok) "PDF unlocked successfully" else "Incorrect password"
            if (ok) onDone()
        }
    }

    // Image Tools (batch convert / resize / watermark / compress / images-to-pdf)
    fun processBatchImages(
        uris: List<Uri>,
        format: ImageFormatOption,
        quality: Int,
        rotateDeg: Int,
        targetWidthPx: Int?,
        enhance: Boolean,
        watermark: String,
        onComplete: (List<File>) -> Unit
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            val outDir = File(repo.exportsDir, "imgtools_${System.currentTimeMillis()}").apply { mkdirs() }
            val results = mutableListOf<File>()
            uris.forEachIndexed { idx, uri ->
                var bmp = imageProcessor.decodeSampledBitmapFromUri(app, uri, 2400) ?: return@forEachIndexed
                if (enhance) {
                    val processed = imageProcessor.processPage(
                        bmp,
                        PageAdjustmentSettings(
                            filterMode = com.example.data.model.FilterMode.DOCUMENT_ENHANCE,
                            rotationDegrees = rotateDeg,
                            qualityEnhance = true
                        )
                    )
                    if (processed !== bmp) bmp.recycle()
                    bmp = processed
                } else if (rotateDeg != 0) {
                    val rotated = imageProcessor.rotateBitmap(bmp, rotateDeg)
                    if (rotated !== bmp) bmp.recycle()
                    bmp = rotated
                }

                if (targetWidthPx != null && targetWidthPx >= 64) {
                    val aspect = bmp.height.toFloat() / bmp.width.toFloat().coerceAtLeast(1f)
                    val targetH = (targetWidthPx * aspect).toInt().coerceAtLeast(64)
                    val resized = imageProcessor.resizeBitmap(bmp, targetWidthPx, targetH)
                    if (resized !== bmp) bmp.recycle()
                    bmp = resized
                }

                if (watermark.isNotBlank()) {
                    val wm = imageProcessor.addWatermark(bmp, watermark)
                    if (wm !== bmp) bmp.recycle()
                    bmp = wm
                }

                val outFile = File(outDir, "converted_${idx + 1}.${format.ext}")
                imageProcessor.saveBitmapFormatted(bmp, outFile, format, quality)
                bmp.recycle()
                results.add(outFile)
            }
            _isBusy.value = false
            _resultMessage.value = "Processed ${results.size} image(s) as ${format.ext.uppercase()}"
            onComplete(results)
        }
    }

    fun convertImagesToPdf(uris: List<Uri>, outputName: String, quality: Int, onDone: (Long) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            val tempPaths = mutableListOf<String>()
            uris.forEachIndexed { idx, uri ->
                val bmp = imageProcessor.decodeSampledBitmapFromUri(app, uri, 2200) ?: return@forEachIndexed
                val f = File(repo.exportsDir, "img2pdf_${System.currentTimeMillis()}_$idx.jpg")
                imageProcessor.saveBitmapFormatted(bmp, f, ImageFormatOption.JPG, quality)
                bmp.recycle()
                tempPaths.add(f.absolutePath)
            }
            val outPdf = File(repo.exportsDir, "images_${System.currentTimeMillis()}.pdf")
            pdfEngine.createPdfFromImagePaths(tempPaths, outPdf, PdfExportConfig(fileName = outputName, qualityPercent = quality))
            val id = repo.saveGeneratedPdfAsDocument(outPdf, outputName)
            _isBusy.value = false
            _resultMessage.value = "Created PDF: $outputName"
            onDone(id)
        }
    }

    // QR Tools
    fun onBarcodeDetected(result: ScannedBarcodeResult) {
        if (_scannedBarcode.value?.rawValue == result.rawValue) return
        _scannedBarcode.value = result
        viewModelScope.launch {
            repo.recordQrHistory(result.rawValue, result.formatLabel, isGenerated = false)
        }
    }

    fun clearScannedBarcode() {
        _scannedBarcode.value = null
    }

    fun scanQrFromGalleryUri(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val bmp = imageProcessor.decodeSampledBitmapFromUri(app, uri, 1600)
            if (bmp != null) {
                val found = qrEngine.scanBitmap(bmp)
                bmp.recycle()
                if (found.isNotEmpty()) {
                    _scannedBarcode.value = found.first()
                    repo.recordQrHistory(found.first().rawValue, found.first().formatLabel, isGenerated = false)
                } else {
                    _resultMessage.value = "No QR or barcode found in selected image"
                }
            }
            _isBusy.value = false
        }
    }

    fun generateCustomQr(content: String, fgColor: Int, bgColor: Int) {
        if (content.isBlank()) {
            _resultMessage.value = "Enter text or URL to generate QR"
            return
        }
        viewModelScope.launch {
            val bmp = qrEngine.generateQrBitmap(content, 720, fgColor, bgColor)
            if (bmp != null) {
                val file = File(repo.exportsDir, "qr_${System.currentTimeMillis()}.png")
                imageProcessor.saveBitmapFormatted(bmp, file, ImageFormatOption.PNG, 100)
                _lastGeneratedQr.value = bmp
                _lastGeneratedQrFile.value = file
                repo.recordQrHistory(content, "QR Code", isGenerated = true, imagePath = file.absolutePath)
            }
        }
    }

    // Cloud & Backup
    fun createBackupZip(onReady: (File) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val docs = repo.getAllDocumentsOnce()
            val outZip = File(repo.exportsDir, "DocuScan_Backup_${System.currentTimeMillis()}.zip")
            cloudBackup.createLocalBackupArchive(docs, outZip)
            settingsRepo.updateLastBackupTimestamp(System.currentTimeMillis())
            _isBusy.value = false
            _resultMessage.value = "Backup archive ready (${docs.filter { !it.isSecure }.size} docs)"
            onReady(outZip)
        }
    }

    fun restoreBackupFromZipUri(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val restoreDir = File(repo.exportsDir, "restored_${System.currentTimeMillis()}")
            val items = cloudBackup.restoreFromBackupArchiveUri(uri, restoreDir)
            items.forEach { item ->
                val f = File(item.fileName)
                if (f.exists()) {
                    val docId = repo.saveGeneratedPdfAsDocument(f, item.name)
                    if (item.extractedText.isNotBlank()) {
                        repo.updateExtractedText(docId, item.extractedText)
                    }
                }
            }
            _isBusy.value = false
            _resultMessage.value = "Restored ${items.size} document(s) from backup"
        }
    }

    fun uploadBackupToGoogleDrive(token: String) {
        viewModelScope.launch {
            _isBusy.value = true
            settingsRepo.updateGoogleDriveToken(token)
            val docs = repo.getAllDocumentsOnce()
            val zip = File(repo.exportsDir, "DocuScan_GDrive_${System.currentTimeMillis()}.zip")
            cloudBackup.createLocalBackupArchive(docs, zip)
            when (val res = cloudBackup.uploadToGoogleDrive(token, zip)) {
                is CloudSyncResult.Success -> {
                    settingsRepo.updateLastBackupTimestamp(System.currentTimeMillis())
                    _resultMessage.value = res.message
                }
                is CloudSyncResult.Error -> _resultMessage.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun uploadBackupToDropbox(token: String) {
        viewModelScope.launch {
            _isBusy.value = true
            settingsRepo.updateDropboxToken(token)
            val docs = repo.getAllDocumentsOnce()
            val zip = File(repo.exportsDir, "DocuScan_Dropbox_${System.currentTimeMillis()}.zip")
            cloudBackup.createLocalBackupArchive(docs, zip)
            when (val res = cloudBackup.uploadToDropbox(token, zip)) {
                is CloudSyncResult.Success -> {
                    settingsRepo.updateLastBackupTimestamp(System.currentTimeMillis())
                    _resultMessage.value = res.message
                }
                is CloudSyncResult.Error -> _resultMessage.value = res.message
            }
            _isBusy.value = false
        }
    }

    private fun parsePageSpec(spec: String, totalPages: Int): List<Int> {
        val result = mutableListOf<Int>()
        spec.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
            if (token.contains("-")) {
                val parts = token.split("-")
                val start = parts.getOrNull(0)?.trim()?.toIntOrNull()
                val end = parts.getOrNull(1)?.trim()?.toIntOrNull()
                if (start != null && end != null) {
                    val range = if (start <= end) start..end else start downTo end
                    for (p in range) {
                        if (p in 1..totalPages) result.add(p - 1)
                    }
                }
            } else {
                val p = token.toIntOrNull()
                if (p != null && p in 1..totalPages) result.add(p - 1)
            }
        }
        return result
    }
}

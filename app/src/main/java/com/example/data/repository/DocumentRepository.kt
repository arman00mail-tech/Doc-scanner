package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.local.DocuScanDao
import com.example.data.model.DocumentEntity
import com.example.data.model.FilterMode
import com.example.data.model.FolderEntity
import com.example.data.model.ImageFormatOption
import com.example.data.model.PageAdjustmentSettings
import com.example.data.model.PdfExportConfig
import com.example.data.model.QrHistoryEntity
import com.example.data.model.QuadPoints
import com.example.data.model.ScannedPageEntity
import com.example.data.model.StorageStats
import com.example.engine.ImageProcessorEngine
import com.example.engine.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class DocumentRepository(
    private val context: Context,
    private val dao: DocuScanDao,
    val imageProcessor: ImageProcessorEngine,
    val pdfEngine: PdfEngine
) {

    private val json = Json { ignoreUnknownKeys = true }

    val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
    val pagesDir = File(context.filesDir, "pages").apply { mkdirs() }
    val thumbsDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
    val exportsDir = File(context.filesDir, "exports").apply { mkdirs() }

    val authority: String = "${context.packageName}.fileprovider"

    // Reactive streams
    fun observeFolders(isSecure: Boolean = false): Flow<List<FolderEntity>> =
        dao.observeFolders(isSecure)

    fun observeChildFolders(parentId: Long?, isSecure: Boolean = false): Flow<List<FolderEntity>> =
        dao.observeChildFolders(parentId, isSecure)

    fun observeDocuments(isSecure: Boolean = false): Flow<List<DocumentEntity>> =
        dao.observeDocuments(isSecure)

    fun observeRecentDocuments(limit: Int = 8): Flow<List<DocumentEntity>> =
        dao.observeRecentDocuments(limit)

    fun observeFavoriteDocuments(): Flow<List<DocumentEntity>> =
        dao.observeFavoriteDocuments()

    fun observeDocumentsInFolder(folderId: Long?, isSecure: Boolean = false): Flow<List<DocumentEntity>> =
        dao.observeDocumentsInFolder(folderId, isSecure)

    fun searchDocuments(query: String): Flow<List<DocumentEntity>> =
        dao.searchDocuments(query)

    fun observeDocumentById(id: Long): Flow<DocumentEntity?> =
        dao.observeDocumentById(id)

    fun observePagesForDocument(docId: Long): Flow<List<ScannedPageEntity>> =
        dao.observePagesForDocument(docId)

    fun observeQrHistory(): Flow<List<QrHistoryEntity>> =
        dao.observeQrHistory()

    suspend fun getAllDocumentsOnce(): List<DocumentEntity> = dao.getAllDocumentsOnce()
    suspend fun getAllFoldersOnce(): List<FolderEntity> = dao.getAllFoldersOnce()
    suspend fun getDocumentById(id: Long): DocumentEntity? = dao.getDocumentById(id)
    suspend fun getPagesForDocumentOnce(docId: Long): List<ScannedPageEntity> = dao.getPagesForDocumentOnce(docId)

    // Folder operations
    suspend fun createFolder(name: String, parentId: Long? = null, isSecure: Boolean = false, colorIndex: Int = 0): Long {
        return dao.insertFolder(
            FolderEntity(
                name = name.trim().ifBlank { "New Folder" },
                parentId = parentId,
                isSecure = isSecure,
                colorIndex = colorIndex
            )
        )
    }

    suspend fun renameFolder(folder: FolderEntity, newName: String) {
        dao.updateFolder(folder.copy(name = newName.trim().ifBlank { folder.name }))
    }

    suspend fun deleteFolder(folderId: Long) {
        dao.detachDocumentsFromFolder(folderId)
        dao.deleteFolderById(folderId)
    }

    // Document creation & import
    suspend fun createScannedDocument(
        bitmaps: List<Bitmap>,
        name: String,
        folderId: Long? = null,
        isSecure: Boolean = false,
        autoDetectCorners: Boolean = true,
        defaultQuality: Int = 85
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val safeName = name.trim().ifBlank { "Scan_$now" }
        val docId = dao.insertDocument(
            DocumentEntity(
                name = safeName,
                folderId = folderId,
                filePath = "",
                pageCount = bitmaps.size,
                isSecure = isSecure,
                createdAt = now,
                updatedAt = now,
                lastOpenedAt = now
            )
        )

        val pageEntities = mutableListOf<ScannedPageEntity>()
        val processedPaths = mutableListOf<String>()

        bitmaps.forEachIndexed { idx, bmp ->
            val stamp = "${docId}_${idx}_${System.nanoTime()}"
            val origFile = File(pagesDir, "orig_$stamp.jpg")
            imageProcessor.saveBitmapFormatted(bmp, origFile, ImageFormatOption.JPG, 95)

            val detectedQuad = if (autoDetectCorners) imageProcessor.detectDocumentQuad(bmp) else null
            val settings = PageAdjustmentSettings(
                filterMode = FilterMode.DOCUMENT_ENHANCE,
                corners = detectedQuad
            )
            val processedBmp = imageProcessor.processPage(bmp, settings)
            val procFile = File(pagesDir, "proc_$stamp.jpg")
            imageProcessor.saveBitmapFormatted(processedBmp, procFile, ImageFormatOption.JPG, 92)
            processedPaths.add(procFile.absolutePath)

            if (idx == 0) {
                val thumbFile = File(thumbsDir, "thumb_$docId.jpg")
                val thumbBmp = scaleDownForThumb(processedBmp)
                imageProcessor.saveBitmapFormatted(thumbBmp, thumbFile, ImageFormatOption.JPG, 80)
                if (thumbBmp !== processedBmp) thumbBmp.recycle()
            }
            if (processedBmp !== bmp) processedBmp.recycle()

            pageEntities.add(
                ScannedPageEntity(
                    documentId = docId,
                    pageIndex = idx,
                    originalImagePath = origFile.absolutePath,
                    processedImagePath = procFile.absolutePath,
                    filterMode = FilterMode.DOCUMENT_ENHANCE.name,
                    cornersJson = detectedQuad?.let { json.encodeToString(it) }
                )
            )
        }

        dao.insertPages(pageEntities)

        val pdfFile = File(docsDir, "doc_${docId}_$now.pdf")
        pdfEngine.createPdfFromImagePaths(
            processedPaths,
            pdfFile,
            PdfExportConfig(fileName = safeName, qualityPercent = defaultQuality)
        )

        val thumbPath = File(thumbsDir, "thumb_$docId.jpg").takeIf { it.exists() }?.absolutePath
        val existing = dao.getDocumentById(docId)
        if (existing != null) {
            dao.updateDocument(
                existing.copy(
                    filePath = pdfFile.absolutePath,
                    thumbnailPath = thumbPath,
                    fileSize = pdfFile.length(),
                    pageCount = pageEntities.size,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        docId
    }

    suspend fun importImagesAsDocument(
        uris: List<Uri>,
        name: String,
        folderId: Long? = null,
        isSecure: Boolean = false
    ): Long? = withContext(Dispatchers.IO) {
        val bitmaps = uris.mapNotNull { imageProcessor.decodeSampledBitmapFromUri(context, it, 2200) }
        if (bitmaps.isEmpty()) return@withContext null
        val id = createScannedDocument(
            bitmaps = bitmaps,
            name = name,
            folderId = folderId,
            isSecure = isSecure,
            autoDetectCorners = false
        )
        bitmaps.forEach { it.recycle() }
        id
    }

    suspend fun importPdfFromUri(
        uri: Uri,
        folderId: Long? = null,
        isSecure: Boolean = false,
        password: String = ""
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val rawName = resolveDisplayName(uri)?.substringBeforeLast(".") ?: "Imported_PDF_${System.currentTimeMillis()}"
            val now = System.currentTimeMillis()
            val destFile = File(docsDir, "import_${now}.pdf")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output -> input.copyTo(output) }
            } ?: error("Cannot read selected PDF file")

            val encrypted = pdfEngine.isPdfPasswordProtected(destFile)
            if (encrypted && password.isBlank()) {
                // Save metadata marking password protected so UI can prompt for password
                val docId = dao.insertDocument(
                    DocumentEntity(
                        name = rawName,
                        folderId = folderId,
                        filePath = destFile.absolutePath,
                        fileSize = destFile.length(),
                        pageCount = 1,
                        isSecure = isSecure,
                        isPasswordProtected = true,
                        createdAt = now,
                        updatedAt = now,
                        lastOpenedAt = now
                    )
                )
                return@runCatching docId
            }

            if (encrypted && password.isNotBlank()) {
                if (!pdfEngine.verifyPdfPassword(destFile, password)) {
                    destFile.delete()
                    error("Incorrect PDF password")
                }
                val unlockedFile = File(docsDir, "unlocked_${now}.pdf")
                pdfEngine.unlockPdf(destFile, password, unlockedFile)
                destFile.delete()
                unlockedFile.renameTo(destFile)
            }

            val pageCount = pdfEngine.getPdfPageCount(destFile).coerceAtLeast(1)
            val preview = pdfEngine.renderSinglePagePreview(destFile, 0, 480)
            val thumbFile = File(thumbsDir, "thumb_import_$now.jpg")
            if (preview != null) {
                imageProcessor.saveBitmapFormatted(preview, thumbFile, ImageFormatOption.JPG, 80)
                preview.recycle()
            }

            dao.insertDocument(
                DocumentEntity(
                    name = rawName,
                    folderId = folderId,
                    filePath = destFile.absolutePath,
                    thumbnailPath = thumbFile.takeIf { it.exists() }?.absolutePath,
                    fileSize = destFile.length(),
                    pageCount = pageCount,
                    isSecure = isSecure,
                    isPasswordProtected = false,
                    createdAt = now,
                    updatedAt = now,
                    lastOpenedAt = now
                )
            )
        }
    }

    suspend fun saveGeneratedPdfAsDocument(
        pdfFile: File,
        name: String,
        folderId: Long? = null,
        isPasswordProtected: Boolean = false
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val finalFile = File(docsDir, "gen_${now}.pdf")
        if (pdfFile.absolutePath != finalFile.absolutePath) {
            pdfFile.copyTo(finalFile, overwrite = true)
        }
        val pageCount = if (isPasswordProtected) 1 else pdfEngine.getPdfPageCount(finalFile).coerceAtLeast(1)
        val thumbFile = File(thumbsDir, "thumb_gen_$now.jpg")
        if (!isPasswordProtected) {
            pdfEngine.renderSinglePagePreview(finalFile, 0, 480)?.let { bmp ->
                imageProcessor.saveBitmapFormatted(bmp, thumbFile, ImageFormatOption.JPG, 80)
                bmp.recycle()
            }
        }
        dao.insertDocument(
            DocumentEntity(
                name = name.trim().ifBlank { "PDF_$now" },
                folderId = folderId,
                filePath = finalFile.absolutePath,
                thumbnailPath = thumbFile.takeIf { it.exists() }?.absolutePath,
                fileSize = finalFile.length(),
                pageCount = pageCount,
                isPasswordProtected = isPasswordProtected,
                createdAt = now,
                updatedAt = now,
                lastOpenedAt = now
            )
        )
    }

    // Page editing inside Document Editor
    suspend fun addPagesToDocument(docId: Long, bitmaps: List<Bitmap>) = withContext(Dispatchers.IO) {
        val existingPages = dao.getPagesForDocumentOnce(docId)
        var nextIndex = (existingPages.maxOfOrNull { it.pageIndex } ?: -1) + 1
        val added = mutableListOf<ScannedPageEntity>()
        bitmaps.forEach { bmp ->
            val stamp = "${docId}_${nextIndex}_${System.nanoTime()}"
            val origFile = File(pagesDir, "orig_$stamp.jpg")
            val procFile = File(pagesDir, "proc_$stamp.jpg")
            imageProcessor.saveBitmapFormatted(bmp, origFile, ImageFormatOption.JPG, 95)
            val quad = imageProcessor.detectDocumentQuad(bmp)
            val settings = PageAdjustmentSettings(filterMode = FilterMode.DOCUMENT_ENHANCE, corners = quad)
            val proc = imageProcessor.processPage(bmp, settings)
            imageProcessor.saveBitmapFormatted(proc, procFile, ImageFormatOption.JPG, 92)
            if (proc !== bmp) proc.recycle()

            added.add(
                ScannedPageEntity(
                    documentId = docId,
                    pageIndex = nextIndex++,
                    originalImagePath = origFile.absolutePath,
                    processedImagePath = procFile.absolutePath,
                    filterMode = FilterMode.DOCUMENT_ENHANCE.name,
                    cornersJson = quad?.let { json.encodeToString(it) }
                )
            )
        }
        dao.insertPages(added)
        rebuildDocumentPdfFromPages(docId)
    }

    suspend fun replacePageWithBitmap(page: ScannedPageEntity, newBitmap: Bitmap) = withContext(Dispatchers.IO) {
        val stamp = "${page.documentId}_${page.pageIndex}_${System.nanoTime()}"
        val origFile = File(pagesDir, "orig_$stamp.jpg")
        val procFile = File(pagesDir, "proc_$stamp.jpg")
        imageProcessor.saveBitmapFormatted(newBitmap, origFile, ImageFormatOption.JPG, 95)
        val quad = imageProcessor.detectDocumentQuad(newBitmap)
        val settings = PageAdjustmentSettings(
            filterMode = runCatching { FilterMode.valueOf(page.filterMode) }.getOrDefault(FilterMode.DOCUMENT_ENHANCE),
            corners = quad
        )
        val proc = imageProcessor.processPage(newBitmap, settings)
        imageProcessor.saveBitmapFormatted(proc, procFile, ImageFormatOption.JPG, 92)
        if (proc !== newBitmap) proc.recycle()

        dao.updatePage(
            page.copy(
                originalImagePath = origFile.absolutePath,
                processedImagePath = procFile.absolutePath,
                cornersJson = quad?.let { json.encodeToString(it) }
            )
        )
        rebuildDocumentPdfFromPages(page.documentId)
    }

    suspend fun updatePageProcessing(
        page: ScannedPageEntity,
        settings: PageAdjustmentSettings
    ) = withContext(Dispatchers.IO) {
        val orig = imageProcessor.decodeSampledBitmap(page.originalImagePath, 2200) ?: return@withContext
        val processed = imageProcessor.processPage(orig, settings)
        val procFile = File(page.processedImagePath)
        imageProcessor.saveBitmapFormatted(processed, procFile, ImageFormatOption.JPG, 92)
        if (orig !== processed) orig.recycle()
        processed.recycle()

        dao.updatePage(
            page.copy(
                filterMode = settings.filterMode.name,
                rotationDegrees = settings.rotationDegrees,
                brightness = settings.brightness,
                contrast = settings.contrast,
                sharpness = settings.sharpness,
                saturation = settings.saturation,
                noiseReduction = settings.noiseReduction,
                shadowRemoval = settings.shadowRemoval,
                backgroundCleanup = settings.backgroundCleanup,
                qualityEnhance = settings.qualityEnhance,
                cropLeft = settings.cropLeft,
                cropTop = settings.cropTop,
                cropRight = settings.cropRight,
                cropBottom = settings.cropBottom,
                cornersJson = settings.corners?.let { json.encodeToString(it) }
            )
        )
        rebuildDocumentPdfFromPages(page.documentId)
    }

    suspend fun deletePage(page: ScannedPageEntity) = withContext(Dispatchers.IO) {
        dao.deletePageById(page.id)
        val remaining = dao.getPagesForDocumentOnce(page.documentId)
        remaining.forEachIndexed { idx, p ->
            if (p.pageIndex != idx) dao.updatePage(p.copy(pageIndex = idx))
        }
        rebuildDocumentPdfFromPages(page.documentId)
    }

    suspend fun reorderPages(docId: Long, orderedPageIds: List<Long>) = withContext(Dispatchers.IO) {
        val pages = dao.getPagesForDocumentOnce(docId).associateBy { it.id }
        orderedPageIds.forEachIndexed { idx, id ->
            pages[id]?.let { p ->
                if (p.pageIndex != idx) dao.updatePage(p.copy(pageIndex = idx))
            }
        }
        rebuildDocumentPdfFromPages(docId)
    }

    suspend fun exportDocumentPdf(docId: Long, config: PdfExportConfig): File? = withContext(Dispatchers.IO) {
        val doc = dao.getDocumentById(docId) ?: return@withContext null
        val pages = dao.getPagesForDocumentOnce(docId)
        val outFile = File(docsDir, "pdf_${docId}_${System.currentTimeMillis()}.pdf")

        if (pages.isNotEmpty()) {
            pdfEngine.createPdfFromImagePaths(pages.map { it.processedImagePath }, outFile, config)
        } else {
            val src = File(doc.filePath)
            if (!src.exists()) return@withContext null
            src.copyTo(outFile, overwrite = true)
        }

        val safeName = config.fileName.trim().ifBlank { doc.name }
        dao.updateDocument(
            doc.copy(
                name = safeName,
                filePath = outFile.absolutePath,
                fileSize = outFile.length(),
                pageCount = pages.size.coerceAtLeast(doc.pageCount),
                isPasswordProtected = config.password.isNotBlank(),
                updatedAt = System.currentTimeMillis()
            )
        )
        outFile
    }

    private suspend fun rebuildDocumentPdfFromPages(docId: Long) {
        val doc = dao.getDocumentById(docId) ?: return
        val pages = dao.getPagesForDocumentOnce(docId)
        if (pages.isEmpty()) return

        val firstBmp = imageProcessor.decodeSampledBitmap(pages.first().processedImagePath, 480)
        val thumbFile = File(thumbsDir, "thumb_$docId.jpg")
        if (firstBmp != null) {
            imageProcessor.saveBitmapFormatted(firstBmp, thumbFile, ImageFormatOption.JPG, 80)
            firstBmp.recycle()
        }

        val pdfFile = File(docsDir, "doc_${docId}_${System.currentTimeMillis()}.pdf")
        pdfEngine.createPdfFromImagePaths(
            pages.map { it.processedImagePath },
            pdfFile,
            PdfExportConfig(fileName = doc.name)
        )
        val oldFile = File(doc.filePath)
        if (oldFile.exists() && oldFile.absolutePath != pdfFile.absolutePath) {
            oldFile.delete()
        }

        dao.updateDocument(
            doc.copy(
                filePath = pdfFile.absolutePath,
                thumbnailPath = thumbFile.takeIf { it.exists() }?.absolutePath,
                fileSize = pdfFile.length(),
                pageCount = pages.size,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    // Document manager mutations
    suspend fun renameDocument(doc: DocumentEntity, newName: String) {
        dao.updateDocument(doc.copy(name = newName.trim().ifBlank { doc.name }, updatedAt = System.currentTimeMillis()))
    }

    suspend fun toggleFavorite(doc: DocumentEntity) {
        dao.updateDocument(doc.copy(isFavorite = !doc.isFavorite, updatedAt = System.currentTimeMillis()))
    }

    suspend fun togglePinned(doc: DocumentEntity) {
        dao.updateDocument(doc.copy(isPinned = !doc.isPinned, updatedAt = System.currentTimeMillis()))
    }

    suspend fun toggleSecureVault(doc: DocumentEntity) {
        dao.updateDocument(doc.copy(isSecure = !doc.isSecure, folderId = null, updatedAt = System.currentTimeMillis()))
    }

    suspend fun moveDocuments(docIds: List<Long>, targetFolderId: Long?, isSecure: Boolean = false) {
        dao.moveDocuments(docIds, targetFolderId, isSecure)
    }

    suspend fun copyDocument(doc: DocumentEntity, targetFolderId: Long? = doc.folderId): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val src = File(doc.filePath)
        val copyFile = File(docsDir, "copy_${now}.pdf")
        if (src.exists()) src.copyTo(copyFile, overwrite = true)

        val newDocId = dao.insertDocument(
            doc.copy(
                id = 0L,
                name = "${doc.name} (Copy)",
                folderId = targetFolderId,
                filePath = copyFile.absolutePath,
                createdAt = now,
                updatedAt = now,
                lastOpenedAt = now
            )
        )
        val pages = dao.getPagesForDocumentOnce(doc.id)
        if (pages.isNotEmpty()) {
            val copiedPages = pages.map { p ->
                p.copy(id = 0L, documentId = newDocId)
            }
            dao.insertPages(copiedPages)
        }
        newDocId
    }

    suspend fun deleteDocument(doc: DocumentEntity) = withContext(Dispatchers.IO) {
        val pages = dao.getPagesForDocumentOnce(doc.id)
        pages.forEach { p ->
            File(p.originalImagePath).delete()
            File(p.processedImagePath).delete()
        }
        dao.deletePagesForDocument(doc.id)
        File(doc.filePath).delete()
        doc.thumbnailPath?.let { File(it).delete() }
        dao.deleteDocumentById(doc.id)
    }

    suspend fun deleteDocuments(docs: List<DocumentEntity>) = withContext(Dispatchers.IO) {
        docs.forEach { deleteDocument(it) }
    }

    suspend fun updateExtractedText(docId: Long, text: String) {
        val doc = dao.getDocumentById(docId) ?: return
        dao.updateDocument(doc.copy(extractedText = text, updatedAt = System.currentTimeMillis()))
    }

    suspend fun markOpened(docId: Long) {
        val doc = dao.getDocumentById(docId) ?: return
        dao.updateDocument(doc.copy(lastOpenedAt = System.currentTimeMillis()))
    }

    suspend fun unlockStoredDocument(doc: DocumentEntity, password: String): Boolean = withContext(Dispatchers.IO) {
        val src = File(doc.filePath)
        if (!src.exists()) return@withContext false
        if (!pdfEngine.verifyPdfPassword(src, password)) return@withContext false
        val unlocked = File(docsDir, "unlocked_${doc.id}_${System.currentTimeMillis()}.pdf")
        pdfEngine.unlockPdf(src, password, unlocked)
        src.delete()
        val pagesCount = pdfEngine.getPdfPageCount(unlocked).coerceAtLeast(1)
        val thumbFile = File(thumbsDir, "thumb_${doc.id}.jpg")
        pdfEngine.renderSinglePagePreview(unlocked, 0, 480)?.let { bmp ->
            imageProcessor.saveBitmapFormatted(bmp, thumbFile, ImageFormatOption.JPG, 80)
            bmp.recycle()
        }
        dao.updateDocument(
            doc.copy(
                filePath = unlocked.absolutePath,
                thumbnailPath = thumbFile.takeIf { it.exists() }?.absolutePath,
                fileSize = unlocked.length(),
                pageCount = pagesCount,
                isPasswordProtected = false,
                updatedAt = System.currentTimeMillis()
            )
        )
        true
    }

    // QR History
    suspend fun recordQrHistory(content: String, formatLabel: String, isGenerated: Boolean, imagePath: String? = null) {
        dao.insertQrHistory(
            QrHistoryEntity(
                content = content,
                formatLabel = formatLabel,
                isGenerated = isGenerated,
                imagePath = imagePath
            )
        )
    }

    suspend fun deleteQrHistory(id: Long) = dao.deleteQrHistoryById(id)

    // SAF & Sharing
    suspend fun copyFileToSafUri(srcFile: File, destUri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                FileInputStream(srcFile).use { input -> input.copyTo(out) }
            } ?: error("Cannot open destination URI")
            true
        }.getOrDefault(false)
    }

    suspend fun writeTextToSafUri(text: String, destUri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            } ?: error("Cannot open destination URI")
            true
        }.getOrDefault(false)
    }

    fun buildShareIntent(files: List<File>, mimeType: String): Intent? {
        val valid = files.filter { it.exists() }
        if (valid.isEmpty()) return null
        return if (valid.size == 1) {
            val uri = FileProvider.getUriForFile(context, authority, valid.first())
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uris = ArrayList(valid.map { FileProvider.getUriForFile(context, authority, it) })
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    fun buildShareTextIntent(text: String, subject: String): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
    }

    // Storage Management
    suspend fun getStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        val docs = dao.getAllDocumentsOnce()
        val folders = dao.getAllFoldersOnce()
        val docBytes = folderSize(docsDir) + folderSize(pagesDir) + folderSize(thumbsDir)
        val cacheBytes = folderSize(context.cacheDir) + folderSize(exportsDir)
        StorageStats(
            totalBytes = docBytes + cacheBytes,
            documentsBytes = docBytes,
            cacheBytes = cacheBytes,
            documentCount = docs.size,
            folderCount = folders.size
        )
    }

    suspend fun clearCache(): Long = withContext(Dispatchers.IO) {
        val before = folderSize(context.cacheDir) + folderSize(exportsDir)
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        exportsDir.listFiles()?.forEach { it.deleteRecursively() }
        before
    }

    fun parseQuad(jsonStr: String?): QuadPoints? {
        if (jsonStr.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<QuadPoints>(jsonStr) }.getOrNull()
    }

    private fun folderSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun scaleDownForThumb(bitmap: Bitmap): Bitmap {
        val maxDim = 420
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment
    }
}

package com.example.engine

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.example.data.model.ImageFormatOption
import com.example.data.model.PageOrientation
import com.example.data.model.PdfExportConfig
import com.example.data.model.PdfPageSize
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.min

class PdfEngine(
    private val context: Context,
    private val imageProcessor: ImageProcessorEngine
) {

    fun resolvePageRectangle(config: PdfExportConfig): PDRectangle {
        val baseW: Float
        val baseH: Float
        if (config.pageSize == PdfPageSize.CUSTOM) {
            baseW = (config.customWidthMm.coerceIn(50f, 1200f) * 72f / 25.4f)
            baseH = (config.customHeightMm.coerceIn(50f, 1600f) * 72f / 25.4f)
        } else {
            baseW = config.pageSize.widthPt
            baseH = config.pageSize.heightPt
        }
        return if (config.orientation == PageOrientation.LANDSCAPE) {
            PDRectangle(maxOf(baseW, baseH), minOf(baseW, baseH))
        } else {
            PDRectangle(minOf(baseW, baseH), maxOf(baseW, baseH))
        }
    }

    suspend fun createPdfFromImagePaths(
        imagePaths: List<String>,
        destFile: File,
        config: PdfExportConfig
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        val rect = resolvePageRectangle(config)
        val marginPt = (config.marginDp * 0.75f).coerceIn(0f, minOf(rect.width, rect.height) * 0.25f)
        val jpegQuality = if (config.compress) (config.qualityPercent / 100f).coerceIn(0.25f, 0.98f) else 0.95f

        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val info = PDDocumentInformation().apply {
                title = config.title.ifBlank { config.fileName }
                author = config.author.ifBlank { "DocuScan" }
                subject = config.subject
                keywords = config.keywords
                creator = "DocuScan PDF Engine"
            }
            doc.documentInformation = info

            for (path in imagePaths) {
                val bmp = imageProcessor.decodeSampledBitmap(path, if (config.compress) 1800 else 2600) ?: continue
                val page = PDPage(rect)
                doc.addPage(page)

                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, (jpegQuality * 100).toInt().coerceIn(25, 100), baos)
                val pdImage = JPEGFactory.createFromByteArray(doc, baos.toByteArray())

                val availW = (rect.width - marginPt * 2f).coerceAtLeast(10f)
                val availH = (rect.height - marginPt * 2f).coerceAtLeast(10f)
                val scale = min(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val drawX = marginPt + (availW - drawW) / 2f
                val drawY = marginPt + (availH - drawH) / 2f

                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(pdImage, drawX, drawY, drawW, drawH)
                }
                bmp.recycle()
            }

            if (config.password.isNotBlank()) {
                val ap = AccessPermission()
                val spp = StandardProtectionPolicy(config.password, config.password, ap).apply {
                    encryptionKeyLength = 128
                    permissions = ap
                }
                doc.protect(spp)
            }

            doc.save(destFile)
        }
        destFile
    }

    suspend fun isPdfPasswordProtected(file: File): Boolean = withContext(Dispatchers.IO) {
        try {
            PDDocument.load(file).use { it.isEncrypted }
        } catch (_: InvalidPasswordException) {
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun verifyPdfPassword(file: File, password: String): Boolean = withContext(Dispatchers.IO) {
        try {
            PDDocument.load(file, password).use { true }
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun unlockPdf(sourceFile: File, password: String, destFile: File): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        PDDocument.load(sourceFile, password).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            doc.save(destFile)
        }
        destFile
    }

    suspend fun mergePdfs(inputFiles: List<File>, destFile: File): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        val merger = PDFMergerUtility()
        merger.destinationFileName = destFile.absolutePath
        inputFiles.forEach { merger.addSource(it) }
        merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
        destFile
    }

    suspend fun splitPdfIntoFiles(sourceFile: File, destDir: File, baseName: String): List<File> =
        withContext(Dispatchers.IO) {
            destDir.mkdirs()
            val outputs = mutableListOf<File>()
            PDDocument.load(sourceFile).use { doc ->
                val splitter = Splitter()
                val pages = splitter.split(doc)
                pages.forEachIndexed { idx, singleDoc ->
                    singleDoc.use {
                        val out = File(destDir, "${baseName}_page_${idx + 1}.pdf")
                        it.save(out)
                        outputs.add(out)
                    }
                }
            }
            outputs
        }

    suspend fun extractPages(
        sourceFile: File,
        zeroBasedIndices: List<Int>,
        destFile: File
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        PDDocument.load(sourceFile).use { src ->
            PDDocument().use { outDoc ->
                zeroBasedIndices.filter { it in 0 until src.numberOfPages }.forEach { idx ->
                    outDoc.importPage(src.getPage(idx))
                }
                outDoc.save(destFile)
            }
        }
        destFile
    }

    suspend fun deletePages(
        sourceFile: File,
        indicesToDelete: Set<Int>,
        destFile: File
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        PDDocument.load(sourceFile).use { src ->
            PDDocument().use { outDoc ->
                for (i in 0 until src.numberOfPages) {
                    if (i !in indicesToDelete) {
                        outDoc.importPage(src.getPage(i))
                    }
                }
                outDoc.save(destFile)
            }
        }
        destFile
    }

    suspend fun rearrangePages(
        sourceFile: File,
        newOrderIndices: List<Int>,
        destFile: File
    ): File = withContext(Dispatchers.IO) {
        extractPages(sourceFile, newOrderIndices, destFile)
    }

    suspend fun rotatePdfPages(
        sourceFile: File,
        targetIndices: Set<Int>?, // null means all pages
        deltaDegrees: Int,
        destFile: File
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        PDDocument.load(sourceFile).use { doc ->
            for (i in 0 until doc.numberOfPages) {
                if (targetIndices == null || i in targetIndices) {
                    val page = doc.getPage(i)
                    page.rotation = ((page.rotation + deltaDegrees) % 360 + 360) % 360
                }
            }
            doc.save(destFile)
        }
        destFile
    }

    suspend fun addImageToPdf(
        sourceFile: File,
        pageIndex: Int,
        imageBitmap: Bitmap,
        xRatio: Float = 0.55f,
        yRatio: Float = 0.12f,
        widthRatio: Float = 0.32f,
        destFile: File
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        PDDocument.load(sourceFile).use { doc ->
            val safeIdx = pageIndex.coerceIn(0, (doc.numberOfPages - 1).coerceAtLeast(0))
            val page = doc.getPage(safeIdx)
            val box = page.mediaBox
            val baos = ByteArrayOutputStream()
            imageBitmap.compress(Bitmap.CompressFormat.JPEG, 90, baos)
            val pdImg = JPEGFactory.createFromByteArray(doc, baos.toByteArray())
            val drawW = box.width * widthRatio.coerceIn(0.05f, 0.95f)
            val drawH = drawW * (imageBitmap.height.toFloat() / imageBitmap.width.toFloat().coerceAtLeast(1f))
            val drawX = box.width * xRatio.coerceIn(0f, 0.9f)
            val drawY = box.height * yRatio.coerceIn(0f, 0.9f)

            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.drawImage(pdImg, drawX, drawY, drawW, drawH)
            }
            doc.save(destFile)
        }
        destFile
    }

    suspend fun addTextToPdf(
        sourceFile: File,
        pageIndex: Int,
        text: String,
        xRatio: Float = 0.1f,
        yRatio: Float = 0.85f,
        fontSizePt: Float = 16f,
        destFile: File
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        PDDocument.load(sourceFile).use { doc ->
            val safeIdx = pageIndex.coerceIn(0, (doc.numberOfPages - 1).coerceAtLeast(0))
            val page = doc.getPage(safeIdx)
            val box = page.mediaBox
            val x = box.width * xRatio.coerceIn(0.02f, 0.9f)
            val y = box.height * yRatio.coerceIn(0.05f, 0.95f)
            val safeText = sanitizePdfText(text)
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, fontSizePt.coerceIn(8f, 72f))
                cs.setNonStrokingColor(15, 23, 42)
                cs.newLineAtOffset(x, y)
                cs.showText(safeText)
                cs.endText()
            }
            doc.save(destFile)
        }
        destFile
    }

    suspend fun addWatermarkToPdf(
        sourceFile: File,
        watermarkText: String,
        opacity: Float = 0.22f,
        destFile: File
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        val safeText = sanitizePdfText(watermarkText.ifBlank { "CONFIDENTIAL" })
        PDDocument.load(sourceFile).use { doc ->
            for (i in 0 until doc.numberOfPages) {
                val page = doc.getPage(i)
                val box = page.mediaBox
                val gs = PDExtendedGraphicsState().apply {
                    nonStrokingAlphaConstant = opacity.coerceIn(0.05f, 0.8f)
                }
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setGraphicsStateParameters(gs)
                    cs.beginText()
                    val fontSize = (min(box.width, box.height) / 10f).coerceIn(22f, 68f)
                    cs.setFont(PDType1Font.HELVETICA_BOLD, fontSize)
                    cs.setNonStrokingColor(30, 41, 59)
                    val matrix = Matrix.getRotateInstance(Math.toRadians(40.0), box.width * 0.22f, box.height * 0.35f)
                    cs.setTextMatrix(matrix)
                    cs.showText(safeText)
                    cs.endText()
                }
            }
            doc.save(destFile)
        }
        destFile
    }

    suspend fun addPageNumbersToPdf(
        sourceFile: File,
        prefix: String = "Page ",
        destFile: File
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        PDDocument.load(sourceFile).use { doc ->
            val total = doc.numberOfPages
            for (i in 0 until total) {
                val page = doc.getPage(i)
                val box = page.mediaBox
                val label = sanitizePdfText("$prefix${i + 1} / $total")
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 10f)
                    cs.setNonStrokingColor(71, 85, 105)
                    cs.newLineAtOffset(box.width / 2f - 28f, 18f)
                    cs.showText(label)
                    cs.endText()
                }
            }
            doc.save(destFile)
        }
        destFile
    }

    suspend fun compressPdf(
        sourceFile: File,
        qualityPercent: Int,
        destFile: File
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        val tempDir = File(context.cacheDir, "pdf_compress_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val scale = when {
                qualityPercent >= 80 -> 1.5f
                qualityPercent >= 55 -> 1.2f
                else -> 0.9f
            }
            val renderedImages = mutableListOf<String>()
            ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val w = (page.width * scale).toInt().coerceIn(300, 1800)
                            val h = (page.height * scale).toInt().coerceIn(300, 2400)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val imgFile = File(tempDir, "p_$i.jpg")
                            FileOutputStream(imgFile).use { out ->
                                bmp.compress(Bitmap.CompressFormat.JPEG, qualityPercent.coerceIn(25, 95), out)
                            }
                            bmp.recycle()
                            renderedImages.add(imgFile.absolutePath)
                        }
                    }
                }
            }
            createPdfFromImagePaths(
                renderedImages,
                destFile,
                PdfExportConfig(
                    fileName = destFile.nameWithoutExtension,
                    qualityPercent = qualityPercent,
                    compress = true
                )
            )
        } finally {
            tempDir.deleteRecursively()
        }
        destFile
    }

    suspend fun getPdfPageCount(sourceFile: File, password: String = ""): Int = withContext(Dispatchers.IO) {
        try {
            if (password.isBlank()) {
                ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { it.pageCount }
                }
            } else {
                PDDocument.load(sourceFile, password).use { it.numberOfPages }
            }
        } catch (_: Throwable) {
            runCatching {
                PDDocument.load(sourceFile, password).use { it.numberOfPages }
            }.getOrDefault(0)
        }
    }

    suspend fun renderSinglePagePreview(
        sourceFile: File,
        pageIndex: Int,
        maxWidthPx: Int = 1200,
        password: String = ""
    ): Bitmap? = withContext(Dispatchers.IO) {
        try {
            if (password.isBlank()) {
                ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount == 0) return@withContext null
                        val safeIdx = pageIndex.coerceIn(0, renderer.pageCount - 1)
                        renderer.openPage(safeIdx).use { page ->
                            val scale = maxWidthPx.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                            val w = maxWidthPx.coerceAtLeast(100)
                            val h = (page.height * scale).toInt().coerceAtLeast(100)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            return@withContext bmp
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // Fall through to PDFBox renderer for encrypted files
        }
        runCatching {
            PDDocument.load(sourceFile, password).use { doc ->
                val renderer = PDFRenderer(doc)
                val safeIdx = pageIndex.coerceIn(0, (doc.numberOfPages - 1).coerceAtLeast(0))
                renderer.renderImageWithDPI(safeIdx, 130f)
            }
        }.getOrNull()
    }

    suspend fun convertPdfToImages(
        sourceFile: File,
        destDir: File,
        format: ImageFormatOption,
        quality: Int = 90,
        password: String = ""
    ): List<File> = withContext(Dispatchers.IO) {
        destDir.mkdirs()
        val count = getPdfPageCount(sourceFile, password)
        val outFiles = mutableListOf<File>()
        for (i in 0 until count) {
            val bmp = renderSinglePagePreview(sourceFile, i, 1600, password) ?: continue
            val outFile = File(destDir, "${sourceFile.nameWithoutExtension}_p${i + 1}.${format.ext}")
            imageProcessor.saveBitmapFormatted(bmp, outFile, format, quality)
            bmp.recycle()
            outFiles.add(outFile)
        }
        outFiles
    }

    fun printPdf(activity: Activity, pdfFile: File, jobName: String) {
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }

    private fun sanitizePdfText(text: String): String {
        // PDType1Font.HELVETICA supports WinAnsiEncoding; strip unsupported control/non-Latin chars safely
        return text.map { ch -> if (ch.code in 32..255) ch else ' ' }.joinToString("")
    }
}

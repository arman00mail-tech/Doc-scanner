package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DocuScanDatabase
import com.example.data.model.DocumentEntity
import com.example.data.model.FilterMode
import com.example.data.model.FolderEntity
import com.example.data.model.ImageFormatOption
import com.example.data.model.PageAdjustmentSettings
import com.example.data.model.PageOrientation
import com.example.data.model.PdfExportConfig
import com.example.data.model.PdfPageSize
import com.example.engine.ImageProcessorEngine
import com.example.engine.PdfEngine
import com.example.engine.QrEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DocuScanEnginesTest {

    private lateinit var context: Context
    private lateinit var db: DocuScanDatabase
    private lateinit var imageProcessor: ImageProcessorEngine
    private lateinit var pdfEngine: PdfEngine
    private lateinit var qrEngine: QrEngine

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        db = Room.inMemoryDatabaseBuilder(context, DocuScanDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        imageProcessor = ImageProcessorEngine()
        pdfEngine = PdfEngine(context, imageProcessor)
        qrEngine = QrEngine()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `pdf creation merge split watermark page numbers and password protection work`() = runTest {
        val tempDir = File(context.cacheDir, "test_pdf_${System.currentTimeMillis()}").apply { mkdirs() }
        val bmp = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val imgFile = imageProcessor.saveBitmapFormatted(bmp, File(tempDir, "page.jpg"), ImageFormatOption.JPG, 85)

        val pdf1 = pdfEngine.createPdfFromImagePaths(
            listOf(imgFile.absolutePath, imgFile.absolutePath),
            File(tempDir, "doc1.pdf"),
            PdfExportConfig(fileName = "Doc1", pageSize = PdfPageSize.A4, orientation = PageOrientation.PORTRAIT)
        )
        assertTrue(pdf1.exists() && pdf1.length() > 0)
        assertEquals(2, pdfEngine.getPdfPageCount(pdf1))

        val pdf2 = pdfEngine.createPdfFromImagePaths(
            listOf(imgFile.absolutePath),
            File(tempDir, "doc2.pdf"),
            PdfExportConfig(fileName = "Doc2", pageSize = PdfPageSize.LETTER)
        )
        val merged = pdfEngine.mergePdfs(listOf(pdf1, pdf2), File(tempDir, "merged.pdf"))
        assertEquals(3, pdfEngine.getPdfPageCount(merged))

        val watermarked = pdfEngine.addWatermarkToPdf(merged, "CONFIDENTIAL", 0.25f, File(tempDir, "wm.pdf"))
        val numbered = pdfEngine.addPageNumbersToPdf(watermarked, "Page ", File(tempDir, "num.pdf"))
        assertEquals(3, pdfEngine.getPdfPageCount(numbered))

        val splitFiles = pdfEngine.splitPdfIntoFiles(numbered, File(tempDir, "split"), "out")
        assertEquals(3, splitFiles.size)

        val protectedPdf = pdfEngine.createPdfFromImagePaths(
            listOf(imgFile.absolutePath),
            File(tempDir, "locked.pdf"),
            PdfExportConfig(fileName = "Locked", password = "secret")
        )
        assertTrue(pdfEngine.isPdfPasswordProtected(protectedPdf))
        assertTrue(pdfEngine.verifyPdfPassword(protectedPdf, "secret"))
        assertFalse(pdfEngine.verifyPdfPassword(protectedPdf, "wrong"))

        val unlockedPdf = pdfEngine.unlockPdf(protectedPdf, "secret", File(tempDir, "unlocked.pdf"))
        assertFalse(pdfEngine.isPdfPasswordProtected(unlockedPdf))
        assertEquals(1, pdfEngine.getPdfPageCount(unlockedPdf))

        bmp.recycle()
        tempDir.deleteRecursively()
    }

    @Test
    fun `image processor applies filters rotation resize and watermark`() = runTest {
        val bmp = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        val enhanced = imageProcessor.processPage(
            bmp,
            PageAdjustmentSettings(
                filterMode = FilterMode.MAGIC_COLOR,
                rotationDegrees = 90,
                brightness = 10f,
                contrast = 1.2f
            )
        )
        assertEquals(120, enhanced.width)
        assertEquals(160, enhanced.height)

        val resized = imageProcessor.resizeBitmap(enhanced, 80, 100)
        assertEquals(80, resized.width)
        assertEquals(100, resized.height)

        val watermarked = imageProcessor.addWatermark(resized, "DOCUSCAN")
        assertNotNull(watermarked)
        bmp.recycle()
        enhanced.recycle()
        resized.recycle()
        watermarked.recycle()
    }

    @Test
    fun `qr code generation produces custom colored bitmap`() = runTest {
        val qrBmp = qrEngine.generateQrBitmap(
            content = "https://docuscan.app",
            sizePx = 256,
            foregroundColor = Color.BLUE,
            backgroundColor = Color.WHITE
        )
        assertNotNull(qrBmp)
        assertEquals(256, qrBmp!!.width)
        assertEquals(256, qrBmp.height)
        qrBmp.recycle()
    }

    @Test
    fun `room dao stores folders documents and searches extracted ocr text`() = runTest {
        val dao = db.docuScanDao()
        val folderId = dao.insertFolder(FolderEntity(name = "Invoices"))
        dao.insertDocument(
            DocumentEntity(
                name = "Electric Bill",
                folderId = folderId,
                filePath = "/tmp/bill.pdf",
                extractedText = "বাংলাদেশ বিদ্যুৎ উন্নয়ন বোর্ড",
                fileSize = 2048
            )
        )
        val found = dao.searchDocuments("বিদ্যুৎ").first()
        assertEquals(1, found.size)
        assertEquals("Electric Bill", found.first().name)
    }
}

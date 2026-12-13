package com.example

import android.app.Application
import com.example.data.local.DocuScanDatabase
import com.example.data.local.SettingsRepository
import com.example.data.repository.DocumentRepository
import com.example.engine.BiometricLockManager
import com.example.engine.CloudBackupEngine
import com.example.engine.ImageProcessorEngine
import com.example.engine.OcrEngine
import com.example.engine.PdfEngine
import com.example.engine.QrEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class AppContainer(application: Application) {
    val database: DocuScanDatabase by lazy { DocuScanDatabase.getInstance(application) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(application) }
    val imageProcessorEngine: ImageProcessorEngine by lazy {
        ImageProcessorEngine().apply { initOpenCv() }
    }
    val pdfEngine: PdfEngine by lazy { PdfEngine(application, imageProcessorEngine) }
    val ocrEngine: OcrEngine by lazy { OcrEngine(application) }
    val qrEngine: QrEngine by lazy { QrEngine() }
    val biometricLockManager: BiometricLockManager by lazy { BiometricLockManager() }
    val cloudBackupEngine: CloudBackupEngine by lazy { CloudBackupEngine(application) }
    val documentRepository: DocumentRepository by lazy {
        DocumentRepository(
            context = application,
            dao = database.docuScanDao(),
            imageProcessor = imageProcessorEngine,
            pdfEngine = pdfEngine
        )
    }
}

class DocuScanApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        container = AppContainer(this)
    }
}

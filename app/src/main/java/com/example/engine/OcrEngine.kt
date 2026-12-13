package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import com.example.data.model.OcrLanguageMode
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class OcrEngine(private val context: Context) {

    private fun ensureTessDataReady(): String {
        val dataRoot = context.filesDir
        val tessDir = File(dataRoot, "tessdata")
        if (!tessDir.exists()) tessDir.mkdirs()

        listOf("eng.traineddata", "ben.traineddata").forEach { fileName ->
            val target = File(tessDir, fileName)
            if (!target.exists() || target.length() == 0L) {
                runCatching {
                    context.assets.open("tessdata/$fileName").use { input ->
                        FileOutputStream(target).use { output ->
                            input.copyTo(output)
                        }
                    }
                }
            }
        }
        return dataRoot.absolutePath
    }

    suspend fun recognizeText(
        bitmap: Bitmap,
        languageMode: OcrLanguageMode
    ): String = withContext(Dispatchers.IO) {
        when (languageMode) {
            OcrLanguageMode.ENGLISH -> recognizeWithTesseract(bitmap, "eng")
            OcrLanguageMode.BANGLA -> recognizeWithTesseract(bitmap, "ben")
            OcrLanguageMode.BILINGUAL -> recognizeWithTesseract(bitmap, "ben+eng")
        }
    }

    private fun recognizeWithTesseract(bitmap: Bitmap, lang: String): String {
        val dataPath = ensureTessDataReady()
        val tess = TessBaseAPI()
        return try {
            val initialized = tess.init(dataPath, lang)
            if (!initialized) return ""
            tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
            val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) {
                bitmap
            } else {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }
            tess.setImage(argb)
            val result = tess.utF8Text?.trim().orEmpty()
            if (argb !== bitmap) argb.recycle()
            result
        } catch (_: Throwable) {
            ""
        } finally {
            runCatching { tess.recycle() }
        }
    }
}

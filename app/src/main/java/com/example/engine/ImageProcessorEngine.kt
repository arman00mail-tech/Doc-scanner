package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import com.example.data.model.FilterMode
import com.example.data.model.ImageFormatOption
import com.example.data.model.NormalizedPoint
import com.example.data.model.PageAdjustmentSettings
import com.example.data.model.QuadPoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import java.io.FileOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class ImageProcessorEngine {

    @Volatile
    var isOpenCvReady: Boolean = false
        private set

    fun initOpenCv() {
        isOpenCvReady = runCatching { OpenCVLoader.initLocal() }.getOrDefault(false)
    }

    fun decodeSampledBitmap(filePath: String, maxDimension: Int = 2200): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        opts.inSampleSize = calculateInSampleSize(opts.outWidth, opts.outHeight, maxDimension)
        opts.inJustDecodeBounds = false
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888
        return BitmapFactory.decodeFile(filePath, opts)
    }

    fun decodeSampledBitmapFromUri(context: Context, uri: Uri, maxDimension: Int = 2200): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        opts.inSampleSize = calculateInSampleSize(opts.outWidth, opts.outHeight, maxDimension)
        opts.inJustDecodeBounds = false
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        var longest = max(width, height)
        while (longest / inSampleSize > maxDim) {
            inSampleSize *= 2
        }
        return max(1, inSampleSize)
    }

    fun detectDocumentQuad(bitmap: Bitmap): QuadPoints? {
        if (!isOpenCvReady) return null
        return runCatching {
            val scale = 480.0 / max(bitmap.width, bitmap.height).coerceAtLeast(1)
            val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(64)
            val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(64)
            val resized = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)

            val rgba = Mat()
            Utils.bitmapToMat(resized, rgba)
            if (resized != bitmap) resized.recycle()

            val gray = Mat()
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray, gray, Size(5.0, 5.0), 0.0)

            val edges = Mat()
            Imgproc.Canny(gray, edges, 60.0, 180.0)

            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
            Imgproc.dilate(edges, edges, kernel)

            val contours = mutableListOf<MatOfPoint>()
            val hierarchy = Mat()
            Imgproc.findContours(edges, contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)

            val totalArea = targetW.toDouble() * targetH.toDouble()
            var bestQuad: Array<Point>? = null
            var bestArea = 0.0

            for (contour in contours.sortedByDescending { Imgproc.contourArea(it) }.take(8)) {
                val area = Imgproc.contourArea(contour)
                if (area < totalArea * 0.12) continue
                val contour2f = MatOfPoint2f(*contour.toArray())
                val peri = Imgproc.arcLength(contour2f, true)
                val approx = MatOfPoint2f()
                Imgproc.approxPolyDP(contour2f, approx, 0.02 * peri, true)
                val pts = approx.toArray()
                contour2f.release()
                approx.release()
                if (pts.size == 4 && area > bestArea) {
                    bestArea = area
                    bestQuad = pts
                }
            }

            contours.forEach { it.release() }
            rgba.release()
            gray.release()
            edges.release()
            kernel.release()
            hierarchy.release()

            bestQuad?.let { pts ->
                val ordered = orderQuadPoints(pts)
                QuadPoints(
                    topLeft = NormalizedPoint((ordered[0].x / targetW).toFloat().coerceIn(0f, 1f), (ordered[0].y / targetH).toFloat().coerceIn(0f, 1f)),
                    topRight = NormalizedPoint((ordered[1].x / targetW).toFloat().coerceIn(0f, 1f), (ordered[1].y / targetH).toFloat().coerceIn(0f, 1f)),
                    bottomRight = NormalizedPoint((ordered[2].x / targetW).toFloat().coerceIn(0f, 1f), (ordered[2].y / targetH).toFloat().coerceIn(0f, 1f)),
                    bottomLeft = NormalizedPoint((ordered[3].x / targetW).toFloat().coerceIn(0f, 1f), (ordered[3].y / targetH).toFloat().coerceIn(0f, 1f))
                )
            }
        }.getOrNull()
    }

    private fun orderQuadPoints(pts: Array<Point>): Array<Point> {
        val sortedBySum = pts.sortedBy { it.x + it.y }
        val topLeft = sortedBySum.first()
        val bottomRight = sortedBySum.last()
        val sortedByDiff = pts.sortedBy { it.y - it.x }
        val topRight = sortedByDiff.first()
        val bottomLeft = sortedByDiff.last()
        return arrayOf(topLeft, topRight, bottomRight, bottomLeft)
    }

    fun applyPerspectiveWarp(source: Bitmap, quad: QuadPoints): Bitmap {
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        val tl = Point((quad.topLeft.x * w).toDouble(), (quad.topLeft.y * h).toDouble())
        val tr = Point((quad.topRight.x * w).toDouble(), (quad.topRight.y * h).toDouble())
        val br = Point((quad.bottomRight.x * w).toDouble(), (quad.bottomRight.y * h).toDouble())
        val bl = Point((quad.bottomLeft.x * w).toDouble(), (quad.bottomLeft.y * h).toDouble())

        val widthTop = hypot(tr.x - tl.x, tr.y - tl.y)
        val widthBottom = hypot(br.x - bl.x, br.y - bl.y)
        val outWidth = max(widthTop, widthBottom).roundToInt().coerceIn(64, 4096)

        val heightLeft = hypot(bl.x - tl.x, bl.y - tl.y)
        val heightRight = hypot(br.x - tr.x, br.y - tr.y)
        val outHeight = max(heightLeft, heightRight).roundToInt().coerceIn(64, 4096)

        if (isOpenCvReady) {
            return runCatching {
                val srcMat = Mat()
                Utils.bitmapToMat(source, srcMat)
                val srcPts = MatOfPoint2f(tl, tr, br, bl)
                val dstPts = MatOfPoint2f(
                    Point(0.0, 0.0),
                    Point((outWidth - 1).toDouble(), 0.0),
                    Point((outWidth - 1).toDouble(), (outHeight - 1).toDouble()),
                    Point(0.0, (outHeight - 1).toDouble())
                )
                val transform = Imgproc.getPerspectiveTransform(srcPts, dstPts)
                val dstMat = Mat()
                Imgproc.warpPerspective(srcMat, dstMat, transform, Size(outWidth.toDouble(), outHeight.toDouble()))
                val outBmp = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
                Utils.matToBitmap(dstMat, outBmp)
                srcMat.release()
                dstMat.release()
                srcPts.release()
                dstPts.release()
                transform.release()
                outBmp
            }.getOrElse {
                warpWithAndroidMatrix(source, tl, tr, br, bl, outWidth, outHeight)
            }
        }
        return warpWithAndroidMatrix(source, tl, tr, br, bl, outWidth, outHeight)
    }

    private fun warpWithAndroidMatrix(
        source: Bitmap,
        tl: Point,
        tr: Point,
        br: Point,
        bl: Point,
        outWidth: Int,
        outHeight: Int
    ): Bitmap {
        val src = floatArrayOf(
            tl.x.toFloat(), tl.y.toFloat(),
            tr.x.toFloat(), tr.y.toFloat(),
            br.x.toFloat(), br.y.toFloat(),
            bl.x.toFloat(), bl.y.toFloat()
        )
        val dst = floatArrayOf(
            0f, 0f,
            outWidth.toFloat(), 0f,
            outWidth.toFloat(), outHeight.toFloat(),
            0f, outHeight.toFloat()
        )
        val matrix = Matrix()
        matrix.setPolyToPoly(src, 0, dst, 0, 4)
        val out = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    suspend fun processPage(source: Bitmap, settings: PageAdjustmentSettings): Bitmap = withContext(Dispatchers.Default) {
        var current = source.copy(Bitmap.Config.ARGB_8888, true)

        // 1. Perspective warp if custom corners exist and differ from full frame
        settings.corners?.let { quad ->
            val warped = applyPerspectiveWarp(current, quad)
            if (warped !== current) {
                current.recycle()
                current = warped
            }
        }

        // 2. Rectangular crop
        if (settings.cropLeft > 0.005f || settings.cropTop > 0.005f ||
            settings.cropRight < 0.995f || settings.cropBottom < 0.995f
        ) {
            val l = (settings.cropLeft.coerceIn(0f, 0.95f) * current.width).roundToInt()
            val t = (settings.cropTop.coerceIn(0f, 0.95f) * current.height).roundToInt()
            val r = (settings.cropRight.coerceIn(settings.cropLeft + 0.05f, 1f) * current.width).roundToInt()
            val b = (settings.cropBottom.coerceIn(settings.cropTop + 0.05f, 1f) * current.height).roundToInt()
            val cw = (r - l).coerceAtLeast(16)
            val ch = (b - t).coerceAtLeast(16)
            val cropped = Bitmap.createBitmap(current, l, t, cw, ch)
            if (cropped !== current) {
                current.recycle()
                current = cropped
            }
        }

        // 3. Rotation
        val rot = ((settings.rotationDegrees % 360) + 360) % 360
        if (rot != 0) {
            val matrix = Matrix().apply { postRotate(rot.toFloat()) }
            val rotated = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
            if (rotated !== current) {
                current.recycle()
                current = rotated
            }
        }

        // 4. OpenCV advanced steps (Shadow Removal / Noise Reduction / Filter Modes / Sharpness)
        if (isOpenCvReady) {
            val cvProcessed = applyOpenCvEnhancements(current, settings)
            if (cvProcessed !== current) {
                current.recycle()
                current = cvProcessed
            }
        } else {
            val fallbackFiltered = applyAndroidFilterFallback(current, settings)
            if (fallbackFiltered !== current) {
                current.recycle()
                current = fallbackFiltered
            }
        }

        // 5. Brightness, Contrast, Saturation via ColorMatrix
        if (settings.brightness != 0f || settings.contrast != 1f || settings.saturation != 1f) {
            val adjusted = applyColorMatrix(current, settings.brightness, settings.contrast, settings.saturation)
            if (adjusted !== current) {
                current.recycle()
                current = adjusted
            }
        }

        current
    }

    private fun applyOpenCvEnhancements(bitmap: Bitmap, settings: PageAdjustmentSettings): Bitmap {
        return runCatching {
            val mat = Mat()
            Utils.bitmapToMat(bitmap, mat)
            val bgr = Mat()
            Imgproc.cvtColor(mat, bgr, Imgproc.COLOR_RGBA2BGR)

            // Noise reduction
            if (settings.noiseReduction) {
                val denoised = Mat()
                Imgproc.bilateralFilter(bgr, denoised, 7, 50.0, 50.0)
                denoised.copyTo(bgr)
                denoised.release()
            }

            // Shadow removal
            if (settings.shadowRemoval || settings.filterMode == FilterMode.DOCUMENT_ENHANCE) {
                val channels = ArrayList<Mat>()
                Core.split(bgr, channels)
                val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(19.0, 19.0))
                val normalizedChannels = channels.map { ch ->
                    val dilated = Mat()
                    val bg = Mat()
                    val diff = Mat()
                    val norm = Mat()
                    Imgproc.dilate(ch, dilated, kernel)
                    Imgproc.medianBlur(dilated, bg, 21)
                    Core.absdiff(ch, bg, diff)
                    Core.bitwise_not(diff, diff)
                    Core.normalize(diff, norm, 0.0, 255.0, Core.NORM_MINMAX, CvType.CV_8UC1)
                    dilated.release()
                    bg.release()
                    diff.release()
                    ch.release()
                    norm
                }
                Core.merge(normalizedChannels, bgr)
                normalizedChannels.forEach { it.release() }
                kernel.release()
            }

            // Filter Mode
            when (settings.filterMode) {
                FilterMode.ORIGINAL -> Unit
                FilterMode.GRAYSCALE -> {
                    val g = Mat()
                    Imgproc.cvtColor(bgr, g, Imgproc.COLOR_BGR2GRAY)
                    Imgproc.cvtColor(g, bgr, Imgproc.COLOR_GRAY2BGR)
                    g.release()
                }
                FilterMode.BLACK_AND_WHITE -> {
                    val g = Mat()
                    val bw = Mat()
                    Imgproc.cvtColor(bgr, g, Imgproc.COLOR_BGR2GRAY)
                    Imgproc.GaussianBlur(g, g, Size(3.0, 3.0), 0.0)
                    Imgproc.adaptiveThreshold(
                        g, bw, 255.0,
                        Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                        Imgproc.THRESH_BINARY, 21, 11.0
                    )
                    Imgproc.cvtColor(bw, bgr, Imgproc.COLOR_GRAY2BGR)
                    g.release()
                    bw.release()
                }
                FilterMode.COLOR -> {
                    bgr.convertTo(bgr, -1, 1.15, 8.0)
                }
                FilterMode.MAGIC_COLOR -> {
                    val lab = Mat()
                    Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
                    val labChannels = ArrayList<Mat>()
                    Core.split(lab, labChannels)
                    val clahe = Imgproc.createCLAHE(2.5, Size(8.0, 8.0))
                    clahe.apply(labChannels[0], labChannels[0])
                    Core.merge(labChannels, lab)
                    Imgproc.cvtColor(lab, bgr, Imgproc.COLOR_Lab2BGR)
                    bgr.convertTo(bgr, -1, 1.12, 12.0)
                    labChannels.forEach { it.release() }
                    lab.release()
                }
                FilterMode.LIGHTEN -> {
                    bgr.convertTo(bgr, -1, 1.05, 38.0)
                }
                FilterMode.DARKEN -> {
                    bgr.convertTo(bgr, -1, 1.12, -32.0)
                }
                FilterMode.DOCUMENT_ENHANCE -> {
                    val lab = Mat()
                    Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
                    val labChannels = ArrayList<Mat>()
                    Core.split(lab, labChannels)
                    val clahe = Imgproc.createCLAHE(3.0, Size(8.0, 8.0))
                    clahe.apply(labChannels[0], labChannels[0])
                    Core.merge(labChannels, lab)
                    Imgproc.cvtColor(lab, bgr, Imgproc.COLOR_Lab2BGR)
                    labChannels.forEach { it.release() }
                    lab.release()
                }
            }

            // Background cleanup (whiten light paper tones)
            if (settings.backgroundCleanup) {
                val hsv = Mat()
                Imgproc.cvtColor(bgr, hsv, Imgproc.COLOR_BGR2HSV)
                val hsvCh = ArrayList<Mat>()
                Core.split(hsv, hsvCh)
                val mask = Mat()
                Imgproc.threshold(hsvCh[2], mask, 195.0, 255.0, Imgproc.THRESH_BINARY)
                val satMask = Mat()
                Imgproc.threshold(hsvCh[1], satMask, 45.0, 255.0, Imgproc.THRESH_BINARY_INV)
                Core.bitwise_and(mask, satMask, mask)
                val white = Mat(bgr.size(), bgr.type(), org.opencv.core.Scalar(255.0, 255.0, 255.0))
                white.copyTo(bgr, mask)
                white.release()
                mask.release()
                satMask.release()
                hsvCh.forEach { it.release() }
                hsv.release()
            }

            // Sharpness / Quality enhance
            val sharpAmount = if (settings.qualityEnhance) max(settings.sharpness, 45f) else settings.sharpness
            if (sharpAmount > 1f) {
                val blurred = Mat()
                Imgproc.GaussianBlur(bgr, blurred, Size(0.0, 0.0), 2.0)
                val alpha = 1.0 + (sharpAmount / 100.0) * 1.4
                val beta = -(sharpAmount / 100.0) * 1.4
                Core.addWeighted(bgr, alpha, blurred, beta, 0.0, bgr)
                blurred.release()
            }

            Imgproc.cvtColor(bgr, mat, Imgproc.COLOR_BGR2RGBA)
            val result = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(mat, result)
            mat.release()
            bgr.release()
            result
        }.getOrElse {
            applyAndroidFilterFallback(bitmap, settings)
        }
    }

    private fun applyAndroidFilterFallback(bitmap: Bitmap, settings: PageAdjustmentSettings): Bitmap {
        return when (settings.filterMode) {
            FilterMode.ORIGINAL -> bitmap
            FilterMode.GRAYSCALE -> applyColorMatrix(bitmap, 0f, 1.05f, 0f)
            FilterMode.BLACK_AND_WHITE -> applyColorMatrix(bitmap, 15f, 1.9f, 0f)
            FilterMode.COLOR -> applyColorMatrix(bitmap, 5f, 1.2f, 1.3f)
            FilterMode.MAGIC_COLOR -> applyColorMatrix(bitmap, 12f, 1.35f, 1.4f)
            FilterMode.LIGHTEN -> applyColorMatrix(bitmap, 38f, 1.0f, 1.0f)
            FilterMode.DARKEN -> applyColorMatrix(bitmap, -34f, 1.1f, 1.0f)
            FilterMode.DOCUMENT_ENHANCE -> applyColorMatrix(bitmap, 16f, 1.45f, 1.1f)
        }
    }

    private fun applyColorMatrix(
        bitmap: Bitmap,
        brightness: Float,
        contrast: Float,
        saturation: Float
    ): Bitmap {
        val cm = ColorMatrix()
        val satMatrix = ColorMatrix().apply { setSaturation(saturation) }
        cm.postConcat(satMatrix)

        val translate = (-0.5f * contrast + 0.5f) * 255f + brightness
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(contrastMatrix)

        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        return out
    }

    fun rotateBitmap(bitmap: Bitmap, degrees: Int): Bitmap {
        val norm = ((degrees % 360) + 360) % 360
        if (norm == 0) return bitmap
        val matrix = Matrix().apply { postRotate(norm.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    fun resizeBitmap(bitmap: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        return Bitmap.createScaledBitmap(
            bitmap,
            targetWidth.coerceIn(16, 6000),
            targetHeight.coerceIn(16, 6000),
            true
        )
    }

    fun addWatermark(bitmap: Bitmap, watermarkText: String, alpha: Int = 72): Bitmap {
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(copy)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(alpha.coerceIn(10, 220), 30, 41, 59)
            textSize = (min(copy.width, copy.height) / 10f).coerceAtLeast(24f)
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        canvas.save()
        canvas.rotate(-32f, copy.width / 2f, copy.height / 2f)
        val stepY = (paint.textSize * 3.5f).toInt().coerceAtLeast(120)
        val stepX = (paint.measureText(watermarkText) * 1.4f).toInt().coerceAtLeast(200)
        for (y in -copy.height..copy.height * 2 step stepY) {
            for (x in -copy.width..copy.width * 2 step stepX) {
                canvas.drawText(watermarkText, x.toFloat(), y.toFloat(), paint)
            }
        }
        canvas.restore()
        return copy
    }

    fun saveBitmapFormatted(
        bitmap: Bitmap,
        destFile: File,
        format: ImageFormatOption = ImageFormatOption.JPG,
        quality: Int = 90
    ): File {
        destFile.parentFile?.mkdirs()
        val compressFormat = when (format) {
            ImageFormatOption.JPG, ImageFormatOption.JPEG -> Bitmap.CompressFormat.JPEG
            ImageFormatOption.PNG -> Bitmap.CompressFormat.PNG
            ImageFormatOption.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
        }
        FileOutputStream(destFile).use { out ->
            bitmap.compress(compressFormat, quality.coerceIn(10, 100), out)
        }
        return destFile
    }
}

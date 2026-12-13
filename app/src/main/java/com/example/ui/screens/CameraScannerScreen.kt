package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.DocuScanApp
import com.example.data.model.QuadPoints
import com.example.localization.LocalAppStrings
import com.example.ui.theme.ScannerLaserEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.math.abs

@Composable
fun CameraScannerScreen(
    targetDocId: Long,
    replacePageId: Long,
    folderId: Long,
    isSecure: Boolean,
    defaultAutoCapture: Boolean,
    defaultPdfQuality: Int,
    onBack: () -> Unit,
    onCompletedDocument: (Long) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val strings = LocalAppStrings.current
    val app = context.applicationContext as DocuScanApp
    val repo = app.container.documentRepository
    val imageProcessor = app.container.imageProcessorEngine
    val scope = rememberCoroutineScope()

    BackHandler { onBack() }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var flashEnabled by remember { mutableStateOf(false) }
    var autoCapture by remember { mutableStateOf(defaultAutoCapture) }
    var zoomRatio by remember { mutableFloatStateOf(0f) }
    var isCapturing by remember { mutableStateOf(false) }
    var isSavingSession by remember { mutableStateOf(false) }
    var detectedQuad by remember { mutableStateOf<QuadPoints?>(null) }
    var stabilityCount by remember { mutableIntStateOf(0) }
    var lastQuadForStability by remember { mutableStateOf<QuadPoints?>(null) }
    var lastAutoCaptureMs by remember { mutableLongStateOf(0L) }

    val capturedBitmaps = remember { mutableStateListOf<Bitmap>() }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                val loaded = uris.mapNotNull { imageProcessor.decodeSampledBitmapFromUri(context, it, 2000) }
                withContext(Dispatchers.Main) {
                    capturedBitmaps.addAll(loaded)
                }
            }
        }
    }

    fun triggerCapture() {
        val capture = imageCaptureRef ?: return
        if (isCapturing || isSavingSession) return
        isCapturing = true
        capture.flashMode = if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        capture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    scope.launch(Dispatchers.Default) {
                        val bmp = imageProxyToBitmap(image)
                        image.close()
                        if (bmp != null) {
                            withContext(Dispatchers.Main) {
                                if (replacePageId > 0L) {
                                    isSavingSession = true
                                    scope.launch {
                                        val pages = repo.getPagesForDocumentOnce(targetDocId)
                                        val target = pages.firstOrNull { it.id == replacePageId }
                                        if (target != null) {
                                            repo.replacePageWithBitmap(target, bmp)
                                        }
                                        bmp.recycle()
                                        isSavingSession = false
                                        onCompletedDocument(targetDocId)
                                    }
                                } else {
                                    capturedBitmaps.add(bmp)
                                }
                                isCapturing = false
                            }
                        } else {
                            withContext(Dispatchers.Main) { isCapturing = false }
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                }
            }
        )
    }

    fun finishAndSaveSession() {
        if (capturedBitmaps.isEmpty() || isSavingSession) return
        isSavingSession = true
        scope.launch {
            val docId = if (targetDocId > 0L) {
                repo.addPagesToDocument(targetDocId, capturedBitmaps.toList())
                targetDocId
            } else {
                val stamp = java.text.SimpleDateFormat("MMMdd_HHmm", java.util.Locale.US)
                    .format(java.util.Date())
                repo.createScannedDocument(
                    bitmaps = capturedBitmaps.toList(),
                    name = "Scan_$stamp",
                    folderId = folderId.takeIf { it > 0L },
                    isSecure = isSecure,
                    autoDetectCorners = true,
                    defaultQuality = defaultPdfQuality
                )
            }
            capturedBitmaps.clear()
            isSavingSession = false
            onCompletedDocument(docId)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (!hasCameraPermission) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = strings.cameraPermissionNeeded,
                    tint = Color.White,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = strings.cameraPermissionNeeded,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.testTag("grant_camera_permission_button")
                ) {
                    Text(strings.grantPermission)
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                ) {
                    Text(strings.importImages)
                }
            }
        } else {
            // CameraX PreviewView
            val previewView = remember { PreviewView(context) }

            LaunchedEffect(Unit) {
                val providerFuture = ProcessCameraProvider.getInstance(context)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build()
                    imageCaptureRef = imageCapture

                    var lastAnalyzed = 0L
                    val analyzer = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { analysis ->
                            analysis.setAnalyzer(analysisExecutor) { proxy ->
                                val now = System.currentTimeMillis()
                                if (now - lastAnalyzed < 320L) {
                                    proxy.close()
                                    return@setAnalyzer
                                }
                                lastAnalyzed = now
                                val bmp = imageProxyToSmallBitmap(proxy)
                                proxy.close()
                                if (bmp != null) {
                                    val quad = imageProcessor.detectDocumentQuad(bmp)
                                    bmp.recycle()
                                    detectedQuad = quad
                                    if (quad != null && autoCapture && !isCapturing && !isSavingSession) {
                                        val prev = lastQuadForStability
                                        if (prev != null && isQuadClose(prev, quad)) {
                                            stabilityCount += 1
                                        } else {
                                            stabilityCount = 1
                                        }
                                        lastQuadForStability = quad
                                        if (stabilityCount >= 4 && now - lastAutoCaptureMs > 2800L) {
                                            lastAutoCaptureMs = now
                                            stabilityCount = 0
                                            ContextCompat.getMainExecutor(context).execute {
                                                triggerCapture()
                                            }
                                        }
                                    } else {
                                        stabilityCount = 0
                                        lastQuadForStability = quad
                                    }
                                }
                            }
                        }

                    runCatching {
                        provider.unbindAll()
                        cameraRef = provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageCapture,
                            analyzer
                        )
                    }
                }, ContextCompat.getMainExecutor(context))
            }

            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )

            // Real-time Document Edge Detection Overlay
            val quad = detectedQuad
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (quad != null) {
                    val p0 = Offset(quad.topLeft.x * size.width, quad.topLeft.y * size.height)
                    val p1 = Offset(quad.topRight.x * size.width, quad.topRight.y * size.height)
                    val p2 = Offset(quad.bottomRight.x * size.width, quad.bottomRight.y * size.height)
                    val p3 = Offset(quad.bottomLeft.x * size.width, quad.bottomLeft.y * size.height)

                    val path = Path().apply {
                        moveTo(p0.x, p0.y)
                        lineTo(p1.x, p1.y)
                        lineTo(p2.x, p2.y)
                        lineTo(p3.x, p3.y)
                        close()
                    }
                    drawPath(path, color = ScannerLaserEmerald.copy(alpha = 0.18f))
                    drawPath(
                        path,
                        color = ScannerLaserEmerald,
                        style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    listOf(p0, p1, p2, p3).forEach { corner ->
                        drawCircle(color = Color.White, radius = 14f, center = corner)
                        drawCircle(color = ScannerLaserEmerald, radius = 9f, center = corner)
                    }
                }
            }

            // Top HUD bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = onBack,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = 0.55f)),
                    modifier = Modifier.testTag("scanner_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }

                // Detection status pill
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (detectedQuad != null) ScannerLaserEmerald.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = when {
                            detectedQuad != null && autoCapture && stabilityCount > 0 -> strings.holdSteady
                            detectedQuad != null -> strings.edgeDetected
                            else -> strings.alignDocument
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledIconButton(
                        onClick = {
                            flashEnabled = !flashEnabled
                            cameraRef?.cameraControl?.enableTorch(flashEnabled)
                        },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (flashEnabled) MaterialTheme.colorScheme.secondary else Color.Black.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.testTag("scanner_flash_button")
                    ) {
                        Icon(
                            if (flashEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                            contentDescription = "Flash",
                            tint = Color.White
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (autoCapture) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { autoCapture = !autoCapture }
                            .testTag("scanner_auto_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (autoCapture) Icons.Default.AutoAwesome else Icons.Default.TouchApp,
                                contentDescription = "Auto/Manual",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (autoCapture) strings.autoMode else strings.manualMode,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            // Bottom Control Dock
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // Zoom Slider
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.ZoomIn, contentDescription = "Zoom", tint = Color.White, modifier = Modifier.size(18.dp))
                    Slider(
                        value = zoomRatio,
                        onValueChange = {
                            zoomRatio = it
                            cameraRef?.cameraControl?.setLinearZoom(it)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = ScannerLaserEmerald,
                            activeTrackColor = ScannerLaserEmerald
                        )
                    )
                    Text(
                        text = "${String.format(java.util.Locale.US, "%.1f", 1f + zoomRatio * 4f)}x",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                // Multi-page thumbnail strip
                if (capturedBitmaps.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        itemsIndexed(capturedBitmaps) { idx, bmp ->
                            Box(
                                modifier = Modifier
                                    .size(width = 56.dp, height = 74.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.5.dp, Color.White, RoundedCornerShape(8.dp))
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(20.dp)
                                        .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                                        .clickable { capturedBitmaps.removeAt(idx) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove page", tint = Color.White, modifier = Modifier.size(12.dp))
                                }
                                Text(
                                    text = "${idx + 1}",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Main Shutter Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Import Gallery Button
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                galleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            .padding(8.dp)
                            .testTag("scanner_gallery_button")
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = strings.importImages, tint = Color.White)
                        Text(strings.importImages, color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }

                    // Shutter Button with Auto-Capture Stability Ring
                    val stabilityProgress by animateFloatAsState(
                        targetValue = (stabilityCount / 4f).coerceIn(0f, 1f),
                        label = "stability"
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(78.dp)
                            .clip(CircleShape)
                            .clickable(enabled = !isCapturing && !isSavingSession) { triggerCapture() }
                            .testTag("capture_button")
                    ) {
                        CircularProgressIndicator(
                            progress = { if (autoCapture && stabilityProgress > 0f) stabilityProgress else 1f },
                            color = if (autoCapture && stabilityProgress > 0f) ScannerLaserEmerald else Color.White.copy(alpha = 0.45f),
                            strokeWidth = 4.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .background(Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isCapturing || isSavingSession) {
                                CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                            }
                        }
                    }

                    // Done Button
                    Button(
                        onClick = { finishAndSaveSession() },
                        enabled = capturedBitmaps.isNotEmpty() && !isSavingSession,
                        colors = ButtonDefaults.buttonColors(containerColor = ScannerLaserEmerald),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.testTag("scanner_done_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = strings.finishScan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${strings.finishScan} (${capturedBitmaps.size})",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

private fun isQuadClose(a: QuadPoints, b: QuadPoints): Boolean {
    val diff = abs(a.topLeft.x - b.topLeft.x) + abs(a.topLeft.y - b.topLeft.y) +
        abs(a.topRight.x - b.topRight.x) + abs(a.topRight.y - b.topRight.y) +
        abs(a.bottomRight.x - b.bottomRight.x) + abs(a.bottomRight.y - b.bottomRight.y) +
        abs(a.bottomLeft.x - b.bottomLeft.x) + abs(a.bottomLeft.y - b.bottomLeft.y)
    return diff < 0.14f
}

private fun imageProxyToBitmap(proxy: ImageProxy): Bitmap? {
    return runCatching {
        val buffer = proxy.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rot = proxy.imageInfo.rotationDegrees
        if (rot == 0) raw else {
            val m = Matrix().apply { postRotate(rot.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also {
                if (it !== raw) raw.recycle()
            }
        }
    }.getOrNull()
}

private fun imageProxyToSmallBitmap(proxy: ImageProxy): Bitmap? {
    return runCatching {
        val yBuffer = proxy.planes[0].buffer
        val uBuffer = proxy.planes[1].buffer
        val vBuffer = proxy.planes[2].buffer
        val ySize = yBuffer.remaining()
        val uSize = uBuffer.remaining()
        val vSize = vBuffer.remaining()
        val nv21 = ByteArray(ySize + uSize + vSize)
        yBuffer.get(nv21, 0, ySize)
        vBuffer.get(nv21, ySize, vSize)
        uBuffer.get(nv21, ySize + vSize, uSize)
        val yuv = android.graphics.YuvImage(nv21, android.graphics.ImageFormat.NV21, proxy.width, proxy.height, null)
        val out = ByteArrayOutputStream()
        yuv.compressToJpeg(android.graphics.Rect(0, 0, proxy.width, proxy.height), 50, out)
        val raw = BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size()) ?: return null
        val rot = proxy.imageInfo.rotationDegrees
        if (rot == 0) raw else {
            val m = Matrix().apply { postRotate(rot.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also {
                if (it !== raw) raw.recycle()
            }
        }
    }.getOrNull()
}

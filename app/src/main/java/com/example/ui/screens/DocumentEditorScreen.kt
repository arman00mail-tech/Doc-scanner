package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.UserSettings
import com.example.data.model.FilterMode
import com.example.data.model.ImageFormatOption
import com.example.data.model.NormalizedPoint
import com.example.data.model.PageAdjustmentSettings
import com.example.data.model.QuadPoints
import com.example.localization.LocalAppStrings
import com.example.ui.theme.ScannerLaserEmerald
import com.example.ui.viewmodel.EditorViewModel
import java.io.File
import kotlin.math.hypot

private enum class EditorPanelMode { PAGES, FILTERS, ENHANCE, CROP }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentEditorScreen(
    documentId: Long,
    userSettings: UserSettings,
    onBack: () -> Unit,
    onAddPageCamera: (Long) -> Unit,
    onRetakePageCamera: (Long, Long) -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenPdfViewer: (Long) -> Unit,
    vm: EditorViewModel = viewModel()
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }

    BackHandler { onBack() }

    LaunchedEffect(documentId) {
        vm.loadDocument(documentId)
    }

    val document by vm.document.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()
    val activeIdx by vm.activePageIndex.collectAsStateWithLifecycle()
    val isProcessing by vm.isProcessing.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val previewTick by vm.previewTick.collectAsStateWithLifecycle()

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearMessage()
        }
    }

    var panelMode by remember { mutableStateOf(EditorPanelMode.FILTERS) }
    var showPdfExportDialog by remember { mutableStateOf(false) }

    val activePage = pages.getOrNull(activeIdx)

    val addImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(15)
    ) { uris ->
        if (uris.isNotEmpty()) vm.addImagesAsPages(uris)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(document?.name ?: strings.documentEditor, maxLines = 1)
                        Text(
                            text = "${pages.size} ${strings.pagesCountLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("editor_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onOpenOcr(documentId) },
                        modifier = Modifier.testTag("editor_ocr_button")
                    ) {
                        Icon(Icons.Default.DocumentScanner, contentDescription = strings.ocrText)
                    }
                    IconButton(
                        onClick = {
                            val doc = document ?: return@IconButton
                            vm.repo.buildShareIntent(listOf(File(doc.filePath)), doc.mimeType)?.let { intent ->
                                context.startActivity(Intent.createChooser(intent, "Share PDF"))
                            }
                        },
                        modifier = Modifier.testTag("editor_share_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = strings.share)
                    }
                    Button(
                        onClick = { showPdfExportDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("editor_save_pdf_button")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.exportPdf)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = panelMode == EditorPanelMode.PAGES,
                    onClick = { panelMode = EditorPanelMode.PAGES },
                    icon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                    label = { Text("Pages") }
                )
                NavigationBarItem(
                    selected = panelMode == EditorPanelMode.FILTERS,
                    onClick = { panelMode = EditorPanelMode.FILTERS },
                    icon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null) },
                    label = { Text(strings.filters) }
                )
                NavigationBarItem(
                    selected = panelMode == EditorPanelMode.ENHANCE,
                    onClick = { panelMode = EditorPanelMode.ENHANCE },
                    icon = { Icon(Icons.Default.Tune, contentDescription = null) },
                    label = { Text(strings.adjust) }
                )
                NavigationBarItem(
                    selected = panelMode == EditorPanelMode.CROP,
                    onClick = { panelMode = EditorPanelMode.CROP },
                    icon = { Icon(Icons.Default.Crop, contentDescription = null) },
                    label = { Text(strings.cropCorner) }
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Main preview canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (activePage != null) {
                    if (panelMode == EditorPanelMode.CROP) {
                        CornerCropInteractiveView(
                            originalImagePath = activePage.originalImagePath,
                            initialQuad = vm.repo.parseQuad(activePage.cornersJson) ?: QuadPoints(),
                            onApplyQuad = { newQuad ->
                                vm.updatePageCorners(activePage, newQuad)
                                panelMode = EditorPanelMode.FILTERS
                            }
                        )
                    } else {
                        val imgPath = activePage.processedImagePath
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(File(imgPath))
                                .memoryCacheKey("${imgPath}_$previewTick")
                                .diskCacheKey("${imgPath}_$previewTick")
                                .crossfade(true)
                                .build(),
                            contentDescription = "Page ${activeIdx + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("PDF Document Preview", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { onOpenPdfViewer(documentId) }) {
                            Text("Open PDF Reader")
                        }
                    }
                }

                if (isProcessing) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Processing...", color = Color.White)
                        }
                    }
                }
            }

            // Bottom Tool Inspector Panel
            if (activePage != null) {
                Surface(
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    when (panelMode) {
                        EditorPanelMode.PAGES -> {
                            Column(modifier = Modifier.padding(12.dp)) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                                        val selected = idx == activeIdx
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 64.dp, height = 84.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .border(
                                                        width = if (selected) 2.5.dp else 1.dp,
                                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                                        shape = RoundedCornerShape(10.dp)
                                                    )
                                                    .clickable { vm.selectPage(idx) }
                                            ) {
                                                AsyncImage(
                                                    model = ImageRequest.Builder(context)
                                                        .data(File(page.processedImagePath))
                                                        .memoryCacheKey("${page.processedImagePath}_$previewTick")
                                                        .build(),
                                                    contentDescription = "Thumb ${idx + 1}",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Text(
                                                    text = "${idx + 1}",
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .background(Color.Black.copy(alpha = 0.65f))
                                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onAddPageCamera(documentId) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(strings.addPage, maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            addImagesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Gallery", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { onRetakePageCamera(documentId, activePage.id) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(strings.retakePage, maxLines = 1)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        IconButton(
                                            onClick = { vm.movePage(activeIdx, activeIdx - 1) },
                                            enabled = activeIdx > 0
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move Earlier")
                                        }
                                        IconButton(
                                            onClick = { vm.movePage(activeIdx, activeIdx + 1) },
                                            enabled = activeIdx < pages.lastIndex
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move Later")
                                        }
                                        IconButton(onClick = { vm.rotateActivePage(activePage, 90) }) {
                                            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = strings.rotate)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(onClick = {
                                            val exported = vm.exportActivePageImage(activePage, ImageFormatOption.JPG)
                                            if (exported != null) {
                                                vm.repo.buildShareIntent(listOf(exported), "image/jpeg")?.let {
                                                    context.startActivity(Intent.createChooser(it, "Share Page JPG"))
                                                }
                                            }
                                        }) {
                                            Text("JPG")
                                        }
                                        IconButton(onClick = { vm.deletePage(activePage) }) {
                                            Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }

                        EditorPanelMode.FILTERS -> {
                            val currentSettings = vm.settingsFromPage(activePage)
                            Column(modifier = Modifier.padding(12.dp)) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    itemsIndexed(FilterMode.entries) { _, mode ->
                                        FilterChip(
                                            selected = currentSettings.filterMode == mode,
                                            onClick = {
                                                vm.applyPageSettings(activePage, currentSettings.copy(filterMode = mode))
                                            },
                                            label = { Text(mode.displayName) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    OutlinedButton(onClick = { vm.rotateActivePage(activePage, 90) }) {
                                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("${strings.rotate} 90°")
                                    }
                                    OutlinedButton(onClick = { onOpenPdfViewer(documentId) }) {
                                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Preview PDF")
                                    }
                                }
                            }
                        }

                        EditorPanelMode.ENHANCE -> {
                            val base = vm.settingsFromPage(activePage)
                            var brightness by remember(activePage.id, previewTick) { mutableFloatStateOf(base.brightness) }
                            var contrast by remember(activePage.id, previewTick) { mutableFloatStateOf(base.contrast) }
                            var sharpness by remember(activePage.id, previewTick) { mutableFloatStateOf(base.sharpness) }
                            var saturation by remember(activePage.id, previewTick) { mutableFloatStateOf(base.saturation) }
                            var noiseRed by remember(activePage.id, previewTick) { mutableStateOf(base.noiseReduction) }
                            var shadowRem by remember(activePage.id, previewTick) { mutableStateOf(base.shadowRemoval) }
                            var bgClean by remember(activePage.id, previewTick) { mutableStateOf(base.backgroundCleanup) }
                            var qualEnh by remember(activePage.id, previewTick) { mutableStateOf(base.qualityEnhance) }

                            Column(
                                modifier = Modifier
                                    .height(210.dp)
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                SliderRow("Brightness", brightness, -80f..80f) { brightness = it }
                                SliderRow("Contrast", contrast, 0.5f..2.0f) { contrast = it }
                                SliderRow("Sharpness", sharpness, 0f..100f) { sharpness = it }
                                SliderRow("Saturation", saturation, 0f..2.0f) { saturation = it }
                                ToggleRow("Shadow Removal", shadowRem) { shadowRem = it }
                                ToggleRow("Background Cleanup", bgClean) { bgClean = it }
                                ToggleRow("Noise Reduction", noiseRed) { noiseRed = it }
                                ToggleRow("Image Quality Enhancement", qualEnh) { qualEnh = it }
                                Spacer(Modifier.height(6.dp))
                                Button(
                                    onClick = {
                                        vm.applyPageSettings(
                                            activePage,
                                            base.copy(
                                                brightness = brightness,
                                                contrast = contrast,
                                                sharpness = sharpness,
                                                saturation = saturation,
                                                noiseReduction = noiseRed,
                                                shadowRemoval = shadowRem,
                                                backgroundCleanup = bgClean,
                                                qualityEnhance = qualEnh
                                            )
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Apply Enhancements")
                                }
                            }
                        }

                        EditorPanelMode.CROP -> {
                            val base = vm.settingsFromPage(activePage)
                            var cropMargin by remember(activePage.id) { mutableFloatStateOf(base.cropLeft) }
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Drag green corners on the image above, or adjust quick edge trim:", style = MaterialTheme.typography.bodySmall)
                                SliderRow("Edge Trim", cropMargin, 0f..0.25f) { cropMargin = it }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            vm.applyPageSettings(
                                                activePage,
                                                base.copy(
                                                    cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f,
                                                    corners = null
                                                )
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Reset Crop") }
                                    Button(
                                        onClick = {
                                            vm.applyPageSettings(
                                                activePage,
                                                base.copy(
                                                    cropLeft = cropMargin,
                                                    cropTop = cropMargin,
                                                    cropRight = 1f - cropMargin,
                                                    cropBottom = 1f - cropMargin
                                                )
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Apply Rect Crop") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPdfExportDialog) {
        PdfExportDialog(
            initialName = document?.name ?: "DocuScan_${System.currentTimeMillis()}",
            userSettings = userSettings,
            pageImagePaths = pages.map { it.processedImagePath },
            onDismiss = { showPdfExportDialog = false },
            onExport = { config ->
                showPdfExportDialog = false
                vm.exportPdf(config) { file ->
                    onOpenPdfViewer(documentId)
                }
            }
        )
    }
}

@Composable
private fun CornerCropInteractiveView(
    originalImagePath: String,
    initialQuad: QuadPoints,
    onApplyQuad: (QuadPoints) -> Unit
) {
    val context = LocalContext.current
    var quad by remember(originalImagePath) { mutableStateOf(initialQuad) }
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    var activeCorner by remember { mutableIntStateOf(-1) }

    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { boxSize = it }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val w = boxSize.width.toFloat().coerceAtLeast(1f)
                            val h = boxSize.height.toFloat().coerceAtLeast(1f)
                            val pts = listOf(
                                Offset(quad.topLeft.x * w, quad.topLeft.y * h),
                                Offset(quad.topRight.x * w, quad.topRight.y * h),
                                Offset(quad.bottomRight.x * w, quad.bottomRight.y * h),
                                Offset(quad.bottomLeft.x * w, quad.bottomLeft.y * h)
                            )
                            activeCorner = pts.indices.minByOrNull { idx ->
                                hypot(pts[idx].x - start.x, pts[idx].y - start.y)
                            } ?: -1
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val w = boxSize.width.toFloat().coerceAtLeast(1f)
                            val h = boxSize.height.toFloat().coerceAtLeast(1f)
                            val dx = dragAmount.x / w
                            val dy = dragAmount.y / h
                            quad = when (activeCorner) {
                                0 -> quad.copy(topLeft = NormalizedPoint((quad.topLeft.x + dx).coerceIn(0f, 0.9f), (quad.topLeft.y + dy).coerceIn(0f, 0.9f)))
                                1 -> quad.copy(topRight = NormalizedPoint((quad.topRight.x + dx).coerceIn(0.1f, 1f), (quad.topRight.y + dy).coerceIn(0f, 0.9f)))
                                2 -> quad.copy(bottomRight = NormalizedPoint((quad.bottomRight.x + dx).coerceIn(0.1f, 1f), (quad.bottomRight.y + dy).coerceIn(0.1f, 1f)))
                                3 -> quad.copy(bottomLeft = NormalizedPoint((quad.bottomLeft.x + dx).coerceIn(0f, 0.9f), (quad.bottomLeft.y + dy).coerceIn(0.1f, 1f)))
                                else -> quad
                            }
                        },
                        onDragEnd = { activeCorner = -1 }
                    )
                }
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(File(originalImagePath)).build(),
                contentDescription = "Original for Corner Crop",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val p0 = Offset(quad.topLeft.x * size.width, quad.topLeft.y * size.height)
                val p1 = Offset(quad.topRight.x * size.width, quad.topRight.y * size.height)
                val p2 = Offset(quad.bottomRight.x * size.width, quad.bottomRight.y * size.height)
                val p3 = Offset(quad.bottomLeft.x * size.width, quad.bottomLeft.y * size.height)
                val path = Path().apply {
                    moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
                }
                drawPath(path, color = ScannerLaserEmerald.copy(alpha = 0.2f))
                drawPath(path, color = ScannerLaserEmerald, style = Stroke(width = 5f))
                listOf(p0, p1, p2, p3).forEach {
                    drawCircle(Color.White, radius = 20f, center = it)
                    drawCircle(ScannerLaserEmerald, radius = 14f, center = it)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Button(onClick = { onApplyQuad(quad) }) {
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Apply Perspective Crop", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(86.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}

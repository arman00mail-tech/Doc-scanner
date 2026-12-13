package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.DocumentEntity
import com.example.data.model.ImageFormatOption
import com.example.localization.LocalAppStrings
import com.example.ui.viewmodel.ToolsViewModel
import java.io.File

enum class PdfToolMode(val id: String, val label: String) {
    MERGE("merge", "Merge PDFs"),
    SPLIT("split", "Split PDF"),
    EXTRACT("extract", "Extract Pages"),
    DELETE_PAGES("delete", "Delete Pages"),
    REARRANGE("rearrange", "Rearrange Pages"),
    ROTATE("rotate", "Rotate Pages"),
    WATERMARK("watermark", "Add Watermark"),
    PAGE_NUMBERS("numbers", "Page Numbers"),
    ADD_TEXT("addtext", "Add Text"),
    ADD_IMAGE("addimage", "Add Image"),
    COMPRESS("compress", "Compress PDF"),
    TO_IMAGES("toimages", "PDF to JPG/PNG"),
    IMAGES_TO_PDF("img2pdf", "Images to PDF"),
    UNLOCK("unlock", "Unlock PDF"),
    PRINT("print", "Print PDF")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PdfToolsScreen(
    initialTool: String = "merge",
    onBack: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    vm: ToolsViewModel = viewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val strings = LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }

    BackHandler { onBack() }

    val allDocs by vm.allDocuments.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()
    val resultMsg by vm.resultMessage.collectAsStateWithLifecycle()

    LaunchedEffect(resultMsg) {
        resultMsg?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearMessage()
        }
    }

    var activeMode by remember {
        mutableStateOf(PdfToolMode.entries.firstOrNull { it.id == initialTool } ?: PdfToolMode.MERGE)
    }

    val selectedMergeDocs = remember { mutableStateListOf<DocumentEntity>() }
    var selectedSingleDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var outputName by remember { mutableStateOf("DocuScan_Output_${System.currentTimeMillis() % 10000}") }
    var pageSpec by remember { mutableStateOf("1") }
    var watermarkText by remember { mutableStateOf("CONFIDENTIAL") }
    var overlayText by remember { mutableStateOf("Approved") }
    var rotateDeg by remember { mutableIntStateOf(90) }
    var compressQuality by remember { mutableIntStateOf(60) }
    var exportImgFormat by remember { mutableStateOf(ImageFormatOption.JPG) }
    var unlockPass by remember { mutableStateOf("") }
    var pickedOverlayImageUri by remember { mutableStateOf<Uri?>(null) }
    var pickedImagesForPdf by remember { mutableStateOf<List<Uri>>(emptyList()) }

    val overlayImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        pickedOverlayImageUri = it
    }
    val multiImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(25)) {
        pickedImagesForPdf = it
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.pdfToolsTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("pdf_tools_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PdfToolMode.entries.forEach { mode ->
                    FilterChip(
                        selected = activeMode == mode,
                        onClick = { activeMode = mode },
                        label = { Text(mode.label) }
                    )
                }
            }

            if (activeMode != PdfToolMode.IMAGES_TO_PDF && activeMode != PdfToolMode.SPLIT && activeMode != PdfToolMode.TO_IMAGES && activeMode != PdfToolMode.UNLOCK && activeMode != PdfToolMode.PRINT) {
                OutlinedTextField(
                    value = outputName,
                    onValueChange = { outputName = it },
                    label = { Text("Output PDF Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Tool-specific controls
            when (activeMode) {
                PdfToolMode.EXTRACT, PdfToolMode.DELETE_PAGES -> {
                    OutlinedTextField(
                        value = pageSpec,
                        onValueChange = { pageSpec = it },
                        label = { Text("Pages (e.g. 1,3-5)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                PdfToolMode.REARRANGE -> {
                    OutlinedTextField(
                        value = pageSpec,
                        onValueChange = { pageSpec = it },
                        label = { Text("New Page Order (e.g. 3,1,2)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                PdfToolMode.ROTATE -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(90, 180, 270).forEach { deg ->
                            FilterChip(
                                selected = rotateDeg == deg,
                                onClick = { rotateDeg = deg },
                                label = { Text("${deg}°") }
                            )
                        }
                    }
                }
                PdfToolMode.WATERMARK -> {
                    OutlinedTextField(
                        value = watermarkText,
                        onValueChange = { watermarkText = it },
                        label = { Text("Watermark Text") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                PdfToolMode.ADD_TEXT -> {
                    OutlinedTextField(
                        value = overlayText,
                        onValueChange = { overlayText = it },
                        label = { Text("Text to Overlay") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pageSpec,
                        onValueChange = { pageSpec = it },
                        label = { Text("Target Page Number (1..N)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                PdfToolMode.ADD_IMAGE -> {
                    OutlinedButton(
                        onClick = { overlayImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (pickedOverlayImageUri == null) "Pick Image / Signature" else "Image Selected")
                    }
                    OutlinedTextField(
                        value = pageSpec,
                        onValueChange = { pageSpec = it },
                        label = { Text("Target Page Number (1..N)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                PdfToolMode.COMPRESS -> {
                    Text("Compression Quality: $compressQuality%", style = MaterialTheme.typography.labelLarge)
                    Slider(value = compressQuality.toFloat(), onValueChange = { compressQuality = it.toInt() }, valueRange = 25f..90f)
                }
                PdfToolMode.TO_IMAGES -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(ImageFormatOption.JPG, ImageFormatOption.PNG).forEach { fmt ->
                            FilterChip(
                                selected = exportImgFormat == fmt,
                                onClick = { exportImgFormat = fmt },
                                label = { Text(fmt.ext.uppercase()) }
                            )
                        }
                    }
                }
                PdfToolMode.IMAGES_TO_PDF -> {
                    OutlinedTextField(
                        value = outputName,
                        onValueChange = { outputName = it },
                        label = { Text("Output PDF Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { multiImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (pickedImagesForPdf.isEmpty()) "Select Gallery Images" else "${pickedImagesForPdf.size} image(s) selected")
                    }
                }
                PdfToolMode.UNLOCK -> {
                    OutlinedTextField(
                        value = unlockPass,
                        onValueChange = { unlockPass = it },
                        label = { Text("PDF Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                else -> Unit
            }

            if (activeMode != PdfToolMode.IMAGES_TO_PDF) {
                Text(
                    text = if (activeMode == PdfToolMode.MERGE) "Select 2+ PDFs (${selectedMergeDocs.size} selected)" else "Select Target PDF Document",
                    style = MaterialTheme.typography.titleMedium
                )
                if (allDocs.isEmpty()) {
                    Text("No saved PDFs yet. Scan or import a document first.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    allDocs.forEach { doc ->
                        val isSelected = if (activeMode == PdfToolMode.MERGE) {
                            selectedMergeDocs.any { it.id == doc.id }
                        } else {
                            selectedSingleDoc?.id == doc.id
                        }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (activeMode == PdfToolMode.MERGE) {
                                        if (isSelected) selectedMergeDocs.removeAll { it.id == doc.id } else selectedMergeDocs.add(doc)
                                    } else {
                                        selectedSingleDoc = doc
                                    }
                                },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.width(10.dp))
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(doc.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text("${doc.pageCount} pages • ${doc.fileSize / 1024} KB", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    when (activeMode) {
                        PdfToolMode.MERGE -> vm.mergePdfs(selectedMergeDocs.toList(), outputName) { onOpenDocument(it) }
                        PdfToolMode.SPLIT -> selectedSingleDoc?.let { vm.splitPdf(it) { onBack() } }
                        PdfToolMode.EXTRACT -> selectedSingleDoc?.let { vm.extractPdfPages(it, pageSpec, outputName) { id -> onOpenDocument(id) } }
                        PdfToolMode.DELETE_PAGES -> selectedSingleDoc?.let { vm.deletePdfPages(it, pageSpec, outputName) { id -> onOpenDocument(id) } }
                        PdfToolMode.REARRANGE -> selectedSingleDoc?.let { vm.rearrangePdfPages(it, pageSpec, outputName) { id -> onOpenDocument(id) } }
                        PdfToolMode.ROTATE -> selectedSingleDoc?.let { vm.rotatePdf(it, rotateDeg, outputName) { id -> onOpenDocument(id) } }
                        PdfToolMode.WATERMARK -> selectedSingleDoc?.let { vm.addWatermarkToPdf(it, watermarkText, outputName) { id -> onOpenDocument(id) } }
                        PdfToolMode.PAGE_NUMBERS -> selectedSingleDoc?.let { vm.addPageNumbersToPdf(it, outputName) { id -> onOpenDocument(id) } }
                        PdfToolMode.ADD_TEXT -> selectedSingleDoc?.let { vm.addTextOverlayToPdf(it, overlayText, pageSpec.toIntOrNull() ?: 1, outputName) { id -> onOpenDocument(id) } }
                        PdfToolMode.ADD_IMAGE -> {
                            val imgUri = pickedOverlayImageUri
                            val target = selectedSingleDoc
                            if (target != null && imgUri != null) {
                                vm.addImageOverlayToPdf(target, imgUri, pageSpec.toIntOrNull() ?: 1, outputName) { id -> onOpenDocument(id) }
                            }
                        }
                        PdfToolMode.COMPRESS -> selectedSingleDoc?.let { vm.compressPdf(it, compressQuality, outputName) { id -> onOpenDocument(id) } }
                        PdfToolMode.TO_IMAGES -> selectedSingleDoc?.let { doc ->
                            vm.convertPdfToImages(doc, exportImgFormat) { files ->
                                vm.repo.buildShareIntent(files, exportImgFormat.mimeType)?.let { intent ->
                                    context.startActivity(Intent.createChooser(intent, "Share Converted Pages"))
                                }
                            }
                        }
                        PdfToolMode.IMAGES_TO_PDF -> vm.convertImagesToPdf(pickedImagesForPdf, outputName, 88) { id -> onOpenDocument(id) }
                        PdfToolMode.UNLOCK -> selectedSingleDoc?.let { vm.unlockPdf(it, unlockPass) { onOpenDocument(it.id) } }
                        PdfToolMode.PRINT -> selectedSingleDoc?.let { doc ->
                            if (activity != null) vm.pdfEngine.printPdf(activity, File(doc.filePath), doc.name)
                        }
                    }
                },
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("execute_pdf_tool_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Run ${activeMode.label}")
            }
        }
    }
}

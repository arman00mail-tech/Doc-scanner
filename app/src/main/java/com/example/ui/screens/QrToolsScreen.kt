package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.localization.LocalAppStrings
import com.example.ui.theme.ScannerLaserEmerald
import com.example.ui.viewmodel.ToolsViewModel
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrToolsScreen(
    startTab: Int = 0,
    onBack: () -> Unit,
    vm: ToolsViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val strings = LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    BackHandler { onBack() }

    var activeTab by remember { mutableIntStateOf(startTab.coerceIn(0, 1)) }
    val scannedResult by vm.scannedBarcode.collectAsStateWithLifecycle()
    val qrBitmap by vm.lastGeneratedQr.collectAsStateWithLifecycle()
    val qrFile by vm.lastGeneratedQrFile.collectAsStateWithLifecycle()
    val history by vm.qrHistory.collectAsStateWithLifecycle()
    val resultMsg by vm.resultMessage.collectAsStateWithLifecycle()

    var pendingOpenUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(resultMsg) {
        resultMsg?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearMessage()
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { vm.scanQrFromGalleryUri(it) }
    }

    val saveQrSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { destUri ->
        val file = qrFile
        if (destUri != null && file != null) {
            scope.launch {
                val ok = vm.repo.copyFileToSafUri(file, destUri)
                snackbarHostState.showSnackbar(if (ok) "QR code saved!" else "Failed to save QR")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.qrToolsTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("qr_back_button")) {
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
        ) {
            TabRow(selectedTabIndex = activeTab) {
                Tab(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    text = { Text(strings.qrScanner) },
                    icon = { Icon(Icons.Default.QrCodeScanner, contentDescription = null) },
                    modifier = Modifier.testTag("qr_scanner_tab")
                )
                Tab(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    text = { Text(strings.qrGenerator) },
                    icon = { Icon(Icons.Default.QrCode2, contentDescription = null) },
                    modifier = Modifier.testTag("qr_generator_tab")
                )
            }

            if (activeTab == 0) {
                var hasPerm by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                    )
                }
                val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    hasPerm = it
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    // Camera view box
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(270.dp)
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!hasPerm) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                                Text(strings.cameraPermissionNeeded, color = Color.White)
                                Spacer(Modifier.height(10.dp))
                                Button(onClick = { permLauncher.launch(Manifest.permission.CAMERA) }) {
                                    Text(strings.grantPermission)
                                }
                            }
                        } else {
                            val previewView = remember { PreviewView(context) }
                            val executor = remember { Executors.newSingleThreadExecutor() }
                            val scanner = remember { BarcodeScanning.getClient() }
                            DisposableEffect(Unit) { onDispose { executor.shutdown() } }

                            LaunchedEffect(Unit) {
                                val future = ProcessCameraProvider.getInstance(context)
                                future.addListener({
                                    val provider = future.get()
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                    analysis.setAnalyzer(executor) { proxy ->
                                        @Suppress("UnsafeOptInUsageError")
                                        val mediaImage = proxy.image
                                        if (mediaImage != null) {
                                            val input = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
                                            scanner.process(input)
                                                .addOnSuccessListener { codes ->
                                                    val first = codes.firstOrNull { !it.rawValue.isNullOrBlank() }
                                                    if (first != null) {
                                                        val raw = first.rawValue!!
                                                        vm.onBarcodeDetected(
                                                            com.example.engine.ScannedBarcodeResult(
                                                                rawValue = raw,
                                                                formatLabel = if (first.format == Barcode.FORMAT_QR_CODE) "QR Code" else "Barcode",
                                                                isUrl = first.valueType == Barcode.TYPE_URL ||
                                                                    raw.startsWith("http://", true) ||
                                                                    raw.startsWith("https://", true)
                                                            )
                                                        )
                                                    }
                                                }
                                                .addOnCompleteListener { proxy.close() }
                                        } else {
                                            proxy.close()
                                        }
                                    }
                                    runCatching {
                                        provider.unbindAll()
                                        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                                    }
                                }, ContextCompat.getMainExecutor(context))
                            }

                            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                            Box(
                                modifier = Modifier
                                    .size(180.dp)
                                    .border(2.5.dp, ScannerLaserEmerald, RoundedCornerShape(16.dp))
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("qr_gallery_button")
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan from Gallery")
                        }
                    }

                    scannedResult?.let { res ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(res.formatLabel, style = MaterialTheme.typography.labelMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(res.rawValue, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            copyToClipboard(context, res.rawValue)
                                            Toast.makeText(context, "Copied!", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.testTag("qr_copy_result_button")
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copy")
                                    }
                                    if (res.isUrl) {
                                        OutlinedButton(onClick = { pendingOpenUrl = res.rawValue }) {
                                            Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Open URL")
                                        }
                                    }
                                    TextButton(onClick = { vm.clearScannedBarcode() }) {
                                        Text("Clear")
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "Scan History",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )

                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(history, key = { it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { copyToClipboard(context, item.content) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (item.isGenerated) Icons.Default.QrCode2 else Icons.Default.QrCodeScanner,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.content, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                    Text(item.formatLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { copyToClipboard(context, item.content) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy")
                                }
                            }
                        }
                    }
                }
            } else {
                // QR Generator Tab
                var contentText by remember { mutableStateOf("") }
                var fgColor by remember { mutableStateOf(Color(0xFF0F172A)) }
                var bgColor by remember { mutableStateOf(Color.White) }
                val fgChoices = listOf(Color(0xFF0F172A), Color(0xFF0F3D5E), Color(0xFF0D9488), Color(0xFF7C3AED), Color(0xFFDC2626))
                val bgChoices = listOf(Color.White, Color(0xFFF1F5F9), Color(0xFFFEF3C7), Color(0xFFE0F2FE))

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        value = contentText,
                        onValueChange = { contentText = it },
                        label = { Text("Text, URL, Wi-Fi, or Contact") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("qr_input_field"),
                        minLines = 2
                    )

                    Text("Foreground Color", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        fgChoices.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(if (fgColor == c) 3.dp else 1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                    .clickable { fgColor = c }
                            )
                        }
                    }

                    Text("Background Color", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        bgChoices.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(if (bgColor == c) 3.dp else 1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable { bgColor = c }
                            )
                        }
                    }

                    Button(
                        onClick = { vm.generateCustomQr(contentText, fgColor.toArgb(), bgColor.toArgb()) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("generate_qr_button")
                    ) {
                        Icon(Icons.Default.QrCode2, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Generate QR Code")
                    }

                    qrBitmap?.let { bmp ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Generated QR Code",
                                    modifier = Modifier
                                        .size(220.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = {
                                        saveQrSafLauncher.launch("DocuScan_QR_${System.currentTimeMillis()}.png")
                                    }) {
                                        Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Save Image")
                                    }
                                    OutlinedButton(onClick = {
                                        qrFile?.let { file ->
                                            vm.repo.buildShareIntent(listOf(file), "image/png")?.let { intent ->
                                                context.startActivity(Intent.createChooser(intent, "Share QR Code"))
                                            }
                                        }
                                    }) {
                                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Share")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingOpenUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { pendingOpenUrl = null },
            title = { Text("Open External Link?") },
            text = { Text("Do you want to open this link in your browser?\n\n$url") },
            confirmButton = {
                Button(onClick = {
                    pendingOpenUrl = null
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }) {
                    Text("Open")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingOpenUrl = null }) { Text("Cancel") }
            }
        )
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("DocuScan", text))
}

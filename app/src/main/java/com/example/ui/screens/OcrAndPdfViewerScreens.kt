package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.OcrLanguageMode
import com.example.localization.LocalAppStrings
import com.example.ui.viewmodel.EditorViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrViewerScreen(
    documentId: Long,
    onBack: () -> Unit,
    vm: EditorViewModel = viewModel()
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    BackHandler { onBack() }

    LaunchedEffect(documentId) {
        vm.loadDocument(documentId)
    }

    val document by vm.document.collectAsStateWithLifecycle()
    val ocrText by vm.ocrText.collectAsStateWithLifecycle()
    val ocrLang by vm.ocrLanguage.collectAsStateWithLifecycle()
    val isProcessing by vm.isProcessing.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var selectedLang by remember { mutableStateOf(ocrLang) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearMessage()
        }
    }

    val exportTxtSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = vm.repo.writeTextToSafUri(ocrText, uri)
                snackbarHostState.showSnackbar(if (ok) "Exported .txt file!" else "Export failed")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${strings.ocrText} — ${document?.name ?: ""}", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("ocr_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("OCR Text", ocrText))
                        Toast.makeText(context, "Copied extracted text", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy Text")
                    }
                    IconButton(onClick = {
                        val name = (document?.name ?: "ocr_text") + ".txt"
                        exportTxtSafLauncher.launch(name)
                    }) {
                        Icon(Icons.Default.Download, contentDescription = "Export TXT")
                    }
                    IconButton(onClick = {
                        val intent = vm.repo.buildShareTextIntent(ocrText, document?.name ?: "Extracted Text")
                        context.startActivity(Intent.createChooser(intent, "Share Text"))
                    }) {
                        Icon(Icons.Default.Share, contentDescription = "Share Text")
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OcrLanguageMode.entries.forEach { mode ->
                    FilterChip(
                        selected = selectedLang == mode,
                        onClick = { selectedLang = mode },
                        label = { Text(mode.label, maxLines = 1) }
                    )
                }
            }

            Button(
                onClick = { vm.runOcrOnCurrentDocument(selectedLang) },
                enabled = !isProcessing,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("run_ocr_button")
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Recognizing text offline...")
                } else {
                    Icon(Icons.Default.Translate, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Extract Text (${selectedLang.label})")
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                label = { Text("Search within recognized text") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (searchQuery.isNotBlank() && ocrText.isNotBlank()) {
                val matchCount = Regex(Regex.escape(searchQuery), RegexOption.IGNORE_CASE).findAll(ocrText).count()
                Text(
                    text = "$matchCount match(es) found",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            OutlinedTextField(
                value = ocrText,
                onValueChange = { vm.updateEditedOcrText(it) },
                label = { Text("Recognized & Editable Text") },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("ocr_text_editor"),
                placeholder = { Text("Tap 'Extract Text' above to recognize printed English or Bangla text offline...") }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    documentId: Long,
    onBack: () -> Unit,
    onOpenEditor: (Long) -> Unit,
    onOpenOcr: (Long) -> Unit,
    vm: EditorViewModel = viewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val strings = LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    BackHandler { onBack() }

    LaunchedEffect(documentId) {
        vm.loadDocument(documentId)
    }

    val document by vm.document.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()
    val isProcessing by vm.isProcessing.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearMessage()
        }
    }

    val savePdfSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val doc = document
        if (uri != null && doc != null) {
            scope.launch {
                val ok = vm.repo.copyFileToSafUri(File(doc.filePath), uri)
                snackbarHostState.showSnackbar(if (ok) "Saved PDF to device storage!" else "Failed to save PDF")
            }
        }
    }

    var unlockPassword by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(document?.name ?: "PDF Viewer", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("pdf_viewer_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (pages.isNotEmpty()) {
                        IconButton(onClick = { onOpenEditor(documentId) }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Pages")
                        }
                    }
                    IconButton(onClick = { onOpenOcr(documentId) }) {
                        Icon(Icons.Default.DocumentScanner, contentDescription = strings.ocrText)
                    }
                    IconButton(onClick = {
                        val doc = document ?: return@IconButton
                        if (activity != null && !doc.isPasswordProtected) {
                            vm.pdfEngine.printPdf(activity, File(doc.filePath), doc.name)
                        }
                    }) {
                        Icon(Icons.Default.Print, contentDescription = strings.printPdf)
                    }
                    IconButton(onClick = {
                        val doc = document ?: return@IconButton
                        savePdfSafLauncher.launch("${doc.name}.pdf")
                    }) {
                        Icon(Icons.Default.Download, contentDescription = "Save to Storage")
                    }
                    IconButton(onClick = {
                        val doc = document ?: return@IconButton
                        vm.repo.buildShareIntent(listOf(File(doc.filePath)), "application/pdf")?.let {
                            context.startActivity(Intent.createChooser(it, "Share PDF"))
                        }
                    }) {
                        Icon(Icons.Default.Share, contentDescription = strings.share)
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        val doc = document
        if (doc == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (doc.isPasswordProtected) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
                Text("Password Protected PDF", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Enter the PDF password to unlock and view pages.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = unlockPassword,
                    onValueChange = { unlockPassword = it },
                    label = { Text("PDF Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { vm.unlockPdfDocument(unlockPassword) {} },
                    enabled = !isProcessing && unlockPassword.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Unlock PDF")
                }
            }
        } else {
            val totalPages = doc.pageCount.coerceAtLeast(1)
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(totalPages) { pageIdx ->
                    var pageBitmap by remember(doc.filePath, pageIdx) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(doc.filePath, pageIdx) {
                        pageBitmap = vm.renderPdfPreviewPage(pageIdx)
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val bmp = pageBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "PDF Page ${pageIdx + 1}",
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(340.dp)
                                        .background(Color.LightGray.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Page ${pageIdx + 1} of $totalPages",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

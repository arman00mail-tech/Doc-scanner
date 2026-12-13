package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.UserSettings
import com.example.data.model.ImageFormatOption
import com.example.localization.LocalAppStrings
import com.example.ui.viewmodel.ToolsViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageToolsScreen(
    onBack: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    vm: ToolsViewModel = viewModel()
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    BackHandler { onBack() }

    val isBusy by vm.isBusy.collectAsStateWithLifecycle()
    val resultMsg by vm.resultMessage.collectAsStateWithLifecycle()

    LaunchedEffect(resultMsg) {
        resultMsg?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearMessage()
        }
    }

    var pickedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var format by remember { mutableStateOf(ImageFormatOption.JPG) }
    var quality by remember { mutableIntStateOf(88) }
    var rotateDeg by remember { mutableIntStateOf(0) }
    var targetWidthText by remember { mutableStateOf("") }
    var enhance by remember { mutableStateOf(false) }
    var watermarkText by remember { mutableStateOf("") }
    var processedFiles by remember { mutableStateOf<List<File>>(emptyList()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(25)) {
        pickedUris = it
    }
    val saveFirstSaf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mimeType)) { destUri ->
        val first = processedFiles.firstOrNull()
        if (destUri != null && first != null) {
            scope.launch {
                val ok = vm.repo.copyFileToSafUri(first, destUri)
                snackbarHostState.showSnackbar(if (ok) "Saved image!" else "Save failed")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.imageToolsTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("image_tools_back_button")) {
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
            Button(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pick_images_tool_button")
            ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (pickedUris.isEmpty()) "Select 1 or More Images" else "${pickedUris.size} Image(s) Selected")
            }

            Text("Output Format (Batch Conversion)", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ImageFormatOption.entries.forEach { fmt ->
                    FilterChip(
                        selected = format == fmt,
                        onClick = { format = fmt },
                        label = { Text(fmt.ext.uppercase()) }
                    )
                }
            }

            Text("Compression Quality: $quality%", style = MaterialTheme.typography.labelLarge)
            Slider(value = quality.toFloat(), onValueChange = { quality = it.toInt() }, valueRange = 20f..100f)

            Text("Rotate", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 90, 180, 270).forEach { deg ->
                    FilterChip(
                        selected = rotateDeg == deg,
                        onClick = { rotateDeg = deg },
                        label = { Text("${deg}°") }
                    )
                }
            }

            OutlinedTextField(
                value = targetWidthText,
                onValueChange = { targetWidthText = it.filter { ch -> ch.isDigit() } },
                label = { Text("Resize Width px (Optional, e.g. 1200)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = watermarkText,
                onValueChange = { watermarkText = it },
                label = { Text("Watermark Text (Optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Apply Document Enhancement")
                Switch(checked = enhance, onCheckedChange = { enhance = it })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        vm.processBatchImages(
                            uris = pickedUris,
                            format = format,
                            quality = quality,
                            rotateDeg = rotateDeg,
                            targetWidthPx = targetWidthText.toIntOrNull(),
                            enhance = enhance,
                            watermark = watermarkText
                        ) { files -> processedFiles = files }
                    },
                    enabled = pickedUris.isNotEmpty() && !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isBusy) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("Convert Batch")
                }
                OutlinedButton(
                    onClick = {
                        vm.convertImagesToPdf(pickedUris, "Images_${System.currentTimeMillis() % 10000}", quality) { id ->
                            onOpenDocument(id)
                        }
                    },
                    enabled = pickedUris.isNotEmpty() && !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("To PDF")
                }
            }

            if (processedFiles.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${processedFiles.size} converted file(s) ready", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                vm.repo.buildShareIntent(processedFiles, format.mimeType)?.let { intent ->
                                    context.startActivity(Intent.createChooser(intent, "Share Converted Images"))
                                }
                            }) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Share All")
                            }
                            OutlinedButton(onClick = {
                                saveFirstSaf.launch("DocuScan_Converted.${format.ext}")
                            }) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save to Storage")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudBackupScreen(
    settings: UserSettings,
    onBack: () -> Unit,
    vm: ToolsViewModel = viewModel()
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    BackHandler { onBack() }

    val isBusy by vm.isBusy.collectAsStateWithLifecycle()
    val resultMsg by vm.resultMessage.collectAsStateWithLifecycle()

    LaunchedEffect(resultMsg) {
        resultMsg?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearMessage()
        }
    }

    var gDriveToken by remember(settings.googleDriveToken) { mutableStateOf(settings.googleDriveToken) }
    var dropboxToken by remember(settings.dropboxToken) { mutableStateOf(settings.dropboxToken) }
    var lastZipFile by remember { mutableStateOf<File?>(null) }

    val exportZipSaf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val file = lastZipFile
        if (uri != null && file != null) {
            scope.launch {
                val ok = vm.repo.copyFileToSafUri(file, uri)
                snackbarHostState.showSnackbar(if (ok) "Backup archive exported!" else "Export failed")
            }
        }
    }

    val importZipSaf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.restoreBackupFromZipUri(it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.cloudBackupTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("cloud_back_button")) {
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Privacy-First Offline Backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Private Secure Vault files are excluded automatically. Documents are never uploaded unless you explicitly start a backup.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // Local SAF ZIP Export / Restore (Works with Device, Google Drive app SAF, etc.)
            Card {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Portable Backup Archive (.zip)", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                vm.createBackupZip { zip ->
                                    lastZipFile = zip
                                    exportZipSaf.launch(zip.name)
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export Backup")
                        }
                        OutlinedButton(
                            onClick = { importZipSaf.launch(arrayOf("application/zip", "*/*")) },
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restore Backup")
                        }
                    }
                }
            }

            // Google Drive Integration
            Card {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Google Drive Sync", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = gDriveToken,
                        onValueChange = { gDriveToken = it },
                        label = { Text("Google Drive OAuth Access Token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { vm.uploadBackupToGoogleDrive(gDriveToken) },
                        enabled = !isBusy && gDriveToken.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Backup to Google Drive")
                    }
                }
            }

            // Dropbox Integration
            Card {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Dropbox Sync", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = dropboxToken,
                        onValueChange = { dropboxToken = it },
                        label = { Text("Dropbox OAuth Access Token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { vm.uploadBackupToDropbox(dropboxToken) },
                        enabled = !isBusy && dropboxToken.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Backup to Dropbox")
                    }
                }
            }
        }
    }
}

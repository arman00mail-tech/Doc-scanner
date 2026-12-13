package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.DocuScanApp
import com.example.data.local.UserSettings
import com.example.data.model.PageOrientation
import com.example.data.model.PdfExportConfig
import com.example.data.model.PdfPageSize
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PdfExportDialog(
    initialName: String,
    userSettings: UserSettings,
    pageImagePaths: List<String>,
    onDismiss: () -> Unit,
    onExport: (PdfExportConfig) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as DocuScanApp
    val scope = rememberCoroutineScope()

    var fileName by remember { mutableStateOf(initialName) }
    var pageSize by remember { mutableStateOf(userSettings.defaultPageSize) }
    var customW by remember { mutableStateOf("210") }
    var customH by remember { mutableStateOf("297") }
    var orientation by remember { mutableStateOf(userSettings.defaultOrientation) }
    var marginDp by remember { mutableFloatStateOf(20f) }
    var quality by remember { mutableIntStateOf(userSettings.defaultPdfQuality) }
    var compress by remember { mutableStateOf(true) }
    var password by remember { mutableStateOf("") }
    var title by remember { mutableStateOf(initialName) }
    var author by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    fun currentConfig() = PdfExportConfig(
        fileName = fileName.trim().ifBlank { initialName },
        pageSize = pageSize,
        customWidthMm = customW.toFloatOrNull() ?: 210f,
        customHeightMm = customH.toFloatOrNull() ?: 297f,
        orientation = orientation,
        marginDp = marginDp,
        qualityPercent = quality,
        compress = compress,
        password = password,
        title = title,
        author = author,
        subject = subject
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create & Export PDF") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("PDF Filename") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Page Size", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PdfPageSize.entries.forEach { sz ->
                        FilterChip(
                            selected = pageSize == sz,
                            onClick = { pageSize = sz },
                            label = { Text(sz.label) }
                        )
                    }
                }

                if (pageSize == PdfPageSize.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customW,
                            onValueChange = { customW = it },
                            label = { Text("Width (mm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = customH,
                            onValueChange = { customH = it },
                            label = { Text("Height (mm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text("Orientation", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageOrientation.entries.forEach { ori ->
                        FilterChip(
                            selected = orientation == ori,
                            onClick = { orientation = ori },
                            label = { Text(ori.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }

                Text("Margins: ${marginDp.toInt()} pt", style = MaterialTheme.typography.labelLarge)
                Slider(value = marginDp, onValueChange = { marginDp = it }, valueRange = 0f..72f)

                Text("Quality & Compression: $quality%", style = MaterialTheme.typography.labelLarge)
                Slider(value = quality.toFloat(), onValueChange = { quality = it.toInt() }, valueRange = 30f..100f)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Compress PDF Size")
                    Switch(checked = compress, onCheckedChange = { compress = it })
                }

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password Protection (Optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("PDF Metadata", style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = author, onValueChange = { author = it }, label = { Text("Author") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                if (pageImagePaths.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val tempPdf = File(context.cacheDir, "preview_${System.currentTimeMillis()}.pdf")
                                val cfg = currentConfig().copy(password = "")
                                app.container.pdfEngine.createPdfFromImagePaths(listOf(pageImagePaths.first()), tempPdf, cfg)
                                previewBitmap = app.container.pdfEngine.renderSinglePagePreview(tempPdf, 0, 520)
                                tempPdf.delete()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Preview Page Layout")
                    }
                }

                previewBitmap?.let { bmp ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.LightGray.copy(alpha = 0.25f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF Layout Preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onExport(currentConfig()) }) {
                Text("Save PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

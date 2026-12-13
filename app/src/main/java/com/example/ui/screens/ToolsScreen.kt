package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.LocalAppStrings

private data class ToolEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tint: Color,
    val onClick: () -> Unit
)

@Composable
fun ToolsScreen(
    onOpenPdfTool: (String) -> Unit,
    onOpenImageTools: () -> Unit,
    onOpenQrTools: (Int) -> Unit,
    onOpenCloudBackup: () -> Unit
) {
    val strings = LocalAppStrings.current

    val pdfTools = listOf(
        ToolEntry(strings.mergePdfs, "Combine multiple PDFs into one", Icons.Default.Merge, Color(0xFF0D9488)) { onOpenPdfTool("merge") },
        ToolEntry(strings.splitPdf, "Split every page into separate files", Icons.AutoMirrored.Filled.CallSplit, Color(0xFF0F3D5E)) { onOpenPdfTool("split") },
        ToolEntry(strings.extractPages, "Extract chosen page ranges", Icons.Default.ContentCut, Color(0xFF6366F1)) { onOpenPdfTool("extract") },
        ToolEntry(strings.editPdfPages, "Reorder, delete, or rotate pages", Icons.Default.Reorder, Color(0xFFD97706)) { onOpenPdfTool("rearrange") },
        ToolEntry(strings.rotate, "Rotate PDF pages 90° / 180°", Icons.AutoMirrored.Filled.RotateRight, Color(0xFF0284C7)) { onOpenPdfTool("rotate") },
        ToolEntry(strings.compressPdf, "Shrink PDF file size offline", Icons.Default.Compress, Color(0xFF059669)) { onOpenPdfTool("compress") },
        ToolEntry(strings.watermarkPdf, "Stamp diagonal text watermark", Icons.Default.WaterDrop, Color(0xFFE11D48)) { onOpenPdfTool("watermark") },
        ToolEntry(strings.pageNumbersPdf, "Number pages automatically", Icons.Default.FormatListNumbered, Color(0xFF7C3AED)) { onOpenPdfTool("numbers") },
        ToolEntry("Add Text / Image to PDF", "Insert text notes or images", Icons.Default.TextFields, Color(0xFF0F766E)) { onOpenPdfTool("addtext") },
        ToolEntry("Insert Image to PDF", "Add stamp, photo or signature", Icons.Default.AddPhotoAlternate, Color(0xFF2563EB)) { onOpenPdfTool("addimage") },
        ToolEntry(strings.pdfToImages, "Convert PDF pages to JPG / PNG", Icons.Default.PhotoLibrary, Color(0xFFEA580C)) { onOpenPdfTool("toimages") },
        ToolEntry(strings.imagesToPdf, "Bundle gallery images to PDF", Icons.Default.Image, Color(0xFF16A34A)) { onOpenPdfTool("img2pdf") },
        ToolEntry(strings.unlockPdf, "Decrypt password-protected PDF", Icons.Default.LockOpen, Color(0xFFDC2626)) { onOpenPdfTool("unlock") },
        ToolEntry(strings.printPdf, "Send PDF to Android Print Service", Icons.Default.Print, Color(0xFF475569)) { onOpenPdfTool("print") }
    )

    val otherTools = listOf(
        ToolEntry(strings.imageToolsTitle, "Crop, rotate, resize, compress, JPG/PNG/WEBP batch convert & watermark", Icons.Default.Image, Color(0xFFD97706), onOpenImageTools),
        ToolEntry(strings.qrScanner, "Camera & gallery QR/barcode scanner", Icons.Default.QrCodeScanner, Color(0xFF0D9488)) { onOpenQrTools(0) },
        ToolEntry(strings.qrGenerator, "Create custom-colored QR codes", Icons.Default.QrCode2, Color(0xFF6366F1)) { onOpenQrTools(1) },
        ToolEntry(strings.cloudBackupTitle, "Optional Google Drive, Dropbox & ZIP restore", Icons.Default.Backup, Color(0xFF0284C7), onOpenCloudBackup)
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.navTools, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }

        item {
            Text(strings.pdfToolsTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }

        items(pdfTools.size) { idx ->
            ToolRowCard(pdfTools[idx])
        }

        item {
            Spacer(Modifier.height(6.dp))
            Text("Image, QR & Backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }

        items(otherTools.size) { idx ->
            ToolRowCard(otherTools[idx])
        }
    }
}

@Composable
private fun ToolRowCard(entry: ToolEntry) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = entry.onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(entry.tint.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(entry.icon, contentDescription = null, tint = entry.tint)
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

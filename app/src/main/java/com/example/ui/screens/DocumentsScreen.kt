package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.DocumentEntity
import com.example.data.model.FolderEntity
import com.example.data.model.SortOption
import com.example.data.model.ViewMode
import com.example.localization.LocalAppStrings
import com.example.ui.theme.FolderPaletteColors
import com.example.ui.viewmodel.MainViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DocumentsScreen(
    vm: MainViewModel,
    onOpenDocument: (DocumentEntity) -> Unit,
    onOpenSecureVault: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current

    val currentFolderId by vm.currentFolderId.collectAsStateWithLifecycle()
    val allFolders by vm.allFolders.collectAsStateWithLifecycle()
    val subFolders by vm.currentSubFolders.collectAsStateWithLifecycle()
    val documents by vm.visibleDocuments.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val sortOption by vm.sortOption.collectAsStateWithLifecycle()
    val viewMode by vm.viewMode.collectAsStateWithLifecycle()
    val favOnly by vm.filterFavoritesOnly.collectAsStateWithLifecycle()
    val selectedIds by vm.selectedDocIds.collectAsStateWithLifecycle()

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf<FolderEntity?>(null) }
    var renamingDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var detailsDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var pendingSafExportDoc by remember { mutableStateOf<DocumentEntity?>(null) }

    val safExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val doc = pendingSafExportDoc
        if (uri != null && doc != null) {
            vm.exportDocumentToSaf(doc, uri)
        }
        pendingSafExportDoc = null
    }

    val currentFolder = allFolders.firstOrNull { it.id == currentFolderId }

    Column(modifier = Modifier.fillMaxSize()) {
        // Multi-Select Contextual Toolbar or Search Header
        if (selectedIds.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { vm.clearSelection() }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear Selection")
                        }
                        Text("${selectedIds.size} selected", fontWeight = FontWeight.Bold)
                    }
                    Row {
                        IconButton(onClick = { vm.selectAllVisible() }) {
                            Icon(Icons.Default.SelectAll, contentDescription = strings.selectAll)
                        }
                        IconButton(onClick = { showMoveDialog = true }) {
                            Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = strings.move)
                        }
                        IconButton(onClick = {
                            vm.buildBatchShareIntent()?.let {
                                context.startActivity(Intent.createChooser(it, "Share Documents"))
                            }
                        }) {
                            Icon(Icons.Default.Share, contentDescription = strings.share)
                        }
                        IconButton(onClick = { vm.deleteSelectedDocuments() }) {
                            Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (currentFolderId != null) {
                        IconButton(onClick = { vm.navigateUpFolder() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up Folder")
                        }
                    }
                    Text(
                        text = currentFolder?.name ?: strings.allDocuments,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row {
                    IconButton(onClick = onOpenSecureVault, modifier = Modifier.testTag("docs_vault_button")) {
                        Icon(Icons.Default.Lock, contentDescription = strings.secureVault)
                    }
                    IconButton(onClick = { showNewFolderDialog = true }, modifier = Modifier.testTag("docs_new_folder_button")) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = strings.newFolder)
                    }
                    IconButton(onClick = { vm.toggleViewMode() }) {
                        Icon(
                            if (viewMode == ViewMode.GRID) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                            contentDescription = "Toggle Grid/List"
                        )
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort")
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            SortOption.entries.forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text(opt.name.replace('_', ' ')) },
                                    onClick = {
                                        vm.updateSortOption(opt)
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Search & Favorites Filter
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { vm.updateSearchQuery(it) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { vm.updateSearchQuery("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear")
                    }
                }
            },
            placeholder = { Text(strings.searchPlaceholder) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("docs_search_field")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = favOnly,
                onClick = { vm.toggleFavoritesFilter() },
                label = { Text(strings.favorites) },
                leadingIcon = { Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            if (documents.isNotEmpty()) {
                FilterChip(
                    selected = selectedIds.size == documents.size && documents.isNotEmpty(),
                    onClick = {
                        if (selectedIds.size == documents.size) vm.clearSelection() else vm.selectAllVisible()
                    },
                    label = { Text(strings.selectAll) }
                )
            }
        }

        // Subfolders + Documents
        if (subFolders.isEmpty() && documents.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(strings.noDocumentsYet, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (viewMode == ViewMode.GRID) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(subFolders, key = { "folder_${it.id}" }) { folder ->
                    FolderItemCard(
                        folder = folder,
                        onOpen = { vm.openFolder(folder.id) },
                        onRename = { renamingFolder = folder },
                        onDelete = { vm.deleteFolder(folder.id) }
                    )
                }
                items(documents, key = { "doc_${it.id}" }) { doc ->
                    DocumentGridCard(
                        doc = doc,
                        isSelected = doc.id in selectedIds,
                        sizeFormatted = vm.formatBytes(doc.fileSize),
                        onClick = {
                            if (selectedIds.isNotEmpty()) vm.toggleSelectDoc(doc.id) else onOpenDocument(doc)
                        },
                        onLongClick = { vm.toggleSelectDoc(doc.id) },
                        onRename = { renamingDoc = doc },
                        onCopy = { vm.copyDocument(doc) },
                        onDelete = { vm.deleteDocument(doc) },
                        onToggleFav = { vm.toggleFavorite(doc) },
                        onTogglePin = { vm.togglePinned(doc) },
                        onMoveToVault = { vm.toggleSecureVault(doc) },
                        onShare = {
                            vm.buildShareIntentForDoc(doc)?.let {
                                context.startActivity(Intent.createChooser(it, "Share ${doc.name}"))
                            }
                        },
                        onExportSaf = {
                            pendingSafExportDoc = doc
                            safExportLauncher.launch("${doc.name}.pdf")
                        },
                        onDetails = { detailsDoc = doc }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(subFolders, key = { "folder_${it.id}" }) { folder ->
                    FolderItemCard(
                        folder = folder,
                        onOpen = { vm.openFolder(folder.id) },
                        onRename = { renamingFolder = folder },
                        onDelete = { vm.deleteFolder(folder.id) }
                    )
                }
                items(documents, key = { "doc_${it.id}" }) { doc ->
                    DocumentListRow(
                        doc = doc,
                        isSelected = doc.id in selectedIds,
                        sizeFormatted = vm.formatBytes(doc.fileSize),
                        onClick = {
                            if (selectedIds.isNotEmpty()) vm.toggleSelectDoc(doc.id) else onOpenDocument(doc)
                        },
                        onLongClick = { vm.toggleSelectDoc(doc.id) },
                        onDetails = { detailsDoc = doc },
                        onDelete = { vm.deleteDocument(doc) }
                    )
                }
            }
        }
    }

    // Dialogs
    if (showNewFolderDialog) {
        TextInputDialog(
            title = strings.newFolder,
            initial = "",
            label = "Folder Name",
            onDismiss = { showNewFolderDialog = false },
            onConfirm = { name ->
                vm.createFolder(name, (allFolders.size) % FolderPaletteColors.size)
                showNewFolderDialog = false
            }
        )
    }

    renamingFolder?.let { folder ->
        TextInputDialog(
            title = strings.rename,
            initial = folder.name,
            label = "Folder Name",
            onDismiss = { renamingFolder = null },
            onConfirm = { name ->
                vm.renameFolder(folder, name)
                renamingFolder = null
            }
        )
    }

    renamingDoc?.let { doc ->
        TextInputDialog(
            title = strings.rename,
            initial = doc.name,
            label = "Document Name",
            onDismiss = { renamingDoc = null },
            onConfirm = { name ->
                vm.renameDocument(doc, name)
                renamingDoc = null
            }
        )
    }

    detailsDoc?.let { doc ->
        val created = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.US).format(Date(doc.createdAt))
        AlertDialog(
            onDismissRequest = { detailsDoc = null },
            title = { Text(strings.details) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name: ${doc.name}", fontWeight = FontWeight.SemiBold)
                    Text("Pages: ${doc.pageCount}")
                    Text("File Size: ${vm.formatBytes(doc.fileSize)}")
                    Text("Created: $created")
                    Text("Password Protected: ${if (doc.isPasswordProtected) "Yes" else "No"}")
                    Text("OCR Text Length: ${doc.extractedText.length} chars")
                }
            },
            confirmButton = {
                TextButton(onClick = { detailsDoc = null }) { Text("Close") }
            }
        )
    }

    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            title = { Text("Move to Folder") },
            text = {
                LazyColumn(modifier = Modifier.height(220.dp)) {
                    item {
                        TextButton(onClick = {
                            vm.moveSelectedDocuments(null)
                            showMoveDialog = false
                        }) { Text("Root (All Documents)") }
                    }
                    items(allFolders) { folder ->
                        TextButton(onClick = {
                            vm.moveSelectedDocuments(folder.id)
                            showMoveDialog = false
                        }) { Text(folder.name) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoveDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FolderItemCard(
    folder: FolderEntity,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val color = FolderPaletteColors[folder.colorIndex.mod(FolderPaletteColors.size)]
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Folder, contentDescription = null, tint = color, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(10.dp))
            Text(folder.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Folder Menu")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentGridCard(
    doc: DocumentEntity,
    isSelected: Boolean,
    sizeFormatted: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onToggleFav: () -> Unit,
    onTogglePin: () -> Unit,
    onMoveToVault: () -> Unit,
    onShare: () -> Unit,
    onExportSaf: () -> Unit,
    onDetails: () -> Unit
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(
                width = if (isSelected) 2.5.dp else 0.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(18.dp)
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (!doc.thumbnailPath.isNullOrBlank() && File(doc.thumbnailPath).exists()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(File(doc.thumbnailPath)).build(),
                        contentDescription = doc.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                }
                if (isSelected) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                    )
                }
                if (doc.isPinned) {
                    Icon(
                        Icons.Default.PushPin,
                        contentDescription = "Pinned",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(18.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(doc.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${doc.pageCount}p • $sizeFormatted", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onToggleFav, modifier = Modifier.size(32.dp)) {
                    Icon(
                        if (doc.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (doc.isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More", modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; onRename() })
                        DropdownMenuItem(text = { Text(if (doc.isPinned) "Unpin" else "Pin") }, onClick = { menuOpen = false; onTogglePin() })
                        DropdownMenuItem(text = { Text("Copy") }, onClick = { menuOpen = false; onCopy() })
                        DropdownMenuItem(text = { Text("Share") }, onClick = { menuOpen = false; onShare() })
                        DropdownMenuItem(text = { Text("Export PDF") }, onClick = { menuOpen = false; onExportSaf() })
                        DropdownMenuItem(text = { Text("Move to Secure Vault") }, onClick = { menuOpen = false; onMoveToVault() })
                        DropdownMenuItem(text = { Text("Details") }, onClick = { menuOpen = false; onDetails() })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menuOpen = false; onDelete() })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentListRow(
    doc: DocumentEntity,
    isSelected: Boolean,
    sizeFormatted: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = if (isSelected) 2.dp else 0.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp)
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp, 60.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (!doc.thumbnailPath.isNullOrBlank() && File(doc.thumbnailPath).exists()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(File(doc.thumbnailPath)).build(),
                        contentDescription = doc.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(doc.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${doc.pageCount} pages • $sizeFormatted", style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = onDetails) { Icon(Icons.Default.Info, contentDescription = "Details") }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun TextInputDialog(
    title: String,
    initial: String,
    label: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(value) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

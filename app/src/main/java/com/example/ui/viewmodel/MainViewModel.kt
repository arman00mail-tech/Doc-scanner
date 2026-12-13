package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.DocuScanApp
import com.example.data.local.UserSettings
import com.example.data.model.AppLanguage
import com.example.data.model.AppThemeMode
import com.example.data.model.DocumentEntity
import com.example.data.model.FolderEntity
import com.example.data.model.PageOrientation
import com.example.data.model.PdfPageSize
import com.example.data.model.SortOption
import com.example.data.model.StorageStats
import com.example.data.model.ViewMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as DocuScanApp
    val repo = app.container.documentRepository
    val settingsRepo = app.container.settingsRepository
    val biometricManager = app.container.biometricLockManager

    val settings: StateFlow<UserSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _isAppUnlocked = MutableStateFlow(false)
    val isAppUnlocked: StateFlow<Boolean> = _isAppUnlocked.asStateFlow()

    private val _isVaultUnlocked = MutableStateFlow(false)
    val isVaultUnlocked: StateFlow<Boolean> = _isVaultUnlocked.asStateFlow()

    private val _currentFolderId = MutableStateFlow<Long?>(null)
    val currentFolderId: StateFlow<Long?> = _currentFolderId.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortOption = MutableStateFlow(SortOption.DATE_DESC)
    val sortOption: StateFlow<SortOption> = _sortOption.asStateFlow()

    private val _viewMode = MutableStateFlow(ViewMode.GRID)
    val viewMode: StateFlow<ViewMode> = _viewMode.asStateFlow()

    private val _filterFavoritesOnly = MutableStateFlow(false)
    val filterFavoritesOnly: StateFlow<Boolean> = _filterFavoritesOnly.asStateFlow()

    private val _selectedDocIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedDocIds: StateFlow<Set<Long>> = _selectedDocIds.asStateFlow()

    private val _storageStats = MutableStateFlow(StorageStats())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val allFolders: StateFlow<List<FolderEntity>> = repo.observeFolders(isSecure = false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentSubFolders: StateFlow<List<FolderEntity>> = _currentFolderId
        .flatMapLatest { fid -> repo.observeChildFolders(fid, isSecure = false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentDocuments: StateFlow<List<DocumentEntity>> = repo.observeRecentDocuments(10)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allPublicDocuments: StateFlow<List<DocumentEntity>> = repo.observeDocuments(isSecure = false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val secureDocuments: StateFlow<List<DocumentEntity>> = repo.observeDocuments(isSecure = true)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val visibleDocuments: StateFlow<List<DocumentEntity>> = combine(
        _currentFolderId,
        _searchQuery,
        _sortOption,
        _filterFavoritesOnly,
        allPublicDocuments
    ) { folderId, query, sort, favOnly, docs ->
        val filtered = docs.filter { doc ->
            val matchesQuery = query.isBlank() ||
                doc.name.contains(query, ignoreCase = true) ||
                doc.extractedText.contains(query, ignoreCase = true)
            val matchesFav = !favOnly || doc.isFavorite
            val matchesFolder = if (query.isNotBlank() || favOnly) true else doc.folderId == folderId
            matchesQuery && matchesFav && matchesFolder
        }
        val sorted = when (sort) {
            SortOption.NAME_ASC -> filtered.sortedWith(compareByDescending<DocumentEntity> { it.isPinned }.thenBy { it.name.lowercase() })
            SortOption.NAME_DESC -> filtered.sortedWith(compareByDescending<DocumentEntity> { it.isPinned }.thenByDescending { it.name.lowercase() })
            SortOption.DATE_DESC -> filtered.sortedWith(compareByDescending<DocumentEntity> { it.isPinned }.thenByDescending { it.updatedAt })
            SortOption.DATE_ASC -> filtered.sortedWith(compareByDescending<DocumentEntity> { it.isPinned }.thenBy { it.updatedAt })
            SortOption.SIZE_DESC -> filtered.sortedWith(compareByDescending<DocumentEntity> { it.isPinned }.thenByDescending { it.fileSize })
            SortOption.SIZE_ASC -> filtered.sortedWith(compareByDescending<DocumentEntity> { it.isPinned }.thenBy { it.fileSize })
        }
        sorted
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refreshStorageStats()
    }

    fun unlockApp() { _isAppUnlocked.value = true }
    fun lockApp() { _isAppUnlocked.value = false }
    fun unlockVault() { _isVaultUnlocked.value = true }
    fun lockVault() { _isVaultUnlocked.value = false }

    fun clearMessage() { _statusMessage.value = null }
    fun postMessage(msg: String) { _statusMessage.value = msg }

    fun openFolder(folderId: Long?) {
        _currentFolderId.value = folderId
        clearSelection()
    }

    fun navigateUpFolder() {
        val currentId = _currentFolderId.value ?: return
        val parent = allFolders.value.firstOrNull { it.id == currentId }?.parentId
        _currentFolderId.value = parent
        clearSelection()
    }

    fun updateSearchQuery(query: String) { _searchQuery.value = query }
    fun updateSortOption(option: SortOption) { _sortOption.value = option }
    fun toggleViewMode() {
        _viewMode.value = if (_viewMode.value == ViewMode.GRID) ViewMode.LIST else ViewMode.GRID
    }
    fun toggleFavoritesFilter() {
        _filterFavoritesOnly.value = !_filterFavoritesOnly.value
    }

    // Multi-selection
    fun toggleSelectDoc(docId: Long) {
        val current = _selectedDocIds.value.toMutableSet()
        if (!current.add(docId)) current.remove(docId)
        _selectedDocIds.value = current
    }

    fun selectAllVisible() {
        _selectedDocIds.value = visibleDocuments.value.map { it.id }.toSet()
    }

    fun clearSelection() {
        _selectedDocIds.value = emptySet()
    }

    // Folder CRUD
    fun createFolder(name: String, colorIndex: Int = 0) {
        viewModelScope.launch {
            repo.createFolder(name, parentId = _currentFolderId.value, isSecure = false, colorIndex = colorIndex)
            refreshStorageStats()
        }
    }

    fun renameFolder(folder: FolderEntity, newName: String) {
        viewModelScope.launch { repo.renameFolder(folder, newName) }
    }

    fun deleteFolder(folderId: Long) {
        viewModelScope.launch {
            repo.deleteFolder(folderId)
            refreshStorageStats()
        }
    }

    // Document CRUD
    fun renameDocument(doc: DocumentEntity, newName: String) {
        viewModelScope.launch { repo.renameDocument(doc, newName) }
    }

    fun toggleFavorite(doc: DocumentEntity) {
        viewModelScope.launch { repo.toggleFavorite(doc) }
    }

    fun togglePinned(doc: DocumentEntity) {
        viewModelScope.launch { repo.togglePinned(doc) }
    }

    fun toggleSecureVault(doc: DocumentEntity) {
        viewModelScope.launch {
            repo.toggleSecureVault(doc)
            _statusMessage.value = if (doc.isSecure) "Moved out of Secure Vault" else "Moved to Secure Vault"
        }
    }

    fun copyDocument(doc: DocumentEntity) {
        viewModelScope.launch {
            repo.copyDocument(doc)
            refreshStorageStats()
            _statusMessage.value = "Document duplicated"
        }
    }

    fun deleteDocument(doc: DocumentEntity) {
        viewModelScope.launch {
            repo.deleteDocument(doc)
            refreshStorageStats()
        }
    }

    fun deleteSelectedDocuments() {
        val ids = _selectedDocIds.value
        val targets = allPublicDocuments.value.filter { it.id in ids }
        viewModelScope.launch {
            repo.deleteDocuments(targets)
            clearSelection()
            refreshStorageStats()
            _statusMessage.value = "Deleted ${targets.size} document(s)"
        }
    }

    fun moveSelectedDocuments(targetFolderId: Long?) {
        val ids = _selectedDocIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repo.moveDocuments(ids, targetFolderId, isSecure = false)
            clearSelection()
            _statusMessage.value = "Moved ${ids.size} document(s)"
        }
    }

    fun buildBatchShareIntent(): Intent? {
        val ids = _selectedDocIds.value
        val files = allPublicDocuments.value.filter { it.id in ids }.map { File(it.filePath) }
        return repo.buildShareIntent(files, "application/pdf")
    }

    fun buildShareIntentForDoc(doc: DocumentEntity): Intent? {
        return repo.buildShareIntent(listOf(File(doc.filePath)), doc.mimeType)
    }

    fun importImages(uris: List<Uri>, folderId: Long? = _currentFolderId.value, onCreated: (Long) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            val name = "Import_${java.text.SimpleDateFormat("MMMdd_HHmm", java.util.Locale.US).format(java.util.Date())}"
            val id = repo.importImagesAsDocument(uris, name, folderId)
            _isBusy.value = false
            refreshStorageStats()
            if (id != null) {
                onCreated(id)
            } else {
                _statusMessage.value = "Failed to decode selected images"
            }
        }
    }

    fun importPdf(uri: Uri, folderId: Long? = _currentFolderId.value, onImported: (Long, Boolean) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repo.importPdfFromUri(uri, folderId)
            _isBusy.value = false
            refreshStorageStats()
            result.onSuccess { id ->
                val doc = repo.getDocumentById(id)
                onImported(id, doc?.isPasswordProtected == true)
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Failed to import PDF"
            }
        }
    }

    fun exportDocumentToSaf(doc: DocumentEntity, destUri: Uri) {
        viewModelScope.launch {
            val ok = repo.copyFileToSafUri(File(doc.filePath), destUri)
            _statusMessage.value = if (ok) "Exported ${doc.name}.pdf" else "Export failed"
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _storageStats.value = repo.getStorageStats()
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            val freed = repo.clearCache()
            refreshStorageStats()
            _statusMessage.value = "Cleared ${formatBytes(freed)} cache"
        }
    }

    // Settings updates
    fun setPdfQuality(q: Int) = viewModelScope.launch { settingsRepo.updatePdfQuality(q) }
    fun setPageSize(s: PdfPageSize) = viewModelScope.launch { settingsRepo.updatePageSize(s) }
    fun setOrientation(o: PageOrientation) = viewModelScope.launch { settingsRepo.updateOrientation(o) }
    fun setSaveLocation(loc: String) = viewModelScope.launch { settingsRepo.updateSaveLocation(loc) }
    fun setImageQuality(q: Int) = viewModelScope.launch { settingsRepo.updateImageQuality(q) }
    fun setThemeMode(m: AppThemeMode) = viewModelScope.launch { settingsRepo.updateThemeMode(m) }
    fun setLanguage(l: AppLanguage) = viewModelScope.launch { settingsRepo.updateLanguage(l) }
    fun setAppLock(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAppLock(enabled) }
    fun setBiometric(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateBiometric(enabled) }
    fun setSecurePin(pin: String) = viewModelScope.launch { settingsRepo.setSecurePin(pin) }

    fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "${bytes / 1024} KB"
            else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        }
    }
}

package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.DocumentEntity
import com.example.data.model.FolderEntity
import com.example.data.model.QrHistoryEntity
import com.example.data.model.ScannedPageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DocuScanDao {

    // Folders
    @Query("SELECT * FROM folders WHERE isSecure = :isSecure ORDER BY name ASC")
    fun observeFolders(isSecure: Boolean = false): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE parentId IS :parentId AND isSecure = :isSecure ORDER BY name ASC")
    fun observeChildFolders(parentId: Long?, isSecure: Boolean = false): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY name ASC")
    suspend fun getAllFoldersOnce(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun getFolderById(id: Long): FolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Update
    suspend fun updateFolder(folder: FolderEntity)

    @Query("DELETE FROM folders WHERE id = :folderId")
    suspend fun deleteFolderById(folderId: Long)

    // Documents
    @Query("SELECT * FROM documents WHERE isSecure = :isSecure ORDER BY isPinned DESC, updatedAt DESC")
    fun observeDocuments(isSecure: Boolean = false): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isSecure = 0 ORDER BY lastOpenedAt DESC LIMIT :limit")
    fun observeRecentDocuments(limit: Int = 10): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isFavorite = 1 AND isSecure = 0 ORDER BY updatedAt DESC")
    fun observeFavoriteDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE folderId IS :folderId AND isSecure = :isSecure ORDER BY isPinned DESC, updatedAt DESC")
    fun observeDocumentsInFolder(folderId: Long?, isSecure: Boolean = false): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isSecure = 0 AND (name LIKE '%' || :query || '%' OR extractedText LIKE '%' || :query || '%') ORDER BY updatedAt DESC")
    fun searchDocuments(query: String): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id")
    fun observeDocumentById(id: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun getDocumentById(id: Long): DocumentEntity?

    @Query("SELECT * FROM documents")
    suspend fun getAllDocumentsOnce(): List<DocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(doc: DocumentEntity): Long

    @Update
    suspend fun updateDocument(doc: DocumentEntity)

    @Query("DELETE FROM documents WHERE id = :docId")
    suspend fun deleteDocumentById(docId: Long)

    @Query("DELETE FROM documents WHERE id IN (:docIds)")
    suspend fun deleteDocumentsByIds(docIds: List<Long>)

    @Query("UPDATE documents SET folderId = :targetFolderId, isSecure = :isSecure, updatedAt = :now WHERE id IN (:docIds)")
    suspend fun moveDocuments(docIds: List<Long>, targetFolderId: Long?, isSecure: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET folderId = NULL WHERE folderId = :folderId")
    suspend fun detachDocumentsFromFolder(folderId: Long)

    // Scanned Pages
    @Query("SELECT * FROM scanned_pages WHERE documentId = :docId ORDER BY pageIndex ASC")
    fun observePagesForDocument(docId: Long): Flow<List<ScannedPageEntity>>

    @Query("SELECT * FROM scanned_pages WHERE documentId = :docId ORDER BY pageIndex ASC")
    suspend fun getPagesForDocumentOnce(docId: Long): List<ScannedPageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPage(page: ScannedPageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPages(pages: List<ScannedPageEntity>)

    @Update
    suspend fun updatePage(page: ScannedPageEntity)

    @Query("DELETE FROM scanned_pages WHERE id = :pageId")
    suspend fun deletePageById(pageId: Long)

    @Query("DELETE FROM scanned_pages WHERE documentId = :docId")
    suspend fun deletePagesForDocument(docId: Long)

    // QR History
    @Query("SELECT * FROM qr_history ORDER BY createdAt DESC LIMIT 50")
    fun observeQrHistory(): Flow<List<QrHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQrHistory(entry: QrHistoryEntity): Long

    @Query("DELETE FROM qr_history WHERE id = :id")
    suspend fun deleteQrHistoryById(id: Long)
}

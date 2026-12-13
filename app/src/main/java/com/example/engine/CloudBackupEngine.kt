package com.example.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.example.data.model.DocumentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupManifestItem(
    val name: String,
    val fileName: String,
    val mimeType: String,
    val pageCount: Int,
    val extractedText: String,
    val createdAt: Long
)

@Serializable
data class BackupManifest(
    val exportedAt: Long,
    val appVersion: String = "1.0.0",
    val documents: List<BackupManifestItem>
)

sealed class CloudSyncResult {
    data class Success(val message: String) : CloudSyncResult()
    data class Error(val message: String) : CloudSyncResult()
}

class CloudBackupEngine(private val context: Context) {

    private val client by lazy { OkHttpClient() }
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun createLocalBackupArchive(
        documents: List<DocumentEntity>,
        destZipFile: File
    ): File = withContext(Dispatchers.IO) {
        destZipFile.parentFile?.mkdirs()
        val manifestItems = mutableListOf<BackupManifestItem>()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(destZipFile))).use { zos ->
            documents.filter { !it.isSecure }.forEachIndexed { idx, doc ->
                val src = File(doc.filePath)
                if (src.exists()) {
                    val entryName = "files/${idx}_${src.name}"
                    zos.putNextEntry(ZipEntry(entryName))
                    FileInputStream(src).use { it.copyTo(zos) }
                    zos.closeEntry()
                    manifestItems.add(
                        BackupManifestItem(
                            name = doc.name,
                            fileName = entryName,
                            mimeType = doc.mimeType,
                            pageCount = doc.pageCount,
                            extractedText = doc.extractedText,
                            createdAt = doc.createdAt
                        )
                    )
                }
            }
            val manifestBytes = json.encodeToString(
                BackupManifest(System.currentTimeMillis(), documents = manifestItems)
            ).toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifestBytes)
            zos.closeEntry()
        }
        destZipFile
    }

    suspend fun restoreFromBackupArchiveUri(
        uri: Uri,
        restoreDir: File
    ): List<BackupManifestItem> = withContext(Dispatchers.IO) {
        restoreDir.mkdirs()
        var manifest: BackupManifest? = null
        val extractedMap = mutableMapOf<String, File>()

        context.contentResolver.openInputStream(uri)?.use { stream ->
            ZipInputStream(BufferedInputStream(stream)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val safeName = entry.name.replace("..", "_")
                        if (safeName == "manifest.json") {
                            val text = zis.readBytes().toString(Charsets.UTF_8)
                            manifest = runCatching { json.decodeFromString<BackupManifest>(text) }.getOrNull()
                        } else {
                            val outFile = File(restoreDir, File(safeName).name)
                            FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                            extractedMap[entry.name] = outFile
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        manifest?.documents?.mapNotNull { item ->
            val file = extractedMap[item.fileName] ?: return@mapNotNull null
            item.copy(fileName = file.absolutePath)
        } ?: emptyList()
    }

    suspend fun uploadToGoogleDrive(
        bearerToken: String,
        archiveFile: File
    ): CloudSyncResult = withContext(Dispatchers.IO) {
        if (!isOnline()) return@withContext CloudSyncResult.Error("Offline: Internet connection required for Google Drive upload.")
        if (bearerToken.isBlank()) return@withContext CloudSyncResult.Error("Google Drive OAuth access token is not configured.")
        runCatching {
            val metadataJson = """{"name":"${archiveFile.name}","mimeType":"application/zip"}"""
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addPart(metadataJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .addPart(archiveFile.asRequestBody("application/zip".toMediaType()))
                .build()

            val request = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart")
                .addHeader("Authorization", "Bearer $bearerToken")
                .post(body)
                .build()

            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    CloudSyncResult.Success("Uploaded ${archiveFile.name} to Google Drive.")
                } else {
                    CloudSyncResult.Error("Google Drive API error (${resp.code}): ${resp.message}")
                }
            }
        }.getOrElse { CloudSyncResult.Error(it.message ?: "Google Drive upload failed") }
    }

    suspend fun uploadToDropbox(
        accessToken: String,
        archiveFile: File
    ): CloudSyncResult = withContext(Dispatchers.IO) {
        if (!isOnline()) return@withContext CloudSyncResult.Error("Offline: Internet connection required for Dropbox upload.")
        if (accessToken.isBlank()) return@withContext CloudSyncResult.Error("Dropbox access token is not configured.")
        runCatching {
            val argHeader = """{"path":"/DocuScan/${archiveFile.name}","mode":"overwrite","autorename":true}"""
            val request = Request.Builder()
                .url("https://content.dropboxapi.com/2/files/upload")
                .addHeader("Authorization", "Bearer $accessToken")
                .addHeader("Dropbox-API-Arg", argHeader)
                .addHeader("Content-Type", "application/octet-stream")
                .post(archiveFile.asRequestBody("application/octet-stream".toMediaType()))
                .build()

            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    CloudSyncResult.Success("Uploaded ${archiveFile.name} to Dropbox.")
                } else {
                    CloudSyncResult.Error("Dropbox API error (${resp.code}): ${resp.message}")
                }
            }
        }.getOrElse { CloudSyncResult.Error(it.message ?: "Dropbox upload failed") }
    }
}

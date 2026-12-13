package com.example.engine

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.DocuScanApp
import kotlinx.coroutines.flow.Flow
import java.io.File

class CloudBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? DocuScanApp ?: return Result.failure()
        val provider = inputData.getString(KEY_PROVIDER) ?: PROVIDER_LOCAL
        val token = inputData.getString(KEY_TOKEN).orEmpty()

        val docs = app.container.documentRepository.getAllDocumentsOnce()
        val archiveFile = File(
            app.container.documentRepository.exportsDir,
            "DocuScan_Backup_${System.currentTimeMillis()}.zip"
        )
        app.container.cloudBackupEngine.createLocalBackupArchive(docs, archiveFile)

        return when (provider) {
            PROVIDER_GOOGLE_DRIVE -> {
                when (val res = app.container.cloudBackupEngine.uploadToGoogleDrive(token, archiveFile)) {
                    is CloudSyncResult.Success -> {
                        app.container.settingsRepository.updateLastBackupTimestamp(System.currentTimeMillis())
                        Result.success(workDataOf(KEY_MESSAGE to res.message, KEY_ARCHIVE_PATH to archiveFile.absolutePath))
                    }
                    is CloudSyncResult.Error -> Result.failure(workDataOf(KEY_MESSAGE to res.message))
                }
            }
            PROVIDER_DROPBOX -> {
                when (val res = app.container.cloudBackupEngine.uploadToDropbox(token, archiveFile)) {
                    is CloudSyncResult.Success -> {
                        app.container.settingsRepository.updateLastBackupTimestamp(System.currentTimeMillis())
                        Result.success(workDataOf(KEY_MESSAGE to res.message, KEY_ARCHIVE_PATH to archiveFile.absolutePath))
                    }
                    is CloudSyncResult.Error -> Result.failure(workDataOf(KEY_MESSAGE to res.message))
                }
            }
            else -> {
                app.container.settingsRepository.updateLastBackupTimestamp(System.currentTimeMillis())
                Result.success(workDataOf(KEY_MESSAGE to "Backup archive created", KEY_ARCHIVE_PATH to archiveFile.absolutePath))
            }
        }
    }

    companion object {
        const val KEY_PROVIDER = "provider"
        const val KEY_TOKEN = "token"
        const val KEY_MESSAGE = "message"
        const val KEY_ARCHIVE_PATH = "archive_path"
        const val PROVIDER_LOCAL = "local"
        const val PROVIDER_GOOGLE_DRIVE = "gdrive"
        const val PROVIDER_DROPBOX = "dropbox"
    }
}

object DocumentWorkScheduler {
    private const val BACKUP_WORK_NAME = "docuscan_backup_work"

    fun scheduleBackup(context: Context, provider: String, token: String = ""): Flow<List<WorkInfo>> {
        val wm = WorkManager.getInstance(context)
        val req = OneTimeWorkRequestBuilder<CloudBackupWorker>()
            .setInputData(
                workDataOf(
                    CloudBackupWorker.KEY_PROVIDER to provider,
                    CloudBackupWorker.KEY_TOKEN to token
                )
            )
            .build()
        wm.enqueueUniqueWork(BACKUP_WORK_NAME, ExistingWorkPolicy.REPLACE, req)
        return wm.getWorkInfosForUniqueWorkFlow(BACKUP_WORK_NAME)
    }
}

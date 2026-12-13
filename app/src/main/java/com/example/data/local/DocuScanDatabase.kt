package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.DocumentEntity
import com.example.data.model.FolderEntity
import com.example.data.model.QrHistoryEntity
import com.example.data.model.ScannedPageEntity

@Database(
    entities = [
        FolderEntity::class,
        DocumentEntity::class,
        ScannedPageEntity::class,
        QrHistoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class DocuScanDatabase : RoomDatabase() {
    abstract fun docuScanDao(): DocuScanDao

    companion object {
        @Volatile
        private var INSTANCE: DocuScanDatabase? = null

        fun getInstance(context: Context): DocuScanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DocuScanDatabase::class.java,
                    "docuscan_offline.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

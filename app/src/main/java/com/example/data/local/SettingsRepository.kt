package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppLanguage
import com.example.data.model.AppThemeMode
import com.example.data.model.PageOrientation
import com.example.data.model.PdfPageSize
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "docuscan_settings")

data class UserSettings(
    val defaultPdfQuality: Int = 85,
    val defaultPageSize: PdfPageSize = PdfPageSize.A4,
    val defaultOrientation: PageOrientation = PageOrientation.PORTRAIT,
    val defaultSaveLocation: String = "Internal App Vault",
    val defaultImageQuality: Int = 90,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val securePinHash: String = "",
    val autoCaptureEnabled: Boolean = true,
    val googleDriveToken: String = "",
    val dropboxToken: String = "",
    val lastBackupTimestamp: Long = 0L
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val DEFAULT_PDF_QUALITY = intPreferencesKey("default_pdf_quality")
        val DEFAULT_PAGE_SIZE = stringPreferencesKey("default_page_size")
        val DEFAULT_ORIENTATION = stringPreferencesKey("default_orientation")
        val DEFAULT_SAVE_LOCATION = stringPreferencesKey("default_save_location")
        val DEFAULT_IMAGE_QUALITY = intPreferencesKey("default_image_quality")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val SECURE_PIN_HASH = stringPreferencesKey("secure_pin_hash")
        val AUTO_CAPTURE = booleanPreferencesKey("auto_capture")
        val GOOGLE_DRIVE_TOKEN = stringPreferencesKey("google_drive_token")
        val DROPBOX_TOKEN = stringPreferencesKey("dropbox_token")
        val LAST_BACKUP_TS = longPreferencesKey("last_backup_ts")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            defaultPdfQuality = prefs[Keys.DEFAULT_PDF_QUALITY] ?: 85,
            defaultPageSize = runCatching {
                PdfPageSize.valueOf(prefs[Keys.DEFAULT_PAGE_SIZE] ?: PdfPageSize.A4.name)
            }.getOrDefault(PdfPageSize.A4),
            defaultOrientation = runCatching {
                PageOrientation.valueOf(prefs[Keys.DEFAULT_ORIENTATION] ?: PageOrientation.PORTRAIT.name)
            }.getOrDefault(PageOrientation.PORTRAIT),
            defaultSaveLocation = prefs[Keys.DEFAULT_SAVE_LOCATION] ?: "Internal App Vault",
            defaultImageQuality = prefs[Keys.DEFAULT_IMAGE_QUALITY] ?: 90,
            themeMode = runCatching {
                AppThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: AppThemeMode.SYSTEM.name)
            }.getOrDefault(AppThemeMode.SYSTEM),
            language = runCatching {
                AppLanguage.valueOf(prefs[Keys.LANGUAGE] ?: AppLanguage.ENGLISH.name)
            }.getOrDefault(AppLanguage.ENGLISH),
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            securePinHash = prefs[Keys.SECURE_PIN_HASH] ?: "",
            autoCaptureEnabled = prefs[Keys.AUTO_CAPTURE] ?: true,
            googleDriveToken = prefs[Keys.GOOGLE_DRIVE_TOKEN] ?: "",
            dropboxToken = prefs[Keys.DROPBOX_TOKEN] ?: "",
            lastBackupTimestamp = prefs[Keys.LAST_BACKUP_TS] ?: 0L
        )
    }

    suspend fun updatePdfQuality(quality: Int) {
        context.dataStore.edit { it[Keys.DEFAULT_PDF_QUALITY] = quality.coerceIn(25, 100) }
    }

    suspend fun updatePageSize(size: PdfPageSize) {
        context.dataStore.edit { it[Keys.DEFAULT_PAGE_SIZE] = size.name }
    }

    suspend fun updateOrientation(orientation: PageOrientation) {
        context.dataStore.edit { it[Keys.DEFAULT_ORIENTATION] = orientation.name }
    }

    suspend fun updateSaveLocation(location: String) {
        context.dataStore.edit { it[Keys.DEFAULT_SAVE_LOCATION] = location }
    }

    suspend fun updateImageQuality(quality: Int) {
        context.dataStore.edit { it[Keys.DEFAULT_IMAGE_QUALITY] = quality.coerceIn(30, 100) }
    }

    suspend fun updateThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun updateAppLock(enabled: Boolean) {
        context.dataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun updateBiometric(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setSecurePin(pin: String) {
        val hash = if (pin.isBlank()) "" else sha256(pin)
        context.dataStore.edit { it[Keys.SECURE_PIN_HASH] = hash }
    }

    fun verifyPin(pin: String, storedHash: String): Boolean {
        if (storedHash.isBlank()) return true
        return sha256(pin) == storedHash
    }

    suspend fun updateAutoCapture(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CAPTURE] = enabled }
    }

    suspend fun updateGoogleDriveToken(token: String) {
        context.dataStore.edit { it[Keys.GOOGLE_DRIVE_TOKEN] = token.trim() }
    }

    suspend fun updateDropboxToken(token: String) {
        context.dataStore.edit { it[Keys.DROPBOX_TOKEN] = token.trim() }
    }

    suspend fun updateLastBackupTimestamp(ts: Long) {
        context.dataStore.edit { it[Keys.LAST_BACKUP_TS] = ts }
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}

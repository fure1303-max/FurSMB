package com.fur.fursmb.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.fur.fursmb.data.model.AutoBackupConfig
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.data.model.NetworkCondition
import com.fur.fursmb.data.model.SmbServerConfig
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class PreferenceManager(context: Context) {

    private val gson = Gson()
    private val prefs: SharedPreferences = try {
        val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
        EncryptedSharedPreferences.create(
            "fursmb_secure_prefs",
            masterKeyAlias,
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        // Fallback to standard private preferences if keystore is unavailable
        context.getSharedPreferences("fursmb_fallback_prefs", Context.MODE_PRIVATE)
    }

    companion object {
        private const val KEY_SERVER_CONFIG = "key_server_config"
        private const val KEY_AUTO_BACKUP_CONFIG = "key_auto_backup_config"
        private const val KEY_LAST_BACKUP_TIME = "key_last_backup_time"
        private const val KEY_DOWNLOAD_DIRECTORY = "key_download_directory"

        @Volatile
        private var instance: PreferenceManager? = null

        fun getInstance(context: Context): PreferenceManager {
            return instance ?: synchronized(this) {
                instance ?: PreferenceManager(context.applicationContext).also { instance = it }
            }
        }
    }

    fun getDefaultDownloadDirectory(): String {
        val pubDownloads = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
        return java.io.File(pubDownloads, "FurSMB").absolutePath
    }

    fun getDownloadDirectory(): String {
        return prefs.getString(KEY_DOWNLOAD_DIRECTORY, null) ?: getDefaultDownloadDirectory()
    }

    fun setDownloadDirectory(path: String) {
        prefs.edit().putString(KEY_DOWNLOAD_DIRECTORY, path).apply()
    }

    fun resetDownloadDirectory() {
        prefs.edit().remove(KEY_DOWNLOAD_DIRECTORY).apply()
    }

    fun saveServerConfig(config: SmbServerConfig) {
        val json = gson.toJson(config)
        prefs.edit().putString(KEY_SERVER_CONFIG, json).apply()
    }

    fun getServerConfig(): SmbServerConfig {
        val json = prefs.getString(KEY_SERVER_CONFIG, null) ?: return SmbServerConfig()
        return try {
            gson.fromJson(json, SmbServerConfig::class.java) ?: SmbServerConfig()
        } catch (e: Exception) {
            SmbServerConfig()
        }
    }

    fun saveAutoBackupConfig(config: AutoBackupConfig) {
        val json = gson.toJson(config)
        prefs.edit().putString(KEY_AUTO_BACKUP_CONFIG, json).apply()
    }

    fun getAutoBackupConfig(): AutoBackupConfig {
        val json = prefs.getString(KEY_AUTO_BACKUP_CONFIG, null) ?: return AutoBackupConfig()
        return try {
            gson.fromJson(json, AutoBackupConfig::class.java) ?: AutoBackupConfig()
        } catch (e: Exception) {
            AutoBackupConfig()
        }
    }

    fun setLastBackupTime(timeMs: Long) {
        prefs.edit().putLong(KEY_LAST_BACKUP_TIME, timeMs).apply()
    }

    fun getLastBackupTime(): Long {
        return prefs.getLong(KEY_LAST_BACKUP_TIME, 0L)
    }
}

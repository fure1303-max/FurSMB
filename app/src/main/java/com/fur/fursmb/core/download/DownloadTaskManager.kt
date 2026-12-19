package com.fur.fursmb.core.download

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.fur.fursmb.MainActivity
import com.fur.fursmb.R
import com.fur.fursmb.core.smb.SmbManager
import com.fur.fursmb.data.model.SmbServerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class DownloadTaskState(
    val isRunning: Boolean = false,
    val fileName: String = "",
    val remotePath: String = "",
    val localFile: File? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val progress: Float = 0f,
    val isCompleted: Boolean = false,
    val errorMessage: String? = null
) {
    val formattedSpeed: String
        get() {
            val speedMb = speedBytesPerSec / (1024.0 * 1024.0)
            return if (speedMb >= 1.0) {
                String.format(Locale.getDefault(), "%.1f MB/s", speedMb)
            } else {
                val speedKb = speedBytesPerSec / 1024.0
                String.format(Locale.getDefault(), "%.1f KB/s", speedKb)
            }
        }

    val formattedDownloaded: String
        get() = formatSize(downloadedBytes)

    val formattedTotal: String
        get() = formatSize(totalBytes)

    companion object {
        fun formatSize(bytes: Long): String {
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format(Locale.getDefault(), "%.2f GB", mb / 1024.0)
            } else {
                String.format(Locale.getDefault(), "%.1f MB", mb)
            }
        }
    }
}

class DownloadTaskManager private constructor() {

    companion object {
        private const val TAG = "DownloadTaskManager"
        private const val CHANNEL_ID = "fursmb_downloads"
        private const val ONGOING_NOTIFICATION_ID = 1001

        @Volatile
        private var instance: DownloadTaskManager? = null

        fun getInstance(): DownloadTaskManager {
            return instance ?: synchronized(this) {
                instance ?: DownloadTaskManager().also { instance = it }
            }
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private var currentDownloadJob: Job? = null

    private val _downloadState = MutableStateFlow(DownloadTaskState())
    val downloadState: StateFlow<DownloadTaskState> = _downloadState.asStateFlow()

    fun getDownloadDir(context: Context): File {
        val prefDir = com.fur.fursmb.data.local.PreferenceManager.getInstance(context).getDownloadDirectory()
        val furDir = File(prefDir)
        if (!furDir.exists()) {
            furDir.mkdirs()
        }
        return furDir
    }

    private fun initNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "FurSMB 文件下载",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "显示实时 SMB 文件下载进度与速率"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun startDownload(
        context: Context,
        config: SmbServerConfig,
        remotePath: String,
        fileName: String
    ) {
        if (_downloadState.value.isRunning) {
            return
        }

        val appContext = context.applicationContext
        initNotificationChannel(appContext)

        // WakeLock + WifiLock Foreground Service for gigabit line rate without background throttling
        com.fur.fursmb.core.service.TransferForegroundService.start(appContext, "FurSMB 正在下载: $fileName")

        val downloadDir = getDownloadDir(appContext)
        val targetFile = File(downloadDir, fileName)

        _downloadState.value = DownloadTaskState(
            isRunning = true,
            fileName = fileName,
            remotePath = remotePath,
            localFile = targetFile,
            downloadedBytes = 0L,
            totalBytes = 0L,
            speedBytesPerSec = 0L,
            progress = 0f,
            isCompleted = false,
            errorMessage = null
        )

        currentDownloadJob = scope.launch {
            val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val smbManager = SmbManager.getInstance()

            var lastSpeedCheckTime = System.currentTimeMillis()
            var bytesSinceLastCheck = 0L
            var currentSpeed = 0L
            var lastNotifUpdateTime = 0L
            var lastReadBytes = 0L

            try {
                updateOngoingNotification(appContext, notificationManager, fileName, 0L, 0L, 0L, 0f)

                smbManager.downloadFile(config, remotePath, targetFile) { readBytes, totalBytes ->
                    val delta = readBytes - lastReadBytes
                    lastReadBytes = readBytes
                    bytesSinceLastCheck += delta

                    val now = System.currentTimeMillis()
                    val speedElapsed = now - lastSpeedCheckTime
                    if (speedElapsed >= 500) {
                        currentSpeed = (bytesSinceLastCheck * 1000L) / speedElapsed
                        bytesSinceLastCheck = 0L
                        lastSpeedCheckTime = now
                    }

                    val progress = if (totalBytes > 0) readBytes.toFloat() / totalBytes else 0f

                    _downloadState.value = _downloadState.value.copy(
                        downloadedBytes = readBytes,
                        totalBytes = totalBytes,
                        speedBytesPerSec = currentSpeed,
                        progress = progress
                    )

                    // Throttle notification updates to once per 800ms
                    if (now - lastNotifUpdateTime >= 800) {
                        lastNotifUpdateTime = now
                        updateOngoingNotification(
                            appContext,
                            notificationManager,
                            fileName,
                            readBytes,
                            totalBytes,
                            currentSpeed,
                            progress
                        )
                        com.fur.fursmb.core.service.TransferForegroundService.updateProgress(
                            appContext,
                            "正在下载: $fileName",
                            "速度: ${_downloadState.value.formattedSpeed} • ${_downloadState.value.formattedDownloaded}/${_downloadState.value.formattedTotal}",
                            (progress * 100).toInt(),
                            100
                        )
                    }
                }

                // Completed successfully
                try {
                    notificationManager.cancel(ONGOING_NOTIFICATION_ID)
                } catch (ignored: Exception) {}
                com.fur.fursmb.core.service.TransferForegroundService.stop(appContext)

                _downloadState.value = _downloadState.value.copy(
                    isRunning = false,
                    isCompleted = true,
                    progress = 1f,
                    downloadedBytes = targetFile.length(),
                    totalBytes = targetFile.length(),
                    speedBytesPerSec = 0L,
                    errorMessage = null
                )

                showCompletedNotification(appContext, notificationManager, targetFile)

            } catch (e: CancellationException) {
                try {
                    notificationManager.cancel(ONGOING_NOTIFICATION_ID)
                } catch (ignored: Exception) {}
                com.fur.fursmb.core.service.TransferForegroundService.stop(appContext)
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                _downloadState.value = DownloadTaskState(
                    isRunning = false,
                    errorMessage = "下载已取消"
                )
            } catch (e: Exception) {
                Log.e(TAG, "Download failed for $remotePath", e)
                try {
                    notificationManager.cancel(ONGOING_NOTIFICATION_ID)
                } catch (ignored: Exception) {}
                com.fur.fursmb.core.service.TransferForegroundService.stop(appContext)
                _downloadState.value = _downloadState.value.copy(
                    isRunning = false,
                    errorMessage = "下载失败: ${e.message}"
                )
            }
        }
    }

    fun cancelDownload() {
        currentDownloadJob?.cancel()
    }

    fun dismissState() {
        _downloadState.value = DownloadTaskState()
    }

    private fun updateOngoingNotification(
        context: Context,
        manager: NotificationManager,
        fileName: String,
        downloaded: Long,
        total: Long,
        speed: Long,
        progress: Float
    ) {
        val speedText = DownloadTaskState(speedBytesPerSec = speed).formattedSpeed
        val downText = DownloadTaskState.formatSize(downloaded)
        val totalText = DownloadTaskState.formatSize(total)

        // Tapping ongoing notification brings MainActivity to front
        val appIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            0,
            appIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("正在下载: $fileName")
            .setContentText("$downText / $totalText ($speedText)")
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, (progress * 100).toInt(), total <= 0)

        try {
            manager.notify(ONGOING_NOTIFICATION_ID, builder.build())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to update ongoing notification: ${e.message}")
        }
    }

    private fun showCompletedNotification(
        context: Context,
        manager: NotificationManager,
        file: File
    ) {
        val notifId = (System.currentTimeMillis() % 100000).toInt() + 2000

        val openPendingIntent = getOpenFilePendingIntent(context, file, notifId)
        val folderPendingIntent = getOpenFolderPendingIntent(context, file.parentFile ?: getDownloadDir(context), notifId + 1)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("下载完成: ${file.name}")
            .setContentText("已保存至: ${file.parentFile?.absolutePath ?: "FurSMB"}")
            .setContentIntent(openPendingIntent)
            .setAutoCancel(true)
            .addAction(0, "打开文件", openPendingIntent)
            .addAction(0, "查看目录", folderPendingIntent)

        try {
            manager.notify(notifId, builder.build())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to show completed notification: ${e.message}")
        }
    }

    fun resolveMimeType(file: File): String {
        val ext = file.extension.lowercase(Locale.getDefault())
        try {
            val fromMap = MimeTypeMap.getSingleton()?.getMimeTypeFromExtension(ext)
            if (!fromMap.isNullOrEmpty()) return fromMap
        } catch (ignored: Throwable) {}
        return when (ext) {
            "apk" -> "application/vnd.android.package-archive"
            "7z" -> "application/x-7z-compressed"
            "rar" -> "application/x-rar-compressed"
            "zip" -> "application/zip"
            "tar" -> "application/x-tar"
            "gz" -> "application/gzip"
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "txt", "log" -> "text/plain"
            "json" -> "application/json"
            "xml" -> "text/xml"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "heic" -> "image/heic"
            else -> "*/*"
        }
    }

    private fun getOpenFilePendingIntent(context: Context, file: File, reqCode: Int): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = resolveMimeType(file)
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getOpenFolderPendingIntent(context: Context, folder: File, reqCode: Int): PendingIntent {
        val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", folder)
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, uri)
            } catch (_: Exception) {
            }
        }
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun openFileInSystem(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = resolveMimeType(file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Cannot open file with intent", e)
            Toast.makeText(context, "未找到支持打开此文件的应用", Toast.LENGTH_SHORT).show()
        }
    }

    fun openFolderInSystem(context: Context, folder: File) {
        try {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            try {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", folder)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "vnd.android.document/directory")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (ignored: Exception) {
                Toast.makeText(context, "已保存至: Download/FurSMB/", Toast.LENGTH_LONG).show()
            }
        }
    }
}

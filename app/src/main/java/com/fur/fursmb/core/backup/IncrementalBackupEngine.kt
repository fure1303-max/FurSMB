package com.fur.fursmb.core.backup

import android.content.Context
import android.util.Log
import com.fur.fursmb.core.service.TransferForegroundService
import com.fur.fursmb.core.smb.SmbManager
import com.fur.fursmb.data.local.BackupDatabaseHelper
import com.fur.fursmb.data.local.BatchBackupItem
import com.fur.fursmb.data.local.PreferenceManager
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.data.model.BackupItem
import com.fur.fursmb.data.model.BackupProgress
import com.fur.fursmb.data.model.SmbServerConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class IncrementalBackupEngine private constructor() {

    companion object {
        private const val TAG = "IncrementalBackupEngine"

        @Volatile
        private var instance: IncrementalBackupEngine? = null

        fun getInstance(): IncrementalBackupEngine {
            return instance ?: synchronized(this) {
                instance ?: IncrementalBackupEngine().also { instance = it }
            }
        }
    }

    private val smbManager = SmbManager.getInstance()
    private val localScanner = LocalMediaScanner()

    private val _progress = MutableStateFlow(BackupProgress())
    val progress: StateFlow<BackupProgress> = _progress.asStateFlow()

    // Dedicated completion event flow for background workers to await cleanly without race conditions
    private val _completionEvent = MutableSharedFlow<BackupProgress>(replay = 0, extraBufferCapacity = 1)
    val completionEvent: SharedFlow<BackupProgress> = _completionEvent.asSharedFlow()

    private var backupJob: Job? = null
    private val engineScope = CoroutineScope(Dispatchers.IO + Job())

    fun cancelBackup() {
        backupJob?.cancel()
        val finalP = _progress.value.copy(
            isRunning = false,
            isCompleted = false,
            isPaused = false,
            speedBytesPerSec = 0L,
            message = "备份已由用户手动取消"
        )
        _progress.value = finalP
        _completionEvent.tryEmit(finalP)
    }

    fun dismissProgress() {
        _progress.value = _progress.value.copy(isDismissed = true)
    }

    /**
     * Backup a single item immediately (e.g. user taps the cloud icon on a photo/video)
     */
    fun backupSingleItem(
        context: Context,
        item: BackupItem,
        onProgress: (progress: Float) -> Unit = {},
        onResult: (success: Boolean, errorMsg: String?) -> Unit
    ) {
        val appContext = context.applicationContext
        engineScope.launch {
            val prefManager = PreferenceManager.getInstance(appContext)
            val config = prefManager.getServerConfig()
            val dbHelper = BackupDatabaseHelper.getInstance(appContext)

            if (!config.isConfigured) {
                withContext(Dispatchers.Main) { onResult(false, "未配置 SMB 服务器") }
                return@launch
            }

            val file = File(item.localPath)
            if (!file.exists()) {
                withContext(Dispatchers.Main) { onResult(false, "本地文件不存在") }
                return@launch
            }

            try {
                TransferForegroundService.start(appContext, "正在备份: ${item.fileName}")
                val initialRemotePath = RemotePathResolver.getInitialTargetRemotePath(config.remoteBackupFolder, item)
                val (resolvedPath, _) = RemotePathResolver.resolveConflictPath(
                    smbManager,
                    config,
                    initialRemotePath,
                    item.size,
                    item.lastModified
                )

                smbManager.uploadFile(config, file, resolvedPath) { written, total ->
                    val fraction = if (total > 0) written.toFloat() / total else 0f
                    onProgress(fraction)
                }

                val serverKey = BackupDatabaseHelper.buildServerKey(config)
                dbHelper.recordBackup(serverKey, item.localPath, resolvedPath, item.size, item.lastModified, item.category)
                TransferForegroundService.stop(appContext)
                withContext(Dispatchers.Main) { onResult(true, null) }
            } catch (e: Exception) {
                TransferForegroundService.stop(appContext)
                withContext(Dispatchers.Main) { onResult(false, e.message) }
            }
        }
    }

    /**
     * Start incremental backup for selected categories
     */
    fun startBackup(context: Context, categories: Set<BackupCategory>) {
        if (_progress.value.isRunning) return

        backupJob = engineScope.launch {
            executeBackupCategoriesInternal(context.applicationContext, categories)
        }
    }

    /**
     * Start incremental backup for a specific subset of items (e.g. user taps "备份该组" for a specific date)
     */
    fun startBackupItems(context: Context, items: List<BackupItem>, taskTitle: String = "指定项目备份") {
        if (_progress.value.isRunning || items.isEmpty()) return

        backupJob = engineScope.launch {
            executeBackupItemsInternal(context.applicationContext, items, taskTitle)
        }
    }

    private suspend fun executeBackupCategoriesInternal(context: Context, categories: Set<BackupCategory>) {
        val allLocalItems = mutableListOf<BackupItem>()
        for (cat in categories) {
            allLocalItems.addAll(localScanner.scanCategory(context, cat))
        }
        executeBackupCore(context, allLocalItems, "FurSMB 正在进行数据备份")
    }

    private suspend fun executeBackupItemsInternal(context: Context, items: List<BackupItem>, taskTitle: String) {
        executeBackupCore(context, items, taskTitle)
    }

    private suspend fun executeBackupCore(
        context: Context,
        allLocalItems: List<BackupItem>,
        notificationTitle: String
    ) = withContext(Dispatchers.IO) {
        val prefManager = PreferenceManager.getInstance(context)
        val config = prefManager.getServerConfig()
        val dbHelper = BackupDatabaseHelper.getInstance(context)

        if (!config.isConfigured) {
            val finalP = BackupProgress(isRunning = false, isCompleted = false, message = "未配置有效的 SMB 服务器信息")
            _progress.value = finalP
            _completionEvent.tryEmit(finalP)
            return@withContext
        }

        TransferForegroundService.start(context, notificationTitle)

        _progress.value = BackupProgress(
            isRunning = true,
            isCompleted = false,
            isDismissed = false,
            isPaused = false,
            message = "正在扫描本地资产与核对增量记录..."
        )

        try {
            val totalFiles = allLocalItems.size
            val totalBytes = allLocalItems.sumOf { it.size }

            _progress.value = _progress.value.copy(
                totalCount = totalFiles,
                totalBytes = totalBytes,
                message = "已获取到 $totalFiles 个文件，正在进行本地增量快速比对..."
            )

            // Step 1: Incremental Diffing with serverKey isolation and in-memory batch matching
            val serverKey = BackupDatabaseHelper.buildServerKey(config)
            val backedMetaMap = dbHelper.getBackedMetaMap(serverKey)
            val remainingItems = mutableListOf<BackupItem>()
            var skippedCount = 0

            for (item in allLocalItems) {
                if (!isActive) break
                val meta = backedMetaMap[item.localPath]
                if (meta != null && meta.size == item.size && meta.lastModified == item.lastModified) {
                    skippedCount++
                } else {
                    remainingItems.add(item)
                }
            }

            val candidatesToUpload = mutableListOf<Pair<BackupItem, String>>() // Item, RemotePath

            if (remainingItems.isEmpty()) {
                // All items already matched locally in DB for this destination!
            } else {
                _progress.value = _progress.value.copy(
                    processedCount = skippedCount,
                    skippedCount = skippedCount,
                    message = "本地已跳过 $skippedCount 个，正在核对远端目录..."
                )

                // Check if remote destination folder exists
                val remoteFolderExists = smbManager.folderExists(config, config.remoteBackupFolder)
                if (!remoteFolderExists) {
                    // New/empty remote folder: no files exist remotely, all remaining items are fresh upload candidates
                    for (item in remainingItems) {
                        val initialRemotePath = RemotePathResolver.getInitialTargetRemotePath(config.remoteBackupFolder, item)
                        candidatesToUpload.add(Pair(item, initialRemotePath))
                    }
                } else {
                    // Target folder exists: single-session recursive bulk indexing to avoid 16,000+ individual TCP calls
                    _progress.value = _progress.value.copy(
                        message = "正在快速拉取远端目录索引进行增量比对..."
                    )
                    val remoteFileMap = smbManager.listAllRemoteFilesRecursively(config, config.remoteBackupFolder)
                    val batchToRecord = mutableListOf<BatchBackupItem>()

                    for ((idx, item) in remainingItems.withIndex()) {
                        if (!isActive) break
                        val initialRemotePath = RemotePathResolver.getInitialTargetRemotePath(config.remoteBackupFolder, item)
                        val (resolvedPath, isSameRemote) = RemotePathResolver.resolveConflictPathWithCache(
                            initialRemotePath,
                            item.size,
                            item.lastModified,
                            remoteFileMap
                        )

                        if (isSameRemote) {
                            batchToRecord.add(
                                BatchBackupItem(
                                    localPath = item.localPath,
                                    remotePath = resolvedPath,
                                    fileSize = item.size,
                                    lastModified = item.lastModified,
                                    category = item.category
                                )
                            )
                            skippedCount++
                            if (batchToRecord.size >= 200) {
                                dbHelper.recordBackupsBatch(serverKey, batchToRecord)
                                batchToRecord.clear()
                            }
                        } else {
                            candidatesToUpload.add(Pair(item, resolvedPath))
                        }

                        if (idx % 100 == 0) {
                            _progress.value = _progress.value.copy(
                                processedCount = skippedCount,
                                skippedCount = skippedCount,
                                message = "增量核验中：已比对 $idx/${remainingItems.size}，已跳过 $skippedCount 个..."
                            )
                        }
                    }

                    if (batchToRecord.isNotEmpty()) {
                        dbHelper.recordBackupsBatch(serverKey, batchToRecord)
                        batchToRecord.clear()
                    }
                }
            }

            val uploadTotalBytes = candidatesToUpload.sumOf { it.first.size }
            var uploadedBytes = 0L
            var uploadedCount = 0
            var failedCount = 0

            _progress.value = _progress.value.copy(
                processedCount = skippedCount,
                skippedCount = skippedCount,
                uploadedCount = 0,
                failedCount = 0,
                uploadedBytes = 0L,
                totalBytes = uploadTotalBytes,
                message = "核对完成：需增量上传 ${candidatesToUpload.size} 个文件（已跳过 $skippedCount 个重复文件）"
            )

            if (candidatesToUpload.isEmpty()) {
                TransferForegroundService.stop(context)
                prefManager.setLastBackupTime(System.currentTimeMillis())
                val finalP = _progress.value.copy(
                    isRunning = false,
                    isCompleted = true,
                    isDismissed = false,
                    processedCount = totalFiles,
                    skippedCount = totalFiles,
                    speedBytesPerSec = 0L,
                    message = "增量核对完成：所有 $totalFiles 个文件均已最新，无需重复上传！"
                )
                _progress.value = finalP
                _completionEvent.tryEmit(finalP)
                return@withContext
            }

            // Step 2: High-Performance Pipelined Upload Loop with Long-Lived Session Reuse & Exponential Backoff
            var lastSpeedCheckTime = System.currentTimeMillis()
            var bytesSinceLastCheck = 0L
            var currentSpeed = 0L

            var activeConnection: Connection? = null
            var activeSession: Session? = null
            var activeShare: DiskShare? = null
            var consecutiveNetworkErrors = 0

            fun closeActiveSession() {
                try { activeShare?.close() } catch (ignored: Exception) {}
                try { activeSession?.close() } catch (ignored: Exception) {}
                try { activeConnection?.close() } catch (ignored: Exception) {}
                activeShare = null
                activeSession = null
                activeConnection = null
            }

            fun obtainActiveShare(): DiskShare {
                val current = activeShare
                if (current != null && current.isConnected) {
                    return current
                }
                closeActiveSession()

                val conn = smbManager.client.connect(config.host, config.port)
                val authContext = if (config.username.isBlank()) {
                    AuthenticationContext.anonymous()
                } else {
                    AuthenticationContext(
                        config.username.trim(),
                        config.password.toCharArray(),
                        config.domain.trim().ifEmpty { null }
                    )
                }
                val sess = conn.authenticate(authContext)
                val share = sess.connectShare(config.shareName.trim()) as DiskShare
                activeConnection = conn
                activeSession = sess
                activeShare = share
                return share
            }

            val batchUploadedToRecord = mutableListOf<BatchBackupItem>()

            try {
                for (pair in candidatesToUpload) {
                    if (!isActive) break

                    val item = pair.first
                    val remotePath = pair.second
                    val file = File(item.localPath)

                    if (!file.exists()) {
                        failedCount++
                        continue
                    }

                    _progress.value = _progress.value.copy(
                        currentFileName = item.fileName,
                        currentCategory = item.category,
                        message = "正在上传: ${item.fileName}"
                    )

                    var fileUploadedBytes = 0L
                    var uploadSuccess = false
                    var retryCount = 0

                    while (!uploadSuccess && retryCount < 3 && isActive) {
                        try {
                            val share = obtainActiveShare()
                            smbManager.uploadFileToShare(share, file, remotePath) { written, _ ->
                                val delta = written - fileUploadedBytes
                                fileUploadedBytes = written
                                uploadedBytes += delta
                                bytesSinceLastCheck += delta

                                val now = System.currentTimeMillis()
                                val elapsed = now - lastSpeedCheckTime
                                if (elapsed >= 500) {
                                    currentSpeed = (bytesSinceLastCheck * 1000L) / elapsed
                                    bytesSinceLastCheck = 0L
                                    lastSpeedCheckTime = now

                                    _progress.value = _progress.value.copy(
                                        uploadedBytes = uploadedBytes,
                                        speedBytesPerSec = currentSpeed
                                    )

                                    TransferForegroundService.updateProgress(
                                        context,
                                        "正在备份: ${item.fileName}",
                                        "速度: ${_progress.value.formattedSpeed} • 进度: $uploadedCount/${candidatesToUpload.size}",
                                        if (uploadTotalBytes > 0) ((uploadedBytes.toDouble() / uploadTotalBytes) * 100).toInt() else 0,
                                        100
                                    )
                                }
                            }
                            uploadSuccess = true
                            consecutiveNetworkErrors = 0
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            retryCount++
                            closeActiveSession()
                            Log.w(TAG, "Upload attempt $retryCount failed for ${item.fileName}: ${e.message}")
                            if (retryCount < 3) {
                                delay(retryCount * 700L) // Exponential backoff retry
                            }
                        }
                    }

                    if (uploadSuccess) {
                        batchUploadedToRecord.add(
                            BatchBackupItem(
                                localPath = item.localPath,
                                remotePath = remotePath,
                                fileSize = item.size,
                                lastModified = item.lastModified,
                                category = item.category
                            )
                        )
                        uploadedCount++

                        if (batchUploadedToRecord.size >= 50) {
                            dbHelper.recordBackupsBatch(serverKey, batchUploadedToRecord)
                            batchUploadedToRecord.clear()
                        }
                    } else {
                        failedCount++
                        consecutiveNetworkErrors++
                        Log.e(TAG, "File ${item.fileName} failed permanently after 3 attempts")

                        // If 3 consecutive files encounter persistent network breakdown, pause to prevent avalanche failures
                        if (consecutiveNetworkErrors >= 3) {
                            closeActiveSession()
                            TransferForegroundService.stop(context)
                            if (batchUploadedToRecord.isNotEmpty()) {
                                dbHelper.recordBackupsBatch(serverKey, batchUploadedToRecord)
                                batchUploadedToRecord.clear()
                            }
                            val pausedP = _progress.value.copy(
                                isRunning = false,
                                isPaused = true,
                                speedBytesPerSec = 0L,
                                message = "网络连接异常中断，备份已自动暂停（已上传 $uploadedCount 项，跳过 $skippedCount 项）。请检查网络后点击重试"
                            )
                            _progress.value = pausedP
                            _completionEvent.tryEmit(pausedP)
                            return@withContext
                        }
                    }

                    _progress.value = _progress.value.copy(
                        processedCount = skippedCount + uploadedCount + failedCount,
                        uploadedCount = uploadedCount,
                        failedCount = failedCount
                    )
                }

                if (batchUploadedToRecord.isNotEmpty()) {
                    dbHelper.recordBackupsBatch(serverKey, batchUploadedToRecord)
                    batchUploadedToRecord.clear()
                }

            } finally {
                closeActiveSession()
            }

            // Finished Successfully
            TransferForegroundService.stop(context)
            prefManager.setLastBackupTime(System.currentTimeMillis())
            val finalP = _progress.value.copy(
                isRunning = false,
                isCompleted = true,
                isDismissed = false,
                isPaused = false,
                currentFileName = "",
                speedBytesPerSec = 0L,
                message = "备份完成！新增上传 $uploadedCount 个，跳过 $skippedCount 个，失败 $failedCount 个"
            )
            _progress.value = finalP
            _completionEvent.tryEmit(finalP)

        } catch (e: CancellationException) {
            TransferForegroundService.stop(context)
            val cancelP = _progress.value.copy(
                isRunning = false,
                isCompleted = false,
                isPaused = false,
                speedBytesPerSec = 0L,
                message = "备份已取消"
            )
            _progress.value = cancelP
            _completionEvent.tryEmit(cancelP)
        } catch (e: Exception) {
            TransferForegroundService.stop(context)
            Log.e(TAG, "Backup failed with unexpected error", e)
            val errorP = _progress.value.copy(
                isRunning = false,
                isCompleted = false,
                isPaused = false,
                speedBytesPerSec = 0L,
                message = "备份异常: ${e.message}"
            )
            _progress.value = errorP
            _completionEvent.tryEmit(errorP)
        }
    }
}

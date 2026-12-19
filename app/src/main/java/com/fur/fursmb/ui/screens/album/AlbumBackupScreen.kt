package com.fur.fursmb.ui.screens.album

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.fur.fursmb.core.backup.IncrementalBackupEngine
import com.fur.fursmb.core.backup.LocalMediaScanner
import com.fur.fursmb.core.backup.RemotePathResolver
import com.fur.fursmb.core.download.DownloadTaskManager
import com.fur.fursmb.core.service.TransferForegroundService
import com.fur.fursmb.core.smb.SmbManager
import com.fur.fursmb.core.smb.SmbStreamProxy
import com.fur.fursmb.data.local.AlbumBackupStats
import com.fur.fursmb.data.local.BackupDatabaseHelper
import com.fur.fursmb.data.local.CacheManager
import com.fur.fursmb.data.local.LocalAlbumMedia
import com.fur.fursmb.data.local.PreferenceManager
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.data.model.BackupItem
import com.fur.fursmb.data.model.SmbFileItem
import com.fur.fursmb.ui.components.AdvancedVideoPlayer
import com.fur.fursmb.ui.theme.BackgroundLight
import com.fur.fursmb.ui.theme.ErrorRed
import com.fur.fursmb.ui.theme.OutlineLight
import com.fur.fursmb.ui.theme.SuccessGreen
import com.fur.fursmb.ui.theme.SuccessGreenContainer
import com.fur.fursmb.ui.theme.SurfaceSubtle
import com.fur.fursmb.ui.theme.SurfaceWhite
import com.fur.fursmb.ui.theme.TechBlueContainer
import com.fur.fursmb.ui.theme.TechBlueOnContainer
import com.fur.fursmb.ui.theme.TechBluePrimary
import com.fur.fursmb.ui.theme.TechBlueSecondary
import com.fur.fursmb.ui.theme.TextDark
import com.fur.fursmb.ui.theme.TextMuted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AlbumFilterType {
    ALL, PHOTOS, VIDEOS
}

enum class AlbumFilterStatus {
    ALL, BACKED_UP, PENDING
}

enum class AlbumGranularity(val title: String) {
    DAY("按日展示"),
    MONTH("按月展示"),
    YEAR("按年展示")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumBackupScreen(
    snackbarHostState: SnackbarHostState,
    onNavigateToSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefManager = remember { PreferenceManager.getInstance(context) }
    val cacheManager = remember { CacheManager.getInstance(context) }
    val backupEngine = remember { IncrementalBackupEngine.getInstance() }
    val dbHelper = remember { BackupDatabaseHelper.getInstance(context) }
    val smbManager = remember { SmbManager.getInstance() }
    val localScanner = remember { LocalMediaScanner() }

    val backupProgress by backupEngine.progress.collectAsState()
    var serverConfig by remember { mutableStateOf(prefManager.getServerConfig()) }

    // Segmented tab: 0 = 手机 (本机), 1 = 云端 (SMB)
    var currentTab by remember { mutableIntStateOf(0) }

    // Local stats and media items (SWR instant cache)
    var albumStats by remember { mutableStateOf(cacheManager.getAlbumStats()) }
    var isRefreshingLocal by remember { mutableStateOf(false) }
    val localMediaItems = remember {
        mutableStateListOf<LocalAlbumMedia>().apply {
            addAll(cacheManager.getAlbumMedia())
        }
    }

    // Cloud media items
    var isRefreshingCloud by remember { mutableStateOf(false) }
    val cloudMediaItems = remember { mutableStateListOf<SmbFileItem>() }

    // In-flight single upload trackers: map of localPath -> isUploading
    val singleUploadingItems = remember { mutableStateMapOf<String, Boolean>() }

    // Selection mode state
    var isSelectionMode by remember { mutableStateOf(false) }
    val selectedLocalPaths = remember { mutableStateListOf<String>() }
    val selectedCloudPaths = remember { mutableStateListOf<String>() }

    // Confirmation dialogs
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    // Filters
    var filterType by remember { mutableStateOf(AlbumFilterType.ALL) }
    var filterStatus by remember { mutableStateOf(AlbumFilterStatus.ALL) }
    var granularity by remember { mutableStateOf(AlbumGranularity.DAY) }
    var showFilterMenu by remember { mutableStateOf(false) }

    // Viewer dialog states
    var selectedLocalViewerMedia by remember { mutableStateOf<LocalAlbumMedia?>(null) }
    var selectedCloudViewerMedia by remember { mutableStateOf<SmbFileItem?>(null) }

    // Handle back button when in selection mode
    BackHandler(enabled = isSelectionMode) {
        isSelectionMode = false
        selectedLocalPaths.clear()
        selectedCloudPaths.clear()
    }

    // Refresh Local Media with serverKey isolation and batch in-memory matching
    fun refreshLocalAlbum(silent: Boolean = false) {
        scope.launch {
            if (!silent) isRefreshingLocal = true
            val currentConfig = prefManager.getServerConfig()
            serverConfig = currentConfig
            val (items, stats) = withContext(Dispatchers.IO) {
                val serverKey = BackupDatabaseHelper.buildServerKey(currentConfig)
                val backedMetaMap = dbHelper.getBackedMetaMap(serverKey)

                val photos = localScanner.scanCategory(context, BackupCategory.IMAGES)
                val videos = localScanner.scanCategory(context, BackupCategory.VIDEOS)
                val allRaw = (photos + videos).sortedByDescending { it.lastModified }

                var backedCount = 0
                val processed = allRaw.map { raw ->
                    val meta = backedMetaMap[raw.localPath]
                    val backed = meta != null && meta.size == raw.size && Math.abs(meta.lastModified - raw.lastModified) < 2000L
                    if (backed) backedCount++
                    LocalAlbumMedia(item = raw, isBackedUp = backed)
                }

                val total = processed.size
                val pending = total - backedCount
                val totalBytes = processed.sumOf { it.item.size }
                val newStats = AlbumBackupStats(
                    totalCount = total,
                    backedUpCount = backedCount,
                    pendingCount = pending,
                    totalBytes = totalBytes,
                    lastScanTime = System.currentTimeMillis()
                )
                Pair(processed, newStats)
            }

            localMediaItems.clear()
            localMediaItems.addAll(items)
            albumStats = stats
            cacheManager.saveAlbumStats(stats)
            cacheManager.saveAlbumMedia(items)
            isRefreshingLocal = false
        }
    }

    // Load Cloud Media from SMB
    fun refreshCloudAlbum(silent: Boolean = false) {
        val currentConfig = prefManager.getServerConfig()
        serverConfig = currentConfig
        if (!currentConfig.isConfigured) return
        scope.launch {
            if (!silent) isRefreshingCloud = true
            try {
                val remoteRoot = currentConfig.remoteBackupFolder.ifBlank { "FurSMB_Backup" }
                val files = withContext(Dispatchers.IO) {
                    smbManager.listAllMediaFiles(currentConfig, remoteRoot)
                }.sortedByDescending { it.lastModified }

                cloudMediaItems.clear()
                cloudMediaItems.addAll(files)
            } catch (e: Exception) {
                Log.e("AlbumBackupScreen", "Failed to list cloud media files", e)
                snackbarHostState.showSnackbar("无法获取云端多媒体列表: ${e.message}")
            } finally {
                isRefreshingCloud = false
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val latestConfig = prefManager.getServerConfig()
                if (latestConfig != serverConfig) {
                    serverConfig = latestConfig
                    refreshLocalAlbum(silent = true)
                    if (latestConfig.isConfigured) {
                        refreshCloudAlbum(silent = true)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        refreshLocalAlbum(silent = false)
        if (serverConfig.isConfigured) {
            refreshCloudAlbum(silent = true)
        }
    }

    // Smoothly re-scan when batch backup completes
    LaunchedEffect(backupProgress.isRunning) {
        if (!backupProgress.isRunning && backupProgress.processedCount > 0) {
            refreshLocalAlbum(silent = true)
            refreshCloudAlbum(silent = true)
        }
    }

    // Auto-dismiss completed progress card after 6 seconds with friendly completion snackbar
    LaunchedEffect(backupProgress.isCompleted) {
        if (backupProgress.isCompleted) {
            snackbarHostState.showSnackbar(backupProgress.message.ifEmpty { "相册增量备份已顺利完成！" })
            delay(6000)
            backupEngine.dismissProgress()
        }
    }

    // Filter local items
    val filteredLocalItems = remember(localMediaItems.toList(), filterType, filterStatus) {
        localMediaItems.filter { media ->
            val matchType = when (filterType) {
                AlbumFilterType.ALL -> true
                AlbumFilterType.PHOTOS -> media.item.category == BackupCategory.IMAGES
                AlbumFilterType.VIDEOS -> media.item.category == BackupCategory.VIDEOS
            }
            val matchStatus = when (filterStatus) {
                AlbumFilterStatus.ALL -> true
                AlbumFilterStatus.BACKED_UP -> media.isBackedUp
                AlbumFilterStatus.PENDING -> !media.isBackedUp
            }
            matchType && matchStatus
        }
    }

    val systemZone = remember { java.time.ZoneId.systemDefault() }

    // Group local items by granularity with accurate calendar bucket cache (100% leap-year and month-boundary safe)
    val groupedLocalItems = remember(filteredLocalItems, granularity) {
        val titleCache = HashMap<Int, String>()
        filteredLocalItems.groupBy { media ->
            val zdt = java.time.Instant.ofEpochMilli(media.item.lastModified).atZone(systemZone)
            val year = zdt.year
            val month = zdt.monthValue
            val day = zdt.dayOfMonth
            val bucket = when (granularity) {
                AlbumGranularity.DAY -> year * 10000 + month * 100 + day
                AlbumGranularity.MONTH -> year * 100 + month
                AlbumGranularity.YEAR -> year
            }
            titleCache.getOrPut(bucket) {
                when (granularity) {
                    AlbumGranularity.DAY -> "${year}年${if (month < 10) "0$month" else "$month"}月${if (day < 10) "0$day" else "$day"}日"
                    AlbumGranularity.MONTH -> "${year}年${if (month < 10) "0$month" else "$month"}月"
                    AlbumGranularity.YEAR -> "${year}年"
                }
            }
        }
    }

    // Filter cloud items
    val filteredCloudItems = remember(cloudMediaItems.toList(), filterType) {
        cloudMediaItems.filter { item ->
            when (filterType) {
                AlbumFilterType.ALL -> true
                AlbumFilterType.PHOTOS -> item.isImage
                AlbumFilterType.VIDEOS -> item.isVideo
            }
        }
    }

    // Group cloud items by granularity with accurate calendar bucket cache
    val groupedCloudItems = remember(filteredCloudItems, granularity) {
        val titleCache = HashMap<Int, String>()
        filteredCloudItems.groupBy { item ->
            val zdt = java.time.Instant.ofEpochMilli(item.lastModified).atZone(systemZone)
            val year = zdt.year
            val month = zdt.monthValue
            val day = zdt.dayOfMonth
            val bucket = when (granularity) {
                AlbumGranularity.DAY -> year * 10000 + month * 100 + day
                AlbumGranularity.MONTH -> year * 100 + month
                AlbumGranularity.YEAR -> year
            }
            titleCache.getOrPut(bucket) {
                when (granularity) {
                    AlbumGranularity.DAY -> "${year}年${if (month < 10) "0$month" else "$month"}月${if (day < 10) "0$day" else "$day"}日"
                    AlbumGranularity.MONTH -> "${year}年${if (month < 10) "0$month" else "$month"}月"
                    AlbumGranularity.YEAR -> "${year}年"
                }
            }
        }
    }

    // Single Cloud Icon Click Handler (Req 8)
    fun handleSingleCloudIconClick(media: LocalAlbumMedia) {
        if (media.isBackedUp) {
            scope.launch {
                val serverKey = BackupDatabaseHelper.buildServerKey(prefManager.getServerConfig())
                val relPath = dbHelper.getRemotePath(serverKey, media.item.localPath) ?: "SMB远端备份目录"
                snackbarHostState.showSnackbar("该项已成功备份至: $relPath")
            }
            return
        }

        if (singleUploadingItems[media.item.localPath] == true) return

        singleUploadingItems[media.item.localPath] = true
        backupEngine.backupSingleItem(
            context = context,
            item = media.item,
            onProgress = { /* mini progress */ },
            onResult = { success, errorMsg ->
                singleUploadingItems.remove(media.item.localPath)
                if (success) {
                    val idx = localMediaItems.indexOfFirst { it.item.localPath == media.item.localPath }
                    if (idx != -1) {
                        localMediaItems[idx] = localMediaItems[idx].copy(isBackedUp = true)
                    }
                    scope.launch {
                        snackbarHostState.showSnackbar("已成功单项备份: ${media.item.fileName}")
                    }
                } else {
                    scope.launch {
                        snackbarHostState.showSnackbar("单项备份失败: ${errorMsg ?: "未知错误"}")
                    }
                }
            }
        )
    }

    // Batch Download Cloud Items (Req 9, 10 with silent skip)
    fun executeBatchDownloadCloud() {
        val itemsToDownload = cloudMediaItems.filter { it.path in selectedCloudPaths }
        if (itemsToDownload.isEmpty()) return

        scope.launch(Dispatchers.IO) {
            val downloadMgr = DownloadTaskManager.getInstance()
            var skipped = 0
            var downloaded = 0

            TransferForegroundService.start(context, "正在批量下载云端相册")

            for ((index, item) in itemsToDownload.withIndex()) {
                val relativeSub = item.path.removePrefix(serverConfig.remoteBackupFolder.trim().trim('/') + "/").trim('/')
                val parentName = relativeSub.substringBeforeLast('/', "")
                val fileName = item.name

                // Restore to original directory structure: e.g. DCIM/Camera/xxx.jpg
                val targetDir = if (parentName.equals("Camera", ignoreCase = true)) {
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Camera")
                } else if (parentName.isNotEmpty()) {
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), parentName)
                } else {
                    downloadMgr.getDownloadDir(context)
                }

                if (!targetDir.exists()) targetDir.mkdirs()
                val targetFile = File(targetDir, fileName)

                // Silent skip: If identical file already exists on local phone, skip without prompt!
                if (targetFile.exists() && targetFile.length() == item.size) {
                    skipped++
                    continue
                }

                try {
                    smbManager.downloadFile(serverConfig, item.path, targetFile) { read, total ->
                        TransferForegroundService.updateProgress(
                            context,
                            "正在下载: $fileName",
                            "进度: ${index + 1}/${itemsToDownload.size}",
                            if (total > 0) ((read.toFloat() / total) * 100).toInt() else 0,
                            100
                        )
                    }
                    downloaded++
                } catch (e: Exception) {
                    Log.e("AlbumBackupScreen", "Failed to download cloud file $relativeSub", e)
                }
            }

            TransferForegroundService.stop(context)
            withContext(Dispatchers.Main) {
                snackbarHostState.showSnackbar("批量下载完成：成功下载 $downloaded 项，静默跳过已有 $skipped 项")
                isSelectionMode = false
                selectedCloudPaths.clear()
                refreshLocalAlbum(silent = true)
            }
        }
    }

    // Batch Delete Cloud Items
    fun executeBatchDeleteCloud() {
        val itemsToDelete = cloudMediaItems.filter { it.path in selectedCloudPaths }
        if (itemsToDelete.isEmpty()) return

        scope.launch(Dispatchers.IO) {
            var deletedCount = 0
            for (item in itemsToDelete) {
                try {
                    smbManager.deleteFile(serverConfig, item.path)
                    deletedCount++
                } catch (e: Exception) {
                    Log.e("AlbumBackupScreen", "Failed to delete remote file ${item.path}", e)
                }
            }

            withContext(Dispatchers.Main) {
                cloudMediaItems.removeAll { it.path in itemsToDelete.map { i -> i.path } }
                snackbarHostState.showSnackbar("已从 SMB 服务器永久删除 $deletedCount 项")
                isSelectionMode = false
                selectedCloudPaths.clear()
            }
        }
    }

    // Batch Delete Local Items
    fun executeBatchDeleteLocal() {
        val pathsToDelete = selectedLocalPaths.toList()
        if (pathsToDelete.isEmpty()) return

        scope.launch(Dispatchers.IO) {
            var deletedCount = 0
            for (path in pathsToDelete) {
                try {
                    val f = File(path)
                    if (f.exists() && f.delete()) {
                        deletedCount++
                    }
                } catch (e: Exception) {
                    Log.e("AlbumBackupScreen", "Failed to delete local file $path", e)
                }
            }

            withContext(Dispatchers.Main) {
                localMediaItems.removeAll { it.item.localPath in pathsToDelete }
                snackbarHostState.showSnackbar("已从手机本机删除 $deletedCount 项")
                isSelectionMode = false
                selectedLocalPaths.clear()
                refreshLocalAlbum(silent = true)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(BackgroundLight)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // App Bar / Selection Header
            if (isSelectionMode) {
                val selectedCount = if (currentTab == 0) selectedLocalPaths.size else selectedCloudPaths.size
                val currentTotal = if (currentTab == 0) filteredLocalItems.size else filteredCloudItems.size

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            isSelectionMode = false
                            selectedLocalPaths.clear()
                            selectedCloudPaths.clear()
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "取消选择", tint = TextDark)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "已选择 $selectedCount 项",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextDark
                        )
                    }

                    TextButton(
                        onClick = {
                            if (currentTab == 0) {
                                if (selectedLocalPaths.size == filteredLocalItems.size) {
                                    selectedLocalPaths.clear()
                                } else {
                                    selectedLocalPaths.clear()
                                    selectedLocalPaths.addAll(filteredLocalItems.map { it.item.localPath })
                                }
                            } else {
                                if (selectedCloudPaths.size == filteredCloudItems.size) {
                                    selectedCloudPaths.clear()
                                } else {
                                    selectedCloudPaths.clear()
                                    selectedCloudPaths.addAll(filteredCloudItems.map { it.path })
                                }
                            }
                        }
                    ) {
                        Text(
                            text = if (selectedCount == currentTotal && currentTotal > 0) "取消全选" else "全选",
                            color = TechBluePrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "相册备份",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextDark,
                            fontSize = 24.sp
                        )
                        Text(
                            text = "图片与视频资产 • 智能增量防护",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }

                    IconButton(
                        onClick = {
                            if (currentTab == 0) refreshLocalAlbum(silent = false)
                            else refreshCloudAlbum(silent = false)
                        },
                        enabled = !(isRefreshingLocal || isRefreshingCloud)
                    ) {
                        if (isRefreshingLocal || isRefreshingCloud) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = TechBluePrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "重新检测",
                                tint = TechBluePrimary
                            )
                        }
                    }
                }

                // EasePi-style Dual Tabs: 【手机 (本机)】 vs 【云端 (SMB)】
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = SurfaceSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(100.dp))
                                .background(if (currentTab == 0) TechBluePrimary else Color.Transparent)
                                .clickable {
                                    currentTab = 0
                                    isSelectionMode = false
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "手机 (本机)",
                                color = if (currentTab == 0) Color.White else TextDark,
                                fontWeight = if (currentTab == 0) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 14.sp
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(100.dp))
                                .background(if (currentTab == 1) TechBluePrimary else Color.Transparent)
                                .clickable {
                                    currentTab = 1
                                    isSelectionMode = false
                                    if (cloudMediaItems.isEmpty()) {
                                        refreshCloudAlbum(silent = false)
                                    }
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "云端 (SMB)",
                                color = if (currentTab == 1) Color.White else TextDark,
                                fontWeight = if (currentTab == 1) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            // Main Content Area
            if (currentTab == 0) {
                // Tab 0: 手机 (本机)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (!isSelectionMode) {
                        // Overview Card
                        item {
                            AlbumOverviewCard(
                                stats = albumStats,
                                isRunning = backupProgress.isRunning,
                                onStartBackup = {
                                    if (!serverConfig.isConfigured) {
                                        scope.launch { snackbarHostState.showSnackbar("请先在连接设置中配置有效的 SMB 服务器") }
                                        onNavigateToSettings()
                                    } else {
                                        backupEngine.startBackup(context, setOf(BackupCategory.IMAGES, BackupCategory.VIDEOS))
                                    }
                                },
                                onRescan = { refreshLocalAlbum(silent = false) }
                            )
                        }

                        // Real-time Backup Progress Card with Completion & Paused Feedback
                        if (backupProgress.isVisible) {
                            item {
                                AlbumBackupProgressCard(
                                    progress = backupProgress,
                                    onCancel = { backupEngine.cancelBackup() },
                                    onResume = {
                                        if (serverConfig.isConfigured) {
                                            backupEngine.startBackup(context, setOf(BackupCategory.IMAGES, BackupCategory.VIDEOS))
                                        }
                                    },
                                    onDismiss = { backupEngine.dismissProgress() }
                                )
                            }
                        }

                        // Robust Non-Colliding Filter Pill and Dropdown
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Status Pill: [全部 | 未备份 | 已备份]
                                Surface(
                                    shape = RoundedCornerShape(100.dp),
                                    color = SurfaceWhite,
                                    shadowElevation = 1.dp
                                ) {
                                    Row(modifier = Modifier.padding(3.dp)) {
                                        listOf(
                                            AlbumFilterStatus.ALL to "全部",
                                            AlbumFilterStatus.PENDING to "未备份",
                                            AlbumFilterStatus.BACKED_UP to "已备份"
                                        ).forEach { (status, label) ->
                                            val isSelected = filterStatus == status
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(100.dp))
                                                    .background(if (isSelected) TechBluePrimary else Color.Transparent)
                                                    .clickable { filterStatus = status }
                                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = label,
                                                    color = if (isSelected) Color.White else TextDark,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }

                                // Filter Menu Button
                                Box {
                                    Surface(
                                        shape = RoundedCornerShape(100.dp),
                                        color = SurfaceWhite,
                                        shadowElevation = 1.dp,
                                        modifier = Modifier.clickable { showFilterMenu = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Default.FilterList, contentDescription = null, tint = TechBluePrimary, modifier = Modifier.size(16.dp))
                                            Text(
                                                text = "${granularity.title} • ${when (filterType) {
                                                    AlbumFilterType.ALL -> "全部"
                                                    AlbumFilterType.PHOTOS -> "图片"
                                                    AlbumFilterType.VIDEOS -> "视频"
                                                }}",
                                                fontSize = 12.sp,
                                                color = TechBluePrimary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = showFilterMenu,
                                        onDismissRequest = { showFilterMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("全部类型 (图片与视频)") },
                                            onClick = { filterType = AlbumFilterType.ALL; showFilterMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("仅图片") },
                                            onClick = { filterType = AlbumFilterType.PHOTOS; showFilterMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("仅视频") },
                                            onClick = { filterType = AlbumFilterType.VIDEOS; showFilterMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("按日展示") },
                                            onClick = { granularity = AlbumGranularity.DAY; showFilterMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("按月展示") },
                                            onClick = { granularity = AlbumGranularity.MONTH; showFilterMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("按年展示") },
                                            onClick = { granularity = AlbumGranularity.YEAR; showFilterMenu = false }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Grouped Timeline Grid
                    if (filteredLocalItems.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isRefreshingLocal) "正在检测手机相册与备份状态..." else "未找到符合条件的本地照片或视频",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                        }
                    } else {
                        groupedLocalItems.forEach { (groupTitle, itemsInGroup) ->
                            item(key = groupTitle) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp, bottom = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "$groupTitle (${itemsInGroup.size} 项)",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = TextDark
                                        )

                                        if (isSelectionMode) {
                                            val allGroupSelected = itemsInGroup.all { selectedLocalPaths.contains(it.item.localPath) }
                                            TextButton(
                                                onClick = {
                                                    if (allGroupSelected) {
                                                        itemsInGroup.forEach { selectedLocalPaths.remove(it.item.localPath) }
                                                    } else {
                                                        itemsInGroup.forEach {
                                                            if (!selectedLocalPaths.contains(it.item.localPath)) {
                                                                selectedLocalPaths.add(it.item.localPath)
                                                            }
                                                        }
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = if (allGroupSelected) "取消整组" else "全选整组",
                                                    fontSize = 11.sp,
                                                    color = if (allGroupSelected) TextMuted else TechBluePrimary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        } else {
                                            val unbackedItems = itemsInGroup.filter { !it.isBackedUp }.map { it.item }
                                            if (unbackedItems.isNotEmpty()) {
                                                TextButton(
                                                    onClick = {
                                                        if (!serverConfig.isConfigured) {
                                                            scope.launch { snackbarHostState.showSnackbar("请先配置有效 SMB 服务器") }
                                                        } else {
                                                            scope.launch {
                                                                snackbarHostState.showSnackbar("已将 $groupTitle (${unbackedItems.size}项) 加入后台备份队列")
                                                            }
                                                            backupEngine.startBackupItems(context, unbackedItems, "$groupTitle 备份")
                                                        }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                ) {
                                                    Text("备份此组 (${unbackedItems.size})", fontSize = 11.sp, color = TechBluePrimary, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }

                                    // 4-Column Grid
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(4),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(((itemsInGroup.size + 3) / 4 * 96).dp)
                                    ) {
                                        items(itemsInGroup, key = { it.item.localPath }) { media ->
                                            val isSelected = selectedLocalPaths.contains(media.item.localPath)
                                            val isUploading = singleUploadingItems[media.item.localPath] == true

                                            LocalMediaItemCell(
                                                media = media,
                                                isSelected = isSelected,
                                                isSelectionMode = isSelectionMode,
                                                isUploading = isUploading,
                                                onCloudClick = { handleSingleCloudIconClick(media) },
                                                onClick = {
                                                    if (isSelectionMode) {
                                                        if (isSelected) selectedLocalPaths.remove(media.item.localPath)
                                                        else selectedLocalPaths.add(media.item.localPath)
                                                    } else {
                                                        selectedLocalViewerMedia = media
                                                    }
                                                },
                                                onLongClick = {
                                                    if (!isSelectionMode) {
                                                        isSelectionMode = true
                                                        selectedLocalPaths.add(media.item.localPath)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(100.dp))
                    }
                }
            } else {
                // Tab 1: 云端 (SMB)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (!isSelectionMode) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(CircleShape)
                                                    .background(TechBlueContainer),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Default.CloudDone, contentDescription = null, tint = TechBluePrimary)
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column {
                                                Text(
                                                    text = "云端完整媒体库",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = TextDark
                                                )
                                                Text(
                                                    text = "已备份至 SMB 的全量照片与视频 (${cloudMediaItems.size} 项)",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = TextMuted
                                                )
                                            }
                                        }

                                        IconButton(onClick = { refreshCloudAlbum(silent = false) }) {
                                            Icon(Icons.Default.Refresh, contentDescription = "刷新云端", tint = TechBluePrimary)
                                        }
                                    }
                                }
                            }
                        }

                        // Filter Menu for Cloud
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "远端相册列表",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextDark
                                )

                                Box {
                                    Surface(
                                        shape = RoundedCornerShape(100.dp),
                                        color = SurfaceWhite,
                                        shadowElevation = 1.dp,
                                        modifier = Modifier.clickable { showFilterMenu = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Default.FilterList, contentDescription = null, tint = TechBluePrimary, modifier = Modifier.size(16.dp))
                                            Text(
                                                text = "${granularity.title} • ${when (filterType) {
                                                    AlbumFilterType.ALL -> "全部"
                                                    AlbumFilterType.PHOTOS -> "图片"
                                                    AlbumFilterType.VIDEOS -> "视频"
                                                }}",
                                                fontSize = 12.sp,
                                                color = TechBluePrimary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = showFilterMenu,
                                        onDismissRequest = { showFilterMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("全部 (图片与视频)") },
                                            onClick = { filterType = AlbumFilterType.ALL; showFilterMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("仅图片") },
                                            onClick = { filterType = AlbumFilterType.PHOTOS; showFilterMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("仅视频") },
                                            onClick = { filterType = AlbumFilterType.VIDEOS; showFilterMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("按日展示") },
                                            onClick = { granularity = AlbumGranularity.DAY; showFilterMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("按月展示") },
                                            onClick = { granularity = AlbumGranularity.MONTH; showFilterMenu = false }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Cloud Items Timeline
                    if (filteredCloudItems.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isRefreshingCloud) "正在检索 SMB 远端多媒体资产..." else "云端备份目录中暂无相册文件",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                        }
                    } else {
                        groupedCloudItems.forEach { (groupTitle, itemsInGroup) ->
                            item(key = groupTitle) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp, bottom = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "$groupTitle (${itemsInGroup.size} 项)",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = TextDark
                                        )

                                        if (isSelectionMode) {
                                            val allGroupSelected = itemsInGroup.all { selectedCloudPaths.contains(it.path) }
                                            TextButton(
                                                onClick = {
                                                    if (allGroupSelected) {
                                                        itemsInGroup.forEach { selectedCloudPaths.remove(it.path) }
                                                    } else {
                                                        itemsInGroup.forEach {
                                                            if (!selectedCloudPaths.contains(it.path)) {
                                                                selectedCloudPaths.add(it.path)
                                                            }
                                                        }
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = if (allGroupSelected) "取消整组" else "全选整组",
                                                    fontSize = 11.sp,
                                                    color = if (allGroupSelected) TextMuted else TechBluePrimary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }

                                    // 4-Column Grid for Cloud items
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(4),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(((itemsInGroup.size + 3) / 4 * 96).dp)
                                    ) {
                                        items(itemsInGroup, key = { it.path }) { cloudItem ->
                                            val isSelected = selectedCloudPaths.contains(cloudItem.path)

                                            CloudMediaItemCell(
                                                item = cloudItem,
                                                serverConfig = serverConfig,
                                                isSelected = isSelected,
                                                isSelectionMode = isSelectionMode,
                                                onClick = {
                                                    if (isSelectionMode) {
                                                        if (isSelected) selectedCloudPaths.remove(cloudItem.path)
                                                        else selectedCloudPaths.add(cloudItem.path)
                                                    } else {
                                                        selectedCloudViewerMedia = cloudItem
                                                    }
                                                },
                                                onLongClick = {
                                                    if (!isSelectionMode) {
                                                        isSelectionMode = true
                                                        selectedCloudPaths.add(cloudItem.path)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(100.dp))
                    }
                }
            }
        }

        // Floating Bottom Multi-Select Action Bar (Req 10)
        AnimatedVisibility(
            visible = isSelectionMode,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                shape = RoundedCornerShape(22.dp),
                color = SurfaceWhite,
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    val isLocalTab = (currentTab == 0)
                    val selectedCount = if (isLocalTab) selectedLocalPaths.size else selectedCloudPaths.size
                    val selectedTotalBytes = if (isLocalTab) {
                        localMediaItems.filter { it.item.localPath in selectedLocalPaths }.sumOf { it.item.size }
                    } else {
                        cloudMediaItems.filter { it.path in selectedCloudPaths }.sumOf { it.size }
                    }
                    val totalDisplayCount = if (isLocalTab) filteredLocalItems.size else filteredCloudItems.size
                    val isAllSelected = (selectedCount > 0 && selectedCount == totalDisplayCount)

                    // Header row: Selected items count, size & Select All toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "已选 $selectedCount 项 (共 ${formatBytes(selectedTotalBytes)})",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextDark
                        )

                        TextButton(
                            onClick = {
                                if (isLocalTab) {
                                    if (isAllSelected) {
                                        selectedLocalPaths.clear()
                                    } else {
                                        selectedLocalPaths.clear()
                                        selectedLocalPaths.addAll(filteredLocalItems.map { it.item.localPath })
                                    }
                                } else {
                                    if (isAllSelected) {
                                        selectedCloudPaths.clear()
                                    } else {
                                        selectedCloudPaths.clear()
                                        selectedCloudPaths.addAll(filteredCloudItems.map { it.path })
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = if (isAllSelected) "取消全选" else "全选所有 ($totalDisplayCount)",
                                fontSize = 12.sp,
                                color = TechBluePrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isLocalTab) {
                            // Local actions: [备份所选] & [删除本地]
                            Button(
                                onClick = {
                                    val selectedItems = localMediaItems.filter { it.item.localPath in selectedLocalPaths }.map { it.item }
                                    if (selectedItems.isNotEmpty()) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("已启动所选 ${selectedItems.size} 项的增量备份")
                                        }
                                        backupEngine.startBackupItems(context, selectedItems, "所选 ${selectedItems.size} 项备份")
                                        isSelectionMode = false
                                        selectedLocalPaths.clear()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = TechBluePrimary),
                                enabled = selectedLocalPaths.isNotEmpty()
                            ) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("备份所选 (${selectedLocalPaths.size})")
                            }

                            Button(
                                onClick = { showDeleteConfirmDialog = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                                enabled = selectedLocalPaths.isNotEmpty()
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("删除本地")
                            }
                        } else {
                            // Cloud actions: [批量下载] & [删除云端]
                            Button(
                                onClick = { executeBatchDownloadCloud() },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = TechBluePrimary),
                                enabled = selectedCloudPaths.isNotEmpty()
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("下载 (${selectedCloudPaths.size})")
                            }

                            Button(
                                onClick = { showDeleteConfirmDialog = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                                enabled = selectedCloudPaths.isNotEmpty()
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("删除云端")
                            }
                        }
                    }
                }
            }
        }
    }

    // High-Visibility Delete Confirmation Dialog
    if (showDeleteConfirmDialog) {
        val isCloud = (currentTab == 1)
        val count = if (isCloud) selectedCloudPaths.size else selectedLocalPaths.size
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = {
                Text(
                    text = if (isCloud) "永久删除云端项目？" else "删除手机本地项目？",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isCloud)
                        "确定要从 SMB 远端服务器中永久删除这 $count 项文件吗？此操作无法撤销。"
                    else
                        "确定要从手机本地相册中删除这 $count 项文件吗？"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmDialog = false
                        if (isCloud) executeBatchDeleteCloud()
                        else executeBatchDeleteLocal()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) {
                    Text("确认删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    // Media Viewer Dialog for Local Media
    selectedLocalViewerMedia?.let { media ->
        LocalMediaViewerDialog(
            media = media,
            onDismiss = { selectedLocalViewerMedia = null }
        )
    }

    // Media Viewer Dialog for Cloud Media
    selectedCloudViewerMedia?.let { item ->
        CloudMediaViewerDialog(
            item = item,
            serverConfig = serverConfig,
            onDismiss = { selectedCloudViewerMedia = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LocalMediaItemCell(
    media: LocalAlbumMedia,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isUploading: Boolean,
    onCloudClick: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val file = remember(media.item.localPath) { File(media.item.localPath) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceSubtle)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(file)
                    .size(320, 320)
                    .crossfade(true)
                    .build(),
                contentDescription = media.item.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Video indicator at bottom-left
            if (media.item.category == BackupCategory.VIDEOS) {
                Box(
                    modifier = Modifier
                        .padding(4.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .align(Alignment.BottomStart),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "视频",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Cloud Status Badge at top-right (Clickable as per Req 8)
            Box(
                modifier = Modifier
                    .padding(4.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        if (media.isBackedUp) SuccessGreen else Color.Black.copy(alpha = 0.55f)
                    )
                    .clickable { onCloudClick() }
                    .align(Alignment.TopEnd),
                contentAlignment = Alignment.Center
            ) {
                if (isUploading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                } else {
                    Icon(
                        imageVector = if (media.isBackedUp) Icons.Default.Check else Icons.Default.CloudQueue,
                        contentDescription = if (media.isBackedUp) "已备份" else "点击单项备份",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            // Checkbox Overlay in Selection Mode
            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (isSelected) TechBluePrimary.copy(alpha = 0.35f) else Color.Transparent)
                ) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(
                            checkedColor = TechBluePrimary,
                            uncheckedColor = Color.White
                        ),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(2.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CloudMediaItemCell(
    item: SmbFileItem,
    serverConfig: com.fur.fursmb.data.model.SmbServerConfig,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val streamUrl = remember(item.path) {
        SmbStreamProxy.getInstance().getStreamUrl(serverConfig, item.path)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceSubtle)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(streamUrl)
                    .size(320, 320)
                    .crossfade(true)
                    .build(),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Video indicator at bottom-left
            if (item.isVideo) {
                Box(
                    modifier = Modifier
                        .padding(4.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .align(Alignment.BottomStart),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "视频",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Cloud Done Badge at top-right
            Box(
                modifier = Modifier
                    .padding(4.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(TechBluePrimary.copy(alpha = 0.85f))
                    .align(Alignment.TopEnd),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CloudDone,
                    contentDescription = "云端保存",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }

            // Checkbox Overlay in Selection Mode
            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (isSelected) TechBluePrimary.copy(alpha = 0.35f) else Color.Transparent)
                ) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(
                            checkedColor = TechBluePrimary,
                            uncheckedColor = Color.White
                        ),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(2.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun LocalMediaViewerDialog(
    media: LocalAlbumMedia,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val file = remember(media.item.localPath) { File(media.item.localPath) }
    val isVideo = media.item.category == BackupCategory.VIDEOS

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White)
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = media.item.fileName,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (media.isBackedUp) "已备份到 SMB" else "待备份至 SMB",
                            color = if (media.isBackedUp) SuccessGreen else Color(0xFFFFB74D),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    IconButton(
                        onClick = {
                            try {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, if (isVideo) "video/*" else "image/*")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Log.w("AlbumBackupScreen", "Failed to launch intent", e)
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "外部打开", tint = Color.White)
                    }
                }

                // Media Content
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (isVideo) {
                        AdvancedVideoPlayer(
                            streamUrl = Uri.fromFile(file).toString(),
                            title = media.item.fileName,
                            onClose = onDismiss
                        )
                    } else {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(file)
                                .crossfade(true)
                                .build(),
                            contentDescription = media.item.fileName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CloudMediaViewerDialog(
    item: SmbFileItem,
    serverConfig: com.fur.fursmb.data.model.SmbServerConfig,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val streamUrl = remember(item.path) {
        SmbStreamProxy.getInstance().getStreamUrl(serverConfig, item.path)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White)
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = item.name,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "远端 SMB 媒体文件 • ${item.formattedSize}",
                            color = TechBlueSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    IconButton(
                        onClick = {
                            try {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(streamUrl), if (item.isVideo) "video/*" else "image/*")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (ignored: Exception) {}
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "外部打开", tint = Color.White)
                    }
                }

                // Media Display
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.isVideo) {
                        AdvancedVideoPlayer(
                            streamUrl = streamUrl,
                            title = item.name,
                            onClose = onDismiss
                        )
                    } else {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(streamUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = item.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AlbumOverviewCard(
    stats: AlbumBackupStats,
    isRunning: Boolean,
    onStartBackup: () -> Unit,
    onRescan: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(TechBlueContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = null,
                            tint = TechBluePrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "全部相册与视频",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextDark
                        )
                        Text(
                            text = "共 ${stats.totalCount} 项媒体资产",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = if (stats.pendingCount == 0 && stats.totalCount > 0) SuccessGreenContainer else TechBlueContainer
                ) {
                    Text(
                        text = if (stats.pendingCount == 0 && stats.totalCount > 0) "已全部安全备份" else "待备份 ${stats.pendingCount} 项",
                        color = if (stats.pendingCount == 0 && stats.totalCount > 0) SuccessGreen else TechBluePrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Progress bar
            val progressRatio = if (stats.totalCount > 0) stats.backedUpCount.toFloat() / stats.totalCount else 0f
            LinearProgressIndicator(
                progress = { progressRatio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = TechBluePrimary,
                trackColor = SurfaceSubtle
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Stats grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(text = "已备份", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Text(
                        text = "${stats.backedUpCount} 项",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = SuccessGreen
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "未备份", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Text(
                        text = "${stats.pendingCount} 项",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (stats.pendingCount > 0) TechBluePrimary else TextMuted
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(text = "总容量", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Text(
                        text = formatBytes(stats.totalBytes),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextDark
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onStartBackup,
                    enabled = !isRunning && stats.pendingCount > 0,
                    shape = RoundedCornerShape(100.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TechBluePrimary),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isRunning) "备份进行中..." else "一键极速备份")
                }

                OutlinedButton(
                    onClick = onRescan,
                    enabled = !isRunning,
                    shape = RoundedCornerShape(100.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TechBluePrimary)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("重新检测")
                }
            }
        }
    }
}

@Composable
fun AlbumBackupProgressCard(
    progress: com.fur.fursmb.data.model.BackupProgress,
    onCancel: () -> Unit,
    onResume: () -> Unit = {},
    onDismiss: () -> Unit = {}
) {
    val containerColor = when {
        progress.isCompleted -> SuccessGreenContainer
        progress.isPaused -> Color(0xFFFFF3E0)
        else -> TechBlueContainer
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            when {
                progress.isCompleted -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "相册备份完成",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = SuccessGreen
                            )
                        }

                        TextButton(
                            onClick = onDismiss,
                            colors = ButtonDefaults.textButtonColors(contentColor = TextDark)
                        ) {
                            Text("知道了", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = progress.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextDark,
                        lineHeight = 18.sp
                    )
                }

                progress.isPaused -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CloudSync, contentDescription = null, tint = Color(0xFFE65100), modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "网络中断，备份已暂停",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE65100)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = progress.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextDark
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onCancel,
                            colors = ButtonDefaults.textButtonColors(contentColor = TextMuted)
                        ) {
                            Text("取消", fontSize = 12.sp)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onResume,
                            colors = ButtonDefaults.buttonColors(containerColor = TechBluePrimary),
                            shape = RoundedCornerShape(100.dp)
                        ) {
                            Text("继续重试", fontSize = 12.sp)
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.5.dp,
                                color = TechBluePrimary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "正在极速备份中...",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TechBlueOnContainer
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = SurfaceWhite.copy(alpha = 0.8f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Speed, contentDescription = null, tint = TechBluePrimary, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = progress.formattedSpeed,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TechBluePrimary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LinearProgressIndicator(
                        progress = { progress.progressPercentage },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = TechBluePrimary,
                        trackColor = SurfaceWhite.copy(alpha = 0.5f)
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = progress.currentFileName.ifEmpty { progress.message },
                            style = MaterialTheme.typography.bodySmall,
                            color = TechBlueOnContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        TextButton(
                            onClick = onCancel,
                            colors = ButtonDefaults.textButtonColors(contentColor = ErrorRed)
                        ) {
                            Text("取消", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.getDefault(), "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.getDefault(), "%.1f MB", mb)
    }
}

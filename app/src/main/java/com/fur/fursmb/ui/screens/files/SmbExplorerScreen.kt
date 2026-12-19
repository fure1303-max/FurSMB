package com.fur.fursmb.ui.screens.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fur.fursmb.core.download.DownloadTaskManager
import com.fur.fursmb.core.download.DownloadTaskState
import com.fur.fursmb.core.smb.SmbManager
import com.fur.fursmb.core.smb.SmbStreamProxy
import com.fur.fursmb.data.local.CacheManager
import com.fur.fursmb.data.local.PreferenceManager
import com.fur.fursmb.data.model.SmbFileItem
import com.fur.fursmb.ui.screens.gallery.MediaViewerDialog
import com.fur.fursmb.ui.theme.BackgroundLight
import com.fur.fursmb.ui.theme.ErrorRed
import com.fur.fursmb.ui.theme.SuccessGreen
import com.fur.fursmb.ui.theme.SurfaceSubtle
import com.fur.fursmb.ui.theme.SurfaceWhite
import com.fur.fursmb.ui.theme.TechBlueContainer
import com.fur.fursmb.ui.theme.TechBlueOnContainer
import com.fur.fursmb.ui.theme.TechBluePrimary
import com.fur.fursmb.ui.theme.TechBlueSecondary
import com.fur.fursmb.ui.theme.TextDark
import com.fur.fursmb.ui.theme.TextMuted
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

data class UploadBatchProgress(
    val isRunning: Boolean = false,
    val totalFiles: Int = 0,
    val currentIndex: Int = 0,
    val currentFileName: String = "",
    val currentFileWritten: Long = 0L,
    val currentFileTotal: Long = 0L,
    val speedBytesPerSec: Long = 0L
) {
    val progressFraction: Float
        get() = if (currentFileTotal > 0) (currentFileWritten.toFloat() / currentFileTotal).coerceIn(0f, 1f) else 0f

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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmbExplorerScreen(
    snackbarHostState: SnackbarHostState
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefManager = remember { PreferenceManager.getInstance(context) }
    val cacheManager = remember { CacheManager.getInstance(context) }
    val smbManager = remember { SmbManager.getInstance() }
    val streamProxy = remember { SmbStreamProxy.getInstance() }
    val downloadManager = remember { DownloadTaskManager.getInstance() }

    val downloadState by downloadManager.downloadState.collectAsState()
    var serverConfig by remember { mutableStateOf(prefManager.getServerConfig()) }

    var currentPath by remember { mutableStateOf("") }
    var filesList by remember { mutableStateOf<List<SmbFileItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }

    // FAB menu state
    var showFabMenu by remember { mutableStateOf(false) }

    // Upload state
    var uploadBatchProgress by remember { mutableStateOf(UploadBatchProgress()) }
    var uploadJob by remember { mutableStateOf<Job?>(null) }

    // Dialog states
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    var itemToRename by remember { mutableStateOf<SmbFileItem?>(null) }
    var renameNewName by remember { mutableStateOf("") }

    var itemToDelete by remember { mutableStateOf<SmbFileItem?>(null) }
    var selectedMediaItem by remember { mutableStateOf<SmbFileItem?>(null) }

    fun loadDirectory(path: String, forceRefresh: Boolean = false) {
        if (!serverConfig.isConfigured) return

        // SWR: Instantly show cached directory listing if available
        if (!forceRefresh) {
            val cached = cacheManager.getDirectoryListing(path)
            if (cached != null) {
                filesList = cached
            }
        }

        scope.launch {
            isLoading = true
            streamProxy.setServerConfig(serverConfig)
            streamProxy.ensureStarted()
            try {
                val items = smbManager.listFiles(serverConfig, path)
                filesList = items
                cacheManager.saveDirectoryListing(path, items)
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("加载失败: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val latest = prefManager.getServerConfig()
                if (latest != serverConfig) {
                    serverConfig = latest
                    loadDirectory(currentPath, forceRefresh = true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Multi-file document picker launcher
    val multiFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            if (!serverConfig.isConfigured) {
                scope.launch {
                    snackbarHostState.showSnackbar("请先在连接设置中配置有效的 SMB 服务器")
                }
                return@rememberLauncherForActivityResult
            }

            uploadJob = scope.launch {
                val totalCount = uris.size
                uploadBatchProgress = UploadBatchProgress(
                    isRunning = true,
                    totalFiles = totalCount,
                    currentIndex = 1
                )

                var lastSpeedCheck = System.currentTimeMillis()
                var bytesSinceLastCheck = 0L
                var currentSpeed = 0L

                var successCount = 0
                for ((idx, uri) in uris.withIndex()) {
                    val (fileName, fileSize) = getFileMetaFromUri(context, uri)
                    val targetRemotePath = if (currentPath.isEmpty()) fileName else "$currentPath/$fileName"

                    uploadBatchProgress = uploadBatchProgress.copy(
                        currentIndex = idx + 1,
                        currentFileName = fileName,
                        currentFileTotal = fileSize,
                        currentFileWritten = 0L
                    )

                    var fileWrittenBytes = 0L
                    try {
                        context.contentResolver.openInputStream(uri)?.use { inputStream ->
                            smbManager.uploadStream(
                                config = serverConfig,
                                inputStream = inputStream,
                                totalSize = fileSize,
                                remotePath = targetRemotePath
                            ) { written, total ->
                                val delta = written - fileWrittenBytes
                                fileWrittenBytes = written
                                bytesSinceLastCheck += delta

                                val now = System.currentTimeMillis()
                                val elapsed = now - lastSpeedCheck
                                if (elapsed >= 500) {
                                    currentSpeed = (bytesSinceLastCheck * 1000L) / elapsed
                                    bytesSinceLastCheck = 0L
                                    lastSpeedCheck = now
                                }

                                uploadBatchProgress = uploadBatchProgress.copy(
                                    currentFileWritten = written,
                                    currentFileTotal = total,
                                    speedBytesPerSec = currentSpeed
                                )
                            }
                        }
                        successCount++
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) {
                            snackbarHostState.showSnackbar("批量上传已取消")
                            throw e
                        }
                        snackbarHostState.showSnackbar("上传 $fileName 失败: ${e.message}")
                    }
                }

                uploadBatchProgress = UploadBatchProgress()
                snackbarHostState.showSnackbar("批量上传完成: 成功 $successCount / $totalCount 个文件")
                // Refresh folder
                loadDirectory(currentPath, forceRefresh = true)
            }
        }
    }

    // Step-by-step BackHandler
    BackHandler(enabled = currentPath.isNotEmpty()) {
        val parent = currentPath.substringBeforeLast('/', "")
        currentPath = parent
    }

    LaunchedEffect(currentPath) {
        loadDirectory(currentPath)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundLight)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            // Top Header Title
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "文件管理",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextDark,
                        fontSize = 24.sp
                    )
                    Text(
                        text = "浏览 SMB 远端文件与即时下载",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }

                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = TechBluePrimary
                    )
                }
            }

            // Breadcrumb Navigation & Action Toolbar
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (currentPath.isNotEmpty()) {
                                val parent = currentPath.substringBeforeLast('/', "")
                                currentPath = parent
                            }
                        },
                        enabled = currentPath.isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回上级",
                            tint = if (currentPath.isNotEmpty()) TechBluePrimary else TextMuted
                        )
                    }

                    Text(
                        text = if (currentPath.isEmpty()) "/ (根目录)" else "/$currentPath",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(onClick = { loadDirectory(currentPath, forceRefresh = true) }, enabled = !isLoading) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新", tint = TechBluePrimary)
                    }
                }
            }

            // Real-time Upload Progress Card
            if (uploadBatchProgress.isRunning) {
                UploadProgressCard(
                    progress = uploadBatchProgress,
                    onCancel = {
                        uploadJob?.cancel()
                        uploadBatchProgress = UploadBatchProgress()
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Real-time Download Progress Card
            if (downloadState.isRunning || downloadState.isCompleted || downloadState.errorMessage != null) {
                DownloadProgressCard(
                    state = downloadState,
                    onCancel = { downloadManager.cancelDownload() },
                    onOpenFile = { file -> downloadManager.openFileInSystem(context, file) },
                    onOpenFolder = { folder -> downloadManager.openFolderInSystem(context, folder) },
                    onDismiss = { downloadManager.dismissState() }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            // File Listing
            if (isLoading && filesList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = TechBluePrimary)
                }
            } else if (filesList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (!serverConfig.isConfigured) "请先在连接设置中配置 SMB 主机" else "当前文件夹为空",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filesList, key = { it.path }) { item ->
                        SmbFileRow(
                            item = item,
                            onClick = {
                                if (item.isDirectory) {
                                    currentPath = item.path
                                } else if (item.isMedia) {
                                    selectedMediaItem = item
                                }
                            },
                            onRename = {
                                itemToRename = item
                                renameNewName = item.name
                            },
                            onDelete = {
                                itemToDelete = item
                            },
                            onDownload = {
                                if (serverConfig.isConfigured) {
                                    downloadManager.startDownload(context, serverConfig, item.path, item.name)
                                }
                            }
                        )
                    }

                    item {
                        Spacer(modifier = Modifier.height(96.dp))
                    }
                }
            }
        }

        // Bottom-Right Floating Action Button (FAB)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 24.dp)
        ) {
            FloatingActionButton(
                onClick = { showFabMenu = true },
                containerColor = TechBluePrimary,
                contentColor = Color.White,
                shape = CircleShape
            ) {
                Icon(Icons.Default.Add, contentDescription = "操作", modifier = Modifier.size(28.dp))
            }

            DropdownMenu(
                expanded = showFabMenu,
                onDismissRequest = { showFabMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("上传文件 (支持多选)") },
                    leadingIcon = {
                        Icon(Icons.Default.UploadFile, contentDescription = null, tint = TechBluePrimary)
                    },
                    onClick = {
                        showFabMenu = false
                        multiFilePicker.launch("*/*")
                    }
                )
                DropdownMenuItem(
                    text = { Text("新建文件夹") },
                    leadingIcon = {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, tint = TechBluePrimary)
                    },
                    onClick = {
                        showFabMenu = false
                        showNewFolderDialog = true
                    }
                )
            }
        }
    }

    // New Folder Dialog
    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("新建文件夹") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("文件夹名称") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newFolderName.isNotBlank()) {
                            scope.launch {
                                val targetPath = if (currentPath.isEmpty()) newFolderName.trim() else "$currentPath/${newFolderName.trim()}"
                                smbManager.createDirectory(serverConfig, targetPath)
                                showNewFolderDialog = false
                                newFolderName = ""
                                loadDirectory(currentPath, forceRefresh = true)
                            }
                        }
                    },
                    shape = RoundedCornerShape(100.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TechBluePrimary)
                ) {
                    Text("创建")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    // Rename Dialog
    itemToRename?.let { item ->
        AlertDialog(
            onDismissRequest = { itemToRename = null },
            title = { Text("重命名") },
            text = {
                OutlinedTextField(
                    value = renameNewName,
                    onValueChange = { renameNewName = it },
                    label = { Text("新名称") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameNewName.isNotBlank() && renameNewName != item.name) {
                            scope.launch {
                                val parent = item.path.substringBeforeLast('/', "")
                                val newPath = if (parent.isEmpty()) renameNewName.trim() else "$parent/${renameNewName.trim()}"
                                try {
                                    smbManager.rename(serverConfig, item.path, newPath)
                                    snackbarHostState.showSnackbar("重命名成功")
                                    itemToRename = null
                                    loadDirectory(currentPath, forceRefresh = true)
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("重命名失败: ${e.message}")
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(100.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TechBluePrimary)
                ) {
                    Text("确认")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToRename = null }) {
                    Text("取消")
                }
            }
        )
    }

    // Delete Confirmation Dialog
    itemToDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("确认删除") },
            text = { Text("确定要删除远端 ${if (item.isDirectory) "文件夹" else "文件"} \"${item.name}\" 吗？此操作无法撤销。") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                if (item.isDirectory) {
                                    smbManager.deleteDirectory(serverConfig, item.path)
                                } else {
                                    smbManager.deleteFile(serverConfig, item.path)
                                }
                                snackbarHostState.showSnackbar("已删除 ${item.name}")
                                itemToDelete = null
                                loadDirectory(currentPath, forceRefresh = true)
                            } catch (e: Exception) {
                                snackbarHostState.showSnackbar("删除失败: ${e.message}")
                            }
                        }
                    },
                    shape = RoundedCornerShape(100.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) {
                    Text("删除", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("取消")
                }
            }
        )
    }

    // Media Viewer
    selectedMediaItem?.let { item ->
        MediaViewerDialog(
            item = item,
            streamUrl = streamProxy.getStreamUrl(item.path),
            onDismiss = { selectedMediaItem = null },
            onDownload = {
                if (serverConfig.isConfigured) {
                    downloadManager.startDownload(context, serverConfig, item.path, item.name)
                }
            }
        )
    }
}

@Composable
fun UploadProgressCard(
    progress: UploadBatchProgress,
    onCancel: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = TechBlueContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = TechBluePrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "正在上传 (${progress.currentIndex}/${progress.totalFiles})",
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
                progress = { progress.progressFraction },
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
                    text = progress.currentFileName,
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
                    Text("取消上传", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun DownloadProgressCard(
    state: DownloadTaskState,
    onCancel: () -> Unit,
    onOpenFile: (java.io.File) -> Unit,
    onOpenFolder: (java.io.File) -> Unit,
    onDismiss: () -> Unit
) {
    val isError = state.errorMessage != null
    val containerColor = when {
        isError -> Color(0xFFFFEBEE)
        state.isCompleted -> Color(0xFFE8F5E9)
        else -> TechBlueContainer
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            if (isError) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            tint = ErrorRed,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "下载未完成: ${state.fileName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = ErrorRed,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = state.errorMessage ?: "下载异常",
                                style = MaterialTheme.typography.bodySmall,
                                color = ErrorRed,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(contentColor = ErrorRed)
                    ) {
                        Text("关闭", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else if (state.isCompleted) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "下载完成: ${state.fileName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1B5E20),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "已保存至: Download/FurSMB/",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF2E7D32)
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { state.localFile?.let { onOpenFile(it) } },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(100.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen)
                    ) {
                        Text("打开文件", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = { state.localFile?.parentFile?.let { onOpenFolder(it) } },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(100.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = SuccessGreen)
                    ) {
                        Text("查看目录", fontSize = 12.sp)
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭", tint = TextMuted)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TechBluePrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "正在下载: ${state.fileName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = TechBlueOnContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                                text = state.formattedSpeed,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = TechBluePrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                LinearProgressIndicator(
                    progress = { state.progress },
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
                        text = "${state.formattedDownloaded} / ${state.formattedTotal}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TechBlueOnContainer
                    )

                    TextButton(
                        onClick = onCancel,
                        colors = ButtonDefaults.textButtonColors(contentColor = ErrorRed)
                    ) {
                        Text("取消下载", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun SmbFileRow(
    item: SmbFileItem,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDownload: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val icon: ImageVector = when {
        item.isDirectory -> Icons.Default.Folder
        item.isImage -> Icons.Default.Image
        item.isVideo -> Icons.Default.VideoLibrary
        item.isAudio -> Icons.Default.AudioFile
        item.isDocument -> Icons.Default.Description
        item.isArchive -> Icons.Default.Archive
        else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }

    val iconTint: Color = when {
        item.isDirectory -> TechBluePrimary
        item.isImage -> Color(0xFF1E88E5)
        item.isVideo -> Color(0xFFE53935)
        item.isAudio -> Color(0xFFFB8C00)
        else -> TechBlueSecondary
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(SurfaceSubtle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = TextDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (item.isDirectory) "文件夹 • ${item.formattedDate}" else "${item.formattedSize} • ${item.formattedDate}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "更多选项", tint = TextMuted)
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (!item.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("下载到手机") },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null, tint = TechBluePrimary) },
                            onClick = {
                                menuExpanded = false
                                onDownload()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("重命名") },
                        leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null, tint = TechBluePrimary) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("删除", color = ErrorRed) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = ErrorRed) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

private fun getFileMetaFromUri(context: Context, uri: Uri): Pair<String, Long> {
    var name = "upload_${System.currentTimeMillis()}"
    var size = 0L
    try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIndex != -1) name = cursor.getString(nameIndex) ?: name
                if (sizeIndex != -1) size = cursor.getLong(sizeIndex)
            }
        }
    } catch (ignored: Exception) {}
    return Pair(name, size)
}

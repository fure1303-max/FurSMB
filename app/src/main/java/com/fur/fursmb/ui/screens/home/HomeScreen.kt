package com.fur.fursmb.ui.screens.home

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateMapOf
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
import com.fur.fursmb.core.backup.IncrementalBackupEngine
import com.fur.fursmb.core.backup.LocalMediaScanner
import com.fur.fursmb.core.smb.SmbManager
import com.fur.fursmb.data.local.CacheManager
import com.fur.fursmb.data.local.PreferenceManager
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.data.model.BackupProgress
import com.fur.fursmb.data.model.SmbServerConfig
import com.fur.fursmb.ui.theme.BackgroundLight
import com.fur.fursmb.ui.theme.ErrorRed
import com.fur.fursmb.ui.theme.SuccessGreen
import com.fur.fursmb.ui.theme.SuccessGreenContainer
import com.fur.fursmb.ui.theme.SurfaceSubtle
import com.fur.fursmb.ui.theme.SurfaceWhite
import com.fur.fursmb.ui.theme.TailscalePurple
import com.fur.fursmb.ui.theme.TailscalePurpleContainer
import com.fur.fursmb.ui.theme.TechBlueContainer
import com.fur.fursmb.ui.theme.TechBlueOnContainer
import com.fur.fursmb.ui.theme.TechBluePrimary
import com.fur.fursmb.ui.theme.TechBlueSecondary
import com.fur.fursmb.ui.theme.TextDark
import com.fur.fursmb.ui.theme.TextMuted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

// 4 Focused Categories for Home Screen
val HOME_CATEGORIES = listOf(
    BackupCategory.DOCUMENTS,
    BackupCategory.AUDIO,
    BackupCategory.APKS,
    BackupCategory.ARCHIVES
)

@Composable
fun HomeScreen(
    snackbarHostState: SnackbarHostState,
    onNavigateToSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefManager = remember { PreferenceManager.getInstance(context) }
    val cacheManager = remember { CacheManager.getInstance(context) }
    val backupEngine = remember { IncrementalBackupEngine.getInstance() }
    val localScanner = remember { LocalMediaScanner() }
    val smbManager = remember { SmbManager.getInstance() }

    var serverConfig by remember { mutableStateOf(prefManager.getServerConfig()) }
    val backupProgress by backupEngine.progress.collectAsState()

    // SWR Cache: Initialize immediately with cached category stats (0-second render)
    val categoryStats = remember {
        mutableStateMapOf<BackupCategory, Pair<Int, Long>>().apply {
            putAll(cacheManager.getCategoryStats())
        }
    }

    var isScanningLocal by remember { mutableStateOf(false) }
    var connectionStatusText by remember { mutableStateOf<String?>(null) }
    var isTestingConnection by remember { mutableStateOf(false) }

    fun refreshStats() {
        scope.launch {
            isScanningLocal = true
            serverConfig = prefManager.getServerConfig()
            val freshStats = withContext(Dispatchers.IO) {
                val map = mutableMapOf<BackupCategory, Pair<Int, Long>>()
                for (cat in HOME_CATEGORIES) {
                    val items = localScanner.scanCategory(context, cat)
                    val totalBytes = items.sumOf { it.size }
                    map[cat] = Pair(items.size, totalBytes)
                }
                map
            }
            categoryStats.putAll(freshStats)
            cacheManager.saveCategoryStats(categoryStats.toMap())
            isScanningLocal = false
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val latest = prefManager.getServerConfig()
                if (latest != serverConfig) {
                    serverConfig = latest
                    refreshStats()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        refreshStats()
    }

    LaunchedEffect(backupProgress.isRunning) {
        if (!backupProgress.isRunning && backupProgress.processedCount > 0) {
            refreshStats()
        }
    }

    // Auto-dismiss completed card after 6 seconds with completion snackbar
    LaunchedEffect(backupProgress.isCompleted) {
        if (backupProgress.isCompleted) {
            snackbarHostState.showSnackbar(backupProgress.message.ifEmpty { "增量备份已顺利完成！" })
            kotlinx.coroutines.delay(6000)
            backupEngine.dismissProgress()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundLight)
    ) {
        // Top App Bar / Title
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "备份中心",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextDark,
                    fontSize = 24.sp
                )
                Text(
                    text = "文档 • 音频 • 安装包 • 压缩包",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    fontSize = 12.sp
                )
            }

            IconButton(
                onClick = { refreshStats() },
                enabled = !isScanningLocal
            ) {
                if (isScanningLocal) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = TechBluePrimary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "刷新本地扫描",
                        tint = TechBluePrimary
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Server Connection Status Banner
            item {
                ServerStatusCard(
                    config = serverConfig,
                    isTesting = isTestingConnection,
                    testResult = connectionStatusText,
                    onTestConnection = {
                        scope.launch {
                            isTestingConnection = true
                            val res = smbManager.testConnection(serverConfig)
                            isTestingConnection = false
                            connectionStatusText = if (res.isSuccess) "连接畅通" else "连接失败"
                            snackbarHostState.showSnackbar(res.getOrElse { "连接失败: ${it.message}" })
                        }
                    },
                    onConfigure = onNavigateToSettings
                )
            }

            // Real-time Backup Progress Card with Completion & Paused Feedback
            if (backupProgress.isVisible) {
                item {
                    BackupProgressCard(
                        progress = backupProgress,
                        onCancel = { backupEngine.cancelBackup() },
                        onResume = {
                            if (serverConfig.isConfigured) {
                                backupEngine.startBackup(context, HOME_CATEGORIES.toSet())
                            }
                        },
                        onDismiss = { backupEngine.dismissProgress() }
                    )
                }
            }

            // Prominent "One-Click Backup 4 Categories" Section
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
                            .padding(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "一键增量备份 (4项资产)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextDark,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "智能比对跳过重复文件，增量归档文档、音频、安装包与压缩包",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = {
                                if (!serverConfig.isConfigured) {
                                    scope.launch { snackbarHostState.showSnackbar("请先在设置中配置 SMB 主机与共享文件夹") }
                                    onNavigateToSettings()
                                } else {
                                    backupEngine.startBackup(context, HOME_CATEGORIES.toSet())
                                }
                            },
                            enabled = !backupProgress.isRunning,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(100.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TechBluePrimary,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (backupProgress.isRunning) "备份任务执行中..." else "立即增量备份",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Section Header
            item {
                Text(
                    text = "分类资产管理",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextDark,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }

            // 4 Category Cards
            items(HOME_CATEGORIES) { category ->
                val stats = categoryStats[category] ?: Pair(0, 0L)
                CategoryBackupCard(
                    category = category,
                    fileCount = stats.first,
                    totalBytes = stats.second,
                    isBackingUp = backupProgress.isRunning && backupProgress.currentCategory == category,
                    onBackupClick = {
                        if (!serverConfig.isConfigured) {
                            scope.launch { snackbarHostState.showSnackbar("请先配置 SMB 服务器") }
                            onNavigateToSettings()
                        } else {
                            backupEngine.startBackup(context, setOf(category))
                        }
                    }
                )
            }

            item {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }
}

@Composable
fun ServerStatusCard(
    config: SmbServerConfig,
    isTesting: Boolean,
    testResult: String?,
    onTestConnection: () -> Unit,
    onConfigure: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (config.isConfigured) TechBlueContainer else SurfaceSubtle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (config.isTailscale) Icons.Default.VpnKey else Icons.Default.Wifi,
                    contentDescription = null,
                    tint = if (config.isConfigured) TechBluePrimary else TextMuted,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (config.isConfigured) config.name else "未配置 SMB 服务器",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (config.isTailscale) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = TailscalePurpleContainer
                        ) {
                            Text(
                                text = "Tailscale",
                                color = TailscalePurple,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                val subText = if (config.isConfigured) {
                    "${config.host}/${config.shareName} • ${testResult ?: "轻触右侧测试"}"
                } else {
                    "点击右侧前往连接设置配置主机"
                }

                Text(
                    text = subText,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (config.isConfigured) {
                OutlinedButton(
                    onClick = onTestConnection,
                    shape = RoundedCornerShape(100.dp),
                    enabled = !isTesting,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TechBluePrimary)
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TechBluePrimary)
                    } else {
                        Text("测试", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            } else {
                Button(
                    onClick = onConfigure,
                    shape = RoundedCornerShape(100.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TechBluePrimary)
                ) {
                    Text("设置", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun BackupProgressCard(
    progress: BackupProgress,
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
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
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
                                text = "增量备份完成",
                                style = MaterialTheme.typography.titleMedium,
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

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = progress.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextDark,
                        lineHeight = 20.sp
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
                                style = MaterialTheme.typography.titleMedium,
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
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = TechBluePrimary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "增量备份进行中...",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TechBlueOnContainer
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = SurfaceWhite.copy(alpha = 0.8f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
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

                    Spacer(modifier = Modifier.height(12.dp))

                    LinearProgressIndicator(
                        progress = { progress.progressPercentage },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = TechBluePrimary,
                        trackColor = SurfaceWhite.copy(alpha = 0.5f)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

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

                        OutlinedButton(
                            onClick = onCancel,
                            shape = RoundedCornerShape(100.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed)
                        ) {
                            Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("取消", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CategoryBackupCard(
    category: BackupCategory,
    fileCount: Int,
    totalBytes: Long,
    isBackingUp: Boolean,
    onBackupClick: () -> Unit
) {
    val icon: ImageVector = when (category) {
        BackupCategory.DOCUMENTS -> Icons.Default.Description
        BackupCategory.AUDIO -> Icons.Default.AudioFile
        BackupCategory.APKS -> Icons.Default.PlayArrow
        BackupCategory.ARCHIVES -> Icons.Default.FolderZip
        else -> Icons.Default.Archive
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(TechBlueContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = TechBluePrimary,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = category.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextDark
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$fileCount 个文件 • ${formatSize(totalBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }

            Button(
                onClick = onBackupClick,
                enabled = !isBackingUp && fileCount > 0,
                shape = RoundedCornerShape(100.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TechBluePrimary,
                    contentColor = Color.White
                )
            ) {
                if (isBackingUp) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Text("备份", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.getDefault(), "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.getDefault(), "%.1f MB", mb)
    }
}

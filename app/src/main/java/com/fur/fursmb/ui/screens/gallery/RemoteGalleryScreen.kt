package com.fur.fursmb.ui.screens.gallery

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.fur.fursmb.core.smb.SmbManager
import com.fur.fursmb.core.smb.SmbStreamProxy
import com.fur.fursmb.data.local.PreferenceManager
import com.fur.fursmb.data.model.SmbFileItem
import com.fur.fursmb.ui.theme.BlueGrey100
import com.fur.fursmb.ui.theme.BlueGrey300
import com.fur.fursmb.ui.theme.BlueGrey700
import com.fur.fursmb.ui.theme.BlueGrey800
import com.fur.fursmb.ui.theme.BlueGrey900
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

enum class MediaScope {
    ALL, PHOTOS, VIDEOS
}

enum class SortField {
    TIME, NAME
}

enum class SortOrder {
    DESC, ASC
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteGalleryScreen(
    snackbarHostState: SnackbarHostState
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefManager = remember { PreferenceManager.getInstance(context) }
    val smbManager = remember { SmbManager.getInstance() }
    val streamProxy = remember { SmbStreamProxy.getInstance() }

    var mediaScope by remember { mutableStateOf(MediaScope.ALL) }
    var sortField by remember { mutableStateOf(SortField.TIME) }
    var sortOrder by remember { mutableStateOf(SortOrder.DESC) }

    var allMediaItems by remember { mutableStateOf<List<SmbFileItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var selectedMediaItem by remember { mutableStateOf<SmbFileItem?>(null) }

    val serverConfig = remember { prefManager.getServerConfig() }

    fun refreshGallery() {
        if (!serverConfig.isConfigured) return
        scope.launch {
            isLoading = true
            streamProxy.setServerConfig(serverConfig)
            streamProxy.ensureStarted()
            val list = smbManager.listAllMediaFiles(serverConfig, serverConfig.remoteBackupFolder)
            allMediaItems = list
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        refreshGallery()
    }

    // Filter and sort items
    val displayedItems = remember(allMediaItems, mediaScope, sortField, sortOrder) {
        val filtered = allMediaItems.filter {
            when (mediaScope) {
                MediaScope.ALL -> true
                MediaScope.PHOTOS -> it.isImage
                MediaScope.VIDEOS -> it.isVideo
            }
        }
        val sorted = when (sortField) {
            SortField.TIME -> filtered.sortedBy { it.lastModified }
            SortField.NAME -> filtered.sortedBy { it.name.lowercase() }
        }
        if (sortOrder == SortOrder.DESC) sorted.reversed() else sorted
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        // Scope Filter Chips & Refresh
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mediaScope == MediaScope.ALL,
                    onClick = { mediaScope = MediaScope.ALL },
                    label = { Text("全部") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BlueGrey700,
                        selectedLabelColor = Color.White
                    )
                )
                FilterChip(
                    selected = mediaScope == MediaScope.PHOTOS,
                    onClick = { mediaScope = MediaScope.PHOTOS },
                    label = { Text("照片") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BlueGrey700,
                        selectedLabelColor = Color.White
                    )
                )
                FilterChip(
                    selected = mediaScope == MediaScope.VIDEOS,
                    onClick = { mediaScope = MediaScope.VIDEOS },
                    label = { Text("视频") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BlueGrey700,
                        selectedLabelColor = Color.White
                    )
                )
            }

            IconButton(onClick = { refreshGallery() }, enabled = !isLoading) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "刷新远端相册",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Sorting Control Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Sort,
                    contentDescription = null,
                    tint = BlueGrey700,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "排序:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(6.dp))
                FilterChip(
                    selected = sortField == SortField.TIME,
                    onClick = { sortField = SortField.TIME },
                    label = { Text("时间", fontSize = 12.sp) }
                )
                Spacer(modifier = Modifier.width(6.dp))
                FilterChip(
                    selected = sortField == SortField.NAME,
                    onClick = { sortField = SortField.NAME },
                    label = { Text("名称", fontSize = 12.sp) }
                )
            }

            IconButton(onClick = {
                sortOrder = if (sortOrder == SortOrder.DESC) SortOrder.ASC else SortOrder.DESC
            }) {
                Icon(
                    imageVector = if (sortOrder == SortOrder.DESC) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                    contentDescription = "切换升序降序",
                    tint = BlueGrey700
                )
            }
        }

        if (isLoading && allMediaItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = BlueGrey700)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "正在快速索引远端媒体资源...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (displayedItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(54.dp),
                        tint = BlueGrey300
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (!serverConfig.isConfigured) "请先在设置中配置 SMB 主机" else "远端暂无符合条件的照片或视频",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // Waterfall Staggered Grid
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(140.dp),
                verticalItemSpacing = 8.dp,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 80.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(displayedItems, key = { it.path }) { item ->
                    MediaStaggeredCard(
                        item = item,
                        thumbnailUrl = streamProxy.getThumbnailUrl(item.path),
                        onClick = { selectedMediaItem = item }
                    )
                }
            }
        }
    }

    // Media Viewer Dialog
    selectedMediaItem?.let { item ->
        MediaViewerDialog(
            item = item,
            streamUrl = streamProxy.getStreamUrl(item.path),
            onDismiss = { selectedMediaItem = null },
            onDownload = {
                scope.launch {
                    val targetDir = context.getExternalFilesDir(null) ?: context.filesDir
                    val targetFile = File(targetDir, item.name)
                    snackbarHostState.showSnackbar("正在后台下载 ${item.name}...")
                    try {
                        smbManager.downloadFile(serverConfig, item.path, targetFile) { _, _ -> }
                        snackbarHostState.showSnackbar("已保存至: ${targetFile.absolutePath}")
                    } catch (e: Exception) {
                        snackbarHostState.showSnackbar("下载失败: ${e.message}")
                    }
                }
            }
        )
    }
}

@Composable
fun MediaStaggeredCard(
    item: SmbFileItem,
    thumbnailUrl: String,
    onClick: () -> Unit
) {
    // Dynamic aspect ratio based on hashcode for attractive masonry waterfall effect
    val ratio = remember(item.path) {
        val mod = Math.abs(item.path.hashCode() % 3)
        when (mod) {
            0 -> 1.0f // Square
            1 -> 0.75f // Portrait 3:4
            else -> 1.33f // Landscape 4:3
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = BlueGrey900)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(thumbnailUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Top-right badge for Video
            if (item.isVideo) {
                Box(
                    modifier = Modifier
                        .padding(8.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .align(Alignment.TopEnd),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "视频",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Bottom gradient overlay with name and size
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Column {
                    Text(
                        text = item.name,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.formattedSize} • ${item.formattedDate}",
                        color = BlueGrey100,
                        fontSize = 9.sp
                    )
                }
            }
        }
    }
}

@Composable
fun MediaViewerDialog(
    item: SmbFileItem,
    streamUrl: String,
    onDismiss: () -> Unit,
    onDownload: () -> Unit
) {
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header Bar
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
                            text = "${item.formattedSize} • ${item.formattedDate}",
                            color = BlueGrey300,
                            fontSize = 12.sp
                        )
                    }

                    Row {
                        IconButton(onClick = onDownload) {
                            Icon(Icons.Default.Download, contentDescription = "下载", tint = Color.White)
                        }
                        IconButton(onClick = {
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse(streamUrl), if (item.isVideo) "video/*" else "image/*")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(Intent.createChooser(intent, "使用外部播放器打开"))
                        }) {
                            Icon(Icons.Default.OpenInNew, contentDescription = "外部播放", tint = Color.White)
                        }
                    }
                }

                // Center View: Video Player or Zoomable Photo
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.isVideo) {
                        com.fur.fursmb.ui.components.AdvancedVideoPlayer(
                            streamUrl = streamUrl,
                            title = item.name,
                            onClose = onDismiss
                        )
                    } else {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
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

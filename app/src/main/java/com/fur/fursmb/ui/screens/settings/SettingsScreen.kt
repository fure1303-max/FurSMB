package com.fur.fursmb.ui.screens.settings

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.provider.DocumentsContract
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fur.fursmb.core.smb.SmbDiscovery
import com.fur.fursmb.core.smb.SmbManager
import com.fur.fursmb.core.worker.AutoBackupScheduler
import com.fur.fursmb.data.local.BackupDatabaseHelper
import com.fur.fursmb.data.local.PreferenceManager
import com.fur.fursmb.data.model.AutoBackupConfig
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.data.model.DiscoveredDevice
import com.fur.fursmb.data.model.NetworkCondition
import com.fur.fursmb.data.model.SmbServerConfig
import com.fur.fursmb.ui.theme.BackgroundLight
import com.fur.fursmb.ui.theme.SurfaceSubtle
import com.fur.fursmb.ui.theme.SurfaceWhite
import com.fur.fursmb.ui.theme.TailscalePurple
import com.fur.fursmb.ui.theme.TailscalePurpleContainer
import com.fur.fursmb.ui.theme.TechBlueContainer
import com.fur.fursmb.ui.theme.TechBluePrimary
import com.fur.fursmb.ui.theme.TechBlueSecondary
import com.fur.fursmb.ui.theme.TextDark
import com.fur.fursmb.ui.theme.TextMuted
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    snackbarHostState: SnackbarHostState
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefManager = remember { PreferenceManager.getInstance(context) }
    val smbManager = remember { SmbManager.getInstance() }
    val smbDiscovery = remember { SmbDiscovery() }
    val dbHelper = remember { BackupDatabaseHelper.getInstance(context) }

    var serverConfig by remember { mutableStateOf(prefManager.getServerConfig()) }
    var autoConfig by remember { mutableStateOf(prefManager.getAutoBackupConfig()) }

    var isTestingConnection by remember { mutableStateOf(false) }
    var isScanningLan by remember { mutableStateOf(false) }
    var showScanDialog by remember { mutableStateOf(false) }
    var discoveredDevices by remember { mutableStateOf<List<DiscoveredDevice>>(emptyList()) }
    var passwordVisible by remember { mutableStateOf(false) }

    var dbRecordCount by remember { mutableIntStateOf(dbHelper.getRecordCount()) }
    var currentDownloadDir by remember { mutableStateOf(prefManager.getDownloadDirectory()) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (ignored: Exception) {}
            val docId = DocumentsContract.getTreeDocumentId(it)
            val resolvedPath = if (docId.startsWith("primary:")) {
                "/storage/emulated/0/" + docId.removePrefix("primary:")
            } else {
                "/storage/emulated/0/Download/" + (it.lastPathSegment ?: "FurSMB")
            }
            prefManager.setDownloadDirectory(resolvedPath)
            currentDownloadDir = resolvedPath
            scope.launch { snackbarHostState.showSnackbar("下载保存路径已更新为: $resolvedPath") }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundLight)
    ) {
        // Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text(
                text = "连接设置",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextDark,
                fontSize = 24.sp
            )
            Text(
                text = "SMB 服务、局域网探测与静默备份配置",
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
                fontSize = 12.sp
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "SMB 服务器配置",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextDark,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            // Server Config Card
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
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = serverConfig.name,
                            onValueChange = { serverConfig = serverConfig.copy(name = it) },
                            label = { Text("连接别名") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = serverConfig.host,
                                onValueChange = { serverConfig = serverConfig.copy(host = it) },
                                label = { Text("主机地址 (IP / Tailscale / 主机名)") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )

                            Spacer(modifier = Modifier.width(8.dp))

                            OutlinedButton(
                                onClick = {
                                    showScanDialog = true
                                    isScanningLan = true
                                    scope.launch {
                                        discoveredDevices = smbDiscovery.scanLocalSubnet(context)
                                        isScanningLan = false
                                    }
                                },
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TechBluePrimary)
                            ) {
                                Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("扫描", fontSize = 12.sp)
                            }
                        }

                        if (serverConfig.isTailscale) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.VpnKey, contentDescription = null, tint = TailscalePurple, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "检测到 Tailscale 虚拟网段 IP，支持远程异地互通连接",
                                    color = TailscalePurple,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = serverConfig.shareName,
                                onValueChange = { serverConfig = serverConfig.copy(shareName = it) },
                                label = { Text("共享名 (Share)") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )

                            OutlinedTextField(
                                value = serverConfig.port.toString(),
                                onValueChange = {
                                    val p = it.toIntOrNull() ?: 445
                                    serverConfig = serverConfig.copy(port = p)
                                },
                                label = { Text("端口") },
                                modifier = Modifier.width(90.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true
                            )
                        }

                        OutlinedTextField(
                            value = serverConfig.username,
                            onValueChange = { serverConfig = serverConfig.copy(username = it) },
                            label = { Text("用户名 (匿名请留空)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = serverConfig.password,
                            onValueChange = { serverConfig = serverConfig.copy(password = it) },
                            label = { Text("密码 (匿名请留空)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = null
                                    )
                                }
                            }
                        )

                        OutlinedTextField(
                            value = serverConfig.remoteBackupFolder,
                            onValueChange = { serverConfig = serverConfig.copy(remoteBackupFolder = it) },
                            label = { Text("远端备份根文件夹") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        isTestingConnection = true
                                        val res = smbManager.testConnection(serverConfig)
                                        isTestingConnection = false
                                        snackbarHostState.showSnackbar(res.getOrElse { "连接失败: ${it.message}" })
                                    }
                                },
                                enabled = !isTestingConnection && serverConfig.isConfigured,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TechBluePrimary)
                            ) {
                                if (isTestingConnection) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TechBluePrimary)
                                } else {
                                    Text("测试连接")
                                }
                            }

                            Button(
                                onClick = {
                                    prefManager.saveServerConfig(serverConfig)
                                    com.fur.fursmb.data.local.CacheManager.getInstance(context).invalidateStats()
                                    scope.launch { snackbarHostState.showSnackbar("SMB 配置已保存，缓存已即时重置") }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = TechBluePrimary)
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("保存配置")
                            }
                        }
                    }
                }
            }

            // Auto Silent Backup Settings Card
            item {
                Text(
                    text = "后台全自动静默备份",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextDark,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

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
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "开启后台静默备份",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = TextDark
                                )
                                Text(
                                    text = "满足设定触发条件时自动在后台静默增量同步",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }

                            Switch(
                                checked = autoConfig.isEnabled,
                                onCheckedChange = { autoConfig = autoConfig.copy(isEnabled = it) }
                            )
                        }

                        if (autoConfig.isEnabled) {
                            Text(
                                text = "自动备份范围 (勾选需要自动同步的类别):",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextDark
                            )

                            // Category checkboxes
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (cat in BackupCategory.entries) {
                                    val isSelected = autoConfig.selectedCategories.contains(cat)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val newSet = if (isSelected) {
                                                    autoConfig.selectedCategories - cat
                                                } else {
                                                    autoConfig.selectedCategories + cat
                                                }
                                                autoConfig = autoConfig.copy(selectedCategories = newSet)
                                            },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isSelected,
                                            onCheckedChange = { checked ->
                                                val newSet = if (checked) {
                                                    autoConfig.selectedCategories + cat
                                                } else {
                                                    autoConfig.selectedCategories - cat
                                                }
                                                autoConfig = autoConfig.copy(selectedCategories = newSet)
                                            }
                                        )
                                        Text(text = "${cat.title} (${cat.description})", fontSize = 13.sp, color = TextDark)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Text(
                                text = "触发条件与限制约束:",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextDark
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("仅在设备连接充电器时", style = MaterialTheme.typography.bodyMedium, color = TextDark)
                                Switch(
                                    checked = autoConfig.onlyWhenCharging,
                                    onCheckedChange = { autoConfig = autoConfig.copy(onlyWhenCharging = it) }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("仅在设备处于空闲 (Idle) 时", style = MaterialTheme.typography.bodyMedium, color = TextDark)
                                Switch(
                                    checked = autoConfig.onlyWhenIdle,
                                    onCheckedChange = { autoConfig = autoConfig.copy(onlyWhenIdle = it) }
                                )
                            }

                            Text("网络环境要求:", style = MaterialTheme.typography.bodyMedium, color = TextDark)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = autoConfig.networkCondition == NetworkCondition.WIFI_ONLY,
                                    onClick = { autoConfig = autoConfig.copy(networkCondition = NetworkCondition.WIFI_ONLY) },
                                    label = { Text("仅 Wi-Fi 环境") }
                                )
                                FilterChip(
                                    selected = autoConfig.networkCondition == NetworkCondition.ANY_NETWORK_INCLUDING_TAILSCALE,
                                    onClick = { autoConfig = autoConfig.copy(networkCondition = NetworkCondition.ANY_NETWORK_INCLUDING_TAILSCALE) },
                                    label = { Text("允许 Tailscale / 蜂窝网络") }
                                )
                            }

                            Text("执行周期 (频率):", style = MaterialTheme.typography.bodyMedium, color = TextDark)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(6, 12, 24).forEach { hours ->
                                    FilterChip(
                                        selected = autoConfig.intervalHours == hours,
                                        onClick = { autoConfig = autoConfig.copy(intervalHours = hours) },
                                        label = { Text("每 $hours 小时") }
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    prefManager.saveAutoBackupConfig(autoConfig)
                                    AutoBackupScheduler.updateSchedule(context, autoConfig)
                                    scope.launch { snackbarHostState.showSnackbar("后台静默自动备份配置已更新并生效") }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = TechBluePrimary)
                            ) {
                                Text("应用自动备份设置")
                            }
                        }
                    }
                }
            }

            // Download Directory Card
            item {
                Text(
                    text = "文件下载位置",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextDark,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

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
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = TechBluePrimary)
                            Text(
                                text = "默认下载保存目录",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = TextDark
                            )
                        }

                        Text(
                            text = currentDownloadDir,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TechBluePrimary,
                            fontWeight = FontWeight.Medium
                        )

                        Text(
                            text = "从 SMB 远端下载文件将保存至此文件夹",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    folderPickerLauncher.launch(null)
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TechBluePrimary)
                            ) {
                                Text("更改路径")
                            }

                            TextButton(
                                onClick = {
                                    prefManager.resetDownloadDirectory()
                                    currentDownloadDir = prefManager.getDefaultDownloadDirectory()
                                    scope.launch { snackbarHostState.showSnackbar("已恢复默认下载路径") }
                                },
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.textButtonColors(contentColor = TextMuted)
                            ) {
                                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("恢复默认")
                            }
                        }
                    }
                }
            }

            // Cache and Database Management
            item {
                Text(
                    text = "增量缓存管理",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextDark,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            item {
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
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "本地已备份记录索引",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = TextDark
                            )
                            Text(
                                text = "当前库中记录: $dbRecordCount 项。清空后下次备份将重新与远端 SMB 进行元数据比对。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                dbHelper.clearHistory()
                                dbRecordCount = 0
                                scope.launch { snackbarHostState.showSnackbar("已清空本地记录索引") }
                            },
                            shape = RoundedCornerShape(100.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TechBluePrimary)
                        ) {
                            Text("清空缓存")
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }

    // LAN Discovery Dialog
    if (showScanDialog) {
        AlertDialog(
            onDismissRequest = { showScanDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Radar, contentDescription = null, tint = TechBluePrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("局域网 SMB 设备发现")
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                ) {
                    if (isScanningLan) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = TechBluePrimary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("正在快速扫描网段内 445 端口与 NetBIOS...", fontSize = 13.sp)
                        }
                    } else if (discoveredDevices.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("未发现开启 SMB 的局域网设备，请确保已连接 Wi-Fi", fontSize = 13.sp)
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(discoveredDevices) { device ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        serverConfig = serverConfig.copy(
                                            host = device.ip,
                                            name = if (device.hostname != device.ip) device.hostname else serverConfig.name
                                        )
                                        showScanDialog = false
                                    },
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = SurfaceSubtle)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Dns, contentDescription = null, tint = TechBluePrimary)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(device.displayName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text("响应: ${device.responseTimeMs}ms", fontSize = 11.sp, color = TextMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showScanDialog = false }) {
                    Text("关闭")
                }
            }
        )
    }
}

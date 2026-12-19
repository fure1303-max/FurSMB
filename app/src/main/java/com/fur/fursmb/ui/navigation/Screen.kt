package com.fur.fursmb.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Album : Screen("album", "相册备份", Icons.Default.PhotoLibrary)
    object Home : Screen("home", "备份中心", Icons.Default.CloudUpload)
    object Files : Screen("files", "文件管理", Icons.Default.Folder)
    object Settings : Screen("settings", "连接设置", Icons.Default.Settings)

    // Legacy alias
    val Gallery = Album

    companion object {
        val items = listOf(Album, Home, Files, Settings)
    }
}

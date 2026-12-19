package com.fur.fursmb.data.model

data class BackupItem(
    val localPath: String,
    val fileName: String,
    val immediateParentName: String, // E.g. "Camera", "WeiXin", "Screenshots", "Download"
    val category: BackupCategory,
    val size: Long,
    val lastModified: Long,
    val relativeSubDir: String = "" // Relative directory path under storage root, e.g. "Download/工作/合同"
)

package com.fur.fursmb.data.model

enum class BackupCategory(
    val title: String,
    val description: String,
    val iconName: String
) {
    IMAGES("图片", "手机相册、截图与已存图片", "image"),
    VIDEOS("视频", "相机录像、短视频与已存视频", "video"),
    AUDIO("音频", "音乐、录音与音频文件", "audio"),
    DOCUMENTS("文档", "PDF、Word、Excel、PPT、TXT等", "document"),
    APKS("安装包", "APK、APKM、XAPK 安装包", "apk"),
    ARCHIVES("压缩包", "ZIP、RAR、7Z、TAR等归档包", "archive");

    companion object {
        fun fromName(name: String): BackupCategory? {
            return entries.find { it.name.equals(name, ignoreCase = true) }
        }
    }
}

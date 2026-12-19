package com.fur.fursmb.data.model

enum class NetworkCondition {
    WIFI_ONLY,
    ANY_NETWORK_INCLUDING_TAILSCALE
}

data class AutoBackupConfig(
    val isEnabled: Boolean = false,
    val onlyWhenCharging: Boolean = true,
    val onlyWhenIdle: Boolean = false,
    val minBatteryPercentage: Int = 20,
    val networkCondition: NetworkCondition = NetworkCondition.WIFI_ONLY,
    val intervalHours: Int = 6, // 6, 12, 24
    val selectedCategories: Set<BackupCategory> = setOf(BackupCategory.IMAGES, BackupCategory.VIDEOS)
)

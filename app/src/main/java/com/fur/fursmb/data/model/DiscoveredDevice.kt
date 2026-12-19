package com.fur.fursmb.data.model

data class DiscoveredDevice(
    val ip: String,
    val hostname: String,
    val isSmbOpen: Boolean = true,
    val responseTimeMs: Long = 0L
) {
    val displayName: String
        get() = if (hostname.isNotBlank() && hostname != ip) "$hostname ($ip)" else ip
}

package com.fur.fursmb.data.model

data class SmbServerConfig(
    val id: String = "default",
    val name: String = "局域网 SMB",
    val host: String = "",
    val port: Int = 445,
    val shareName: String = "",
    val username: String = "",
    val password: String = "",
    val domain: String = "",
    val remoteBackupFolder: String = "FurSMB_Backup"
) {
    val isConfigured: Boolean
        get() = host.isNotBlank() && shareName.isNotBlank()

    val isTailscale: Boolean
        get() = host.startsWith("100.") || host.contains(".ts.net")
}

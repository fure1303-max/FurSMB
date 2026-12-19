package com.fur.fursmb.core.smb

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.util.Log
import com.fur.fursmb.data.model.DiscoveredDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

class SmbDiscovery {

    companion object {
        private const val TAG = "SmbDiscovery"
        private const val SMB_PORT = 445
        private const val SOCKET_TIMEOUT_MS = 200
        private const val NETBIOS_PORT = 137
    }

    /**
     * Scan local subnet for SMB services
     */
    suspend fun scanLocalSubnet(context: Context, onDeviceFound: (DiscoveredDevice) -> Unit = {}): List<DiscoveredDevice> = withContext(Dispatchers.IO) {
        val localIp = getLocalIpAddress(context) ?: return@withContext emptyList()
        val subnetPrefix = localIp.substringBeforeLast('.') + "."

        val foundDevices = mutableListOf<DiscoveredDevice>()

        // Scan 1..254 concurrently in batches to avoid socket exhaustion
        val ips = (1..254).map { "$subnetPrefix$it" }
        val batchSize = 32

        for (batch in ips.chunked(batchSize)) {
            val deferred = batch.map { ip ->
                async {
                    val start = System.currentTimeMillis()
                    val isOpen = isPortOpen(ip, SMB_PORT, SOCKET_TIMEOUT_MS)
                    if (isOpen) {
                        val duration = System.currentTimeMillis() - start
                        val hostname = resolveNetBiosName(ip) ?: ip
                        val device = DiscoveredDevice(
                            ip = ip,
                            hostname = hostname,
                            isSmbOpen = true,
                            responseTimeMs = duration
                        )
                        synchronized(foundDevices) {
                            foundDevices.add(device)
                        }
                        onDeviceFound(device)
                    }
                }
            }
            deferred.awaitAll()
        }

        foundDevices.sortedBy { it.ip }
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Query NetBIOS Name Service (port 137 UDP) to discover computer/Samba name
     */
    private fun resolveNetBiosName(ip: String): String? {
        return try {
            DatagramSocket().use { socket ->
                socket.soTimeout = 300
                // Standard NetBIOS Node Status Request payload
                val query = byteArrayOf(
                    0x80.toByte(), 0x94.toByte(), 0x00.toByte(), 0x00.toByte(),
                    0x00.toByte(), 0x01.toByte(), 0x00.toByte(), 0x00.toByte(),
                    0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(),
                    0x20.toByte(), 0x43.toByte(), 0x4b.toByte(), 0x41.toByte(),
                    0x41.toByte(), 0x41.toByte(), 0x41.toByte(), 0x41.toByte(),
                    0x41.toByte(), 0x41.toByte(), 0x41.toByte(), 0x41.toByte(),
                    0x41.toByte(), 0x41.toByte(), 0x41.toByte(), 0x41.toByte(),
                    0x41.toByte(), 0x41.toByte(), 0x41.toByte(), 0x41.toByte(),
                    0x41.toByte(), 0x41.toByte(), 0x41.toByte(), 0x41.toByte(),
                    0x41.toByte(), 0x41.toByte(), 0x41.toByte(), 0x41.toByte(),
                    0x41.toByte(), 0x41.toByte(), 0x41.toByte(), 0x41.toByte(),
                    0x41.toByte(), 0x00.toByte(), 0x00.toByte(), 0x21.toByte(),
                    0x00.toByte(), 0x01.toByte()
                )

                val targetAddress = InetAddress.getByName(ip)
                val packet = DatagramPacket(query, query.size, targetAddress, NETBIOS_PORT)
                socket.send(packet)

                val buffer = ByteArray(1024)
                val response = DatagramPacket(buffer, buffer.size)
                socket.receive(response)

                if (response.length > 57) {
                    val rawName = String(buffer, 57, 15, Charsets.US_ASCII).trim()
                    if (rawName.isNotBlank() && rawName.all { it.isLetterOrDigit() || it == '-' || it == '_' }) {
                        return rawName
                    }
                }
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun getLocalIpAddress(context: Context): String? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (intf.isLoopback || !intf.isUp) continue

                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is java.net.Inet4Address) {
                        val host = addr.hostAddress
                        // Look for private subnet (192.168.x.x, 10.x.x.x, 172.16-31.x.x)
                        if (host != null && (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172."))) {
                            return host
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get local IP", e)
        }
        return null
    }
}

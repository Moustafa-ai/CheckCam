package com.checkcam.app.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.checkcam.app.model.ThreatLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

data class NetworkInfoSummary(
    val isWifiConnected: Boolean,
    val ssid: String,
    val localIp: String,
    val subnetPrefix: String
)

data class DiscoveredDevice(
    val ip: String,
    val hostname: String,
    val mac: String?,
    val vendor: String?,
    val openPorts: List<Int>,
    val threatLevel: ThreatLevel,
    val classificationAr: String
)

object WifiCameraScanner {

    private val cameraPorts = listOf(554, 8899, 37777, 34567, 8000, 8080, 80, 443)
    private val strongCameraPorts = setOf(554, 8899, 37777, 34567, 8000)

    private val cameraOuiPrefixes = mapOf(
        "00:12:12" to "Hikvision",
        "28:57:BE" to "Hikvision",
        "44:19:B6" to "Hikvision",
        "C0:56:E3" to "Hikvision",
        "3C:EF:8C" to "Dahua",
        "90:02:A9" to "Dahua",
        "E0:50:8B" to "Dahua",
        "00:40:8C" to "Axis Communications",
        "AC:CC:8E" to "Axis Communications",
        "B0:C5:54" to "D-Link Camera",
        "EC:71:DB" to "Reolink",
        "2C:AA:8E" to "Wyze Labs",
        "7C:2C:67" to "Espressif (ESP32-CAM)",
        "24:6F:28" to "Espressif (ESP32-CAM)",
        "30:AE:A4" to "Espressif (ESP32-CAM)",
        "A4:CF:12" to "Espressif (ESP32-CAM)",
        "50:EC:50" to "Xiaomi / Yi Camera",
        "78:11:DC" to "Xiaomi Smart",
        "10:D5:61" to "Tuya Smart"
    )

    fun getNetworkSummary(context: Context): NetworkInfoSummary {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val caps = cm.getNetworkCapabilities(activeNetwork)
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val rawSsid = try {
            wifiManager.connectionInfo?.ssid?.replace("\"", "") ?: "غير معروف"
        } catch (_: Exception) {
            "شبكة Wi-Fi"
        }
        val ssid = if (rawSsid == "<unknown ssid>" || rawSsid.isBlank()) "شبكة Wi-Fi متصلة" else rawSsid

        val localIp = getLocalIpv4Address() ?: "0.0.0.0"
        val parts = localIp.split(".")
        val prefix = if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}." else "192.168.1."

        return NetworkInfoSummary(
            isWifiConnected = isWifi,
            ssid = ssid,
            localIp = localIp,
            subnetPrefix = prefix
        )
    }

    private fun getLocalIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (addr in intf.inetAddresses.toList()) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun readArpTable(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        try {
            val file = File("/proc/net/arp")
            if (!file.exists() || !file.canRead()) return map
            file.readLines().drop(1).forEach { line ->
                val cols = line.trim().split(Regex("\\s+"))
                if (cols.size >= 4) {
                    val ip = cols[0]
                    val mac = cols[3].uppercase()
                    if (mac != "00:00:00:00:00:00" && mac.contains(":")) {
                        map[ip] = mac
                    }
                }
            }
        } catch (_: Exception) {
        }
        return map
    }

    suspend fun scanSubnet(
        subnetPrefix: String,
        localIp: String,
        onProgress: (Float) -> Unit,
        onDeviceFound: (DiscoveredDevice) -> Unit
    ) = withContext(Dispatchers.IO) {
        val arpMap = readArpTable()
        val batchSize = 32
        var completed = 0

        for (start in 1..254 step batchSize) {
            val end = (start + batchSize - 1).coerceAtMost(254)
            coroutineScope {
                val jobs = (start..end).map { host ->
                    async {
                        val ip = "$subnetPrefix$host"
                        if (ip == localIp) return@async

                        val openPorts = mutableListOf<Int>()
                        // Probe fast camera ports first
                        for (port in cameraPorts) {
                            if (isPortOpen(ip, port, 180)) {
                                openPorts.add(port)
                            }
                        }

                        val reachable = openPorts.isNotEmpty() || try {
                            InetAddress.getByName(ip).isReachable(220)
                        } catch (_: Exception) {
                            false
                        }

                        if (reachable) {
                            val mac = arpMap[ip]
                            val oui = mac?.take(8)
                            val vendor = oui?.let { cameraOuiPrefixes[it] }
                            val hostname = try {
                                val resolved = InetAddress.getByName(ip).hostName
                                if (resolved == ip) "جهاز شبكة" else resolved
                            } catch (_: Exception) {
                                "جهاز شبكة"
                            }

                            val hasStrongPort = openPorts.any { it in strongCameraPorts }
                            val hasWebPort = 80 in openPorts || 8080 in openPorts || 443 in openPorts

                            val threat = when {
                                hasStrongPort || vendor != null -> ThreatLevel.CONFIRMED
                                hasWebPort -> ThreatLevel.SUSPECTED
                                else -> ThreatLevel.INFO
                            }

                            val labelAr = when {
                                hasStrongPort -> "كاميرا IP محتملة (بث RTSP/ONVIF)"
                                vendor != null -> "جهاز كاميرا/IoT ($vendor)"
                                hasWebPort -> "جهاز بواجهة ويب (اشتباه)"
                                else -> "جهاز متصل بالشبكة"
                            }

                            val device = DiscoveredDevice(
                                ip = ip,
                                hostname = hostname,
                                mac = mac,
                                vendor = vendor,
                                openPorts = openPorts,
                                threatLevel = threat,
                                classificationAr = labelAr
                            )
                            withContext(Dispatchers.Main) {
                                onDeviceFound(device)
                            }
                        }
                    }
                }
                jobs.awaitAll()
            }
            completed += (end - start + 1)
            withContext(Dispatchers.Main) {
                onProgress(completed / 254f)
            }
        }
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}

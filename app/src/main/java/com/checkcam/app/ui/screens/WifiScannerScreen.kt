package com.checkcam.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.checkcam.app.model.DetectionLogEntry
import com.checkcam.app.model.ThreatLevel
import com.checkcam.app.network.DiscoveredDevice
import com.checkcam.app.network.WifiCameraScanner
import com.checkcam.app.ui.theme.AmberWarn
import com.checkcam.app.ui.theme.CardDark
import com.checkcam.app.ui.theme.CrimsonAlert
import com.checkcam.app.ui.theme.CyberCyan
import com.checkcam.app.ui.theme.EmeraldSafe
import com.checkcam.app.ui.theme.ObsidianBg
import com.checkcam.app.ui.theme.SurfaceDark
import com.checkcam.app.ui.theme.TextPrimary
import com.checkcam.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun WifiScannerScreen(
    onNewLogEntry: (DetectionLogEntry) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var networkSummary by remember { mutableStateOf(WifiCameraScanner.getNetworkSummary(context)) }
    var isScanning by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val devices = remember { mutableStateListOf<DiscoveredDevice>() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(16.dp)
    ) {
        Text(
            text = "فحص شبكة الواي فاي",
            color = TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "اكتشاف الكاميرات المتصلة بنفس الشبكة عبر منافذ RTSP / ONVIF",
            color = TextSecondary,
            fontSize = 12.sp
        )

        Spacer(Modifier.height(14.dp))

        // Network Summary Card
        Surface(
            color = SurfaceDark,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (networkSummary.isWifiConnected) CyberCyan.copy(alpha = 0.16f)
                            else CrimsonAlert.copy(alpha = 0.16f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = null,
                        tint = if (networkSummary.isWifiConnected) CyberCyan else CrimsonAlert
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (networkSummary.isWifiConnected) networkSummary.ssid else "غير متصل بـ Wi-Fi",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "IP المحلي: ${networkSummary.localIp} • النطاق: ${networkSummary.subnetPrefix}0/24",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = {
                networkSummary = WifiCameraScanner.getNetworkSummary(context)
                if (!isScanning && networkSummary.isWifiConnected) {
                    devices.clear()
                    progress = 0f
                    isScanning = true
                    scope.launch {
                        WifiCameraScanner.scanSubnet(
                            subnetPrefix = networkSummary.subnetPrefix,
                            localIp = networkSummary.localIp,
                            onProgress = { progress = it },
                            onDeviceFound = { dev ->
                                devices.add(dev)
                                devices.sortBy { it.threatLevel.ordinal }
                                if (dev.threatLevel != ThreatLevel.INFO) {
                                    onNewLogEntry(
                                        DetectionLogEntry(
                                            id = UUID.randomUUID().toString(),
                                            timestamp = System.currentTimeMillis(),
                                            source = "فحص Wi-Fi",
                                            detail = "${dev.ip} — ${dev.classificationAr}",
                                            confidence = if (dev.threatLevel == ThreatLevel.CONFIRMED) 90 else 65,
                                            threatLevel = dev.threatLevel
                                        )
                                    )
                                }
                            }
                        )
                        isScanning = false
                    }
                }
            },
            enabled = !isScanning && networkSummary.isWifiConnected,
            colors = ButtonDefaults.buttonColors(containerColor = CyberCyan),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(Icons.Default.Radar, contentDescription = null, tint = Color(0xFF001F24))
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isScanning) "جاري فحص الشبكة... ${(progress * 100).toInt()}%" else "بدء فحص الشبكة",
                color = Color(0xFF001F24),
                fontWeight = FontWeight.Bold
            )
        }

        if (isScanning) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                color = CyberCyan,
                trackColor = CardDark,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }

        Spacer(Modifier.height(14.dp))

        if (devices.isEmpty() && !isScanning) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (networkSummary.isWifiConnected)
                        "اضغط \"بدء فحص الشبكة\" للبحث عن كاميرات IP أو أجهزة مشبوهة"
                    else
                        "اتصل بشبكة Wi-Fi أولاً لتتمكن من فحص الأجهزة المتصلة",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(devices, key = { it.ip }) { device ->
                    DeviceCard(device)
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(device: DiscoveredDevice) {
    val accent = when (device.threatLevel) {
        ThreatLevel.CONFIRMED -> CrimsonAlert
        ThreatLevel.SUSPECTED -> AmberWarn
        ThreatLevel.INFO -> EmeraldSafe
    }
    val icon = when (device.threatLevel) {
        ThreatLevel.CONFIRMED -> Icons.Default.Videocam
        ThreatLevel.SUSPECTED -> Icons.Default.Warning
        ThreatLevel.INFO -> Icons.Default.Devices
    }

    Surface(
        color = CardDark,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.classificationAr,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    text = "${device.ip} (${device.hostname})",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                if (device.openPorts.isNotEmpty() || device.mac != null) {
                    val portsText = if (device.openPorts.isNotEmpty())
                        "منافذ مفتوحة: ${device.openPorts.joinToString(", ")}"
                    else ""
                    val macText = device.mac?.let { "MAC: $it" } ?: ""
                    Text(
                        text = listOf(portsText, macText).filter { it.isNotEmpty() }.joinToString(" • "),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

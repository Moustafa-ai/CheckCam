package com.checkcam.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.checkcam.app.BuildConfig
import com.checkcam.app.model.DetectionLogEntry
import com.checkcam.app.model.ThreatLevel
import com.checkcam.app.network.AppUpdater
import com.checkcam.app.network.UpdateCheckResult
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GuideLogScreen(
    logs: List<DetectionLogEntry>,
    onClearLogs: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateCheckResult?>(null) }

    val tips = listOf(
        "أجهزة كشف الدخان ومكيفات الهواء في السقف",
        "ساعات الحائط، المنبهات الرقمية، وشواحن USB",
        "المرايا المعلقة (استخدم وضع لمعة الفلاش أو اختبار الظفر)",
        "مخارج الكهرباء والراوتر وصناديق التلفاز (TV Box)",
        "أطفئ أنوار الغرفة عند استخدام وضع IR الليلي لأفضل نتيجة"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "الدليل والتحديثات",
                color = TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "الإصدار الحالي: v${BuildConfig.VERSION_NAME} • التحقق التلقائي من GitHub",
                color = TextSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))
        }

        // App Update Card
        item {
            Surface(
                color = SurfaceDark,
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, CyberCyan.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = CyberCyan)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "تحديثات التطبيق",
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                if (!isCheckingUpdate) {
                                    isCheckingUpdate = true
                                    scope.launch {
                                        updateResult = AppUpdater.checkLatestRelease(BuildConfig.VERSION_NAME)
                                        isCheckingUpdate = false
                                    }
                                }
                            },
                            enabled = !isCheckingUpdate,
                            border = androidx.compose.foundation.BorderStroke(1.dp, CyberCyan)
                        ) {
                            if (isCheckingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = CyberCyan
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("التحقق من التحديثات", color = CyberCyan, fontSize = 12.sp)
                        }
                    }

                    when (val res = updateResult) {
                        is UpdateCheckResult.UpdateAvailable -> {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "تحديث جديد متاح: v${res.latestVersion}",
                                color = EmeraldSafe,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Button(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(res.downloadUrl))
                                    context.startActivity(intent)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldSafe),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, tint = Color(0xFF002114))
                                Spacer(Modifier.width(6.dp))
                                Text("تحميل وتثبيت التحديث", color = Color(0xFF002114), fontWeight = FontWeight.Bold)
                            }
                        }
                        is UpdateCheckResult.UpToDate -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "أنت تستخدم أحدث إصدار بالفعل (v${res.currentVersion})",
                                color = EmeraldSafe,
                                fontSize = 12.sp
                            )
                        }
                        is UpdateCheckResult.Error -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = res.message,
                                color = AmberWarn,
                                fontSize = 12.sp
                            )
                        }
                        null -> Unit
                    }
                }
            }
        }

        item {
            Surface(
                color = SurfaceDark,
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lightbulb, contentDescription = null, tint = CyberCyan)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "أماكن يجب فحصها أولاً",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    tips.forEach { tip ->
                        Row(
                            modifier = Modifier.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = EmeraldSafe,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(text = tip, color = TextSecondary, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.History, contentDescription = null, tint = CyberCyan)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "سجل الجلسة (${logs.size})",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }
                if (logs.isNotEmpty()) {
                    IconButton(onClick = onClearLogs) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = TextSecondary)
                    }
                }
            }
        }

        if (logs.isEmpty()) {
            item {
                Surface(
                    color = CardDark,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "لم يتم تسجيل أي اشتباهات حتى الآن في هذه الجلسة.",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(logs.reversed(), key = { it.id }) { entry ->
                val color = when (entry.threatLevel) {
                    ThreatLevel.CONFIRMED -> CrimsonAlert
                    ThreatLevel.SUSPECTED -> AmberWarn
                    ThreatLevel.INFO -> CyberCyan
                }
                val timeStr = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())
                    .format(Date(entry.timestamp))

                Surface(
                    color = CardDark,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.detail,
                                color = color,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "${entry.source} • ثقة ${entry.confidence}%",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Text(
                            text = timeStr,
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

package com.checkcam.app.ui.screens

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.checkcam.app.sensor.MagnetometerEngine
import com.checkcam.app.sensor.MagnetometerReading
import com.checkcam.app.ui.theme.AmberWarn
import com.checkcam.app.ui.theme.CardDark
import com.checkcam.app.ui.theme.CrimsonAlert
import com.checkcam.app.ui.theme.CyberCyan
import com.checkcam.app.ui.theme.EmeraldSafe
import com.checkcam.app.ui.theme.ObsidianBg
import com.checkcam.app.ui.theme.SurfaceDark
import com.checkcam.app.ui.theme.TextPrimary
import com.checkcam.app.ui.theme.TextSecondary

@Composable
fun MagnetometerScreen() {
    val context = LocalContext.current
    var reading by remember { mutableStateOf(MagnetometerReading()) }
    val history = remember { mutableStateListOf<Float>() }
    var lastBuzz by remember { mutableLongStateOf(0L) }

    val engine = remember {
        MagnetometerEngine(context) { newReading ->
            reading = newReading
            history.add(newReading.magnitude)
            if (history.size > 60) history.removeAt(0)

            val isHigh = newReading.delta > 60f || newReading.magnitude > 115f
            val now = System.currentTimeMillis()
            if (isHigh && now - lastBuzz > 700L) {
                lastBuzz = now
                buzzMagnetAlert(context)
            }
        }
    }

    DisposableEffect(Unit) {
        engine.start()
        onDispose { engine.stop() }
    }

    val statusColor = when {
        !reading.isSensorAvailable -> TextSecondary
        reading.delta > 60f || reading.magnitude > 115f -> CrimsonAlert
        reading.delta > 25f || reading.magnitude > 80f -> AmberWarn
        else -> EmeraldSafe
    }

    val statusText = when {
        !reading.isSensorAvailable -> "الحساس المغناطيسي غير متوفر في هذا الهاتف"
        reading.delta > 60f || reading.magnitude > 115f -> "تنبيه قوي! جسم إلكتروني أو مغناطيسي قريب جداً"
        reading.delta > 25f || reading.magnitude > 80f -> "اشتباه: تغير في المجال المغناطيسي — قرّب الهاتف ببطء"
        else -> "المجال طبيعي — مرّر الهاتف ببطء قرب الحوائط والأجهزة"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "الحساس المغناطيسي (EMF)",
                color = TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "رصد الدوائر الإلكترونية والعدسات المخفية داخل الحوائط والأثاث",
                color = TextSecondary,
                fontSize = 12.sp
            )
        }

        Spacer(Modifier.height(20.dp))

        // Radial Gauge
        Box(
            modifier = Modifier.size(210.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 18.dp.toPx()
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)

                drawArc(
                    color = CardDark,
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                val progress = (reading.magnitude / 180f).coerceIn(0f, 1f)
                drawArc(
                    color = statusColor,
                    startAngle = 135f,
                    sweepAngle = 270f * progress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.Explore,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "${reading.magnitude.toInt()}",
                    color = TextPrimary,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "µT ميكروتسلا",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Status Banner
        Surface(
            color = statusColor.copy(alpha = 0.14f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
        ) {
            Text(
                text = statusText,
                color = statusColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(14.dp)
            )
        }

        Spacer(Modifier.height(14.dp))

        // Live Waveform Graph
        Surface(
            color = SurfaceDark,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                if (history.size < 2) return@Canvas
                val maxVal = (history.maxOrNull() ?: 120f).coerceAtLeast(120f)
                val stepX = size.width / (60f - 1f)
                val path = Path()
                history.forEachIndexed { idx, v ->
                    val x = idx * stepX
                    val y = size.height - ((v / maxVal).coerceIn(0f, 1f) * size.height)
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = statusColor,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // X / Y / Z Axis Breakdown
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AxisPill("X", reading.x, Modifier.weight(1f))
            AxisPill("Y", reading.y, Modifier.weight(1f))
            AxisPill("Z", reading.z, Modifier.weight(1f))
        }

        Spacer(Modifier.height(16.dp))

        Button(
            onClick = { engine.calibrate() },
            colors = ButtonDefaults.buttonColors(containerColor = CyberCyan),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
        ) {
            Icon(Icons.Default.Tune, contentDescription = null, tint = Color(0xFF001F24))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "معايرة الصفر للغرفة (الأساس: ${reading.baseline.toInt()} µT)",
                color = Color(0xFF001F24),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun AxisPill(axis: String, value: Float, modifier: Modifier = Modifier) {
    Surface(
        color = CardDark,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(axis, color = CyberCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("${value.toInt()} µT", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

private fun buzzMagnetAlert(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator.vibrate(
                VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } else {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    } catch (_: Exception) {
    }
}

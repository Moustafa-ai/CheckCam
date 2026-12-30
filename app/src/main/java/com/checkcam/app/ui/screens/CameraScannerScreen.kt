package com.checkcam.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.checkcam.app.camera.TfliteCameraDetector
import com.checkcam.app.camera.VisionAnalyzers
import com.checkcam.app.camera.YuvUtils
import com.checkcam.app.model.DetectionBox
import com.checkcam.app.model.DetectionLogEntry
import com.checkcam.app.model.DetectionMode
import com.checkcam.app.model.ThreatLevel
import com.checkcam.app.ui.theme.AmberWarn
import com.checkcam.app.ui.theme.CardDark
import com.checkcam.app.ui.theme.CrimsonAlert
import com.checkcam.app.ui.theme.CyberCyan
import com.checkcam.app.ui.theme.EmeraldSafe
import com.checkcam.app.ui.theme.ObsidianBg
import com.checkcam.app.ui.theme.TextPrimary
import com.checkcam.app.ui.theme.TextSecondary
import java.util.UUID
import java.util.concurrent.Executors

@Composable
fun CameraScannerScreen(
    onNewLogEntry: (DetectionLogEntry) -> Unit
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasCameraPermission) {
        PermissionRequestCard(
            onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) }
        )
        return
    }

    // Default mode is Method 2: IR_DETECTION as requested
    var selectedMode by remember { mutableStateOf(DetectionMode.IR_DETECTION) }
    var sensitivity by remember { mutableFloatStateOf(0.50f) }
    var isTorchOn by remember { mutableStateOf(false) }
    var isAlertVibrateOn by remember { mutableStateOf(true) }
    var isPaused by remember { mutableStateOf(false) }
    var detections by remember { mutableStateOf<List<DetectionBox>>(emptyList()) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var lastVibrateTime by remember { mutableLongStateOf(0L) }
    var lastLogTime by remember { mutableLongStateOf(0L) }

    val tfliteDetector = remember { TfliteCameraDetector(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose {
            tfliteDetector.close()
            analysisExecutor.shutdown()
        }
    }

    // Auto-enable torch when switching to Lens Glint mode, turn off when switching away
    LaunchedEffect(selectedMode, cameraRef) {
        val shouldTorch = selectedMode == DetectionMode.LENS_GLINT || isTorchOn
        if (selectedMode == DetectionMode.LENS_GLINT) {
            isTorchOn = true
        }
        cameraRef?.cameraControl?.enableTorch(shouldTorch)
    }

    LaunchedEffect(isTorchOn, cameraRef) {
        cameraRef?.cameraControl?.enableTorch(isTorchOn)
    }

    val lifecycleOwner = LocalLifecycleOwner.current

    Box(modifier = Modifier.fillMaxSize().background(ObsidianBg)) {
        // Live CameraX Preview
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }

                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()

                    var frameCounter = 0
                    imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                        if (isPaused) {
                            imageProxy.close()
                            return@setAnalyzer
                        }
                        frameCounter++
                        val results = mutableListOf<DetectionBox>()

                        when (selectedMode) {
                            DetectionMode.IR_DETECTION -> {
                                results.addAll(
                                    VisionAnalyzers.detectInfraredSpots(imageProxy, sensitivity)
                                )
                            }
                            DetectionMode.LENS_GLINT -> {
                                results.addAll(
                                    VisionAnalyzers.detectLensGlints(imageProxy, sensitivity)
                                )
                            }
                            DetectionMode.AI_TFLITE -> {
                                results.addAll(
                                    VisionAnalyzers.detectPinholeApertures(imageProxy, sensitivity)
                                )
                                if (tfliteDetector.isModelLoaded && frameCounter % 3 == 0) {
                                    YuvUtils.imageProxyToBitmap(imageProxy)?.let { bmp ->
                                        results.addAll(tfliteDetector.detect(bmp))
                                        bmp.recycle()
                                    }
                                }
                            }
                            DetectionMode.COMBINED -> {
                                results.addAll(
                                    VisionAnalyzers.detectInfraredSpots(imageProxy, sensitivity)
                                )
                                results.addAll(
                                    VisionAnalyzers.detectLensGlints(imageProxy, sensitivity)
                                )
                                if (tfliteDetector.isModelLoaded && frameCounter % 4 == 0) {
                                    YuvUtils.imageProxyToBitmap(imageProxy)?.let { bmp ->
                                        results.addAll(tfliteDetector.detect(bmp))
                                        bmp.recycle()
                                    }
                                }
                            }
                        }

                        ContextCompat.getMainExecutor(ctx).execute {
                            detections = results
                            val now = System.currentTimeMillis()
                            val strongHit = results.firstOrNull {
                                it.threatLevel == ThreatLevel.CONFIRMED || it.threatLevel == ThreatLevel.SUSPECTED
                            }
                            if (strongHit != null) {
                                if (isAlertVibrateOn && now - lastVibrateTime > 1600L) {
                                    lastVibrateTime = now
                                    triggerShortVibration(ctx)
                                }
                                if (now - lastLogTime > 3500L) {
                                    lastLogTime = now
                                    onNewLogEntry(
                                        DetectionLogEntry(
                                            id = UUID.randomUUID().toString(),
                                            timestamp = now,
                                            source = selectedMode.shortAr,
                                            detail = strongHit.label,
                                            confidence = (strongHit.confidence * 100).toInt(),
                                            threatLevel = strongHit.threatLevel
                                        )
                                    )
                                }
                            }
                        }
                        imageProxy.close()
                    }

                    try {
                        cameraProvider.unbindAll()
                        val camera = cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageAnalysis
                        )
                        cameraRef = camera
                    } catch (_: Exception) {
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )

        // Bounding Box + Tactical Reticle Overlay
        DetectionOverlay(
            detections = detections,
            modifier = Modifier.fillMaxSize()
        )

        // Top HUD Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Live Status Pill
            Surface(
                color = ObsidianBg.copy(alpha = 0.78f),
                shape = RoundedCornerShape(50),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (detections.any { it.threatLevel == ThreatLevel.CONFIRMED }) CrimsonAlert
                    else CyberCyan.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isPaused) AmberWarn else EmeraldSafe)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isPaused) "متوقف مؤقتاً" else "مسح مباشر • ${selectedMode.shortAr}",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Quick Action Buttons
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudIconButton(
                    icon = if (isTorchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    active = isTorchOn,
                    onClick = { isTorchOn = !isTorchOn }
                )
                HudIconButton(
                    icon = if (isAlertVibrateOn) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                    active = isAlertVibrateOn,
                    onClick = { isAlertVibrateOn = !isAlertVibrateOn }
                )
                HudIconButton(
                    icon = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    active = isPaused,
                    onClick = { isPaused = !isPaused }
                )
            }
        }

        // Bottom Controls Sheet
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(12.dp),
            color = ObsidianBg.copy(alpha = 0.88f),
            shape = RoundedCornerShape(22.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.1f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                // Detection Alert Status Banner
                val alertCount = detections.size
                val hasConfirmed = detections.any { it.threatLevel == ThreatLevel.CONFIRMED }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            when {
                                hasConfirmed -> CrimsonAlert.copy(alpha = 0.20f)
                                alertCount > 0 -> AmberWarn.copy(alpha = 0.18f)
                                else -> EmeraldSafe.copy(alpha = 0.12f)
                            }
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (alertCount > 0) Icons.Default.Warning else Icons.Default.Shield,
                        contentDescription = null,
                        tint = when {
                            hasConfirmed -> CrimsonAlert
                            alertCount > 0 -> AmberWarn
                            else -> EmeraldSafe
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            hasConfirmed -> "تحذير: تم رصد اشتباه قوي بكاميرا ($alertCount)"
                            alertCount > 0 -> "اشتباه: تم رصد $alertCount نقطة مشبوهة"
                            else -> "المسح نشط — وجّه الكاميرا ببطء نحو الأركان والأجهزة"
                        },
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Mode Selector Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetectionMode.entries.forEach { mode ->
                        val isSelected = selectedMode == mode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) CyberCyan.copy(alpha = 0.2f)
                                    else CardDark
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) CyberCyan else Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    selectedMode = mode
                                    if (mode != DetectionMode.LENS_GLINT) {
                                        isTorchOn = false
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = mode.shortAr,
                                color = if (isSelected) CyberCyan else TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                Text(
                    text = selectedMode.descriptionAr,
                    color = TextSecondary,
                    fontSize = 11.sp
                )

                // Sensitivity Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "الحساسية ${(sensitivity * 100).toInt()}%",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.width(92.dp)
                    )
                    Slider(
                        value = sensitivity,
                        onValueChange = { sensitivity = it },
                        valueRange = 0.2f..0.95f,
                        colors = SliderDefaults.colors(
                            thumbColor = CyberCyan,
                            activeTrackColor = CyberCyan,
                            inactiveTrackColor = CardDark
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DetectionOverlay(
    detections: List<DetectionBox>,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Subtle center targeting reticle
            val cx = w / 2f
            val cy = h / 2f
            val reticleLen = 18f
            drawLine(
                color = CyberCyan.copy(alpha = 0.35f),
                start = Offset(cx - reticleLen, cy),
                end = Offset(cx + reticleLen, cy),
                strokeWidth = 2f
            )
            drawLine(
                color = CyberCyan.copy(alpha = 0.35f),
                start = Offset(cx, cy - reticleLen),
                end = Offset(cx, cy + reticleLen),
                strokeWidth = 2f
            )

            detections.forEach { box ->
                val left = box.rect.left * w
                val top = box.rect.top * h
                val right = box.rect.right * w
                val bottom = box.rect.bottom * h
                val boxW = (right - left).coerceAtLeast(36f)
                val boxH = (bottom - top).coerceAtLeast(36f)

                val color = when (box.threatLevel) {
                    ThreatLevel.CONFIRMED -> CrimsonAlert
                    ThreatLevel.SUSPECTED -> AmberWarn
                    ThreatLevel.INFO -> CyberCyan
                }

                // Translucent fill
                drawRect(
                    color = color.copy(alpha = 0.14f),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH)
                )

                // Thin border
                drawRect(
                    color = color.copy(alpha = 0.55f),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    style = Stroke(width = 2f)
                )

                // Corner brackets
                val corner = (minOf(boxW, boxH) * 0.28f).coerceIn(14f, 34f)
                val stroke = 5f
                // Top-Left
                drawLine(color, Offset(left, top), Offset(left + corner, top), stroke, StrokeCap.Round)
                drawLine(color, Offset(left, top), Offset(left, top + corner), stroke, StrokeCap.Round)
                // Top-Right
                drawLine(color, Offset(left + boxW, top), Offset(left + boxW - corner, top), stroke, StrokeCap.Round)
                drawLine(color, Offset(left + boxW, top), Offset(left + boxW, top + corner), stroke, StrokeCap.Round)
                // Bottom-Left
                drawLine(color, Offset(left, top + boxH), Offset(left + corner, top + boxH), stroke, StrokeCap.Round)
                drawLine(color, Offset(left, top + boxH), Offset(left, top + boxH - corner), stroke, StrokeCap.Round)
                // Bottom-Right
                drawLine(color, Offset(left + boxW, top + boxH), Offset(left + boxW - corner, top + boxH), stroke, StrokeCap.Round)
                drawLine(color, Offset(left + boxW, top + boxH), Offset(left + boxW, top + boxH - corner), stroke, StrokeCap.Round)
            }
        }

        // Floating labels positioned near each bounding box
        androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val maxW = maxWidth
            val maxH = maxHeight
            detections.forEach { box ->
                val color = when (box.threatLevel) {
                    ThreatLevel.CONFIRMED -> CrimsonAlert
                    ThreatLevel.SUSPECTED -> AmberWarn
                    ThreatLevel.INFO -> CyberCyan
                }
                val xDp = (maxW * box.rect.left).coerceIn(8.dp, maxW - 150.dp)
                val yDp = (maxH * box.rect.top - 28.dp).coerceIn(56.dp, maxH - 210.dp)
                Surface(
                    color = color,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.padding(start = xDp, top = yDp)
                ) {
                    Text(
                        text = "${box.label} ${(box.confidence * 100).toInt()}%",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HudIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (active) CyberCyan.copy(alpha = 0.25f) else ObsidianBg.copy(alpha = 0.75f))
            .border(
                1.dp,
                if (active) CyberCyan else Color.White.copy(alpha = 0.18f),
                CircleShape
            )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) CyberCyan else TextPrimary,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun PermissionRequestCard(onRequest: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = CardDark,
            shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, CyberCyan.copy(alpha = 0.3f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = CyberCyan,
                    modifier = Modifier.size(52.dp)
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "صلاحية الكاميرا مطلوبة",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "يحتاج CheckCam إلى الكاميرا لفحص الأشعة تحت الحمراء ولمعة العدسات والذكاء الاصطناعي.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onRequest,
                    colors = ButtonDefaults.buttonColors(containerColor = CyberCyan)
                ) {
                    Text("السماح بالكاميرا", color = Color(0xFF001F24), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun triggerShortVibration(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator.vibrate(
                VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } else {
            @Suppress("DEPRECATION")
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            vibrator.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    } catch (_: Exception) {
    }
}

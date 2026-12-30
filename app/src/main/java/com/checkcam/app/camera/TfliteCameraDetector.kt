package com.checkcam.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import com.checkcam.app.model.DetectionBox
import com.checkcam.app.model.DetectionMode
import com.checkcam.app.model.ThreatLevel
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.task.vision.detector.ObjectDetector

/**
 * Wraps TensorFlow Lite Task Vision ObjectDetector using efficientdet_lite0.tflite.
 * Gracefully handles missing model asset so the app remains stable.
 */
class TfliteCameraDetector(context: Context) {

    private var detector: ObjectDetector? = null
    var isModelLoaded: Boolean = false
        private set

    // Objects commonly used to conceal hidden cameras or electronics
    private val suspiciousLabels = mapOf(
        "cell phone" to "هاتف / كاميرا محتملة",
        "laptop" to "لابتوب / كاميرا ويب",
        "tv" to "شاشة / جهاز إلكتروني",
        "remote" to "ريموت / جهاز مشبوه",
        "clock" to "ساعة (مخبأ شائع)",
        "mouse" to "جهاز إلكتروني صغير",
        "keyboard" to "لوحة مفاتيح",
        "teddy bear" to "دمية (مخبأ شائع)",
        "potted plant" to "أصيص زرع (مخبأ شائع)",
        "vase" to "مزهرية (مخبأ شائع)",
        "bottle" to "زجاجة (مخبأ شائع)"
    )

    init {
        try {
            val options = ObjectDetector.ObjectDetectorOptions.builder()
                .setMaxResults(5)
                .setScoreThreshold(0.38f)
                .build()
            detector = ObjectDetector.createFromFileAndOptions(
                context,
                "efficientdet_lite0.tflite",
                options
            )
            isModelLoaded = true
        } catch (_: Exception) {
            isModelLoaded = false
            detector = null
        }
    }

    fun detect(bitmap: Bitmap): List<DetectionBox> {
        val activeDetector = detector ?: return emptyList()
        return try {
            val tensorImage = TensorImage.fromBitmap(bitmap)
            val results = activeDetector.detect(tensorImage)
            val w = bitmap.width.toFloat().coerceAtLeast(1f)
            val h = bitmap.height.toFloat().coerceAtLeast(1f)

            results.mapIndexedNotNull { idx, detection ->
                val cat = detection.categories.firstOrNull() ?: return@mapIndexedNotNull null
                val rawLabel = cat.label.lowercase()
                val mappedAr = suspiciousLabels[rawLabel] ?: return@mapIndexedNotNull null

                val box = detection.boundingBox
                val normRect = RectF(
                    (box.left / w).coerceIn(0f, 1f),
                    (box.top / h).coerceIn(0f, 1f),
                    (box.right / w).coerceIn(0f, 1f),
                    (box.bottom / h).coerceIn(0f, 1f)
                )

                DetectionBox(
                    id = "tflite_$idx",
                    rect = normRect,
                    label = mappedAr,
                    confidence = cat.score,
                    mode = DetectionMode.AI_TFLITE,
                    threatLevel = if (cat.score >= 0.65f) ThreatLevel.SUSPECTED else ThreatLevel.INFO
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun close() {
        try {
            detector?.close()
        } catch (_: Exception) {
        }
        detector = null
    }
}

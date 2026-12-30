package com.checkcam.app.model

import android.graphics.RectF

enum class DetectionMode(
    val labelAr: String,
    val shortAr: String,
    val descriptionAr: String
) {
    IR_DETECTION(
        labelAr = "الأشعة تحت الحمراء (IR)",
        shortAr = "IR ليلية",
        descriptionAr = "يكتشف نقاط الإضاءة تحت الحمراء المخفية في الظلام (الوضع الافتراضي)"
    ),
    LENS_GLINT(
        labelAr = "كشف لمعة العدسة",
        shortAr = "لمعة الفلاش",
        descriptionAr = "يشغّل الفلاش ويلتقط الانعكاس المركز من زجاج العدسات"
    ),
    AI_TFLITE(
        labelAr = "الذكاء الاصطناعي (TFLite)",
        shortAr = "ذكاء اصطناعي",
        descriptionAr = "يحلل الصورة لاكتشاف الأجهزة المشبوهة والعدسات"
    ),
    COMBINED(
        labelAr = "الفحص الشامل",
        shortAr = "شامل",
        descriptionAr = "يدمج جميع الطرق معاً لأقصى دقة"
    )
}

enum class ThreatLevel {
    CONFIRMED,
    SUSPECTED,
    INFO
}

data class DetectionBox(
    val id: String,
    val rect: RectF, // Normalized [0f..1f] in upright portrait coordinates
    val label: String,
    val confidence: Float,
    val mode: DetectionMode,
    val threatLevel: ThreatLevel
)

data class DetectionLogEntry(
    val id: String,
    val timestamp: Long,
    val source: String,
    val detail: String,
    val confidence: Int,
    val threatLevel: ThreatLevel
)

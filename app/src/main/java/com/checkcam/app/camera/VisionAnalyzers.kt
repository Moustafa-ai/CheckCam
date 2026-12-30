package com.checkcam.app.camera

import android.graphics.RectF
import androidx.camera.core.ImageProxy
import com.checkcam.app.model.DetectionBox
import com.checkcam.app.model.DetectionMode
import com.checkcam.app.model.ThreatLevel
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object VisionAnalyzers {

    private const val GRID_COLS = 32
    private const val GRID_ROWS = 24

    /**
     * Method 2 (Default): Infrared (IR) spot detection.
     * Detects bright hotspots in dark/dim scenes and characteristic purple/magenta IR LED bleed
     * in YUV chroma channels.
     */
    fun detectInfraredSpots(
        image: ImageProxy,
        sensitivity: Float
    ): List<DetectionBox> {
        val width = image.width
        val height = image.height
        if (width == 0 || height == 0) return emptyList()

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixStride = vPlane.pixelStride

        val step = 3
        var sumY = 0L
        var sampleCount = 0

        for (y in 0 until height step 8) {
            val rowOffset = y * yRowStride
            for (x in 0 until width step 8) {
                val idx = rowOffset + x * yPixStride
                if (idx < yBuf.limit()) {
                    sumY += (yBuf.get(idx).toInt() and 0xFF)
                    sampleCount++
                }
            }
        }
        val avgY = if (sampleCount > 0) (sumY / sampleCount).toInt() else 128

        // Higher sensitivity lowers the required luminance threshold
        val baseThreshold = (235 - (sensitivity * 65)).toInt().coerceIn(140, 240)
        val effectiveThreshold = if (avgY < 70) {
            (baseThreshold - 25).coerceAtLeast(125)
        } else {
            baseThreshold.coerceAtLeast(avgY + 65)
        }

        val cellHits = IntArray(GRID_COLS * GRID_ROWS)
        val cellPurpleHits = IntArray(GRID_COLS * GRID_ROWS)
        val cellMaxY = IntArray(GRID_COLS * GRID_ROWS)

        for (py in 0 until height step step) {
            val gy = (py * GRID_ROWS) / height
            val yRow = py * yRowStride
            val uvRow = (py / 2) * uRowStride
            val vRow = (py / 2) * vRowStride

            for (px in 0 until width step step) {
                val yIdx = yRow + px * yPixStride
                if (yIdx >= yBuf.limit()) continue
                val luma = yBuf.get(yIdx).toInt() and 0xFF
                if (luma < effectiveThreshold) continue

                val uIdx = uvRow + (px / 2) * uPixStride
                val vIdx = vRow + (px / 2) * vPixStride
                val uVal = if (uIdx < uBuf.limit()) (uBuf.get(uIdx).toInt() and 0xFF) else 128
                val vVal = if (vIdx < vBuf.limit()) (vBuf.get(vIdx).toInt() and 0xFF) else 128

                // IR LEDs on CMOS sensors typically bleed into Red + Blue => U > 130 & V > 130 (purple/magenta)
                val isIrPurple = (uVal > 132 && vVal > 132) || (uVal > 142 && luma > 200)
                val isDarkRoomHotspot = avgY < 85 && luma > effectiveThreshold + 20

                if (isIrPurple || isDarkRoomHotspot) {
                    val gx = (px * GRID_COLS) / width
                    val cellIdx = gy * GRID_COLS + gx
                    cellHits[cellIdx]++
                    if (isIrPurple) cellPurpleHits[cellIdx]++
                    if (luma > cellMaxY[cellIdx]) cellMaxY[cellIdx] = luma
                }
            }
        }

        val rotation = image.imageInfo.rotationDegrees
        return clusterGridCells(
            cellHits = cellHits,
            cellBonus = cellPurpleHits,
            cellMaxY = cellMaxY,
            rotationDegrees = rotation,
            mode = DetectionMode.IR_DETECTION,
            maxAreaRatio = 0.14f,
            labelBuilder = { hasBonus, conf ->
                if (hasBonus && conf >= 0.72f) "كاميرا IR محتملة" else "اشتباه مصدر IR"
            }
        )
    }

    /**
     * Method 1: Lens Glint / Retro-reflection detection (best used with Flashlight ON).
     * Looks for small, sharp, high-contrast specular reflections surrounded by darker pixels.
     */
    fun detectLensGlints(
        image: ImageProxy,
        sensitivity: Float
    ): List<DetectionBox> {
        val width = image.width
        val height = image.height
        if (width == 0 || height == 0) return emptyList()

        val yPlane = image.planes[0]
        val yBuf = yPlane.buffer
        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride

        val glintThreshold = (242 - (sensitivity * 38)).toInt().coerceIn(190, 248)
        val ringOffset = 10
        val step = 3

        val cellHits = IntArray(GRID_COLS * GRID_ROWS)
        val cellSharpHits = IntArray(GRID_COLS * GRID_ROWS)
        val cellMaxY = IntArray(GRID_COLS * GRID_ROWS)

        for (py in ringOffset until (height - ringOffset) step step) {
            val gy = (py * GRID_ROWS) / height
            val rowOff = py * yRowStride

            for (px in ringOffset until (width - ringOffset) step step) {
                val idx = rowOff + px * yPixStride
                if (idx >= yBuf.limit()) continue
                val centerY = yBuf.get(idx).toInt() and 0xFF
                if (centerY < glintThreshold) continue

                // Sample 4 cardinal neighbors at ringOffset to verify sharp point reflection
                val topY = yBuf.get((py - ringOffset) * yRowStride + px * yPixStride).toInt() and 0xFF
                val botY = yBuf.get((py + ringOffset) * yRowStride + px * yPixStride).toInt() and 0xFF
                val leftY = yBuf.get(rowOff + (px - ringOffset) * yPixStride).toInt() and 0xFF
                val rightY = yBuf.get(rowOff + (px + ringOffset) * yPixStride).toInt() and 0xFF

                val ringAvg = (topY + botY + leftY + rightY) / 4
                val contrast = centerY - ringAvg

                if (contrast >= 60) {
                    val gx = (px * GRID_COLS) / width
                    val cellIdx = gy * GRID_COLS + gx
                    cellHits[cellIdx]++
                    if (contrast >= 105) cellSharpHits[cellIdx]++
                    if (centerY > cellMaxY[cellIdx]) cellMaxY[cellIdx] = centerY
                }
            }
        }

        val rotation = image.imageInfo.rotationDegrees
        return clusterGridCells(
            cellHits = cellHits,
            cellBonus = cellSharpHits,
            cellMaxY = cellMaxY,
            rotationDegrees = rotation,
            mode = DetectionMode.LENS_GLINT,
            maxAreaRatio = 0.08f,
            labelBuilder = { hasSharp, conf ->
                if (hasSharp && conf >= 0.75f) "لمعة عدسة قوية" else "اشتباه عدسة (انعكاس)"
            }
        )
    }

    /**
     * Pinhole aperture detector: finds tiny dark circular spots surrounded by a brighter,
     * relatively uniform surface (runs alongside AI mode).
     */
    fun detectPinholeApertures(
        image: ImageProxy,
        sensitivity: Float
    ): List<DetectionBox> {
        val width = image.width
        val height = image.height
        if (width == 0 || height == 0) return emptyList()

        val yPlane = image.planes[0]
        val yBuf = yPlane.buffer
        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride

        val darkThreshold = (35 + sensitivity * 25).toInt().coerceIn(25, 65)
        val ringOffset = 10
        val step = 4

        val cellHits = IntArray(GRID_COLS * GRID_ROWS)
        val cellBonus = IntArray(GRID_COLS * GRID_ROWS)
        val cellMaxY = IntArray(GRID_COLS * GRID_ROWS)

        for (py in ringOffset until (height - ringOffset) step step) {
            val gy = (py * GRID_ROWS) / height
            val rowOff = py * yRowStride
            for (px in ringOffset until (width - ringOffset) step step) {
                val idx = rowOff + px * yPixStride
                if (idx >= yBuf.limit()) continue
                val centerY = yBuf.get(idx).toInt() and 0xFF
                if (centerY > darkThreshold) continue

                val topY = yBuf.get((py - ringOffset) * yRowStride + px * yPixStride).toInt() and 0xFF
                val botY = yBuf.get((py + ringOffset) * yRowStride + px * yPixStride).toInt() and 0xFF
                val leftY = yBuf.get(rowOff + (px - ringOffset) * yPixStride).toInt() and 0xFF
                val rightY = yBuf.get(rowOff + (px + ringOffset) * yPixStride).toInt() and 0xFF

                val minRing = min(min(topY, botY), min(leftY, rightY))
                val maxRing = max(max(topY, botY), max(leftY, rightY))

                // Uniform bright ring around a tiny dark dot
                if (minRing - centerY >= 55 && (maxRing - minRing) < 45) {
                    val gx = (px * GRID_COLS) / width
                    val cellIdx = gy * GRID_COLS + gx
                    cellHits[cellIdx]++
                    if (minRing - centerY >= 90) cellBonus[cellIdx]++
                    cellMaxY[cellIdx] = max(cellMaxY[cellIdx], 200)
                }
            }
        }

        val rotation = image.imageInfo.rotationDegrees
        return clusterGridCells(
            cellHits = cellHits,
            cellBonus = cellBonus,
            cellMaxY = cellMaxY,
            rotationDegrees = rotation,
            mode = DetectionMode.AI_TFLITE,
            maxAreaRatio = 0.05f,
            labelBuilder = { _, _ -> "اشتباه فتحة عدسة دقيقة" }
        )
    }

    private fun clusterGridCells(
        cellHits: IntArray,
        cellBonus: IntArray,
        cellMaxY: IntArray,
        rotationDegrees: Int,
        mode: DetectionMode,
        maxAreaRatio: Float,
        labelBuilder: (Boolean, Float) -> String
    ): List<DetectionBox> {
        val visited = BooleanArray(GRID_COLS * GRID_ROWS)
        val results = mutableListOf<DetectionBox>()
        var boxIndex = 0

        for (r in 0 until GRID_ROWS) {
            for (c in 0 until GRID_COLS) {
                val startIdx = r * GRID_COLS + c
                if (visited[startIdx] || cellHits[startIdx] == 0) continue

                val queue = ArrayDeque<Int>()
                queue.add(startIdx)
                visited[startIdx] = true

                var minC = c
                var maxC = c
                var minR = r
                var maxR = r
                var totalHits = 0
                var totalBonus = 0
                var peakY = 0
                var cellCount = 0

                while (queue.isNotEmpty()) {
                    val curr = queue.removeFirst()
                    val cr = curr / GRID_COLS
                    val cc = curr % GRID_COLS

                    minC = min(minC, cc)
                    maxC = max(maxC, cc)
                    minR = min(minR, cr)
                    maxR = max(maxR, cr)
                    totalHits += cellHits[curr]
                    totalBonus += cellBonus[curr]
                    peakY = max(peakY, cellMaxY[curr])
                    cellCount++

                    for (dr in -1..1) {
                        for (dc in -1..1) {
                            if (dr == 0 && dc == 0) continue
                            val nr = cr + dr
                            val nc = cc + dc
                            if (nr in 0 until GRID_ROWS && nc in 0 until GRID_COLS) {
                                val nIdx = nr * GRID_COLS + nc
                                if (!visited[nIdx] && cellHits[nIdx] > 0) {
                                    visited[nIdx] = true
                                    queue.add(nIdx)
                                }
                            }
                        }
                    }
                }

                // Filter out giant reflections/windows
                val areaRatio = cellCount.toFloat() / (GRID_COLS * GRID_ROWS)
                if (areaRatio > maxAreaRatio) continue

                // Require a small compact cluster
                val wCells = maxC - minC + 1
                val hCells = maxR - minR + 1
                val aspect = wCells.toFloat() / hCells.toFloat()
                if (aspect > 3.2f || aspect < 0.31f) continue

                // Pad slightly so bounding box looks clean around the spot
                val padX = 0.025f
                val padY = 0.025f
                val rawRect = RectF(
                    (minC.toFloat() / GRID_COLS - padX).coerceIn(0f, 1f),
                    (minR.toFloat() / GRID_ROWS - padY).coerceIn(0f, 1f),
                    ((maxC + 1).toFloat() / GRID_COLS + padX).coerceIn(0f, 1f),
                    ((maxR + 1).toFloat() / GRID_ROWS + padY).coerceIn(0f, 1f)
                )

                val uprightRect = YuvUtils.rotateNormalizedRect(rawRect, rotationDegrees)
                val hasBonus = totalBonus > 0
                val confidence = (0.50f + (if (hasBonus) 0.25f else 0.05f) + (peakY / 255f) * 0.20f)
                    .coerceIn(0.45f, 0.96f)

                val threat = if (hasBonus && confidence >= 0.72f) {
                    ThreatLevel.CONFIRMED
                } else {
                    ThreatLevel.SUSPECTED
                }

                results.add(
                    DetectionBox(
                        id = "${mode.name}_${boxIndex++}",
                        rect = uprightRect,
                        label = labelBuilder(hasBonus, confidence),
                        confidence = confidence,
                        mode = mode,
                        threatLevel = threat
                    )
                )
                if (results.size >= 6) return results
            }
        }
        return results
    }
}

package com.checkcam.app.camera

import android.graphics.RectF
import androidx.camera.core.ImageProxy
import com.checkcam.app.model.DetectionBox
import com.checkcam.app.model.DetectionMode
import com.checkcam.app.model.ThreatLevel
import kotlin.math.max
import kotlin.math.min

object VisionAnalyzers {

    private const val GRID_COLS = 36
    private const val GRID_ROWS = 28

    /**
     * Method 2 (Default): Precision Infrared (IR) point-source detector.
     * Rejects broad ambient light on doors/walls by requiring:
     * 1) True purple/magenta CMOS IR bleed (both U > 136 and V > 136) OR ultra-sharp dark-room hotspot.
     * 2) Steep 4-way point-source contrast drop-off (eliminates wall/door edges and large lamps).
     * 3) Compact size (< 2.8% of frame).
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

        for (y in 0 until height step 10) {
            val rowOffset = y * yRowStride
            for (x in 0 until width step 10) {
                val idx = rowOffset + x * yPixStride
                if (idx < yBuf.limit()) {
                    sumY += (yBuf.get(idx).toInt() and 0xFF)
                    sampleCount++
                }
            }
        }
        val avgY = if (sampleCount > 0) (sumY / sampleCount).toInt() else 128

        // Higher threshold so normal indoor reflections on doors/walls are ignored
        val baseThreshold = (242 - (sensitivity * 42)).toInt().coerceIn(185, 245)
        val effectiveThreshold = if (avgY < 55) {
            (baseThreshold - 15).coerceAtLeast(170)
        } else {
            baseThreshold.coerceAtLeast(avgY + 85).coerceAtMost(248)
        }

        val ringOffset = (min(width, height) / 28).coerceIn(10, 22)
        val minContrast = (95 - sensitivity * 30).toInt().coerceIn(55, 100)

        val cellHits = IntArray(GRID_COLS * GRID_ROWS)
        val cellPurpleHits = IntArray(GRID_COLS * GRID_ROWS)
        val cellMaxY = IntArray(GRID_COLS * GRID_ROWS)

        for (py in ringOffset until (height - ringOffset) step step) {
            val gy = (py * GRID_ROWS) / height
            val yRow = py * yRowStride
            val uvRow = (py / 2) * uRowStride
            val vRow = (py / 2) * vRowStride

            for (px in ringOffset until (width - ringOffset) step step) {
                val yIdx = yRow + px * yPixStride
                if (yIdx >= yBuf.limit()) continue
                val luma = yBuf.get(yIdx).toInt() and 0xFF
                if (luma < effectiveThreshold) continue

                // 4-way point-source drop-off check (rejects broad light patches & straight edges)
                val topY = safeY(yBuf, (py - ringOffset) * yRowStride + px * yPixStride)
                val botY = safeY(yBuf, (py + ringOffset) * yRowStride + px * yPixStride)
                val leftY = safeY(yBuf, yRow + (px - ringOffset) * yPixStride)
                val rightY = safeY(yBuf, yRow + (px + ringOffset) * yPixStride)

                val ringAvg = (topY + botY + leftY + rightY) / 4
                val maxNeighbor = max(max(topY, botY), max(leftY, rightY))
                if (luma - ringAvg < minContrast) continue
                // At least opposite pairs must drop off so edges of doors/windows are rejected
                if (luma - maxNeighbor < 25) continue

                val uIdx = uvRow + (px / 2) * uPixStride
                val vIdx = vRow + (px / 2) * vPixStride
                val uVal = if (uIdx < uBuf.limit()) (uBuf.get(uIdx).toInt() and 0xFF) else 128
                val vVal = if (vIdx < vBuf.limit()) (vBuf.get(vIdx).toInt() and 0xFF) else 128

                // IR LEDs on CMOS sensors bleed into BOTH Blue (U) and Red (V) => purple/magenta
                // Warm wood/door light has low U (< 122), so requiring U > 135 & V > 135 filters it out
                val isIrPurple = (uVal > 135 && vVal > 135 && luma >= 205)
                val isDarkRoomHotspot = avgY < 55 && luma >= 235 && (luma - ringAvg >= 110)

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
            maxAreaRatio = 0.028f,
            minHits = 2,
            labelBuilder = { hasBonus, conf ->
                if (hasBonus && conf >= 0.78f) "كاميرا IR محتملة" else "اشتباه مصدر IR"
            }
        )
    }

    /**
     * Method 1: Precision Lens Glint / Retro-reflection detector (used with Flashlight ON).
     * Requires a tiny, sharp, circular peak darker on all 4 sides.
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

        val glintThreshold = (246 - (sensitivity * 30)).toInt().coerceIn(210, 248)
        val ringOffset = (min(width, height) / 30).coerceIn(9, 20)
        val minContrast = (105 - sensitivity * 30).toInt().coerceIn(65, 110)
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

                val topY = safeY(yBuf, (py - ringOffset) * yRowStride + px * yPixStride)
                val botY = safeY(yBuf, (py + ringOffset) * yRowStride + px * yPixStride)
                val leftY = safeY(yBuf, rowOff + (px - ringOffset) * yPixStride)
                val rightY = safeY(yBuf, rowOff + (px + ringOffset) * yPixStride)

                val ringAvg = (topY + botY + leftY + rightY) / 4
                val maxNeighbor = max(max(topY, botY), max(leftY, rightY))
                val contrast = centerY - ringAvg

                // Must drop off sharply on ALL sides (rejects door edges & flat reflections)
                if (contrast >= minContrast && (centerY - maxNeighbor) >= 40) {
                    val gx = (px * GRID_COLS) / width
                    val cellIdx = gy * GRID_COLS + gx
                    cellHits[cellIdx]++
                    if (contrast >= 125) cellSharpHits[cellIdx]++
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
            maxAreaRatio = 0.022f,
            minHits = 2,
            labelBuilder = { hasSharp, conf ->
                if (hasSharp && conf >= 0.78f) "لمعة عدسة قوية" else "اشتباه عدسة (انعكاس)"
            }
        )
    }

    /**
     * Pinhole aperture detector: finds tiny dark circular spots surrounded by a brighter,
     * uniform surface (runs alongside AI mode).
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

        val darkThreshold = (30 + sensitivity * 20).toInt().coerceIn(20, 50)
        val ringOffset = (min(width, height) / 32).coerceIn(8, 18)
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

                val topY = safeY(yBuf, (py - ringOffset) * yRowStride + px * yPixStride)
                val botY = safeY(yBuf, (py + ringOffset) * yRowStride + px * yPixStride)
                val leftY = safeY(yBuf, rowOff + (px - ringOffset) * yPixStride)
                val rightY = safeY(yBuf, rowOff + (px + ringOffset) * yPixStride)

                val minRing = min(min(topY, botY), min(leftY, rightY))
                val maxRing = max(max(topY, botY), max(leftY, rightY))

                if (minRing - centerY >= 70 && (maxRing - minRing) < 35) {
                    val gx = (px * GRID_COLS) / width
                    val cellIdx = gy * GRID_COLS + gx
                    cellHits[cellIdx]++
                    if (minRing - centerY >= 100) cellBonus[cellIdx]++
                    cellMaxY[cellIdx] = max(cellMaxY[cellIdx], 210)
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
            maxAreaRatio = 0.018f,
            minHits = 2,
            labelBuilder = { _, _ -> "اشتباه فتحة عدسة دقيقة" }
        )
    }

    private fun safeY(buf: java.nio.ByteBuffer, index: Int): Int {
        return if (index in 0 until buf.limit()) (buf.get(index).toInt() and 0xFF) else 128
    }

    private fun clusterGridCells(
        cellHits: IntArray,
        cellBonus: IntArray,
        cellMaxY: IntArray,
        rotationDegrees: Int,
        mode: DetectionMode,
        maxAreaRatio: Float,
        minHits: Int,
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

                if (totalHits < minHits) continue

                val areaRatio = cellCount.toFloat() / (GRID_COLS * GRID_ROWS)
                if (areaRatio > maxAreaRatio) continue

                val wCells = maxC - minC + 1
                val hCells = maxR - minR + 1
                val aspect = wCells.toFloat() / hCells.toFloat()
                if (aspect > 2.2f || aspect < 0.45f) continue

                val padX = 0.02f
                val padY = 0.02f
                val rawRect = RectF(
                    (minC.toFloat() / GRID_COLS - padX).coerceIn(0f, 1f),
                    (minR.toFloat() / GRID_ROWS - padY).coerceIn(0f, 1f),
                    ((maxC + 1).toFloat() / GRID_COLS + padX).coerceIn(0f, 1f),
                    ((maxR + 1).toFloat() / GRID_ROWS + padY).coerceIn(0f, 1f)
                )

                val uprightRect = YuvUtils.rotateNormalizedRect(rawRect, rotationDegrees)
                val hasBonus = totalBonus > 0
                val confidence = (0.52f + (if (hasBonus) 0.25f else 0.05f) + (peakY / 255f) * 0.18f)
                    .coerceIn(0.45f, 0.96f)

                val threat = if (hasBonus && confidence >= 0.78f) {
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
                if (results.size >= 4) return results
            }
        }
        return results
    }
}

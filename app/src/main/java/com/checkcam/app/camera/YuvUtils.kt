package com.checkcam.app.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.YuvImage
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream

object YuvUtils {

    /**
     * Maps a normalized rectangle from sensor coordinates (x in 0..1, y in 0..1)
     * to upright display coordinates according to ImageProxy rotationDegrees.
     */
    fun rotateNormalizedRect(rect: RectF, rotationDegrees: Int): RectF {
        return when ((rotationDegrees % 360 + 360) % 360) {
            90 -> RectF(
                1f - rect.bottom,
                rect.left,
                1f - rect.top,
                rect.right
            )
            180 -> RectF(
                1f - rect.right,
                1f - rect.bottom,
                1f - rect.left,
                1f - rect.top
            )
            270 -> RectF(
                rect.top,
                1f - rect.right,
                rect.bottom,
                1f - rect.left
            )
            else -> rect
        }
    }

    /**
     * Converts a YUV_420_888 ImageProxy to an upright rotated Bitmap for TFLite inference.
     */
    fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
        return try {
            val yBuffer = image.planes[0].buffer
            val uBuffer = image.planes[1].buffer
            val vBuffer = image.planes[2].buffer

            val ySize = yBuffer.remaining()
            val uSize = uBuffer.remaining()
            val vSize = vBuffer.remaining()

            val nv21 = ByteArray(ySize + uSize + vSize)
            yBuffer.get(nv21, 0, ySize)
            vBuffer.get(nv21, ySize, vSize)
            uBuffer.get(nv21, ySize + vSize, uSize)

            val yuvImage = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
            val out = ByteArrayOutputStream()
            yuvImage.compressToJpeg(Rect(0, 0, image.width, image.height), 75, out)
            val imageBytes = out.toByteArray()
            val rawBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size) ?: return null

            val rotation = image.imageInfo.rotationDegrees
            if (rotation == 0) {
                rawBitmap
            } else {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                val rotated = Bitmap.createBitmap(
                    rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true
                )
                if (rotated != rawBitmap) rawBitmap.recycle()
                rotated
            }
        } catch (_: Exception) {
            null
        }
    }
}

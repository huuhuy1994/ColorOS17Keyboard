package com.example.coloros17ime.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * Saves and loads a user-picked keyboard background photo as a pre-blurred, downscaled
 * frosted JPEG inside Device Protected Storage so it works in Direct Boot with 120Hz speed.
 */
object WallpaperFrostManager {
    private const val FILE_NAME = "keyboard_frosted_bg.jpg"

    @Volatile
    private var cachedBitmap: Bitmap? = null
    @Volatile
    private var cachedTimestamp: Long = -1L

    private fun getFile(context: Context): File =
        File(context.createDeviceProtectedStorageContext().filesDir, FILE_NAME)

    fun hasWallpaper(context: Context): Boolean = getFile(context).exists()

    fun saveFromUri(context: Context, uri: Uri): Boolean {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            val sample = (maxDim / 360).coerceAtLeast(1)

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return false

            val scaled = scaleDown(raw, 280)
            if (scaled !== raw) raw.recycle()
            val blurred = fastBoxBlur(scaled, radius = 9, passes = 2)
            scaled.recycle()

            val file = getFile(context)
            FileOutputStream(file).use { out ->
                blurred.compress(Bitmap.CompressFormat.JPEG, 86, out)
            }
            cachedBitmap = blurred
            cachedTimestamp = file.lastModified()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearWallpaper(context: Context) {
        try {
            getFile(context).delete()
        } catch (_: Exception) {
        }
        cachedBitmap = null
        cachedTimestamp = -1L
    }

    fun loadWallpaper(context: Context): Bitmap? {
        val file = getFile(context)
        if (!file.exists()) {
            cachedBitmap = null
            cachedTimestamp = -1L
            return null
        }
        val ts = file.lastModified()
        if (cachedBitmap != null && cachedTimestamp == ts) return cachedBitmap
        return try {
            val bmp = BitmapFactory.decodeFile(file.absolutePath)
            cachedBitmap = bmp
            cachedTimestamp = ts
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleDown(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val ratio = maxWidth.toFloat() / src.width.toFloat()
        val h = (src.height * ratio).toInt().coerceAtLeast(64)
        return Bitmap.createScaledBitmap(src, maxWidth, h, true)
    }

    /** Separable sliding-window box blur (2 passes approximates Gaussian frost smoothly). */
    private fun fastBoxBlur(src: Bitmap, radius: Int, passes: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pixA = IntArray(w * h)
        val pixB = IntArray(w * h)
        src.getPixels(pixA, 0, w, 0, 0, w, h)
        val div = radius * 2 + 1

        repeat(passes) {
            // Horizontal pass
            for (y in 0 until h) {
                var rSum = 0; var gSum = 0; var bSum = 0
                val rowOff = y * w
                for (dx in -radius..radius) {
                    val px = pixA[rowOff + dx.coerceIn(0, w - 1)]
                    rSum += (px shr 16) and 0xFF
                    gSum += (px shr 8) and 0xFF
                    bSum += px and 0xFF
                }
                for (x in 0 until w) {
                    pixB[rowOff + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val outPx = pixA[rowOff + (x - radius).coerceIn(0, w - 1)]
                    val inPx = pixA[rowOff + (x + radius + 1).coerceIn(0, w - 1)]
                    rSum += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                    gSum += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                    bSum += (inPx and 0xFF) - (outPx and 0xFF)
                }
            }
            // Vertical pass
            for (x in 0 until w) {
                var rSum = 0; var gSum = 0; var bSum = 0
                for (dy in -radius..radius) {
                    val px = pixB[dy.coerceIn(0, h - 1) * w + x]
                    rSum += (px shr 16) and 0xFF
                    gSum += (px shr 8) and 0xFF
                    bSum += px and 0xFF
                }
                for (y in 0 until h) {
                    pixA[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val outPx = pixB[(y - radius).coerceIn(0, h - 1) * w + x]
                    val inPx = pixB[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                    rSum += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                    gSum += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                    bSum += (inPx and 0xFF) - (outPx and 0xFF)
                }
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixA, 0, w, 0, 0, w, h)
        return out
    }
}

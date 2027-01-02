package ru.merrcurys.seacard.core.utils

import ru.merrcurys.seacard.data.storage.TemporaryPhotos
import android.graphics.Bitmap
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.core.graphics.scale

/** Lossy-WebP с учётом API: на Android 11+ используем WEBP_LOSSY вместо deprecated WEBP. */
internal val webpLossyFormat: Bitmap.CompressFormat
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        @Suppress("DEPRECATION")
        Bitmap.CompressFormat.WEBP
    }

/**
 * Сохранение пользовательских обложек: тот же порядок размера, что у [ColorCoverGenerator] (600 px по длинной стороне).
 */
object CoverBitmapStorage {

    const val MAX_LONG_SIDE_PX = 600

    fun scaleDownForCoverIfNeeded(bitmap: Bitmap): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longSide = max(w, h)
        if (longSide <= MAX_LONG_SIDE_PX) return bitmap
        val scale = MAX_LONG_SIDE_PX.toFloat() / longSide
        val nw = max(1, (w * scale).roundToInt())
        val nh = max(1, (h * scale).roundToInt())
        return bitmap.scale(nw, nh)
    }

    /** Сохраняет в [dest] и освобождает [bitmap]. */
    fun saveBitmapAsWebpFile(dest: File, bitmap: Bitmap, quality: Int = 90): Boolean {
        val scaled = scaleDownForCoverIfNeeded(bitmap)
        return try {
            FileOutputStream(dest).use { out ->
                check(scaled.compress(webpLossyFormat, quality, out))
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            if (scaled !== bitmap) bitmap.recycle()
            scaled.recycle()
        }
    }

    internal fun saveCrop(photos: TemporaryPhotos, bitmap: Bitmap): android.net.Uri? {
        val file = try {
            photos.cropFile()
        } catch (_: java.io.IOException) {
            bitmap.recycle()
            return null
        }
        if (saveBitmapAsWebpFile(file, bitmap)) return android.net.Uri.fromFile(file)
        file.delete()
        return null
    }
}

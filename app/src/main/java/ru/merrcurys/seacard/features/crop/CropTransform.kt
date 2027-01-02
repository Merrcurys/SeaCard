package ru.merrcurys.seacard.features.crop

import ru.merrcurys.seacard.core.design.CARD_ASPECT_RATIO
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Смещения и точка жеста измеряются в долях ширины рамки относительно её центра. */
internal data class CropTransform(
    val zoom: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val turns: Int = 0,
    val tilt: Float = 0f
) {
    val angle get() = turns * 90f + tilt
    fun quarterTurn() = CropTransform(turns = (turns + 1) % 4, tilt = tilt)
}

internal class CropGeometry(val width: Int, val height: Int, angle: Float) {
    private val radians = Math.toRadians(angle.toDouble())
    val c = cos(radians).toFloat()
    val s = sin(radians).toFloat()

    // Проекции рамки на обе оси повёрнутого снимка. Углы всегда остаются внутри фото.
    private val spanX = abs(c) + abs(s) / CARD_ASPECT_RATIO
    private val spanY = abs(s) + abs(c) / CARD_ASPECT_RATIO
    private val minimum = maxOf(spanX / width, spanY / height)

    fun scale(zoom: Float) = minimum * zoom

    fun move(
        current: CropTransform,
        zoom: Float,
        panX: Float = 0f,
        panY: Float = 0f,
        focusX: Float = 0f,
        focusY: Float = 0f
    ): CropTransform {
        if (zoom < 1f) return current.copy(zoom = 1f, x = 0f, y = 0f)
        val limited = zoom.coerceAtMost(MAX_ZOOM)
        val factor = limited / current.zoom
        val x = focusX + (current.x - focusX) * factor + panX
        val y = focusY + (current.y - focusY) * factor + panY
        val limitX = ((width * scale(limited) - spanX) / 2f).coerceAtLeast(0f)
        val limitY = ((height * scale(limited) - spanY) / 2f).coerceAtLeast(0f)
        val dx = (x * c + y * s).coerceIn(-limitX, limitX)
        val dy = (y * c - x * s).coerceIn(-limitY, limitY)
        return current.copy(zoom = limited, x = dx * c - dy * s, y = dx * s + dy * c)
    }

    /** Одна матрица для экрана и сохраняемого WebP. */
    fun matrixValues(state: CropTransform, frameWidth: Float, centerX: Float, centerY: Float): FloatArray {
        val scale = scale(state.zoom) * frameWidth
        val a = c * scale
        val b = s * scale
        return floatArrayOf(
            a, -b, centerX + state.x * frameWidth - (a * width - b * height) / 2f,
            b,  a, centerY + state.y * frameWidth - (b * width + a * height) / 2f,
            0f, 0f, 1f
        )
    }

    companion object {
        const val MAX_ZOOM = 5f
    }
}

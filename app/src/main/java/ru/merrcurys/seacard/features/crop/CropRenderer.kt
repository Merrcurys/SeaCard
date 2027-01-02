package ru.merrcurys.seacard.features.crop

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import ru.merrcurys.seacard.core.design.CARD_ASPECT_RATIO
import ru.merrcurys.seacard.core.utils.CoverBitmapStorage
import kotlin.math.roundToInt

/** ImageDecoder учитывает EXIF. Ограничиваем память ещё до декодирования. */
internal fun decodeCropImage(resolver: ContentResolver, uri: Uri): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val width = info.size.width
        val height = info.size.height
        val factor = 2400f / maxOf(width, height)
        if (factor < 1f) {
            decoder.setTargetSize(
                (width * factor).roundToInt().coerceAtLeast(1),
                (height * factor).roundToInt().coerceAtLeast(1)
            )
        }
    }

internal class CropRenderer(private val image: Bitmap) {
    private val photo = Paint(Paint.FILTER_BITMAP_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private val mask = Path()

    fun geometry(state: CropTransform) = CropGeometry(image.width, image.height, state.angle)

    fun draw(
        canvas: Canvas, state: CropTransform, width: Float, height: Float,
        frameWidth: Float, radius: Float, density: Float, showGrid: Boolean
    ) {
        val cx = width / 2f
        val cy = height / 2f
        val w = frameWidth / 2f
        val h = w / CARD_ASPECT_RATIO
        val frame = RectF(cx - w, cy - h, cx + w, cy + h)
        matrix.setValues(geometry(state).matrixValues(state, frameWidth, cx, cy))
        canvas.drawBitmap(image, matrix, photo)

        mask.rewind()
        mask.fillType = Path.FillType.EVEN_ODD
        mask.addRect(0f, 0f, width, height, Path.Direction.CW)
        mask.addRoundRect(frame, radius, radius, Path.Direction.CW)
        paint.style = Paint.Style.FILL
        paint.color = 0xB8090B10.toInt()
        canvas.drawPath(mask, paint)

        paint.style = Paint.Style.STROKE
        if (showGrid) {
            paint.strokeWidth = density * 0.75f
            paint.color = 0x77FFFFFF
            for (i in 1..2) {
                val x = frame.left + frame.width() * i / 3f
                val y = frame.top + frame.height() * i / 3f
                canvas.drawLine(x, frame.top, x, frame.bottom, paint)
                canvas.drawLine(frame.left, y, frame.right, y, paint)
            }
        }
        paint.color = Color.WHITE
        paint.strokeWidth = 1.5f * density
        canvas.drawRoundRect(frame, radius, radius, paint)
    }

    // Края остаются в файле: скругление накладывает сама карточка при показе.
    fun export(state: CropTransform): Bitmap {
        val width = CoverBitmapStorage.MAX_LONG_SIDE_PX
        val height = (width / CARD_ASPECT_RATIO).roundToInt()
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val outputMatrix = Matrix().apply {
            setValues(geometry(state).matrixValues(state, width.toFloat(), width / 2f, height / 2f))
        }
        Canvas(result).drawBitmap(image, outputMatrix, Paint(Paint.FILTER_BITMAP_FLAG))
        return result
    }
}

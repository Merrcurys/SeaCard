package ru.merrcurys.seacard.features.crop

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import ru.merrcurys.seacard.core.design.CARD_ASPECT_RATIO

class CropGeometryTest {
    @Test fun excessiveZoomOutRestoresCenterAndMinimumScale() {
        val geometry = CropGeometry(800, 1400, 0f)
        val moved = geometry.move(CropTransform(), 2f, panX = 0.3f, panY = -0.5f)
        assertEquals(CropTransform(), geometry.move(moved, 0.98f, panY = 1f))
    }

    @Test fun pinchKeepsThePointUnderTheFingers() {
        val geometry = CropGeometry(1920, 1080, 0f)
        val next = geometry.move(CropTransform(), 2f, focusX = 0.25f, focusY = -0.1f)
        assertTrue(abs(-0.25f - next.x) < 0.0001f)
        assertTrue(abs(0.1f - next.y) < 0.0001f)
    }

    @Test fun rotatedPhotoCoversAllFourCornersAtAnyPanLimit() {
        for ((w, h) in listOf(1600 to 900, 600 to 381, 800 to 1800, 500 to 500)) {
            for (turn in 0..3) for (tilt in -45..45 step 5) {
                val state = CropTransform(turns = turn, tilt = tilt.toFloat())
                val geometry = CropGeometry(w, h, state.angle)
                for (zoom in listOf(1f, 1.5f, 6f)) {
                    for (pan in listOf(10f, -10f)) {
                        val moved = geometry.move(state, zoom, pan, -pan)
                        assertTrue(moved.zoom <= CropGeometry.MAX_ZOOM)
                        val m = geometry.matrixValues(moved, 1f, 0f, 0f)
                        val det = m[0] * m[4] - m[1] * m[3]
                        for (x in listOf(-0.5f, 0.5f)) for (y in listOf(-0.5f, 0.5f)) {
                            val dx = x - m[2]
                            val dy = y / CARD_ASPECT_RATIO - m[5]
                            val sourceX = (dx * m[4] - dy * m[1]) / det
                            val sourceY = (dy * m[0] - dx * m[3]) / det
                            assertTrue(sourceX in -0.01f..(w + 0.01f))
                            assertTrue(sourceY in -0.01f..(h + 0.01f))
                        }
                    }
                }
            }
        }
    }

    @Test fun previewAndExportUseTheSameFraming() {
        val state = CropTransform(2f, 0.1f, -0.2f, turns = 1, tilt = 12f)
        val geometry = CropGeometry(1600, 900, state.angle)
        fun position(width: Float, cx: Float, cy: Float): Pair<Float, Float> {
            val m = geometry.matrixValues(state, width, cx, cy)
            return (m[0] * 740 + m[1] * 470 + m[2] - cx) / width to
                (m[3] * 740 + m[4] * 470 + m[5] - cy) / width
        }
        val screen = position(978f, 540f, 730f)
        val export = position(600f, 300f, 190.5f)
        assertTrue(abs(screen.first - export.first) < 0.00001f)
        assertTrue(abs(screen.second - export.second) < 0.00001f)
    }
}

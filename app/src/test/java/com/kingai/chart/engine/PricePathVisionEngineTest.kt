package com.kingai.chart.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max

class PricePathVisionEngineTest {
    @Test
    fun tracesSingleColorLineAndFindsTurningPoints() {
        val image = syntheticPath(0xFFFFFFFF.toInt())
        val result = PricePathVisionEngine.analyze(image)

        assertTrue("Expected a usable recovered path; coverage=${result.coverage}", result.coverage > 0.70)
        assertTrue("Expected path points", result.points.size > 100)
        assertTrue("Expected multiple swing points", result.pivots.size >= 4)
        assertTrue(result.accepted)
    }

    @Test
    fun pathGeometryIsIndependentOfStrokeColor() {
        val white = PricePathVisionEngine.analyze(syntheticPath(0xFFFFFFFF.toInt()))
        val cyan = PricePathVisionEngine.analyze(syntheticPath(0xFF00D5FF.toInt()))

        assertTrue(white.accepted)
        assertTrue(cyan.accepted)
        assertEquals(white.pivots.map { it.type }, cyan.pivots.map { it.type })
        assertTrue(white.pivots.zip(cyan.pivots).all { (a, b) -> kotlin.math.abs(a.x - b.x) <= 2 })
    }

    @Test
    fun flatImageDoesNotProduceAcceptedPath() {
        val image = PixelImage(480, 300, IntArray(480 * 300) { 0xFF20252D.toInt() })
        val result = PricePathVisionEngine.analyze(image)
        assertTrue(!result.accepted)
        assertTrue(result.points.isEmpty())
    }

    private fun syntheticPath(color: Int): PixelImage {
        val width = 520
        val height = 300
        val background = 0xFF151B24.toInt()
        val grid = 0xFF303846.toInt()
        val pixels = IntArray(width * height) { background }
        for (y in listOf(55, 100, 145, 190, 235)) {
            for (x in 20 until 500) pixels[y * width + x] = grid
        }

        val anchors = listOf(
            20 to 205, 75 to 115, 130 to 165, 190 to 75,
            250 to 145, 315 to 95, 380 to 195, 445 to 110, 499 to 155
        )
        for (segment in 0 until anchors.lastIndex) {
            val (x1, y1) = anchors[segment]
            val (x2, y2) = anchors[segment + 1]
            val dx = x2 - x1
            for (step in 0..dx) {
                val x = x1 + step
                val y = y1 + ((y2 - y1) * step.toDouble() / max(1, dx)).toInt()
                for (thickness in -1..1) {
                    val yy = (y + thickness).coerceIn(10, height - 11)
                    pixels[yy * width + x] = color
                }
            }
        }
        return PixelImage(width, height, pixels)
    }
}

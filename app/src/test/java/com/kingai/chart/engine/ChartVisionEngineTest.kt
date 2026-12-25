package com.kingai.chart.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class ChartVisionEngineTest {
    @Test
    fun recognizesSyntheticRedGreenCandlestickChart() {
        val result = ChartVisionEngine.analyze(syntheticCandlestickChart())
        assertEquals(ChartGuardStatus.ACCEPTED, result.guard.status)
        assertTrue("Expected at least 30 candles, got ${result.guard.detectedCandleCount}", result.guard.detectedCandleCount >= 30)
        assertNotNull(result.metrics)
        assertNotNull(result.metrics?.rsi14)
        assertTrue(result.guard.qualityScore in 0..100)
        assertTrue(result.guard.candleDetectionScore >= 56)
    }

    @Test
    fun acceptsNineLargeCandlesIncludingOneDoji() {
        val result = ChartVisionEngine.analyze(
            syntheticCandlestickChart(candleCount = 9, dojiIndices = setOf(4))
        )

        assertEquals(ChartGuardStatus.ACCEPTED, result.guard.status)
        assertEquals(9, result.guard.detectedCandleCount)
        assertNotNull(result.metrics)
        assertTrue(result.metrics?.candles?.any { it.direction == CandleDirection.NEUTRAL } == true)
    }


    @Test
    fun recognizesChartWithAtLeastNinetyFivePercentDojiAndWeakBodies() {
        val weakBodyIndices = (0 until 40).filter { it >= 20 }.toSet()
        val dojiIndices = (0 until 40).filter { it < 20 }.toSet()
        val result = ChartVisionEngine.analyze(
            syntheticCandlestickChart(
                candleCount = 40,
                dojiIndices = dojiIndices,
                weakBodyIndices = weakBodyIndices
            )
        )

        assertEquals(ChartGuardStatus.ACCEPTED, result.guard.status)
        assertEquals(40, result.guard.detectedCandleCount)
        assertEquals(40, result.metrics?.candles?.size)
        assertTrue((result.metrics?.candles?.count {
            it.direction == CandleDirection.NEUTRAL
        } ?: 0) >= 20)
    }

    @Test
    fun insufficientCandidateCountCannotReceiveHighDetectionScore() {
        val result = ChartVisionEngine.analyze(
            syntheticCandlestickChart(candleCount = 2)
        )
        assertTrue(result.guard.detectedCandleCount < 8)
        assertTrue(result.guard.candleDetectionScore <= 40)
        assertTrue(result.metrics == null)
    }

    @Test
    fun recognizesCandlesWhenBullishColorShiftsTowardBlue() {
        val result = ChartVisionEngine.analyze(
            syntheticCandlestickChart(bullishColor = 0xFF4A9FEA.toInt())
        )

        assertEquals(ChartGuardStatus.ACCEPTED, result.guard.status)
        assertTrue(result.guard.detectedCandleCount >= 30)
        assertTrue(result.guard.bullishCandles > 0)
        assertTrue(result.guard.bearishCandles > 0)
        assertTrue(result.guard.candleDetectionScore >= 56)
    }

    @Test
    fun countsNeutralCandlesButOnlyUsesDojiWhenCloseIsGeometricallyKnown() {
        val result = ChartVisionEngine.analyze(
            syntheticCandlestickChart(
                neutralCandleIndices = setOf(4, 8, 12),
                dojiIndices = setOf(12)
            )
        )

        assertEquals(ChartGuardStatus.ACCEPTED, result.guard.status)
        assertEquals(46, result.guard.detectedCandleCount)
        assertEquals(3, result.guard.neutralCandles)
        assertEquals(44, result.metrics?.candles?.size)
        assertTrue(result.metrics?.candles?.any { it.direction == CandleDirection.NEUTRAL } == true)
    }

    @Test
    fun countsThinVerticalCandidatesButRefusesUnreliableBodyWickAnalysis() {
        val result = ChartVisionEngine.analyze(syntheticCandlestickChart(bodyWidth = 1))

        assertEquals(ChartGuardStatus.UNSUPPORTED_CANDLE_STYLE, result.guard.status)
        assertTrue(result.guard.detectedCandleCount >= 30)
        assertTrue(result.guard.candleDetectionScore < 50)
        assertTrue(result.guard.qualityScore in 0..100)
    }


    @Test
    fun acceptsWicklessCandlesWhenTheirRangesDoNotShareHistogramBaseline() {
        val result = ChartVisionEngine.analyze(
            syntheticCandlestickChart(wickless = true)
        )
        assertEquals(ChartGuardStatus.ACCEPTED, result.guard.status)
        assertTrue(result.guard.detectedCandleCount >= 30)
    }

    @Test
    fun rejectsOrdinaryFlatImage() {
        val image = PixelImage(480, 300, IntArray(480 * 300) { 0xFF20252D.toInt() })
        val result = ChartVisionEngine.analyze(image)
        assertTrue(result.guard.status == ChartGuardStatus.REJECTED_NOT_CHART || result.guard.status == ChartGuardStatus.UNSUPPORTED_CANDLE_STYLE)
        assertEquals(null, result.metrics)
    }


    @Test
    fun rejectsRegularHistogramBarsWithoutWicks() {
        val width = 480
        val height = 300
        val pixels = IntArray(width * height) { 0xFF111923.toInt() }
        for (i in 0 until 40) {
            val centerX = 20 + i * 10
            val top = 100 + (i % 7) * 7
            val bottom = 180
            val color = if (i % 2 == 0) 0xFF26A69A.toInt() else 0xFFEF5350.toInt()
            for (x in centerX - 2..centerX + 2) {
                for (y in top..bottom) pixels[y * width + x] = color
            }
        }
        val result = ChartVisionEngine.analyze(PixelImage(width, height, pixels))
        assertTrue(result.guard.status != ChartGuardStatus.ACCEPTED)
        assertEquals(null, result.metrics)
    }


    @Test
    fun rejectsRandomColorImage() {
        val width = 480
        val height = 300
        var seed = 1234567
        val pixels = IntArray(width * height) {
            seed = (seed * 1103515245 + 12345) and 0x7fffffff
            val red = (seed ushr 16) and 0xFF
            seed = (seed * 1103515245 + 12345) and 0x7fffffff
            val green = (seed ushr 16) and 0xFF
            seed = (seed * 1103515245 + 12345) and 0x7fffffff
            val blue = (seed ushr 16) and 0xFF
            (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
        }
        val result = ChartVisionEngine.analyze(PixelImage(width, height, pixels))
        assertTrue(result.guard.status != ChartGuardStatus.ACCEPTED)
        assertEquals(null, result.metrics)
    }

    private fun syntheticCandlestickChart(
        bullishColor: Int = 0xFF26A69A.toInt(),
        bearishColor: Int = 0xFFEF5350.toInt(),
        bodyWidth: Int = 5,
        neutralCandleIndices: Set<Int> = emptySet(),
        dojiIndices: Set<Int> = emptySet(),
        weakBodyIndices: Set<Int> = emptySet(),
        wickless: Boolean = false,
        candleCount: Int = 46
    ): PixelImage {
        val width = 540
        val height = 320
        val pixels = IntArray(width * height) { 0xFF111923.toInt() }
        val grid = 0xFF303A48.toInt()
        for (y in listOf(55, 95, 135, 175, 215)) {
            for (x in 12 until 480) pixels[y * width + x] = grid
        }

        var previousClose = 84.0
        for (i in 0 until candleCount) {
            val open = if (i == 0) 83.0 else previousClose
            val close = if (i in dojiIndices) open
                else open + if (i % 5 == 0) -1.35 else 1.55 + (i % 3) * 0.12
            // A doji has a near-zero open/close body but still needs enough wick
            // pixels in this synthetic raster to preserve that ratio after rounding.
            val high = max(open, close) + if (i in dojiIndices) 4.5 else 2.2 + (i % 3) * 0.35
            val low = min(open, close) - if (i in dojiIndices) 4.5 else 2.0 + (i % 4) * 0.25
            val bullish = close >= open
            val color = when {
                i in neutralCandleIndices -> 0xFFB0B0B0.toInt()
                bullish -> bullishColor
                else -> bearishColor
            }
            val centerX = 29 + i * 9
            fun yFor(price: Double): Int = (222.0 - (price - 75.0) * 1.65).toInt().coerceIn(44, 245)
            val highY = yFor(high)
            val lowY = yFor(low)
            val bodyTop = min(yFor(open), yFor(close))
            val bodyBottom = max(yFor(open), yFor(close))
            if (!wickless) {
                for (y in highY..lowY) pixels[y * width + centerX] = color
            }
            val bodyLeft = centerX - bodyWidth / 2
            val bodyRight = bodyLeft + bodyWidth - 1
            val drawnBodyTop = if (wickless) highY else bodyTop
            val drawnBodyBottom = if (wickless) lowY else if (i in dojiIndices || i in weakBodyIndices) bodyTop else max(bodyTop + 1, bodyBottom)
            for (x in bodyLeft..bodyRight) {
                for (y in drawnBodyTop..drawnBodyBottom) pixels[y * width + x] = color
            }
            previousClose = close
        }
        return PixelImage(width, height, pixels)
    }
}

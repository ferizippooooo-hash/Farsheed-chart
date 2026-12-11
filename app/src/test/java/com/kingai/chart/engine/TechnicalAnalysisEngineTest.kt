package com.kingai.chart.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TechnicalAnalysisEngineTest {
    @Test
    fun risingSeriesProducesHighRsiAndPositiveDirectionalMovement() {
        val metrics = TechnicalAnalysisEngine.analyze(series(1.0), visiblePlotHeight = 500.0)
        assertNotNull(metrics.rsi14)
        assertTrue("RSI should be near 100 for a strictly rising series", metrics.rsi14!! > 99.0)
        assertNotNull(metrics.adx14)
        assertNotNull(metrics.plusDi14)
        assertNotNull(metrics.minusDi14)
        assertTrue("+DI should dominate in a rising series", metrics.plusDi14!! > metrics.minusDi14!!)
        assertEquals(TrendBias.BULLISH, metrics.bias)
    }

    @Test
    fun fallingSeriesProducesLowRsiAndNegativeDirectionalMovement() {
        val metrics = TechnicalAnalysisEngine.analyze(series(-1.0), visiblePlotHeight = 500.0)
        assertNotNull(metrics.rsi14)
        assertTrue("RSI should be near zero for a strictly falling series", metrics.rsi14!! < 1.0)
        assertNotNull(metrics.adx14)
        assertTrue("-DI should dominate in a falling series", metrics.minusDi14!! > metrics.plusDi14!!)
        assertEquals(TrendBias.BEARISH, metrics.bias)
    }

    @Test
    fun flatSeriesReturnsNeutralRsi() {
        val metrics = TechnicalAnalysisEngine.analyze(series(0.0), visiblePlotHeight = 500.0)
        assertEquals(50.0, metrics.rsi14!!, 0.0001)
    }

    private fun series(step: Double): List<ExtractedCandle> {
        val result = ArrayList<ExtractedCandle>()
        var previousClose = 100.0
        repeat(45) { index ->
            val close = previousClose + step
            val open = previousClose
            result += ExtractedCandle(
                x = index * 8,
                open = open,
                high = maxOf(open, close) + 1.0,
                low = minOf(open, close) - 1.0,
                close = close,
                direction = when {
                    close > open -> CandleDirection.BULLISH
                    close < open -> CandleDirection.BEARISH
                    else -> CandleDirection.NEUTRAL
                },
                bodyHeightPx = 2,
                fullRangePx = 4
            )
            previousClose = close
        }
        return result
    }
}

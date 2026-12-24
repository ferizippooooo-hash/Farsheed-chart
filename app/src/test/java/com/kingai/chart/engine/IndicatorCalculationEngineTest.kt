package com.kingai.chart.engine

import org.junit.Assert.*
import org.junit.Test

class IndicatorCalculationEngineTest {

    @Test
    fun emaUsesSmaSeedAndExpectedRecursion() {
        val result = MovingAverageCalculator.calculate(
            listOf(1.0, 2.0, 3.0, 4.0, 5.0),
            MovingAverageCalculator.Type.EMA,
            3
        )

        assertEquals(1.0, result[0]!!, 0.001)
        assertEquals(1.5, result[1]!!, 0.001)
        assertEquals(2.25, result[2]!!, 0.001)
        assertEquals(3.125, result[3]!!, 0.001)
        assertEquals(4.0625, result[4]!!, 0.001)
    }

    @Test
    fun smaAndHmaProduceAlignedSeries() {
        val values = (1..40).map { it.toDouble() }
        val sma = MovingAverageCalculator.calculate(values, MovingAverageCalculator.Type.SMA, 10)
        val hma = MovingAverageCalculator.calculate(values, MovingAverageCalculator.Type.HMA, 10)

        assertNull(sma[8])
        assertEquals(5.5, sma[9]!!, 0.001)
        assertNotNull(hma.last())
    }

    @Test
    fun matchesKnownDemaAtrTrailingBandValues() {
        val result = DemaAtrCalculator.calculate(
            candles(count = 5, step = 2.0),
            demaLength = 2,
            atrLength = 2,
            atrFactor = 1.0,
            warmupMultiplier = 1
        )

        assertEquals(DemaAtrCalculator.Status.READY, result.status)
        assertEquals(2.9375, result.latest!!.atr, 0.000001)
        assertEquals(107.9670781893, result.latest!!.demaBasis, 0.00001)
        assertEquals(105.0295781893, result.latest!!.trailingLine, 0.00001)
    }

    @Test
    fun demaAtrRisesOnStrongUpwardMovement() {
        val result = DemaAtrCalculator.calculate(candles(count = 70, step = 5.0))

        assertEquals(DemaAtrCalculator.Status.READY, result.status)
        assertNotNull(result.latest)
        assertEquals(DemaAtrCalculator.Direction.UP, result.latest!!.direction)
        assertTrue(result.latest!!.trailingLine > result.points.first().trailingLine)
    }

    @Test
    fun demaAtrFallsOnStrongDownwardMovement() {
        val result = DemaAtrCalculator.calculate(candles(count = 70, step = -5.0))

        assertEquals(DemaAtrCalculator.Status.READY, result.status)
        assertEquals(DemaAtrCalculator.Direction.DOWN, result.latest!!.direction)
        assertTrue(result.latest!!.trailingLine < result.points.first().trailingLine)
    }

    @Test
    fun demaAtrStaysFlatInAConstantRange() {
        val result = DemaAtrCalculator.calculate(candles(count = 70, step = 0.0))

        assertEquals(DemaAtrCalculator.Status.READY, result.status)
        assertEquals(DemaAtrCalculator.Direction.FLAT, result.latest!!.direction)
        assertEquals(result.points.first().trailingLine, result.latest!!.trailingLine, 0.001)
    }

    @Test
    fun defaultDemaAtrWarmupRequiresSeventyCandlesForSevenFourteenSettings() {
        val result = DemaAtrCalculator.calculate(candles(count = 69, step = 2.0))

        assertEquals(DemaAtrCalculator.Status.INSUFFICIENT_HISTORY, result.status)
        assertEquals(70, result.minimumRequiredCandles)
    }

    @Test
    fun demaAtrRefusesInsufficientVisibleHistory() {
        val result = DemaAtrCalculator.calculate(candles(count = 30, step = 2.0))

        assertEquals(DemaAtrCalculator.Status.INSUFFICIENT_HISTORY, result.status)
        assertTrue(result.points.isEmpty())
    }

    @Test
    fun unusableLatestCandleBreaksTheContiguousCalculationWindow() {
        val values = candles(count = 70, step = 2.0).toMutableList()
        values[values.lastIndex] = values.last().copy(usableForIndicators = false)

        val result = DemaAtrCalculator.calculate(values)

        assertEquals(DemaAtrCalculator.Status.INSUFFICIENT_HISTORY, result.status)
    }

    private fun candles(count: Int, step: Double): List<CandlePriceMapper.CalibratedCandle> =
        (0 until count).map { index ->
            val close = 100.0 + index * step
            CandlePriceMapper.CalibratedCandle(
                centerX = index * 6,
                open = close - step,
                high = close + 1.0,
                low = close - 1.0,
                close = close,
                direction = CandleDirection.BULLISH,
                confidence = 0.95,
                isDoji = false,
                isWeakBody = false,
                geometryAmbiguous = false,
                usableForIndicators = true
            )
        }
}

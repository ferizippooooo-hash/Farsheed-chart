package com.kingai.chart.engine

import org.junit.Assert.*
import org.junit.Test

class PriceScaleCalibrationEngineTest {

    @Test
    fun mapsLinearPriceAxisFromThreeVisibleTicks() {
        val result = PriceScaleCalibrationEngine.calibrate(
            listOf(
                PriceScaleCalibrationEngine.AxisTick(100.0, 10000.0),
                PriceScaleCalibrationEngine.AxisTick(200.0, 6000.0),
                PriceScaleCalibrationEngine.AxisTick(300.0, 2000.0)
            )
        )

        assertEquals(PriceScaleCalibrationEngine.Status.ACCEPTED, result.status)
        assertEquals(PriceScaleCalibrationEngine.ScaleType.LINEAR, result.scaleType)
        assertEquals(8000.0, result.priceAt(150.0)!!, 0.001)
        assertTrue(result.fitQuality > 0.9)
    }

    @Test
    fun mapsLogarithmicPriceAxisWhenRatiosAreConsistent() {
        val result = PriceScaleCalibrationEngine.calibrate(
            listOf(
                PriceScaleCalibrationEngine.AxisTick(100.0, 10000.0),
                PriceScaleCalibrationEngine.AxisTick(200.0, 1000.0),
                PriceScaleCalibrationEngine.AxisTick(300.0, 100.0)
            )
        )

        assertEquals(PriceScaleCalibrationEngine.Status.ACCEPTED, result.status)
        assertEquals(PriceScaleCalibrationEngine.ScaleType.LOGARITHMIC, result.scaleType)
        assertEquals(kotlin.math.sqrt(10000.0 * 1000.0), result.priceAt(150.0)!!, 0.001)
    }

    @Test
    fun refusesToGuessScaleFromOnlyTwoTicks() {
        val result = PriceScaleCalibrationEngine.calibrate(
            listOf(
                PriceScaleCalibrationEngine.AxisTick(100.0, 1000.0),
                PriceScaleCalibrationEngine.AxisTick(200.0, 900.0)
            )
        )

        assertEquals(PriceScaleCalibrationEngine.Status.AMBIGUOUS_SCALE, result.status)
        assertNull(result.priceAt(150.0))
    }

    @Test
    fun acceptsTwoTicksWhenUserExplicitlySelectsLinearScale() {
        val result = PriceScaleCalibrationEngine.calibrate(
            listOf(
                PriceScaleCalibrationEngine.AxisTick(100.0, 1000.0),
                PriceScaleCalibrationEngine.AxisTick(200.0, 900.0)
            ),
            PriceScaleCalibrationEngine.ScaleType.LINEAR
        )

        assertEquals(PriceScaleCalibrationEngine.Status.ACCEPTED, result.status)
        assertEquals(950.0, result.priceAt(150.0)!!, 0.001)
    }

    @Test
    fun supportsNegativeLinearPricesForMarketsThatCanTradeBelowZero() {
        val result = PriceScaleCalibrationEngine.calibrate(
            listOf(
                PriceScaleCalibrationEngine.AxisTick(100.0, 20.0),
                PriceScaleCalibrationEngine.AxisTick(200.0, 0.0),
                PriceScaleCalibrationEngine.AxisTick(300.0, -20.0)
            )
        )

        assertEquals(PriceScaleCalibrationEngine.Status.ACCEPTED, result.status)
        assertEquals(PriceScaleCalibrationEngine.ScaleType.LINEAR, result.scaleType)
        assertEquals(10.0, result.priceAt(150.0)!!, 0.001)
    }

    @Test
    fun rejectsNonMonotonicAxisTicks() {
        val result = PriceScaleCalibrationEngine.calibrate(
            listOf(
                PriceScaleCalibrationEngine.AxisTick(100.0, 1000.0),
                PriceScaleCalibrationEngine.AxisTick(200.0, 1100.0),
                PriceScaleCalibrationEngine.AxisTick(300.0, 900.0)
            )
        )

        assertEquals(PriceScaleCalibrationEngine.Status.INVALID_TICKS, result.status)
    }

    @Test
    fun mapsBullishAndNeutralCandlePricesWithoutInventingNeutralOpenClose() {
        val calibration = PriceScaleCalibrationEngine.calibrate(
            listOf(
                PriceScaleCalibrationEngine.AxisTick(100.0, 1000.0),
                PriceScaleCalibrationEngine.AxisTick(200.0, 900.0),
                PriceScaleCalibrationEngine.AxisTick(300.0, 800.0)
            ),
            PriceScaleCalibrationEngine.ScaleType.LINEAR
        )
        val bullish = candle(
            direction = CandleVisionEngine.CandleDirection.BULLISH,
            openY = 170,
            closeY = 130
        )
        val neutral = candle(
            direction = CandleVisionEngine.CandleDirection.NEUTRAL,
            openY = null,
            closeY = null
        )

        val mapped = CandlePriceMapper.map(listOf(bullish, neutral), calibration)

        assertEquals(2, mapped.size)
        assertEquals(930.0, mapped[0].open!!, 0.001)
        assertEquals(970.0, mapped[0].close!!, 0.001)
        assertEquals(1000.0, mapped[0].high, 0.001)
        assertEquals(900.0, mapped[0].low, 0.001)
        assertTrue(mapped[0].usableForIndicators)
        assertNull(mapped[1].open)
        assertNull(mapped[1].close)
        assertFalse(mapped[1].usableForIndicators)
    }

    @Test
    fun mapsDojiCloseFromBodyCenterWithoutInventingDirection() {
        val calibration = PriceScaleCalibrationEngine.calibrate(
            listOf(
                PriceScaleCalibrationEngine.AxisTick(100.0, 1000.0),
                PriceScaleCalibrationEngine.AxisTick(200.0, 900.0),
                PriceScaleCalibrationEngine.AxisTick(300.0, 800.0)
            ),
            PriceScaleCalibrationEngine.ScaleType.LINEAR
        )
        val doji = candle(
            direction = CandleVisionEngine.CandleDirection.NEUTRAL,
            openY = null,
            closeY = null,
            isDoji = true,
            ambiguous = false
        )

        val mapped = CandlePriceMapper.map(listOf(doji), calibration).single()

        assertEquals(950.0, mapped.close!!, 0.001)
        assertEquals(mapped.open!!, mapped.close!!, 0.001)
        assertTrue(mapped.isDoji)
        assertTrue(mapped.usableForIndicators)
    }

    private fun candle(
        direction: CandleVisionEngine.CandleDirection,
        openY: Int?,
        closeY: Int?,
        isDoji: Boolean = false,
        ambiguous: Boolean = direction == CandleVisionEngine.CandleDirection.NEUTRAL
    ) = CandleVisionEngine.Candle(
        centerX = 120,
        left = 116,
        right = 124,
        highY = 100,
        lowY = 200,
        bodyTopY = 130,
        bodyBottomY = 170,
        openY = openY,
        closeY = closeY,
        bodyHeightPx = 40,
        upperWickPx = 30,
        lowerWickPx = 30,
        direction = direction,
        confidence = 0.9,
        isDoji = isDoji,
        isWeakBody = false,
        geometryAmbiguous = ambiguous
    )
}

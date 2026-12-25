package com.kingai.chart.engine

import org.junit.Assert.*
import org.junit.Test

class PriceDataReconstructionEngineTest {

    @Test
    fun reconstructsCandlePricesFromKnownLinearAxisTicks() {
        val result = PriceDataReconstructionEngine.reconstructFromTicks(
            candles = listOf(candle()),
            ticks = listOf(
                PriceScaleCalibrationEngine.AxisTick(100.0, 1000.0),
                PriceScaleCalibrationEngine.AxisTick(200.0, 900.0),
                PriceScaleCalibrationEngine.AxisTick(300.0, 800.0)
            ),
            requestedScale = PriceScaleCalibrationEngine.ScaleType.LINEAR,
            recognizedLabels = listOf("1000", "900", "800")
        )

        assertEquals(PriceDataReconstructionEngine.Status.ACCEPTED, result.status)
        assertEquals(1, result.candleCount)
        assertEquals(1, result.usableCandleCount)
        assertEquals(930.0, result.candles.single().open!!, 0.001)
        assertEquals(970.0, result.candles.single().close!!, 0.001)
        assertEquals(listOf("1000", "900", "800"), result.recognizedAxisLabels)
    }

    @Test
    fun refusesToGuessLinearOrLogScaleFromTwoPositiveTicks() {
        val result = PriceDataReconstructionEngine.reconstructFromTicks(
            candles = listOf(candle()),
            ticks = listOf(
                PriceScaleCalibrationEngine.AxisTick(100.0, 1000.0),
                PriceScaleCalibrationEngine.AxisTick(200.0, 900.0)
            )
        )

        assertEquals(PriceDataReconstructionEngine.Status.AXIS_SCALE_AMBIGUOUS, result.status)
        assertFalse(result.accepted)
        assertTrue(result.candles.isEmpty())
    }

    @Test
    fun rejectsAmbiguousCandleGeometryBeforePriceMapping() {
        val ambiguous = candle().copy(geometryAmbiguous = true)
        val result = PriceDataReconstructionEngine.reconstructFromTicks(
            candles = listOf(ambiguous),
            ticks = listOf(
                PriceScaleCalibrationEngine.AxisTick(100.0, 1000.0),
                PriceScaleCalibrationEngine.AxisTick(200.0, 900.0),
                PriceScaleCalibrationEngine.AxisTick(300.0, 800.0)
            ),
            requestedScale = PriceScaleCalibrationEngine.ScaleType.LINEAR
        )

        assertEquals(PriceDataReconstructionEngine.Status.PRICE_MAPPING_UNRELIABLE, result.status)
    }

    private fun candle() = CandleVisionEngine.Candle(
        centerX = 120,
        left = 116,
        right = 124,
        highY = 100,
        lowY = 200,
        bodyTopY = 130,
        bodyBottomY = 170,
        openY = 170,
        closeY = 130,
        bodyHeightPx = 40,
        upperWickPx = 30,
        lowerWickPx = 30,
        direction = CandleDirection.BULLISH,
        confidence = 0.9,
        isDoji = false,
        isWeakBody = false,
        geometryAmbiguous = false
    )
}

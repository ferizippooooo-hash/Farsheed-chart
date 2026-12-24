package com.kingai.chart.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class CandleVisionEngineTest {
    @Test
    fun estimatesPlotBoundsFromGridInsteadOfFixedImagePercentages() {
        val image = chartImage(
            count = 24,
            colorFor = { if (it % 2 == 0) 0xFF35B8A8.toInt() else 0xFFE86A62.toInt() },
            bodyHeightFor = { 4 }
        )

        val result = CandleVisionEngine.analyze(image)

        assertTrue("Plot should begin before the first candle", result.plotLeft < 18)
        assertTrue("Plot should include the last candle", result.plotRight > 18 + 23 * 14)
        assertTrue("Plot should include the upper grid margin", result.plotTop < 55)
        assertTrue("Plot should include the lower grid margin", result.plotBottom > 235)
        assertEquals(24, result.candles.size)
    }

    @Test
    fun countsCandlesWhenBullishColorIsShiftedTowardBlue() {
        val image = chartImage(
            count = 32,
            colorFor = { index -> if (index % 2 == 0) 0xFF35A8F5.toInt() else 0xFFF06B65.toInt() },
            bodyHeightFor = { index -> if (index % 7 == 0) 1 else 4 }
        )

        val result = CandleVisionEngine.analyze(image)

        assertTrue("Expected a usable geometric candle extraction", result.accepted)
        assertEquals(32, result.candles.size)
        assertTrue("Thin bodies must be retained", result.candles.any { it.isWeakBody || it.isDoji })
    }

    @Test
    fun retainsDojiAndVeryThinBodyCandidates() {
        val image = chartImage(
            count = 24,
            colorFor = { index -> if (index % 2 == 0) 0xFF35C8C0.toInt() else 0xFFE86A62.toInt() },
            bodyHeightFor = { index -> when {
                index % 6 == 0 -> 1
                index % 6 == 1 -> 2
                else -> 5
            } }
        )

        val result = CandleVisionEngine.analyze(image)

        assertEquals(24, result.candles.size)
        assertTrue(result.candles.any { it.isDoji })
        assertTrue(result.candles.any { it.isWeakBody })
        assertTrue(result.candles.all { it.highY <= it.lowY })
    }


    @Test
    fun recognizesFortyCandlesWhenNinetyFivePercentHaveDojiOrWeakBodies() {
        val image = chartImage(
            count = 40,
            colorFor = { index -> if (index % 2 == 0) 0xFF35B8A8.toInt() else 0xFFE86A62.toInt() },
            bodyHeightFor = { index -> if (index < 38) 1 else 5 },
            spacing = 12
        )

        val result = CandleVisionEngine.analyze(image)

        assertTrue("The synthetic chart should remain geometrically readable", result.accepted)
        assertEquals("Doji/weak candles must not be dropped", 40, result.candles.size)
        assertTrue("At least 95% should be classified as doji or weak-body",
            result.candles.count { it.isDoji || it.isWeakBody } >= 38)
        assertTrue("Every candle must retain a separated body geometry",
            result.candles.none { it.geometryAmbiguous })
    }

    @Test
    fun classifiesLongUpperAndLowerWicksWithoutLosingMediumBodyClass() {
        val image = chartImage(
            count = 6,
            colorFor = { 0xFF35B8A8.toInt() },
            bodyHeightFor = { 20 },
            bodyOffsetFor = { index -> if (index % 2 == 0) 25 else 2 }
        )
        val result = CandleVisionEngine.analyze(image)

        assertEquals(6, result.candles.size)
        val upperWickCandles = result.candles.filter {
            it.wickProfile == CandleVisionEngine.WickProfile.LONG_UPPER
        }
        val lowerWickCandles = result.candles.filter {
            it.wickProfile == CandleVisionEngine.WickProfile.LONG_LOWER
        }
        assertTrue("Long upper wicks must be represented", upperWickCandles.isNotEmpty())
        assertTrue("Long lower wicks must be represented", lowerWickCandles.isNotEmpty())
        assertTrue((upperWickCandles + lowerWickCandles).all {
            it.bodyClass == CandleVisionEngine.BodyClass.MEDIUM
        })
        assertTrue(result.candles.all { it.bodyToRangeRatio > 0.0 })
    }

    @Test
    fun geometryCountDoesNotDependOnBullishOrBearishClassification() {
        val bullish = chartImage(20, { 0xFF31B8A8.toInt() }, { 3 })
        val blueCast = chartImage(20, { 0xFF4A9FEA.toInt() }, { 3 })

        val bullishResult = CandleVisionEngine.analyze(bullish)
        val blueResult = CandleVisionEngine.analyze(blueCast)

        assertEquals(bullishResult.candles.size, blueResult.candles.size)
        assertEquals(20, blueResult.candles.size)
    }

    @Test
    fun separatesTouchingCandleBodiesWhenTheirWickPeaksAreDistinct() {
        val image = touchingCandlesImage()
        val result = CandleVisionEngine.analyze(image)

        assertEquals(2, result.candles.size)
        assertTrue(result.candles.all { !it.geometryAmbiguous })
        assertTrue(result.candles.all { it.bodyHeightPx > 0 })
    }


    @Test
    fun recognizesCandlesWithAlternativeBrightPaletteOnLightBackground() {
        val width = 520
        val height = 280
        val pixels = IntArray(width * height) { 0xFFF7F8FA.toInt() }
        val colors = listOf(0xFF2878D0.toInt(), 0xFFE0A52B.toInt(), 0xFF8A63C7.toInt())
        for (index in 0 until 24) {
            val center = 22 + index * 19
            val top = 65 + (index % 4) * 4
            val bottom = top + 50 + (index % 3) * 3
            val bodyTop = top + if (index % 3 == 0) 2 else 18
            val bodyBottom = bodyTop + if (index % 3 == 0) 1 else 12
            val color = colors[index % colors.size]
            for (y in top..bottom) pixels[y * width + center] = color
            for (x in center - 3..center + 3) {
                for (y in bodyTop..bodyBottom) pixels[y * width + x] = color
            }
        }
        val result = CandleVisionEngine.analyze(PixelImage(width, height, pixels))
        assertEquals(24, result.candles.size)
        assertTrue(result.candles.all { it.direction == CandleDirection.NEUTRAL })
        assertTrue(result.candles.all { !it.geometryAmbiguous })
    }

    @Test
    fun recognizesWhiteCandlesOnDarkMonochromeTheme() {
        val image = chartImage(
            count = 24,
            colorFor = { 0xFFF4F4F4.toInt() },
            bodyHeightFor = { if (it % 5 == 0) 1 else 4 }
        )
        val result = CandleVisionEngine.analyze(image)
        assertEquals(24, result.candles.size)
        assertTrue(result.candles.all { it.direction == CandleDirection.NEUTRAL })
    }

    @Test
    fun recognizesBlackCandlesOnLightMonochromeTheme() {
        val width = 520
        val height = 280
        val pixels = IntArray(width * height) { 0xFFFAFAFA.toInt() }
        val grid = 0xFFE6E6E6.toInt()
        for (y in listOf(55, 100, 145, 190, 235)) {
            for (x in 8 until width - 8) pixels[y * width + x] = grid
        }
        for (index in 0 until 24) {
            val center = 18 + index * 14
            val top = 72 + (index % 5) * 4
            val bottom = top + 44 + (index % 4) * 2
            val bodyTop = top + 15
            val bodyBottom = bodyTop + 4
            for (y in top..bottom) pixels[y * width + center] = 0xFF202020.toInt()
            for (x in center - 2..center + 2) {
                for (y in bodyTop..bodyBottom) pixels[y * width + x] = 0xFF202020.toInt()
            }
        }
        val result = CandleVisionEngine.analyze(PixelImage(width, height, pixels))
        assertEquals(24, result.candles.size)
        assertTrue(result.candles.all { it.direction == CandleDirection.NEUTRAL })
    }

    @Test
    fun retainsThinBodiesNearTopMiddleAndBottomOfLongWickRange() {
        val image = chartImage(
            count = 18,
            colorFor = { 0xFF4A9FEA.toInt() },
            bodyHeightFor = { 1 },
            bodyOffsetFor = { index -> when (index % 3) { 0 -> 2; 1 -> 20; else -> 38 } }
        )
        val result = CandleVisionEngine.analyze(image)
        assertEquals(18, result.candles.size)
        assertTrue(result.candles.all { it.isDoji && it.isWeakBody })
        assertTrue(result.candles.all { it.upperWickPx >= 0 && it.lowerWickPx >= 0 })
    }

    @Test
    fun keepsCandleCountWhenDiagonalIndicatorCrossesTheCandleField() {
        val width = 520
        val height = 280
        val pixels = IntArray(width * height) { 0xFF101B35.toInt() }
        val candleColor = 0xFF35B8A8.toInt()
        val indicatorColor = 0xFFFFC857.toInt()

        for (index in 0 until 24) {
            val center = 18 + index * 14
            val top = 72 + (index % 5) * 4
            val bottom = top + 44 + (index % 4) * 2
            val bodyTop = top + 15
            val bodyBottom = bodyTop + 5
            for (y in top..bottom) pixels[y * width + center] = candleColor
            for (x in center - 2..center + 2) {
                for (y in bodyTop..bodyBottom) pixels[y * width + x] = candleColor
            }
        }

        // A continuous moving-average-like trace bridges the empty columns between candles.
        for (x in 8 until width - 8) {
            val y = 105 + ((x * 3) / 17) % 70
            pixels[y * width + x] = indicatorColor
        }

        val result = CandleVisionEngine.analyze(PixelImage(width, height, pixels))
        assertEquals("Overlay must not merge separate candle bodies", 24, result.candles.size)
    }

    private fun touchingCandlesImage(): PixelImage {
        val width = 240
        val height = 160
        val pixels = IntArray(width * height) { 0xFF101B35.toInt() }
        val centers = listOf(60 to 0xFF35B8A8.toInt(), 68 to 0xFFE86A62.toInt())
        for ((center, color) in centers) {
            for (y in 50..100) pixels[y * width + center] = color
            for (x in center - 4..center + 3) {
                for (y in 65..85) pixels[y * width + x] = color
            }
        }
        return PixelImage(width, height, pixels)
    }

    @Test
    fun countsCloselySpacedCandlesWithoutMergingThem() {
        val image = chartImage(
            count = 30,
            colorFor = { index -> if (index % 2 == 0) 0xFF35B8A8.toInt() else 0xFFE86A62.toInt() },
            bodyHeightFor = { 4 },
            spacing = 6
        )

        val result = CandleVisionEngine.analyze(image)

        assertTrue(result.accepted)
        assertEquals(30, result.candles.size)
    }

    @Test
    fun keepsOnePixelWideCandlesButDoesNotInventBodyAndWickSeparation() {
        val image = chartImage(
            count = 20,
            colorFor = { index -> if (index % 2 == 0) 0xFF35B8A8.toInt() else 0xFFE86A62.toInt() },
            bodyHeightFor = { 4 },
            bodyWidth = 1
        )

        val result = CandleVisionEngine.analyze(image)

        assertEquals(20, result.candles.size)
        assertTrue(result.candles.all { it.geometryAmbiguous })
        assertTrue(result.candles.all { it.bodyTopY == null && it.bodyBottomY == null })
        assertTrue(result.candles.all { it.bodyHeightPx == 0 })
        assertTrue(result.detectionConfidence < 0.48)
    }

    @Test
    fun onePixelTallBodyIsRecognizedAsDojiWhenItsWidthSeparatesItFromWicks() {
        val image = chartImage(
            count = 12,
            colorFor = { 0xFF35B8A8.toInt() },
            bodyHeightFor = { 1 },
            bodyWidth = 5
        )

        val result = CandleVisionEngine.analyze(image)

        assertEquals(12, result.candles.size)
        assertTrue(result.candles.all { it.bodyHeightPx == 1 })
        assertTrue(result.candles.all { it.isDoji && it.isWeakBody })
        assertTrue(result.candles.none { it.geometryAmbiguous })
    }

    @Test
    fun recognizesNeutralCandlesWithoutDroppingTheirCount() {
        val image = chartImage(
            count = 18,
            colorFor = { 0xFFB8B8B8.toInt() },
            bodyHeightFor = { 3 }
        )

        val result = CandleVisionEngine.analyze(image)

        assertEquals(18, result.candles.size)
        assertTrue(result.candles.all { it.direction == CandleDirection.NEUTRAL })
    }

    @Test
    fun separatesBodyFromBothLongWicks() {
        val image = chartImage(
            count = 12,
            colorFor = { 0xFF35B8A8.toInt() },
            bodyHeightFor = { 3 }
        )

        val result = CandleVisionEngine.analyze(image)

        assertEquals(12, result.candles.size)
        assertTrue(result.candles.all { it.bodyHeightPx == 3 })
        assertTrue(result.candles.all { it.upperWickPx > 0 && it.lowerWickPx > 0 })
    }

    @Test
    fun recognizesHollowOutlinedCandleBodiesWithoutDroppingTheirCount() {
        val image = outlinedCandlesImage()
        val result = CandleVisionEngine.analyze(image)

        assertTrue("Outlined candle geometry should be accepted", result.accepted)
        assertEquals(16, result.candles.size)
        assertTrue(result.candles.all { !it.geometryAmbiguous })
        assertTrue(result.candles.all { it.bodyHeightPx == 16 })
        assertTrue(result.candles.all { it.upperWickPx > 0 && it.lowerWickPx > 0 })
    }

    private fun outlinedCandlesImage(): PixelImage {
        val width = 520
        val height = 280
        val pixels = IntArray(width * height) { 0xFF101B35.toInt() }

        for (index in 0 until 16) {
            val center = 30 + index * 20
            val top = 70 + (index % 3) * 3
            val bottom = top + 48
            val bodyTop = top + 16
            val bodyBottom = bodyTop + 15
            val color = if (index % 2 == 0) 0xFF35B8A8.toInt() else 0xFFE86A62.toInt()

            // The wick passes through an unfilled, outlined candle body.
            for (y in top..bottom) pixels[y * width + center] = color
            for (x in center - 2..center + 2) {
                pixels[bodyTop * width + x] = color
                pixels[bodyBottom * width + x] = color
            }
            for (y in bodyTop..bodyBottom) {
                pixels[y * width + center - 2] = color
                pixels[y * width + center + 2] = color
            }
        }
        return PixelImage(width, height, pixels)
    }

    private fun chartImage(
        count: Int,
        colorFor: (Int) -> Int,
        bodyHeightFor: (Int) -> Int,
        bodyWidth: Int = 5,
        spacing: Int = 14,
        bodyOffsetFor: (Int) -> Int = { 15 }
    ): PixelImage {
        val width = 520
        val height = 280
        val pixels = IntArray(width * height) { 0xFF101B35.toInt() }
        val grid = 0xFF263451.toInt()
        for (y in listOf(55, 100, 145, 190, 235)) {
            for (x in 8 until width - 8) pixels[y * width + x] = grid
        }

        for (index in 0 until count) {
            val center = 18 + index * spacing
            val top = 72 + (index % 5) * 5
            val bottom = top + 44 + (index % 4) * 3
            val bodyHeight = bodyHeightFor(index).coerceAtLeast(1)
            val bodyTop = top + bodyOffsetFor(index).coerceIn(1, 38)
            val bodyBottom = min(bottom - 2, bodyTop + bodyHeight - 1)
            val color = colorFor(index)

            // One-pixel wick; wider body. Segmentation should use this geometry,
            // not the specific red/green hue.
            for (y in top..bottom) pixels[y * width + center] = color
            val bodyLeft = center - bodyWidth / 2
            val bodyRight = bodyLeft + bodyWidth - 1
            for (x in bodyLeft..bodyRight) {
                for (y in bodyTop..max(bodyTop, bodyBottom)) pixels[y * width + x] = color
            }
        }
        return PixelImage(width, height, pixels)
    }
}

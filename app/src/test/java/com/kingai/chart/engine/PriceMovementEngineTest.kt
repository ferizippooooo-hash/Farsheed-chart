package com.kingai.chart.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceMovementEngineTest {
    // Regression coverage for the independent movement interpreter.
    @Test
    fun convertsAlternatingPivotsIntoDrawableMovementLegs() {
        val result = PriceMovementEngine.analyze(pathResult(listOf(
            pivot(30, 180.0, PricePathVisionEngine.PivotType.LOW),
            pivot(90, 90.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(150, 155.0, PricePathVisionEngine.PivotType.LOW),
            pivot(220, 65.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(290, 130.0, PricePathVisionEngine.PivotType.LOW)
        )))
        assertTrue(result.accepted)
        assertEquals(4, result.legs.size)
        assertEquals(result.legs.size, result.lines.size)
        assertEquals(result.swings.size, result.markers.size)
        assertEquals(PriceMovementEngine.Direction.UP, result.legs.first().direction)
        assertTrue(result.legs.all { it.speedPxPerBar > 0.0 })
    }

    @Test
    fun detectsHigherSwingStructureWithoutUsingCandleColors() {
        val result = PriceMovementEngine.analyze(pathResult(listOf(
            pivot(20, 200.0, PricePathVisionEngine.PivotType.LOW),
            pivot(70, 110.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(120, 150.0, PricePathVisionEngine.PivotType.LOW),
            pivot(180, 75.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(240, 120.0, PricePathVisionEngine.PivotType.LOW),
            pivot(300, 45.0, PricePathVisionEngine.PivotType.HIGH)
        )))
        assertTrue(result.accepted)
        assertEquals(PriceMovementEngine.StructureState.HIGHER_SWINGS, result.structure)
        assertTrue(result.swings.any { it.label == "HH" })
        assertTrue(result.swings.any { it.label == "HL" })
    }

    @Test
    fun measuresWaveSpeedAndRetracementRatio() {
        val result = PriceMovementEngine.analyze(pathResult(listOf(
            pivot(10, 200.0, PricePathVisionEngine.PivotType.LOW),
            pivot(60, 100.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(100, 140.0, PricePathVisionEngine.PivotType.LOW),
            pivot(180, 50.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(220, 95.0, PricePathVisionEngine.PivotType.LOW)
        )))
        assertTrue(result.legs.all { it.speedPxPerBar > 0.0 })
        assertEquals(
            listOf(
                PriceMovementEngine.LegRole.ADVANCE,
                PriceMovementEngine.LegRole.RETRACEMENT,
                PriceMovementEngine.LegRole.ADVANCE,
                PriceMovementEngine.LegRole.RETRACEMENT
            ),
            result.legs.map { it.role }
        )
        assertEquals(0.4, result.legs[1].retracementRatio!!, 0.0001)
        assertFalse("A pullback is not a weaker impulse", result.waveAssessments[1].isWeakerThanPrevious)
        assertEquals(result.legs.size, result.waveAssessments.size)
    }

    @Test
    fun classifiesDowntrendRalliesAsRetracements() {
        val result = PriceMovementEngine.analyze(pathResult(listOf(
            pivot(10, 40.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(60, 100.0, PricePathVisionEngine.PivotType.LOW),
            pivot(100, 70.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(160, 130.0, PricePathVisionEngine.PivotType.LOW),
            pivot(200, 90.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(260, 160.0, PricePathVisionEngine.PivotType.LOW)
        )))
        assertEquals(PriceMovementEngine.StructureState.LOWER_SWINGS, result.structure)
        assertEquals(
            listOf(
                PriceMovementEngine.LegRole.ADVANCE,
                PriceMovementEngine.LegRole.RETRACEMENT,
                PriceMovementEngine.LegRole.ADVANCE,
                PriceMovementEngine.LegRole.RETRACEMENT,
                PriceMovementEngine.LegRole.ADVANCE
            ),
            result.legs.map { it.role }
        )
        assertEquals(0.5, result.legs[1].retracementRatio!!, 0.0001)
    }

    
    @Test
    fun detectsBreakOfPreviousHighWithoutDiscardingTheCrossingBeforeLatestPivot() {
        val pivots = listOf(
            pivot(20, 200.0, PricePathVisionEngine.PivotType.LOW),
            pivot(70, 110.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(120, 150.0, PricePathVisionEngine.PivotType.LOW),
            pivot(180, 75.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(240, 120.0, PricePathVisionEngine.PivotType.LOW),
            pivot(300, 45.0, PricePathVisionEngine.PivotType.HIGH)
        )
        val points = (0..320).map { x ->
            PricePathVisionEngine.Point(x, if (x >= 181) 70.0 else 130.0, 1.0)
        }
        val base = pathResult(pivots)
        val result = PriceMovementEngine.analyze(base.copy(points = points))

        assertEquals(PriceMovementEngine.StructureState.HIGHER_SWINGS, result.structure)
        assertTrue(result.events.any {
            it.type == PriceMovementEngine.EventType.BOS &&
                it.direction == PriceMovementEngine.Direction.UP &&
                it.brokenSwingX == 180
        })
    }

    @Test
    fun distinguishesFailedBreakoutFromAConfirmedGeometricCrossing() {
        val pivots = listOf(
            pivot(20, 200.0, PricePathVisionEngine.PivotType.LOW),
            pivot(70, 110.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(120, 150.0, PricePathVisionEngine.PivotType.LOW),
            pivot(180, 75.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(240, 120.0, PricePathVisionEngine.PivotType.LOW),
            pivot(300, 45.0, PricePathVisionEngine.PivotType.HIGH)
        )
        val points = (0..320).map { x ->
            val y = when {
                x in 181..188 -> 70.0
                x >= 189 -> 80.0
                else -> 130.0
            }
            PricePathVisionEngine.Point(x, y, 1.0)
        }
        val result = PriceMovementEngine.analyze(pathResult(pivots).copy(points = points))

        assertTrue(result.events.any {
            it.type == PriceMovementEngine.EventType.FAILED_BREAKOUT &&
                it.direction == PriceMovementEngine.Direction.UP &&
                it.brokenSwingX == 180
        })
    }

    @Test
    fun detectsProtectedLowBreakAsPotentialChangeOfCharacter() {
        val pivots = listOf(
            pivot(20, 200.0, PricePathVisionEngine.PivotType.LOW),
            pivot(70, 110.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(120, 150.0, PricePathVisionEngine.PivotType.LOW),
            pivot(180, 75.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(240, 120.0, PricePathVisionEngine.PivotType.LOW),
            pivot(300, 45.0, PricePathVisionEngine.PivotType.HIGH)
        )
        val points = (0..320).map { x ->
            PricePathVisionEngine.Point(x, if (x > 240) 125.0 else 130.0, 1.0)
        }
        val result = PriceMovementEngine.analyze(pathResult(pivots).copy(points = points))

        assertTrue(result.events.any {
            it.type == PriceMovementEngine.EventType.CHOCH &&
                it.direction == PriceMovementEngine.Direction.DOWN &&
                it.brokenSwingX == 240
        })
    }

    @Test
    fun refusesToInventMovementsWhenPathIsNotAccepted() {
        val result = PriceMovementEngine.analyze(
            PricePathVisionEngine.Result(emptyList(), emptyList(), 0, 0, 0, 0, 0.0, false)
        )
        assertFalse(result.accepted)
        assertTrue(result.lines.isEmpty())
        assertTrue(result.markers.isEmpty())
        assertEquals(PriceMovementEngine.BehaviorState.INSUFFICIENT, result.behavior.state)
    }

    @Test
    fun groupsRepeatedSwingHighsAndLowsIntoSupportResistanceZones() {
        val result = PriceMovementEngine.analyze(pathResult(listOf(
            pivot(10, 200.0, PricePathVisionEngine.PivotType.LOW),
            pivot(60, 100.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(110, 203.0, PricePathVisionEngine.PivotType.LOW),
            pivot(160, 103.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(210, 198.0, PricePathVisionEngine.PivotType.LOW),
            pivot(260, 98.0, PricePathVisionEngine.PivotType.HIGH),
            pivot(310, 205.0, PricePathVisionEngine.PivotType.LOW)
        )))

        assertTrue(result.accepted)
        assertTrue(result.zones.any {
            it.type == PriceMovementEngine.ZoneType.SUPPORT && it.touches >= 2
        })
        assertTrue(result.zones.any {
            it.type == PriceMovementEngine.ZoneType.RESISTANCE && it.touches >= 2
        })
    }

    @Test
    fun usesSharedCandleClosesAndWickExtremesForCandlestickImages() {
        val image = syntheticCandlestickImage()
        val detected = CandleVisionEngine.analyze(image)
        val expectedPathCandles = detected.candles.count {
            !it.geometryAmbiguous && (it.closeY != null || it.isDoji)
        }
        assertTrue(detected.candles.any { it.isDoji })

        val result = PriceMovementEngine.analyze(image)

        assertEquals(expectedPathCandles, result.path.size)
        assertTrue(result.path.all { it.confidence > 0.0 })
        assertTrue(result.swings.size >= 3)
        assertTrue(result.accepted)
    }

    private fun syntheticCandlestickImage(ambiguousCandleIndices: Set<Int> = emptySet(), candleCount: Int = 36): PixelImage {
        val width = 520
        val height = 280
        val pixels = IntArray(width * height) { 0xFF101B35.toInt() }
        for (i in 0 until candleCount) {
            val phase = i % 10
            val highY = 100 + minOf(phase, 10 - phase) * 5
            val lowY = 180 + (5 - kotlin.math.abs(phase - 5)) * 5
            val center = 18 + i * 12
            val color = if (i % 2 == 0) 0xFF35B8A8.toInt() else 0xFFE86A62.toInt()
            val bodyTop: Int
            val bodyBottom: Int
            if (i % 9 == 0) {
                val bodyCenter = (highY + lowY) / 2
                bodyTop = bodyCenter
                bodyBottom = bodyCenter + 1
            } else {
                bodyTop = highY + 25
                bodyBottom = lowY - 25
            }
            for (y in highY..lowY) pixels[y * width + center] = color
            val bodyHalfWidth = if (i in ambiguousCandleIndices) 0 else 2
            for (x in center - bodyHalfWidth..center + bodyHalfWidth) {
                for (y in bodyTop..bodyBottom) pixels[y * width + x] = color
            }
        }
        return PixelImage(width, height, pixels)
    }

    @Test
    fun recognizesNineReadableCandlesWithoutRequiringThirtyMinuteTimeframe() {
        val image = syntheticCandlestickImage(candleCount = 9)
        val detection = CandleVisionEngine.analyze(image)
        assertTrue("Expected at least eight readable candles, got ${detection.candles.size}", detection.candles.size >= 8)
        assertTrue("The nine-candle image itself must pass candle detection", detection.accepted)

        val result = PriceMovementEngine.analyze(image)
        assertFalse("A readable nine-candle chart must not be reported as visually unreadable: ${result.reason}", result.reason.contains("زوم"))
        assertTrue("The readable candle path must be preserved even when structural pivots are insufficient", result.path.size >= 8)
    }

    @Test
    fun acceptsMostlyReadableChartWithOneLocallyAmbiguousCandle() {
        val image = syntheticCandlestickImage(ambiguousCandleIndices = setOf(17))
        val detection = CandleVisionEngine.analyze(image)

        assertTrue("Synthetic chart should contain a full candle field", detection.candles.size >= 30)
        assertTrue("The test image must include one unreadable candle", detection.candles.any { it.geometryAmbiguous })

        val result = PriceMovementEngine.analyze(image)

        assertTrue(result.reason, result.accepted)
        assertTrue(result.path.size >= 30)
        assertTrue(result.swings.size >= 3)
    }

    @Test
    fun rejectsAClusterOfUnreadableCandlesThatCouldHideLocalStructure() {
        val image = syntheticCandlestickImage(ambiguousCandleIndices = setOf(16, 17, 18))
        val result = PriceMovementEngine.analyze(image)

        assertFalse(result.accepted)
        assertTrue(result.reason.contains("زوم"))
        assertTrue(result.zones.isEmpty())
        assertTrue(result.lines.isEmpty())
        assertTrue(result.markers.isEmpty())
    }

    @Test
    fun keepsLineChartFallbackWhenNoReliableCandlesArePresent() {
        val result = PriceMovementEngine.analyze(syntheticLineChart())

        assertTrue(result.accepted)
        assertTrue(result.path.size > 100)
        assertTrue(result.swings.size >= 4)
    }

    private fun syntheticLineChart(): PixelImage {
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
                val y = y1 + ((y2 - y1) * step.toDouble() / dx).toInt()
                for (thickness in -1..1) {
                    val yy = (y + thickness).coerceIn(10, height - 11)
                    pixels[yy * width + x] = 0xFF00D5FF.toInt()
                }
            }
        }
        return PixelImage(width, height, pixels)
    }

    private fun pivot(x: Int, y: Double, type: PricePathVisionEngine.PivotType) =
        PricePathVisionEngine.Pivot(x, y, type, 45.0)

    private fun pathResult(pivots: List<PricePathVisionEngine.Pivot>) =
        PricePathVisionEngine.Result(
            points = (0..320).map { PricePathVisionEngine.Point(it, 130.0, 1.0) },
            pivots = pivots, plotLeft = 0, plotRight = 320,
            plotTop = 0, plotBottom = 240, coverage = 1.0, accepted = true
        )
}

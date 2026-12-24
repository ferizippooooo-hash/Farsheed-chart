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

    private fun pivot(x: Int, y: Double, type: PricePathVisionEngine.PivotType) =
        PricePathVisionEngine.Pivot(x, y, type, 45.0)

    private fun pathResult(pivots: List<PricePathVisionEngine.Pivot>) =
        PricePathVisionEngine.Result(
            points = (0..320).map { PricePathVisionEngine.Point(it, 130.0, 1.0) },
            pivots = pivots, plotLeft = 0, plotRight = 320,
            plotTop = 0, plotBottom = 240, coverage = 1.0, accepted = true
        )
}

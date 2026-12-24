package com.kingai.chart.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceMovementEngineTest {
    @Test
    fun convertsAlternatingPivotsIntoDrawableMovementLegs() {
        val result = PriceMovementEngine.analyze(pathResult(
            listOf(
                pivot(30, 180.0, PricePathVisionEngine.PivotType.LOW),
                pivot(90, 90.0, PricePathVisionEngine.PivotType.HIGH),
                pivot(150, 155.0, PricePathVisionEngine.PivotType.LOW),
                pivot(220, 65.0, PricePathVisionEngine.PivotType.HIGH),
                pivot(290, 130.0, PricePathVisionEngine.PivotType.LOW)
            )
        ))
        assertTrue(result.accepted)
        assertEquals(4, result.legs.size)
        assertEquals(result.legs.size, result.lines.size)
        assertEquals(result.swings.size, result.markers.size)
        assertEquals(PriceMovementEngine.Direction.UP, result.legs.first().direction)
    }

    @Test
    fun detectsHigherSwingStructureWithoutUsingCandleColors() {
        val result = PriceMovementEngine.analyze(pathResult(
            listOf(
                pivot(20, 200.0, PricePathVisionEngine.PivotType.LOW),
                pivot(70, 110.0, PricePathVisionEngine.PivotType.HIGH),
                pivot(120, 150.0, PricePathVisionEngine.PivotType.LOW),
                pivot(180, 75.0, PricePathVisionEngine.PivotType.HIGH),
                pivot(240, 120.0, PricePathVisionEngine.PivotType.LOW),
                pivot(300, 45.0, PricePathVisionEngine.PivotType.HIGH)
            )
        ))
        assertEquals(PriceMovementEngine.StructureState.HIGHER_SWINGS, result.structure)
        assertTrue(result.swings.any { it.label == "HH" })
        assertTrue(result.swings.any { it.label == "HL" })
    }

    @Test
    fun refusesToInventMovementsWhenPathIsNotAccepted() {
        val result = PriceMovementEngine.analyze(
            PricePathVisionEngine.Result(emptyList(), emptyList(), 0, 0, 0, 0, 0.0, false)
        )
        assertTrue(!result.accepted)
        assertTrue(result.lines.isEmpty())
        assertTrue(result.markers.isEmpty())
    }

    private fun pivot(x: Int, y: Double, type: PricePathVisionEngine.PivotType) =
        PricePathVisionEngine.Pivot(x, y, type, 45.0)

    private fun pathResult(pivots: List<PricePathVisionEngine.Pivot>) =
        PricePathVisionEngine.Result(
            points = (0..320).map { PricePathVisionEngine.Point(it, 130.0, 1.0) },
            pivots = pivots,
            plotLeft = 0,
            plotRight = 320,
            plotTop = 0,
            plotBottom = 240,
            coverage = 1.0,
            accepted = true
        )
}

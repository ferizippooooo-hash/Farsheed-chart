package com.kingai.chart.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CandleShapeKnowledgeTest {
    @Test
    fun bankContainsMultipleLabeledExamplesForEverySupportedBodyClass() {
        val labels = CandleShapeKnowledge.examples.map { it.label }.toSet()
        assertTrue(labels.contains(CandleShapeKnowledge.Label.DOJI))
        assertTrue(labels.contains(CandleShapeKnowledge.Label.VERY_SMALL_BODY))
        assertTrue(labels.contains(CandleShapeKnowledge.Label.SMALL_BODY))
        assertTrue(labels.contains(CandleShapeKnowledge.Label.MEDIUM_BODY))
        assertTrue(labels.contains(CandleShapeKnowledge.Label.LARGE_BODY))
        assertTrue(CandleShapeKnowledge.examples.size >= 15)
    }

    @Test
    fun recognizesDojiWithDifferentWickShapes() {
        val cases = listOf(
            CandleShapeKnowledge.Features(0.02, 0.48, 0.50, 0.12),
            CandleShapeKnowledge.Features(0.03, 0.78, 0.19, 0.10),
            CandleShapeKnowledge.Features(0.04, 0.16, 0.80, 0.11),
            CandleShapeKnowledge.Features(0.06, 0.45, 0.49, 0.16)
        )
        cases.forEach { features ->
            assertEquals(
                CandleShapeKnowledge.Label.DOJI,
                CandleShapeKnowledge.classify(features).label
            )
        }
    }

    @Test
    fun distinguishesSmallMediumAndLargeBodies() {
        assertEquals(
            CandleShapeKnowledge.Label.VERY_SMALL_BODY,
            CandleShapeKnowledge.classify(
                CandleShapeKnowledge.Features(0.13, 0.42, 0.45, 0.12)
            ).label
        )
        assertEquals(
            CandleShapeKnowledge.Label.MEDIUM_BODY,
            CandleShapeKnowledge.classify(
                CandleShapeKnowledge.Features(0.46, 0.26, 0.28, 0.14)
            ).label
        )
        assertEquals(
            CandleShapeKnowledge.Label.LARGE_BODY,
            CandleShapeKnowledge.classify(
                CandleShapeKnowledge.Features(0.80, 0.10, 0.10, 0.16)
            ).label
        )
    }

    @Test
    fun identifiesLongUpperLowerAndTwoSidedWicksIndependentlyOfBodySize() {
        assertEquals(
            CandleShapeKnowledge.WickProfile.LONG_UPPER,
            CandleShapeKnowledge.classifyWickProfile(0.18, 0.68, 0.14)
        )
        assertEquals(
            CandleShapeKnowledge.WickProfile.LONG_LOWER,
            CandleShapeKnowledge.classifyWickProfile(0.18, 0.14, 0.68)
        )
        assertEquals(
            CandleShapeKnowledge.WickProfile.LONG_BOTH,
            CandleShapeKnowledge.classifyWickProfile(0.35, 0.32, 0.33)
        )
        assertEquals(
            CandleShapeKnowledge.WickProfile.NO_LONG_WICK,
            CandleShapeKnowledge.classifyWickProfile(0.58, 0.18, 0.16)
        )
    }

    @Test
    fun retainsMediumBodyClassForLongUpperAndLowerWickExamples() {
        val upper = CandleShapeKnowledge.classify(
            CandleShapeKnowledge.Features(0.42, 0.50, 0.08, 0.13)
        )
        val lower = CandleShapeKnowledge.classify(
            CandleShapeKnowledge.Features(0.42, 0.08, 0.50, 0.13)
        )
        assertEquals(CandleShapeKnowledge.Label.MEDIUM_BODY, upper.label)
        assertEquals(CandleShapeKnowledge.Label.MEDIUM_BODY, lower.label)
    }

    @Test
    fun rejectsInvalidGeometryInsteadOfInventingALabel() {
        val result = CandleShapeKnowledge.classify(
            CandleShapeKnowledge.Features(Double.NaN, 0.2, 0.2, 0.1)
        )
        assertEquals(CandleShapeKnowledge.Label.UNRESOLVED, result.label)
        assertEquals(0.0, result.agreement, 0.0)
    }
}

package com.kingai.chart.engine

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Focused 100-candle stress suite for doji and weak-body extraction.
 *
 * Every generated candle has a body height of only 1..8 pixels over a 50-pixel
 * high/low range. No medium- or large-body candle is included.
 */
class WeakBodyStressTest {
    private data class ExpectedCandle(
        val centerX: Int,
        val bodyHeight: Int,
        val category: String
    )

    @Test
    fun detectsOneHundredDojiBladeLineAndVerySmallBodyCandles() {
        val themes = listOf(
            Theme(0xFF101B35.toInt(), 0xFF35B8A8.toInt(), 0xFFE86A62.toInt(), 0xFF263451.toInt()),
            Theme(0xFFF7F8FA.toInt(), 0xFF2878D0.toInt(), 0xFFE0A52B.toInt(), 0xFFE6E6E6.toInt()),
            Theme(0xFF111827.toInt(), 0xFF4A9FEA.toInt(), 0xFFF07878.toInt(), 0xFF293548.toInt()),
            Theme(0xFF171717.toInt(), 0xFFE5E7EB.toInt(), 0xFF9CA3AF.toInt(), 0xFF303030.toInt()),
            Theme(0xFFFAFAFA.toInt(), 0xFF202020.toInt(), 0xFF555555.toInt(), 0xFFE5E5E5.toInt())
        )

        val allDiagnostics = mutableListOf<String>()
        var expectedTotal = 0
        var detectedTotal = 0
        var matchedTotal = 0
        var missingTotal = 0
        var extraTotal = 0
        var weakClassificationMisses = 0
        var dojiClassificationMisses = 0
        var geometryAmbiguousTotal = 0
        var bodyHeightMismatches = 0
        var rejectedThemes = 0
        val confidenceValues = mutableListOf<Double>()
        val categoryStats = linkedMapOf<String, IntArray>()

        themes.forEachIndexed { themeIndex, theme ->
            val expected = mutableListOf<ExpectedCandle>()
            val image = weakBodyChart(theme, themeIndex, expected)
            val result = CandleVisionEngine.analyze(image)
            expectedTotal += expected.size
            detectedTotal += result.candles.size
            if (!result.accepted) rejectedThemes++
            confidenceValues += result.detectionConfidence

            val unmatched = result.candles.toMutableList()
            expected.forEach { target ->
                val category = categoryStats.getOrPut(target.category) { IntArray(4) }
                val candidate = unmatched.minByOrNull { kotlin.math.abs(it.centerX - target.centerX) }
                if (candidate != null && kotlin.math.abs(candidate.centerX - target.centerX) <= 3) {
                    unmatched.remove(candidate)
                    matchedTotal++
                    category[0]++
                    if (!candidate.isWeakBody) { weakClassificationMisses++; category[2]++ }
                    if (target.bodyHeight <= 6 && !candidate.isDoji) { dojiClassificationMisses++; category[3]++ }
                    if (candidate.geometryAmbiguous) geometryAmbiguousTotal++
                    if (candidate.bodyHeightPx != target.bodyHeight) bodyHeightMismatches++
                } else {
                    missingTotal++
                    category[1]++
                }
            }
            extraTotal += unmatched.size
            allDiagnostics += "theme=${themeIndex + 1}, expected=${expected.size}, detected=${result.candles.size}, accepted=${result.accepted}, missing=${expected.count { target -> result.candles.none { kotlin.math.abs(it.centerX - target.centerX) <= 3 } }}, extras=${unmatched.size}"
        }

        val report = """
            Weak-body stress report:
            expected=$expectedTotal
            detected=$detectedTotal
            matched=$matchedTotal
            missing=$missingTotal
            extra=$extraTotal
            weakClassificationMisses=$weakClassificationMisses
            dojiClassificationMisses=$dojiClassificationMisses
            geometryAmbiguous=$geometryAmbiguousTotal
            bodyHeightMismatches=$bodyHeightMismatches
            rejectedThemes=$rejectedThemes
            averageDetectionConfidence=${confidenceValues.average()}
            categoryBreakdown:
            ${categoryStats.entries.joinToString("\n") { entry ->
                "${entry.key}: matched=${entry.value[0]}, missing=${entry.value[1]}, weakMiss=${entry.value[2]}, dojiMiss=${entry.value[3]}"
            }}
            themes:
            ${allDiagnostics.joinToString("\n")}
        """.trimIndent()

        println(report)
        assertTrue(report, expectedTotal == 100)
        assertTrue("Every 20-candle chart should pass the detector acceptance gate. $report", rejectedThemes == 0)
        assertTrue("All 100 weak-body candles should be found. $report", matchedTotal == 100)
        assertTrue("No unrelated candidates should be invented. $report", extraTotal == 0)
        assertTrue("Every detected target must remain weak-body. $report", weakClassificationMisses == 0)
        assertTrue("Geometrically doji samples must remain doji. $report", dojiClassificationMisses == 0)
        assertTrue("Readable thin bodies must retain measurable geometry. $report", geometryAmbiguousTotal == 0)
        assertTrue("Detected body heights should match raster ground truth. $report", bodyHeightMismatches == 0)
    }

    private data class Theme(
        val background: Int,
        val bullish: Int,
        val bearish: Int,
        val grid: Int
    )

    private fun weakBodyChart(
        theme: Theme,
        themeIndex: Int,
        expected: MutableList<ExpectedCandle>
    ): PixelImage {
        val width = 520
        val height = 280
        val pixels = IntArray(width * height) { theme.background }
        for (y in listOf(45, 135, 205, 250)) {
            for (x in 8 until width - 8) pixels[y * width + x] = theme.grid
        }

        val heights = intArrayOf(1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 1, 3, 6, 8)
        val offsets = intArrayOf(1, 5, 15, 25, 35, 41)
        val widths = intArrayOf(2, 3, 4, 5, 6, 7)
        for (index in 0 until 20) {
            val center = 18 + index * 24
            val top = 68 + ((index + themeIndex) % 4) * 3
            val rangeHeight = 50
            val bottom = top + rangeHeight - 1
            val bodyHeight = heights[(index + themeIndex * 3) % heights.size]
            val offset = offsets[(index * 2 + themeIndex) % offsets.size]
                .coerceAtMost(rangeHeight - bodyHeight)
            val bodyTop = top + offset
            val bodyBottom = bodyTop + bodyHeight - 1
            val bodyWidth = widths[(index + themeIndex) % widths.size]
            val color = if ((index + themeIndex) % 2 == 0) theme.bullish else theme.bearish

            // The one-pixel vertical wick is drawn first; the thin, wider body overlays it.
            for (y in top..bottom) pixels[y * width + center] = color
            val left = center - bodyWidth / 2
            val right = left + bodyWidth - 1
            for (x in left..right) {
                for (y in bodyTop..bodyBottom) pixels[y * width + x] = color
            }

            val category = when {
                bodyHeight == 1 -> "blade/line doji"
                bodyHeight <= 3 -> "ultra-thin doji"
                bodyHeight <= 6 -> "thin doji"
                else -> "very-small body"
            }
            expected += ExpectedCandle(center, bodyHeight, category)
        }
        return PixelImage(width, height, pixels)
    }
}

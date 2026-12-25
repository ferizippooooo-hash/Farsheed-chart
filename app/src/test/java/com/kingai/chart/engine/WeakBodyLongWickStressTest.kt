package com.kingai.chart.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs

/**
 * 100-candle stress test for weak bodies with independently classified long wicks.
 * Every candle has a 2..8 px body over a 50 px range and at least one long wick.
 * No medium- or large-body candles are generated.
 */
class WeakBodyLongWickStressTest {
    private data class ExpectedCandle(
        val centerX: Int,
        val bodyHeight: Int,
        val upperWick: Int,
        val lowerWick: Int,
        val wickProfile: CandleWickProfile,
        val bodyClass: CandleVisionEngine.BodyClass
    )

    private data class Theme(
        val background: Int,
        val bullish: Int,
        val bearish: Int,
        val grid: Int
    )

    @Test
    fun detectsOneHundredWeakBodyCandlesWithLongUpperLowerAndBothWicks() {
        val themes = listOf(
            Theme(0xFF101B35.toInt(), 0xFF35B8A8.toInt(), 0xFFE86A62.toInt(), 0xFF263451.toInt()),
            Theme(0xFFF7F8FA.toInt(), 0xFF2878D0.toInt(), 0xFFE0A52B.toInt(), 0xFFE6E6E6.toInt()),
            Theme(0xFF111827.toInt(), 0xFF4A9FEA.toInt(), 0xFFF07878.toInt(), 0xFF293548.toInt()),
            Theme(0xFF171717.toInt(), 0xFFE5E7EB.toInt(), 0xFF9CA3AF.toInt(), 0xFF303030.toInt()),
            Theme(0xFFFAFAFA.toInt(), 0xFF202020.toInt(), 0xFF555555.toInt(), 0xFFE5E5E5.toInt())
        )

        var expectedTotal = 0
        var matchedTotal = 0
        var missingTotal = 0
        var extraTotal = 0
        var rejectedThemes = 0
        var weakBodyMisses = 0
        var bodyClassMismatches = 0
        var wickProfileMismatches = 0
        var bodyHeightMismatches = 0
        var upperWickMismatches = 0
        var lowerWickMismatches = 0
        var ambiguousGeometry = 0
        val profileCounts = mutableMapOf(
            CandleWickProfile.LONG_UPPER to 0,
            CandleWickProfile.LONG_LOWER to 0,
            CandleWickProfile.LONG_BOTH to 0
        )
        val themeReports = mutableListOf<String>()

        themes.forEachIndexed { themeIndex, theme ->
            val expected = mutableListOf<ExpectedCandle>()
            val image = longWickChart(theme, themeIndex, expected)
            val result = CandleVisionEngine.analyze(image)

            expectedTotal += expected.size
            if (!result.accepted) rejectedThemes++

            val unmatched = result.candles.toMutableList()
            expected.forEach { target ->
                val candidate = unmatched.minByOrNull { abs(it.centerX - target.centerX) }
                if (candidate == null || abs(candidate.centerX - target.centerX) > 3) {
                    missingTotal++
                } else {
                    unmatched.remove(candidate)
                    matchedTotal++
                    if (!candidate.isWeakBody) weakBodyMisses++
                    if (candidate.bodyClass != target.bodyClass) bodyClassMismatches++
                    if (candidate.wickProfile != target.wickProfile) wickProfileMismatches++
                    if (candidate.bodyHeightPx != target.bodyHeight) bodyHeightMismatches++
                    if (candidate.upperWickPx != target.upperWick) upperWickMismatches++
                    if (candidate.lowerWickPx != target.lowerWick) lowerWickMismatches++
                    if (candidate.geometryAmbiguous) ambiguousGeometry++
                    if (candidate.wickProfile in profileCounts) {
                        profileCounts[candidate.wickProfile] =
                            (profileCounts[candidate.wickProfile] ?: 0) + 1
                    }
                }
            }
            extraTotal += unmatched.size
            themeReports += "theme=${themeIndex + 1}, expected=${expected.size}, detected=${result.candles.size}, accepted=${result.accepted}, missing=${expected.count { target -> result.candles.none { abs(it.centerX - target.centerX) <= 3 } }}, extras=${unmatched.size}"
        }

        val report = """
            Weak-body + long-wick stress report:
            expected=$expectedTotal
            matched=$matchedTotal
            missing=$missingTotal
            extra=$extraTotal
            rejectedThemes=$rejectedThemes
            weakBodyMisses=$weakBodyMisses
            bodyClassMismatches=$bodyClassMismatches
            wickProfileMismatches=$wickProfileMismatches
            bodyHeightMismatches=$bodyHeightMismatches
            upperWickMismatches=$upperWickMismatches
            lowerWickMismatches=$lowerWickMismatches
            ambiguousGeometry=$ambiguousGeometry
            wickProfiles=$profileCounts
            themes:
            ${themeReports.joinToString("\n")}
        """.trimIndent()

        println(report)
        assertEquals("Fixture must contain exactly 100 candles. $report", 100, expectedTotal)
        assertEquals("All five chart themes must be accepted. $report", 0, rejectedThemes)
        assertEquals("Every weak-body candle must be detected. $report", 100, matchedTotal)
        assertEquals("No candles may be missed. $report", 0, missingTotal)
        assertEquals("No extra candles may be invented. $report", 0, extraTotal)
        assertEquals("Long wicks must not make weak bodies look strong. $report", 0, weakBodyMisses)
        assertEquals("Body class must remain independent from wick shape. $report", 0, bodyClassMismatches)
        assertEquals("Upper/lower/both wick profiles must be distinguished. $report", 0, wickProfileMismatches)
        assertEquals("Body geometry must match raster ground truth. $report", 0, bodyHeightMismatches)
        assertEquals("Upper wick lengths must be measured correctly. $report", 0, upperWickMismatches)
        assertEquals("Lower wick lengths must be measured correctly. $report", 0, lowerWickMismatches)
        assertEquals("All bodies must have separable geometry. $report", 0, ambiguousGeometry)
        assertEquals("Expected long-upper distribution. $report", 35, profileCounts[CandleWickProfile.LONG_UPPER])
        assertEquals("Expected long-lower distribution. $report", 35, profileCounts[CandleWickProfile.LONG_LOWER])
        assertEquals("Expected long-both distribution. $report", 30, profileCounts[CandleWickProfile.LONG_BOTH])
    }

    private fun longWickChart(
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

        for (index in 0 until 20) {
            val center = 18 + index * 24
            val top = 68 + ((index + themeIndex) % 4) * 3
            val rangeHeight = 50
            val bottom = top + rangeHeight - 1
            val bodyHeight = 2 + ((index * 3 + themeIndex) % 7)
            val profile = when (index % 3) {
                0 -> CandleWickProfile.LONG_UPPER
                1 -> CandleWickProfile.LONG_LOWER
                else -> CandleWickProfile.LONG_BOTH
            }
            val upperWick = when (profile) {
                CandleWickProfile.LONG_UPPER -> 35
                CandleWickProfile.LONG_LOWER -> 8 + (index % 7)
                CandleWickProfile.LONG_BOTH -> (rangeHeight - bodyHeight) / 2
                else -> error("Unexpected fixture profile")
            }
            val bodyTop = top + upperWick
            val bodyBottom = bodyTop + bodyHeight - 1
            val lowerWick = bottom - bodyBottom
            val bodyWidth = 5 + (index % 3)
            val color = if ((index + themeIndex) % 2 == 0) theme.bullish else theme.bearish

            // Draw the narrow wick first, then the wider body so the two remain separable.
            for (y in top..bottom) pixels[y * width + center] = color
            val left = center - bodyWidth / 2
            val right = left + bodyWidth - 1
            for (x in left..right) {
                for (y in bodyTop..bodyBottom) pixels[y * width + x] = color
            }

            val expectedBodyClass = if (bodyHeight <= 6) {
                CandleVisionEngine.BodyClass.DOJI
            } else {
                CandleVisionEngine.BodyClass.VERY_SMALL
            }
            expected += ExpectedCandle(
                centerX = center,
                bodyHeight = bodyHeight,
                upperWick = upperWick,
                lowerWick = lowerWick,
                wickProfile = profile,
                bodyClass = expectedBodyClass
            )
        }
        return PixelImage(width, height, pixels)
    }
}

package com.kingai.chart.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

/**
 * Captures an untouched baseline from committed TradingView screenshots.
 *
 * This test deliberately records the current detector output without asserting that
 * the output is correct. Ground-truth annotations are maintained separately so the
 * detector cannot validate itself.
 */
class RealChartBaselineTest {
    @Test
    fun recordsBaselineForCommittedRealCharts() {
        val imageNames = listOf(
            "BTCUSDT.P_2026-11-27_20-20-30.png",
            "BTCUSDT.P_2026-12-25_13-47-43.png",
            "BTCUSDT.P_2026-12-25_14-04-12.png",
            "btc_chart_test.png"
        )

        val report = StringBuilder()
        report.appendLine("CHARTROO REAL-CHART BASELINE")
        report.appendLine("Engine source is unchanged; no ground-truth values are injected.")
        report.appendLine()

        imageNames.forEach { imageName ->
            val stream = javaClass.getResourceAsStream("/real_charts/sample_01/$imageName")
            assertNotNull("Missing real chart test resource: $imageName", stream)
            val bitmap = stream!!.use { ImageIO.read(it) }
            assertNotNull("Could not decode PNG resource: $imageName", bitmap)

            val width = bitmap.width
            val height = bitmap.height
            val pixels = bitmap.getRGB(0, 0, width, height, null, 0, width)
            val image = PixelImage(width, height, pixels)

            val candleResult = CandleVisionEngine.analyze(image)
            val chartResult = ChartVisionEngine.analyze(image)

            report.appendLine("IMAGE=$imageName")
            report.appendLine("SIZE=${width}x${height}")
            report.appendLine(
                "CANDLE_VISION count=${candleResult.candles.size} accepted=${candleResult.accepted} " +
                    "confidence=${"%.4f".format(java.util.Locale.US, candleResult.detectionConfidence)} " +
                    "coverage=${"%.4f".format(java.util.Locale.US, candleResult.foregroundCoverage)} " +
                    "plot=${candleResult.plotLeft},${candleResult.plotTop},${candleResult.plotRight},${candleResult.plotBottom}"
            )
            candleResult.candles.forEachIndexed { index, candle ->
                report.appendLine(
                    "CANDLE[${index + 1}] x=${candle.centerX} box=${candle.left}..${candle.right} " +
                        "rangeY=${candle.highY}..${candle.lowY} bodyY=${candle.bodyTopY}..${candle.bodyBottomY} " +
                        "bodyPx=${candle.bodyHeightPx} upperWickPx=${candle.upperWickPx} " +
                        "lowerWickPx=${candle.lowerWickPx} direction=${candle.direction} " +
                        "confidence=${"%.3f".format(java.util.Locale.US, candle.confidence)} " +
                        "doji=${candle.isDoji} weak=${candle.isWeakBody} ambiguous=${candle.geometryAmbiguous} " +
                        "bodyClass=${candle.bodyClass} wickProfile=${candle.wickProfile}"
                )
            }
            report.appendLine(
                "CHART_GUARD status=${chartResult.guard.status} count=${chartResult.guard.detectedCandleCount} " +
                    "bull=${chartResult.guard.bullishCandles} bear=${chartResult.guard.bearishCandles} " +
                    "neutral=${chartResult.guard.neutralCandles} quality=${chartResult.guard.qualityScore} " +
                    "candleScore=${chartResult.guard.candleDetectionScore} metricsPresent=${chartResult.metrics != null}"
            )
            report.appendLine("REASON=${chartResult.guard.reason}")
            report.appendLine()
        }

        assertEquals("All four committed real charts must be included", 4, imageNames.size)

        val output = File("build/reports/real-chart-baseline.txt")
        output.parentFile?.mkdirs()
        output.writeText(report.toString())
        println(report.toString())
    }
}

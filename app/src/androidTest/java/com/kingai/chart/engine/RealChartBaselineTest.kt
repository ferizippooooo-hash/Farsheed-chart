package com.kingai.chart.engine

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

/**
 * Runs the unchanged vision engines against genuine committed PNG chart screenshots.
 * PNG is the only format in this baseline to keep the test path minimal.
 */
@RunWith(AndroidJUnit4::class)
class RealChartBaselineTest {
    @Test
    fun recordsBaselineForRealChartsInPngFormat() {
        val imageNames = listOf(
            "BTCUSDT.P_2026-11-27_20-20-30.png",
            "BTCUSDT.P_2026-12-25_13-47-43.png",
            "BTCUSDT.P_2026-12-25_14-04-12.png",
            "btc_chart_test.png"
        )
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val targetContext = instrumentation.targetContext
        val processedImageNames = mutableListOf<String>()
        val report = StringBuilder()
        report.appendLine("CHARTROO REAL-CHART PNG BASELINE")
        report.appendLine("Sources are genuine committed PNG screenshots; engines are unchanged.")
        report.appendLine()

        imageNames.forEach { imageName ->
            val bitmap = instrumentation.context.assets
                .open("real_charts/sample_01/$imageName")
                .use { BitmapFactory.decodeStream(it) }
                ?: throw AssertionError("Could not decode real PNG chart: $imageName")

            try {
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                val image = PixelImage(bitmap.width, bitmap.height, pixels)

                val candleResult = CandleVisionEngine.analyze(image)
                val chartResult = ChartVisionEngine.analyze(image)
                processedImageNames += imageName

                report.appendLine("SOURCE=$imageName FORMAT=PNG")
                report.appendLine("SIZE=${bitmap.width}x${bitmap.height}")
                report.appendLine(
                    "CANDLE_VISION count=${candleResult.candles.size} accepted=${candleResult.accepted} " +
                        "confidence=${"%.4f".format(Locale.US, candleResult.detectionConfidence)} " +
                        "coverage=${"%.4f".format(Locale.US, candleResult.foregroundCoverage)} " +
                        "plot=${candleResult.plotLeft},${candleResult.plotTop},${candleResult.plotRight},${candleResult.plotBottom}"
                )
                candleResult.candles.forEachIndexed { index, candle ->
                    report.appendLine(
                        "CANDLE[${index + 1}] x=${candle.centerX} box=${candle.left}..${candle.right} " +
                            "rangeY=${candle.highY}..${candle.lowY} bodyY=${candle.bodyTopY}..${candle.bodyBottomY} " +
                            "bodyPx=${candle.bodyHeightPx} upperWickPx=${candle.upperWickPx} " +
                            "lowerWickPx=${candle.lowerWickPx} direction=${candle.direction} " +
                            "confidence=${"%.3f".format(Locale.US, candle.confidence)} " +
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
            } finally {
                bitmap.recycle()
            }
        }

        assertEquals("Every committed real PNG chart must be processed", imageNames, processedImageNames)
        check(report.isNotEmpty()) { "Baseline report is empty" }
        val reportFile = File(targetContext.filesDir, "real-chart-baseline.txt")
        reportFile.writeText(report.toString())
        check(reportFile.isFile && reportFile.length() > 0L) {
            "Baseline report was not written: ${reportFile.absolutePath}"
        }
        println("BASELINE_REPORT_WRITTEN=${reportFile.absolutePath}")
        Log.i("CHARTROO_BASELINE", "CHARTROO_REAL_CHART_BASELINE_BEGIN")
        report.toString().lineSequence().forEach { line -> Log.i("CHARTROO_BASELINE", line) }
        Log.i("CHARTROO_BASELINE", "CHARTROO_REAL_CHART_BASELINE_END")
    }
}

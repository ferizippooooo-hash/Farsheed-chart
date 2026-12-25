package com.kingai.chart.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

/**
 * Runs the unchanged vision engines against genuine committed chart screenshots.
 * JPEG and WebP variants are encoded from each same real screenshot during the test,
 * so format comparisons do not introduce a different chart or different candle layout.
 */
@RunWith(AndroidJUnit4::class)
class RealChartBaselineTest {
    @Test
    fun recordsBaselineForRealChartsAcrossCommonFormats() {
        val imageNames = listOf(
            "BTCUSDT.P_2026-11-27_20-20-30.png",
            "BTCUSDT.P_2026-12-25_13-47-43.png",
            "BTCUSDT.P_2026-12-25_14-04-12.png",
            "btc_chart_test.png"
        )
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val targetContext = instrumentation.targetContext
        val report = StringBuilder()
        report.appendLine("CHARTROO REAL-CHART FORMAT BASELINE")
        report.appendLine("Sources are genuine committed screenshots; engines are unchanged.")
        report.appendLine("JPEG and WebP are same-image encoded derivatives of each PNG source.")
        report.appendLine()

        imageNames.forEach { imageName ->
            val source = instrumentation.context.assets.open("real_charts/sample_01/$imageName").use {
                BitmapFactory.decodeStream(it)
            }
            assertNotNull("Could not decode real PNG chart: $imageName", source)
            source!!

            val variants = listOf(
                Triple("PNG", source, 0),
                encodeVariant(source, Bitmap.CompressFormat.JPEG, 92, "JPEG"),
                encodeVariant(source, Bitmap.CompressFormat.WEBP, 90, "WEBP")
            )

            variants.forEach { (format, bitmap, encodedBytes) ->
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                val image = PixelImage(bitmap.width, bitmap.height, pixels)

                val candleResult = CandleVisionEngine.analyze(image)
                val chartResult = ChartVisionEngine.analyze(image)

                report.appendLine("SOURCE=$imageName FORMAT=$format ENCODED_BYTES=$encodedBytes")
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

                if (bitmap !== source) bitmap.recycle()
            }
            source.recycle()
        }

        assertEquals("All four committed real charts must be included", 4, imageNames.size)
        val outputDirectory = targetContext.getExternalFilesDir(null)
        assertNotNull("External app files directory is unavailable", outputDirectory)
        File(outputDirectory, "real-chart-baseline.txt").writeText(report.toString())
        println(report.toString())
    }

    private fun encodeVariant(
        source: Bitmap,
        format: Bitmap.CompressFormat,
        quality: Int,
        label: String
    ): Triple<String, Bitmap, Int> {
        val bytes = ByteArrayOutputStream().use { output ->
            assertTrue("Could not encode source chart as $label", source.compress(format, quality, output))
            output.toByteArray()
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertNotNull("Could not decode $label chart variant", decoded)
        return Triple(label, decoded!!, bytes.size)
    }
}

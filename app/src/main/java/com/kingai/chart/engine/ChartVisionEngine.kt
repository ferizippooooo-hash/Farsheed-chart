package com.kingai.chart.engine

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Lightweight, deterministic first-pass chart detector.
 * It intentionally supports common red/green candlestick screenshots only.
 * No ML classifier is embedded or implied by this implementation.
 */
object ChartVisionEngine {
    private data class CandidateCandle(
        val x: Int,
        val open: Double,
        val high: Double,
        val low: Double,
        val close: Double,
        val direction: CandleDirection,
        val bodyHeight: Int,
        val fullRange: Int,
        val width: Int
    )

    fun analyze(image: PixelImage): ChartAnalysisResult {
        val extracted = extractCandles(image)
        val guard = evaluateGuard(image, extracted)
        if (!guard.accepted) return ChartAnalysisResult(guard)

        val candles = extracted.map {
            ExtractedCandle(
                x = it.x,
                open = it.open,
                high = it.high,
                low = it.low,
                close = it.close,
                direction = it.direction,
                bodyHeightPx = it.bodyHeight,
                fullRangePx = it.fullRange
            )
        }
        return ChartAnalysisResult(guard, TechnicalAnalysisEngine.analyze(candles, image.height * 0.66))
    }

    private fun extractCandles(image: PixelImage): List<CandidateCandle> {
        val xStart = (image.width * 0.025).toInt().coerceAtLeast(1)
        val xEnd = (image.width * 0.89).toInt().coerceAtMost(image.width - 1)
        val yStart = (image.height * 0.13).toInt().coerceAtLeast(1)
        val yEnd = (image.height * 0.79).toInt().coerceAtMost(image.height - 1)
        val plotHeight = yEnd - yStart
        if (xEnd <= xStart || plotHeight < 30) return emptyList()

        val redByColumn = IntArray(image.width)
        val greenByColumn = IntArray(image.width)
        for (x in xStart until xEnd) {
            var redCount = 0
            var greenCount = 0
            for (y in yStart until yEnd) {
                val color = image.pixel(x, y)
                when (candleColor(color)) {
                    CandleDirection.BULLISH -> greenCount++
                    CandleDirection.BEARISH -> redCount++
                    CandleDirection.NEUTRAL -> Unit
                }
            }
            redByColumn[x] = redCount
            greenByColumn[x] = greenCount
        }

        val minColumnPixels = max(3, plotHeight / 260)
        val active = BooleanArray(image.width)
        val activity = IntArray(image.width)
        for (x in xStart until xEnd) {
            activity[x] = redByColumn[x] + greenByColumn[x]
            active[x] = activity[x] >= minColumnPixels
        }

        val runs = mutableListOf<IntRange>()
        var x = xStart
        while (x < xEnd) {
            if (!active[x]) {
                x++
                continue
            }
            val start = x
            while (x + 1 < xEnd && active[x + 1]) x++
            val end = x
            splitWideRun(start, end, activity, runs)
            x++
        }

        val candidates = ArrayList<CandidateCandle>(runs.size)
        for (run in runs) {
            val width = run.last - run.first + 1
            if (width !in 2..12) continue

            val rowHits = IntArray(plotHeight)
            var totalRed = 0
            var totalGreen = 0
            var minY = yEnd
            var maxY = yStart

            for (cx in run) {
                for (cy in yStart until yEnd) {
                    when (candleColor(image.pixel(cx, cy))) {
                        CandleDirection.BULLISH -> {
                            totalGreen++
                            rowHits[cy - yStart]++
                            minY = min(minY, cy)
                            maxY = max(maxY, cy)
                        }
                        CandleDirection.BEARISH -> {
                            totalRed++
                            rowHits[cy - yStart]++
                            minY = min(minY, cy)
                            maxY = max(maxY, cy)
                        }
                        CandleDirection.NEUTRAL -> Unit
                    }
                }
            }

            val fullRange = maxY - minY + 1
            if (totalRed + totalGreen < minColumnPixels * width || fullRange !in 5..(plotHeight * 0.42).toInt()) continue

            val bodyThreshold = max(2, ceil(width * 0.50).toInt())
            var bodyTop = -1
            var bodyBottom = -1
            for (row in rowHits.indices) {
                if (rowHits[row] >= bodyThreshold) {
                    if (bodyTop < 0) bodyTop = row + yStart
                    bodyBottom = row + yStart
                }
            }
            if (bodyTop < 0 || bodyBottom < bodyTop) continue

            val direction = when {
                totalGreen > totalRed * 1.15 -> CandleDirection.BULLISH
                totalRed > totalGreen * 1.15 -> CandleDirection.BEARISH
                else -> CandleDirection.NEUTRAL
            }
            if (direction == CandleDirection.NEUTRAL) continue

            val open: Double
            val close: Double
            if (direction == CandleDirection.BULLISH) {
                close = -bodyTop.toDouble()
                open = -bodyBottom.toDouble()
            } else {
                open = -bodyTop.toDouble()
                close = -bodyBottom.toDouble()
            }

            // Screen y grows downward, so negating y gives a monotonically increasing price-like axis.
            candidates += CandidateCandle(
                x = (run.first + run.last) / 2,
                open = open,
                high = -minY.toDouble(),
                low = -maxY.toDouble(),
                close = close,
                direction = direction,
                bodyHeight = bodyBottom - bodyTop + 1,
                fullRange = fullRange,
                width = width
            )
        }
        return candidates.sortedBy { it.x }
    }

    private fun splitWideRun(start: Int, end: Int, activity: IntArray, output: MutableList<IntRange>) {
        val width = end - start + 1
        if (width <= 12) {
            output += start..end
            return
        }
        if (width < 18) return

        var valleyX = -1
        var valleyValue = Int.MAX_VALUE
        for (x in (start + 4)..(end - 4)) {
            if (activity[x] < valleyValue) {
                valleyValue = activity[x]
                valleyX = x
            }
        }
        if (valleyX < 0) return
        val leftPeak = (start..(valleyX - 1)).maxOfOrNull { activity[it] } ?: 0
        val rightPeak = ((valleyX + 1)..end).maxOfOrNull { activity[it] } ?: 0
        val reference = min(leftPeak, rightPeak)
        if (reference > 0 && valleyValue <= reference * 0.48) {
            splitWideRun(start, valleyX - 1, activity, output)
            splitWideRun(valleyX + 1, end, activity, output)
        }
    }

    private fun candleColor(argb: Int): CandleDirection {
        val red = (argb shr 16) and 0xFF
        val green = (argb shr 8) and 0xFF
        val blue = argb and 0xFF
        val high = max(red, max(green, blue))
        val low = min(red, min(green, blue))
        if (high - low < 42) return CandleDirection.NEUTRAL

        return when {
            green > red * 1.22 && green > blue * 1.045 && green - low > 42 -> CandleDirection.BULLISH
            red > green * 1.22 && red > blue * 1.12 && red - low > 42 -> CandleDirection.BEARISH
            else -> CandleDirection.NEUTRAL
        }
    }

    private fun evaluateGuard(image: PixelImage, candles: List<CandidateCandle>): ChartGuardResult {
        val bullish = candles.count { it.direction == CandleDirection.BULLISH }
        val bearish = candles.count { it.direction == CandleDirection.BEARISH }
        val neutral = candles.size - bullish - bearish
        val aspect = image.width.toDouble() / image.height.toDouble()

        if (image.width < 320 || image.height < 200) {
            return ChartGuardResult(
                ChartGuardStatus.REJECTED_LOW_QUALITY, 0,
                "وضوح تصویر برای استخراج کندل‌ها کافی نیست. تصویر کامل‌تر و باکیفیت‌تری انتخاب کن.",
                candles.size, bullish, bearish, neutral
            )
        }
        if (candles.size < 8) {
            val status = if (candles.isEmpty()) ChartGuardStatus.REJECTED_NOT_CHART else ChartGuardStatus.UNSUPPORTED_CANDLE_STYLE
            val reason = if (candles.isEmpty()) {
                "الگوی کافی از کندل‌های سبز/قرمز پیدا نشد؛ این تصویر به‌عنوان نمودار کندلی قابل تأیید نیست."
            } else {
                "چند شکل شبیه کندل دیده شد، اما تعداد یا وضوح آن‌ها برای تحلیل کافی نیست."
            }
            return ChartGuardResult(status, 0, reason, candles.size, bullish, bearish, neutral)
        }

        val centers = candles.map { it.x }
        val gaps = centers.zipWithNext { a, b -> (b - a).toDouble() }.filter { it > 0.0 }
        val meanGap = gaps.average().takeIf { gaps.isNotEmpty() } ?: 0.0
        val gapVariance = if (gaps.isEmpty() || meanGap <= 0.0) Double.POSITIVE_INFINITY
        else gaps.map { (it - meanGap) * (it - meanGap) }.average()
        val gapCv = if (meanGap > 0.0) sqrt(gapVariance) / meanGap else Double.POSITIVE_INFINITY

        val widths = candles.map { it.width.toDouble() }
        val meanWidth = widths.average()
        val widthVariance = widths.map { (it - meanWidth) * (it - meanWidth) }.average()
        val widthCv = if (meanWidth > 0.0) sqrt(widthVariance) / meanWidth else 1.0
        val bodyRatios = candles.map { it.bodyHeight.toDouble() / it.fullRange.coerceAtLeast(1) }
        val medianBodyRatio = bodyRatios.sorted().let { it[it.size / 2] }
        val wickFraction = candles.count { it.fullRange - it.bodyHeight >= 2 }.toDouble() / candles.size

        // A regular row of histogram bars can look candle-like by color and spacing.
        // Requiring at least some consistent wick evidence reduces this false-accept path.
        if (wickFraction < 0.18 || medianBodyRatio > 0.96) {
            return ChartGuardResult(
                ChartGuardStatus.UNSUPPORTED_CANDLE_STYLE,
                35,
                "ستون‌های رنگی دیده شدند، اما سایه‌های کندلیِ کافی برای تأیید نمودار پیدا نشد؛ ممکن است تصویر مربوط به هیستوگرام یا ابزار دیگری باشد.",
                candles.size, bullish, bearish, neutral
            )
        }

        var score = 0.0
        score += when {
            candles.size >= 35 -> 0.42
            candles.size >= 20 -> 0.38
            candles.size >= 12 -> 0.34
            else -> 0.27
        }
        score += if (bullish >= 2 && bearish >= 2) 0.16 else 0.09
        score += when {
            gapCv <= 0.45 -> 0.16
            gapCv <= 0.75 -> 0.11
            gapCv <= 1.05 -> 0.05
            else -> 0.0
        }
        score += when {
            widthCv <= 0.45 -> 0.10
            widthCv <= 0.80 -> 0.06
            else -> 0.0
        }
        score += if (medianBodyRatio in 0.12..0.88) 0.10 else 0.04
        score += if (wickFraction >= 0.55) 0.06 else 0.02
        score += if (aspect in 0.65..3.2) 0.06 else 0.0

        val quality = (score * 100).toInt().coerceIn(0, 100)
        val status = if (quality >= 56 && candles.size >= 10) ChartGuardStatus.ACCEPTED
        else ChartGuardStatus.UNSUPPORTED_CANDLE_STYLE
        val reason = if (status == ChartGuardStatus.ACCEPTED) {
            "الگوی کندل‌های رنگی با نظم کافی شناسایی شد. تحلیل فقط بر اساس بخش قابل مشاهده نمودار انجام می‌شود."
        } else {
            "تصویر نشانه‌هایی از نمودار دارد، اما کیفیت استخراج کندل‌ها برای ارائه تحلیل قابل اتکا کافی نیست."
        }
        return ChartGuardResult(status, quality, reason, candles.size, bullish, bearish, neutral)
    }
}

package com.kingai.chart.engine

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Lightweight, deterministic first-pass chart detector.
 * Candle geometry is extracted independently of hue; color is used only to estimate direction.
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
        val width: Int,
        val confidence: Double,
        val isDoji: Boolean,
        val isWeakBody: Boolean
    )

    fun analyze(image: PixelImage): ChartAnalysisResult {
        val extracted = extractCandles(image)
        val guard = evaluateGuard(image, extracted)
        if (!guard.accepted) return ChartAnalysisResult(guard)

        // Neutral candles are retained for analysis only when their body is
        // geometrically confirmed as a doji. A merely small neutral body has no
        // reliable direction and must not be promoted into the directional price path.
        val analysisCandidates = extracted.filter {
            it.direction != CandleDirection.NEUTRAL || it.isDoji
        }
        if (analysisCandidates.size < 8) return ChartAnalysisResult(guard)
        val candles = analysisCandidates.map {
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
        val detection = CandleVisionEngine.analyze(image)
        return detection.candles.map { candle ->
            val bodyCenterY = if (candle.bodyTopY != null && candle.bodyBottomY != null) {
                (candle.bodyTopY.toDouble() + candle.bodyBottomY.toDouble()) / 2.0
            } else (candle.highY + candle.lowY) / 2.0
            val openY = candle.openY?.toDouble() ?: bodyCenterY
            val closeY = candle.closeY?.toDouble() ?: bodyCenterY
            CandidateCandle(
                x = candle.centerX,
                open = -openY,
                high = -candle.highY.toDouble(),
                low = -candle.lowY.toDouble(),
                close = -closeY,
                // A geometrically confirmed doji has no bullish/bearish body direction,
                // even if its wick pixels carry a colored hue.
                direction = if (candle.isDoji) CandleDirection.NEUTRAL else candle.direction,
                bodyHeight = candle.bodyHeightPx,
                fullRange = candle.lowY - candle.highY + 1,
                width = candle.right - candle.left + 1,
                confidence = candle.confidence,
                isDoji = candle.isDoji,
                isWeakBody = candle.isWeakBody
            )
        }.sortedBy { it.x }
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

    private fun imageReadabilityScore(image: PixelImage): Int {
        val shortSide = min(image.width, image.height)
        val resolutionScore = ((shortSide - 180.0) / 300.0 * 100.0).coerceIn(0.0, 100.0)
        val stepX = max(1, image.width / 96)
        val stepY = max(1, image.height / 64)
        val luminance = ArrayList<Int>()
        var edgeTotal = 0.0
        var edgeCount = 0

        for (y in 0 until image.height step stepY) {
            var previous: Int? = null
            for (x in 0 until image.width step stepX) {
                val color = image.pixel(x, y)
                val red = (color ushr 16) and 0xFF
                val green = (color ushr 8) and 0xFF
                val blue = color and 0xFF
                val value = (red * 299 + green * 587 + blue * 114) / 1000
                luminance += value
                previous?.let {
                    edgeTotal += abs(value - it)
                    edgeCount++
                }
                previous = value
            }
        }

        if (luminance.isEmpty()) return resolutionScore.toInt()
        val sorted = luminance.sorted()
        val low = sorted[(sorted.size * 0.02).toInt().coerceIn(sorted.indices)]
        val high = sorted[(sorted.size * 0.98).toInt().coerceIn(sorted.indices)]
        val contrastScore = ((high - low) / 180.0 * 100.0).coerceIn(0.0, 100.0)
        val averageEdge = if (edgeCount == 0) 0.0 else edgeTotal / edgeCount
        val edgeScore = (averageEdge / 20.0 * 100.0).coerceIn(0.0, 100.0)
        return (resolutionScore * 0.35 + contrastScore * 0.45 + edgeScore * 0.20)
            .toInt().coerceIn(0, 100)
    }

    private fun evaluateGuard(image: PixelImage, candles: List<CandidateCandle>): ChartGuardResult {
        val imageScore = imageReadabilityScore(image)
        val bullish = candles.count { it.direction == CandleDirection.BULLISH }
        val bearish = candles.count { it.direction == CandleDirection.BEARISH }
        val neutral = candles.size - bullish - bearish
        val aspect = image.width.toDouble() / image.height.toDouble()

        if (image.width < 320 || image.height < 200) {
            return ChartGuardResult(
                ChartGuardStatus.REJECTED_LOW_QUALITY, imageScore,
                "وضوح تصویر برای استخراج کندل‌ها کافی نیست. تصویر کامل‌تر و باکیفیت‌تری انتخاب کن.",
                candles.size, bullish, bearish, neutral,
                candleDetectionScore = 0
            )
        }
        if (candles.size < 8) {
            val status = if (candles.isEmpty()) ChartGuardStatus.REJECTED_NOT_CHART
                else ChartGuardStatus.UNSUPPORTED_CANDLE_STYLE
            val reason = if (candles.isEmpty()) {
                "الگوی هندسی کافی از کندل‌ها پیدا نشد؛ این تصویر به‌عنوان نمودار کندلی قابل تأیید نیست."
            } else {
                "چند شکل شبیه کندل دیده شد، اما تعداد یا وضوح آن‌ها برای تحلیل کافی نیست."
            }
            // A high confidence on a tiny set of candidates is not evidence that the
            // chart was comprehensively detected. Keep this partial/insufficient result
            // visibly capped instead of reporting a misleading near-perfect score.
            val partialDetectionScore = if (candles.isEmpty()) 0
                else (candles.map { it.confidence }.average() * 40).toInt().coerceIn(0, 40)
            return ChartGuardResult(
                status, imageScore, reason, candles.size, bullish, bearish, neutral,
                candleDetectionScore = partialDetectionScore
            )
        }

        val meanDetectionConfidence = candles.map { it.confidence }.average()
        val lowConfidenceFraction = candles.count { it.confidence < 0.50 }.toDouble() / candles.size
        if (meanDetectionConfidence < 0.48 || lowConfidenceFraction > 0.55) {
            return ChartGuardResult(
                ChartGuardStatus.UNSUPPORTED_CANDLE_STYLE,
                imageScore,
                "تعداد قابل‌توجهی شکل کندلی دیده شد، اما جداسازی بدنه و سایه برای تحلیل قابل اتکا نیست. تصویر واضح‌تر یا بزرگ‌تری ارسال کن.",
                candles.size, bullish, bearish, neutral,
                candleDetectionScore = (meanDetectionConfidence * 100).toInt().coerceIn(0, 100)
            )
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
        val bottomCoordinates = candles.map { it.low }
        val bottomSpread = (bottomCoordinates.maxOrNull() ?: 0.0) - (bottomCoordinates.minOrNull() ?: 0.0)
        val medianRange = candles.map { it.fullRange.toDouble() }.sorted().let { it[it.size / 2] }
        val commonBaseline = bottomSpread <= max(2.0, medianRange * 0.08)

        // Wicks are optional: legitimate candles may have no visible shadow.
        // Reject only the strongly histogram-like case where every body fills its range
        // and almost all bars share one common baseline. Otherwise preserve the geometry
        // and let confidence reflect the ambiguity instead of requiring a wick.
        if (wickFraction < 0.18 && medianBodyRatio > 0.96 && commonBaseline) {
            return ChartGuardResult(
                ChartGuardStatus.UNSUPPORTED_CANDLE_STYLE,
                imageScore,
                "شکل‌های عمودی دیده شدند، اما بدنه‌ها تا انتهای یک خط مبنای مشترک امتداد دارند؛ تشخیص کندل از ستون‌های نموداری قطعی نیست.",
                candles.size, bullish, bearish, neutral,
                candleDetectionScore = 35
            )
        }

        var score = 0.0
        score += when {
            candles.size >= 35 -> 0.42
            candles.size >= 20 -> 0.38
            candles.size >= 12 -> 0.34
            // A compact chart can still be valid when the repeated candle geometry
            // is clear; do not make candle count alone the reason for rejection.
            candles.size >= 8 && meanDetectionConfidence >= 0.70 &&
                gapCv <= 0.45 && widthCv <= 0.45 -> 0.34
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

        val detectionScore = (score * 100).toInt().coerceIn(0, 100)
        val status = if (detectionScore >= 56 && candles.size >= 8)
            ChartGuardStatus.ACCEPTED else ChartGuardStatus.UNSUPPORTED_CANDLE_STYLE
        val neutralNote = if (neutral > 0) {
            " $neutral کندل با جهت نامشخص هم در شمارش لحاظ شده‌اند؛ جهت آن‌ها قطعی نیست."
        } else ""
        val reason = if (status == ChartGuardStatus.ACCEPTED) {
            "نمودار کندلی با وضوح کافی شناسایی شد.$neutralNote تحلیل فقط بر اساس بخش قابل مشاهده تصویر انجام می‌شود."
        } else {
            "تصویر نشانه‌هایی از نمودار دارد، اما کیفیت تشخیص کندل‌ها برای ارائه تحلیل قابل اتکا کافی نیست."
        }
        return ChartGuardResult(
            status, imageScore, reason, candles.size, bullish, bearish, neutral,
            candleDetectionScore = detectionScore
        )
    }
}

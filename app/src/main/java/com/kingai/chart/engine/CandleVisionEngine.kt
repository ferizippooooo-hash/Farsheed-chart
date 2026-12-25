package com.kingai.chart.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Shared, color-independent first-pass candle geometry detector.
 *
 * Candle presence is inferred from contrast and repeated geometry, not from red/green hue.
 * Color is consulted only after a candidate has been segmented, to estimate direction.
 * Coordinates and OHLC-like values are image pixels, not exchange prices.
 */
enum class CandleWickProfile { NO_LONG_WICK, LONG_UPPER, LONG_LOWER, LONG_BOTH, UNRESOLVED }

object CandleVisionEngine {
    enum class BodyClass { DOJI, VERY_SMALL, SMALL, MEDIUM, LARGE, UNRESOLVED }

    data class Candle(
        val centerX: Int,
        val left: Int,
        val right: Int,
        val highY: Int,
        val lowY: Int,
        val bodyTopY: Int?,
        val bodyBottomY: Int?,
        val openY: Int?,
        val closeY: Int?,
        val bodyHeightPx: Int,
        val upperWickPx: Int,
        val lowerWickPx: Int,
        val direction: CandleDirection,
        val confidence: Double,
        val isDoji: Boolean,
        val isWeakBody: Boolean,
        val geometryAmbiguous: Boolean,
        val bodyClass: BodyClass = BodyClass.UNRESOLVED,
        val wickProfile: CandleWickProfile = CandleWickProfile.UNRESOLVED,
        val bodyToRangeRatio: Double = 0.0,
        val upperWickToRangeRatio: Double = 0.0,
        val lowerWickToRangeRatio: Double = 0.0
    )

    data class Result(
        val candles: List<Candle>,
        val plotLeft: Int,
        val plotRight: Int,
        val plotTop: Int,
        val plotBottom: Int,
        val foregroundCoverage: Double,
        val detectionConfidence: Double,
        val accepted: Boolean
    )

    private data class Rgb(val r: Int, val g: Int, val b: Int)

    fun analyze(image: PixelImage): Result {
        val empty = Result(emptyList(), 0, 0, 0, 0, 0.0, 0.0, false)
        if (image.width < 80 || image.height < 60) return empty

        // Start with a conservative scan window, then refine it from repeated horizontal
        // chart-grid evidence when available. This avoids assuming every screenshot has
        // the same fixed margins or that the price scale always occupies 10% of the width.
        val scanLeft = (image.width * 0.01).toInt().coerceAtLeast(1)
        val scanRight = (image.width * 0.99).toInt().coerceAtMost(image.width - 1)
        val scanTop = (image.height * 0.02).toInt().coerceAtLeast(1)
        val scanBottom = (image.height * 0.98).toInt().coerceAtMost(image.height - 1)
        val scanWidth = scanRight - scanLeft
        val scanHeight = scanBottom - scanTop
        if (scanWidth < 40 || scanHeight < 30) return empty

        val background = estimateBackground(image, scanLeft, scanRight, scanTop, scanBottom)
        val scanMask = Array(scanWidth) { BooleanArray(scanHeight) }
        val scanRowCounts = IntArray(scanHeight)
        for (ix in 0 until scanWidth) {
            for (iy in 0 until scanHeight) {
                val pixel = image.pixel(scanLeft + ix, scanTop + iy)
                // Grid lines are often intentionally low-contrast and should help locate
                // the plot even though they are later excluded from candle segmentation.
                if (isForeground(pixel, background) || isGridContrast(pixel, background)) {
                    scanMask[ix][iy] = true
                    scanRowCounts[iy]++
                }
            }
        }

        val gridRows = scanRowCounts.indices.filter {
            scanRowCounts[it] >= (scanWidth * 0.58).toInt().coerceAtLeast(12)
        }
        val bounds = if (gridRows.size >= 3) {
            val spans = gridRows.mapNotNull { row ->
                val columns = scanMask.indices.filter { scanMask[it][row] }
                if (columns.size < scanWidth * 0.45) null else columns.first()..columns.last()
            }
            if (spans.size >= 3) {
                val padX = (scanWidth * 0.01).toInt().coerceAtLeast(1)
                val padY = (scanHeight * 0.04).toInt().coerceAtLeast(2)
                intArrayOf(
                    (spans.minOf { it.first } - padX).coerceAtLeast(0),
                    (spans.maxOf { it.last } + padX + 1).coerceAtMost(scanWidth),
                    (gridRows.minOrNull()!! - padY).coerceAtLeast(0),
                    (gridRows.maxOrNull()!! + padY + 1).coerceAtMost(scanHeight)
                )
            } else null
        } else null

        // Fallback for charts without visible grid lines.
        val left = scanLeft + (bounds?.get(0) ?: (scanWidth * 0.015).toInt())
        val right = scanLeft + (bounds?.get(1) ?: (scanWidth * 0.94).toInt())
        val top = scanTop + (bounds?.get(2) ?: (scanHeight * 0.06).toInt())
        val bottom = scanTop + (bounds?.get(3) ?: (scanHeight * 0.92).toInt())
        val width = right - left
        val height = bottom - top
        if (width < 40 || height < 30) return empty

        val mask = Array(width) { BooleanArray(height) }
        val rowCounts = IntArray(height)
        for (ix in 0 until width) {
            for (iy in 0 until height) {
                if (isForeground(image.pixel(left + ix, top + iy), background)) {
                    mask[ix][iy] = true
                    rowCounts[iy]++
                }
            }
        }

        // Long horizontal grid/level lines are excluded from candle geometry. Count only
        // non-grid pixels per column so grid lines cannot make candles look artificially wide.
        val ignoredRows = BooleanArray(height) {
            rowCounts[it] >= (width * 0.58).toInt().coerceAtLeast(12)
        }
        val columnCounts = IntArray(width) { ix ->
            (0 until height).count { iy -> mask[ix][iy] && !ignoredRows[iy] }
        }
        val maxColumn = (height * 0.72).toInt().coerceAtLeast(12)
        val active = BooleanArray(width) { ix ->
            columnCounts[ix] in 1..maxColumn &&
                (0 until height).any { iy -> mask[ix][iy] && !ignoredRows[iy] }
        }

        val runs = ArrayList<IntRange>()
        var x = 0
        while (x < width) {
            if (!active[x]) {
                x++
                continue
            }
            val start = x
            while (x + 1 < width && active[x + 1]) x++
            splitWideRun(start, x, columnCounts, runs)
            x++
        }

        val candles = ArrayList<Candle>()
        for (run in runs) {
            val candleWidth = run.last - run.first + 1
            if (candleWidth !in 1..20) continue

            val hits = IntArray(height)
            val colorSamples = ArrayList<Int>()
            var minY = height
            var maxY = -1
            for (ix in run) {
                for (iy in 0 until height) {
                    if (mask[ix][iy] && !ignoredRows[iy]) {
                        hits[iy]++
                        minY = min(minY, iy)
                        maxY = max(maxY, iy)
                        colorSamples += image.pixel(left + ix, top + iy)
                    }
                }
            }
            val range = maxY - minY + 1
            if (range < 3 || range > (height * 0.58).toInt()) continue

            // A body is the densest horizontal band. Thin one-pixel candidates are retained,
            // but explicitly marked ambiguous when body and wick cannot be separated.
            val bodyThreshold = when {
                candleWidth >= 4 -> max(2, (candleWidth * 0.48).toInt())
                candleWidth >= 2 -> candleWidth
                else -> 1
            }
            val bodyRows = hits.indices.filter { hits[it] >= bodyThreshold }
            if (bodyRows.isEmpty()) continue

            // A one-pixel-wide vertical candle has no horizontal evidence separating
            // its body from its wick. Keep the candle count, but do not invent body bounds.
            val bodySeparable = candleWidth in 2..16
            val bodyTop = bodyRows.first()
            val bodyBottom = bodyRows.last()
            val bodyHeight = if (bodySeparable) bodyBottom - bodyTop + 1 else 0
            val upperWick = if (bodySeparable) (bodyTop - minY).coerceAtLeast(0) else 0
            val lowerWick = if (bodySeparable) (maxY - bodyBottom).coerceAtLeast(0) else 0
            val direction = classifyDirection(colorSamples, background)
            val shape = if (bodySeparable) {
                val bodyRatio = bodyHeight.toDouble() / range
                val upperRatio = upperWick.toDouble() / range
                val lowerRatio = lowerWick.toDouble() / range
                CandleShapeKnowledge.classify(
                    CandleShapeKnowledge.Features(
                        bodyToRange = bodyRatio,
                        upperWickToRange = upperRatio,
                        lowerWickToRange = lowerRatio,
                        widthToRange = candleWidth.toDouble() / range
                    )
                )
            } else {
                CandleShapeKnowledge.Classification(CandleShapeKnowledge.Label.UNRESOLVED, 0.0, emptyList())
            }
            // Pixel rasterization can make a genuine doji occupy one or two rows.
            // Use a narrow geometric ceiling as a safety net so it is not mislabeled
            // as an ordinary small body merely because of screenshot resolution.
            val bodyRatio = if (bodySeparable) bodyHeight.toDouble() / range else 0.0
            val upperRatio = if (bodySeparable) upperWick.toDouble() / range else 0.0
            val lowerRatio = if (bodySeparable) lowerWick.toDouble() / range else 0.0
            val isDoji = bodySeparable && (
                shape.label == CandleShapeKnowledge.Label.DOJI || bodyRatio <= 0.12
            )
            val isWeak = bodySeparable && (
                isDoji || shape.label in setOf(
                    CandleShapeKnowledge.Label.VERY_SMALL_BODY,
                    CandleShapeKnowledge.Label.SMALL_BODY
                )
            )
            val bodyClass = when {
                !bodySeparable -> BodyClass.UNRESOLVED
                isDoji -> BodyClass.DOJI
                else -> when (shape.label) {
                    CandleShapeKnowledge.Label.VERY_SMALL_BODY -> BodyClass.VERY_SMALL
                    CandleShapeKnowledge.Label.SMALL_BODY -> BodyClass.SMALL
                    CandleShapeKnowledge.Label.MEDIUM_BODY -> BodyClass.MEDIUM
                    CandleShapeKnowledge.Label.LARGE_BODY -> BodyClass.LARGE
                    CandleShapeKnowledge.Label.DOJI -> BodyClass.DOJI
                    CandleShapeKnowledge.Label.UNRESOLVED -> BodyClass.UNRESOLVED
                }
            }
            val wickProfile = if (bodySeparable) {
                CandleShapeKnowledge.classifyWickProfile(bodyRatio, upperRatio, lowerRatio)
            } else CandleWickProfile.UNRESOLVED
            // A one-row body can still be valid when its horizontal width separates it
            // from a narrower wick. Only a one-pixel-wide vertical run is intrinsically ambiguous.
            val ambiguous = !bodySeparable

            val density = colorSamples.size.toDouble() / (candleWidth * range).coerceAtLeast(1)
            val bodyEvidence = if (ambiguous) 0.42 else 0.82
            val widthEvidence = when (candleWidth) {
                1 -> 0.48
                2 -> 0.68
                else -> 0.88
            }
            val rawConfidence = (0.25 + density.coerceIn(0.0, 1.0) * 0.28 +
                bodyEvidence * 0.25 + widthEvidence * 0.22).coerceIn(0.0, 1.0)
            val confidence = if (ambiguous) min(rawConfidence, 0.42) else rawConfidence
            val openY = if (!bodySeparable) null else when (direction) {
                CandleDirection.BULLISH -> top + bodyBottom
                CandleDirection.BEARISH -> top + bodyTop
                CandleDirection.NEUTRAL -> top + (bodyTop + bodyBottom) / 2
            }
            val closeY = if (!bodySeparable) null else when (direction) {
                CandleDirection.BULLISH -> top + bodyTop
                CandleDirection.BEARISH -> top + bodyBottom
                CandleDirection.NEUTRAL -> top + (bodyTop + bodyBottom) / 2
            }

            candles += Candle(
                centerX = left + (run.first + run.last) / 2,
                left = left + run.first,
                right = left + run.last,
                highY = top + minY,
                lowY = top + maxY,
                bodyTopY = if (bodySeparable) top + bodyTop else null,
                bodyBottomY = if (bodySeparable) top + bodyBottom else null,
                openY = openY,
                closeY = closeY,
                bodyHeightPx = bodyHeight,
                upperWickPx = upperWick,
                lowerWickPx = lowerWick,
                direction = direction,
                confidence = confidence,
                isDoji = isDoji,
                isWeakBody = isWeak,
                geometryAmbiguous = ambiguous,
                bodyClass = bodyClass,
                wickProfile = wickProfile,
                bodyToRangeRatio = bodyRatio,
                upperWickToRangeRatio = upperRatio,
                lowerWickToRangeRatio = lowerRatio
            )
        }

        val ordered = candles.sortedBy { it.centerX }
        val coverage = ordered.sumOf { (it.right - it.left + 1).toDouble() } / width
        val confidence = if (ordered.isEmpty()) 0.0 else ordered.map { it.confidence }.average()
        return Result(
            candles = ordered,
            plotLeft = left,
            plotRight = right,
            plotTop = top,
            plotBottom = bottom,
            foregroundCoverage = coverage.coerceIn(0.0, 1.0),
            detectionConfidence = confidence,
            accepted = ordered.size >= 3 && confidence >= 0.48
        )
    }

    private fun estimateBackground(image: PixelImage, left: Int, right: Int, top: Int, bottom: Int): Rgb {
        val counts = HashMap<Int, Int>()
        val stepX = max(1, image.width / 100)
        val stepY = max(1, image.height / 80)
        for (y in top until bottom step stepY) {
            for (x in left until right step stepX) {
                val c = image.pixel(x, y)
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                counts[key] = (counts[key] ?: 0) + 1
            }
        }
        val key = counts.maxByOrNull { it.value }?.key ?: 0
        return Rgb(((key ushr 8) and 15) * 16 + 8, ((key ushr 4) and 15) * 16 + 8, (key and 15) * 16 + 8)
    }

    private fun isGridContrast(argb: Int, background: Rgb): Boolean {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val dr = r - background.r
        val dg = g - background.g
        val db = b - background.b
        val distance = sqrt((dr * dr + dg * dg + db * db).toDouble())
        return distance >= 28.0
    }

    private fun isForeground(argb: Int, background: Rgb): Boolean {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val dr = r - background.r
        val dg = g - background.g
        val db = b - background.b
        val distance = sqrt((dr * dr + dg * dg + db * db).toDouble())
        val localContrast = max(abs(dr), max(abs(dg), abs(db)))
        val pixelChroma = max(r, max(g, b)) - min(r, min(g, b))
        val backgroundChroma = max(background.r, max(background.g, background.b)) -
            min(background.r, min(background.g, background.b))
        // Monochrome chart themes often use pure white/black/gray candles. Their
        // geometry must remain detectable even though hue carries no direction.
        val monochromeContrast = pixelChroma <= 18 && backgroundChroma <= 18
        return if (monochromeContrast) {
            distance >= 24.0 || localContrast >= 20
        } else {
            distance >= 42.0 || localContrast >= 34
        }
    }

    private fun classifyDirection(samples: List<Int>, background: Rgb): CandleDirection {
        if (samples.isEmpty()) return CandleDirection.NEUTRAL
        val reds = samples.map { (it ushr 16) and 0xFF }.average()
        val greens = samples.map { (it ushr 8) and 0xFF }.average()
        val blues = samples.map { it and 0xFF }.average()
        // Hue is deliberately not used for candle segmentation. If the camera/monitor
        // color cast makes red-vs-green evidence weak, preserve the candle as neutral.
        val redDelta = reds - background.r
        val greenDelta = greens - background.g
        return when {
            greenDelta > redDelta * 1.12 && greenDelta > 18.0 -> CandleDirection.BULLISH
            redDelta > greenDelta * 1.12 && redDelta > 18.0 -> CandleDirection.BEARISH
            else -> CandleDirection.NEUTRAL
        }
    }

    private fun splitWideRun(start: Int, end: Int, activity: IntArray, output: MutableList<IntRange>) {
        val runWidth = end - start + 1
        if (runWidth < 10) {
            output += start..end
            return
        }

        // First look for multiple dense candle footprints sitting on a continuous,
        // low-activity trace. Do this before peak splitting: a diagonal overlay can create
        // extra one-column peaks and make the recursive splitter cut through candle bodies.
        // A real candle body normally occupies several adjacent columns; isolated wick peaks
        // are deliberately excluded so touching-candle detection below remains available.
        val initialActivity = (start..end).map { activity[it] }.sorted()
        val initialBaseline = initialActivity[initialActivity.size / 2].coerceAtLeast(1)
        val denseColumns = (start..end).filter { activity[it] > initialBaseline }
        val denseGroups = ArrayList<IntRange>()
        if (denseColumns.isNotEmpty()) {
            var groupStart = denseColumns.first()
            var previous = groupStart
            for (column in denseColumns.drop(1)) {
                if (column > previous + 1) {
                    denseGroups += groupStart..previous
                    groupStart = column
                }
                previous = column
            }
            denseGroups += groupStart..previous
        }
        if (denseGroups.size >= 2 &&
            denseGroups.all { it.last - it.first + 1 in 2..20 } &&
            denseGroups.zipWithNext().all { (a, b) -> b.first - a.last >= 2 }
        ) {
            output.addAll(denseGroups)
            return
        }

        // Separate touching bodies only when two distinct wick-activity peaks are visible.
        // A single wide candle has one peak; a line trace has nearly uniform column activity.
        val runActivity = initialActivity
        val baselineActivity = initialBaseline
        val peakThreshold = max(2, (baselineActivity * 1.35).toInt())
        val peaks = ArrayList<Int>()
        var x = start + 1
        while (x < end) {
            if (activity[x] > activity[x - 1]) {
                var plateauEnd = x
                while (plateauEnd + 1 < end && activity[plateauEnd + 1] == activity[x]) {
                    plateauEnd++
                }
                if (plateauEnd < end && activity[plateauEnd] > activity[plateauEnd + 1]) {
                    val peak = (x + plateauEnd) / 2
                    if (activity[peak] >= peakThreshold) peaks += peak
                }
                x = plateauEnd + 1
            } else {
                x++
            }
        }

        for (index in 0 until peaks.lastIndex) {
            val leftPeakX = peaks[index]
            val rightPeakX = peaks[index + 1]
            if (rightPeakX - leftPeakX < 4) continue
            val valleyRange = (leftPeakX + 1 until rightPeakX)
            if (valleyRange.isEmpty()) continue
            val valleyValue = valleyRange.minOf { activity[it] }
            val peakReference = min(activity[leftPeakX], activity[rightPeakX])
            if (peakReference <= 0 || valleyValue > peakReference * 0.82) continue

            val valleyColumns = valleyRange.filter { activity[it] == valleyValue }
            val valley = valleyColumns[valleyColumns.size / 2]
            if (valley - start < 3 || end - valley < 3) continue

            splitWideRun(start, valley - 1, activity, output)
            splitWideRun(valley + 1, end, activity, output)
            return
        }

        // A thin overlay (for example a moving average) can keep every column active
        // between candles. If peak splitting did not resolve the run, recover the denser
        // candle footprints from columns that rise above the overlay-only baseline.
        // Apply this to broad runs too: otherwise a continuous indicator can bridge the
        // whole candle field and leave several candles inside one oversized candidate.
        val coreColumns = (start..end).filter { activity[it] > baselineActivity }
        val coreGroups = ArrayList<IntRange>()
        if (coreColumns.isNotEmpty()) {
            var groupStart = coreColumns.first()
            var previous = groupStart
            for (column in coreColumns.drop(1)) {
                if (column > previous + 1) {
                    coreGroups += groupStart..previous
                    groupStart = column
                }
                previous = column
            }
            coreGroups += groupStart..previous
        }

        if (coreGroups.size >= 2 && coreGroups.all { it.last - it.first + 1 <= 20 }) {
            output.addAll(coreGroups)
        } else if (runWidth <= 20) {
            if (coreGroups.isEmpty()) {
                // Preserve unresolved geometry instead of silently dropping a candidate.
                output += start..end
            } else {
                output.addAll(coreGroups)
            }
        }
    }
}

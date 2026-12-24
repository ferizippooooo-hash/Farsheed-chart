package com.kingai.chart.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Color-agnostic first stage for recovering a visible price-like path from chart pixels.
 *
 * This is deliberately separate from ChartVisionEngine: it does not require red/green
 * candles and does not infer a symbol, timeframe, price, or trading signal.
 * Coordinates are image pixels (origin at top-left). A recovered path is an approximation,
 * not OHLC data. The detector is conservative and may return no path when evidence is weak.
 */
object PricePathVisionEngine {
    enum class PivotType { HIGH, LOW }

    data class Point(val x: Int, val y: Double, val confidence: Double)

    data class Pivot(
        val x: Int,
        val y: Double,
        val type: PivotType,
        val prominencePx: Double
    )

    data class Result(
        val points: List<Point>,
        val pivots: List<Pivot>,
        val plotLeft: Int,
        val plotRight: Int,
        val plotTop: Int,
        val plotBottom: Int,
        val coverage: Double,
        val accepted: Boolean
    )

    private data class Rgb(val r: Int, val g: Int, val b: Int)

    fun analyze(image: PixelImage): Result {
        val empty = Result(emptyList(), emptyList(), 0, 0, 0, 0, 0.0, false)
        if (image.width < 80 || image.height < 60) return empty

        val left = (image.width * 0.04).toInt().coerceAtLeast(1)
        val right = (image.width * 0.96).toInt().coerceAtMost(image.width - 1)
        val top = (image.height * 0.08).toInt().coerceAtLeast(1)
        val bottom = (image.height * 0.88).toInt().coerceAtMost(image.height - 1)
        val plotWidth = right - left
        val plotHeight = bottom - top
        if (plotWidth < 40 || plotHeight < 30) return empty

        val background = estimateBackground(image)
        val mask = Array(plotWidth) { BooleanArray(plotHeight) }
        val rowCounts = IntArray(plotHeight)
        val columnCounts = IntArray(plotWidth)

        for (ix in 0 until plotWidth) {
            val x = left + ix
            for (iy in 0 until plotHeight) {
                val y = top + iy
                if (isForeground(image.pixel(x, y), background)) {
                    mask[ix][iy] = true
                    rowCounts[iy]++
                    columnCounts[ix]++
                }
            }
        }

        // Horizontal grid lines span most of the plot; vertical separators occupy
        // too much of one column. Remove both before tracing the price-like geometry.
        val horizontalLimit = (plotWidth * 0.62).toInt().coerceAtLeast(8)
        val ignoredRows = BooleanArray(plotHeight) { rowCounts[it] >= horizontalLimit }
        val maxColumnPixels = (plotHeight * 0.34).toInt().coerceAtLeast(8)

        val raw = arrayOfNulls<Double>(plotWidth)
        val rawConfidence = DoubleArray(plotWidth)
        for (ix in 0 until plotWidth) {
            if (columnCounts[ix] == 0 || columnCounts[ix] > maxColumnPixels) continue
            val ys = ArrayList<Int>()
            for (iy in 0 until plotHeight) {
                if (mask[ix][iy] && !ignoredRows[iy]) ys += iy
            }
            if (ys.isEmpty() || ys.size > maxColumnPixels) continue
            ys.sort()
            raw[ix] = ys[ys.size / 2].toDouble() + top
            rawConfidence[ix] = (1.0 - ys.size.toDouble() / maxColumnPixels).coerceIn(0.15, 1.0)
        }

        val maxGap = max(3, plotWidth / 80)
        interpolateShortGaps(raw, rawConfidence, maxGap)
        val traced = raw.indices.mapNotNull { ix ->
            raw[ix]?.let { Point(left + ix, it, rawConfidence[ix]) }
        }
        val coverage = traced.size.toDouble() / plotWidth
        if (coverage < 0.12 || traced.size < 12) {
            return Result(traced, emptyList(), left, right, top, bottom, coverage, false)
        }

        val simplified = downsample(traced, 640)
        val pivots = findPivots(simplified, plotHeight, plotWidth)
        return Result(
            points = simplified,
            pivots = pivots,
            plotLeft = left,
            plotRight = right,
            plotTop = top,
            plotBottom = bottom,
            coverage = coverage,
            accepted = simplified.size >= 12 && pivots.size >= 2
        )
    }

    private fun estimateBackground(image: PixelImage): Rgb {
        // Sample the image on a coarse grid. The most frequent quantized color is
        // usually the chart canvas and is less sensitive to isolated labels/strokes.
        val counts = HashMap<Int, Int>()
        val stepX = max(1, image.width / 120)
        val stepY = max(1, image.height / 90)
        for (y in 0 until image.height step stepY) {
            for (x in 0 until image.width step stepX) {
                val c = image.pixel(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val key = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
                counts[key] = (counts[key] ?: 0) + 1
            }
        }
        val key = counts.maxByOrNull { it.value }?.key ?: 0
        return Rgb(((key shr 10) and 31) * 8 + 4, ((key shr 5) and 31) * 8 + 4, (key and 31) * 8 + 4)
    }

    private fun isForeground(argb: Int, background: Rgb): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val dr = r - background.r
        val dg = g - background.g
        val db = b - background.b
        val distance = sqrt((dr * dr + dg * dg + db * db).toDouble())
        val maxChannel = max(r, max(g, b))
        val minChannel = min(r, min(g, b))
        val saturation = maxChannel - minChannel
        return distance >= 58.0 || (saturation >= 62 && distance >= 42.0)
    }

    private fun interpolateShortGaps(
        values: Array<Double?>,
        confidence: DoubleArray,
        maxGap: Int
    ) {
        var index = 0
        while (index < values.size) {
            if (values[index] != null) {
                index++
                continue
            }
            val start = index
            while (index < values.size && values[index] == null) index++
            val end = index - 1
            val gap = end - start + 1
            val before = start - 1
            val after = index
            if (gap <= maxGap && before >= 0 && after < values.size &&
                values[before] != null && values[after] != null
            ) {
                val a = values[before]!!
                val b = values[after]!!
                for (offset in 0 until gap) {
                    val ratio = (offset + 1.0) / (gap + 1.0)
                    values[start + offset] = a + (b - a) * ratio
                    confidence[start + offset] = min(confidence[before], confidence[after]) * 0.5
                }
            }
        }
    }

    private fun downsample(points: List<Point>, limit: Int): List<Point> {
        if (points.size <= limit) return points
        val stride = points.size.toDouble() / limit
        return (0 until limit).map { points[(it * stride).toInt().coerceIn(points.indices)] }
    }

    private fun findPivots(points: List<Point>, plotHeight: Int, plotWidth: Int): List<Pivot> {
        if (points.size < 9) return emptyList()
        val radius = max(3, points.size / 45)
        val minProminence = max(4.0, plotHeight * 0.025)
        val minDistance = max(4, plotWidth / 35)
        val candidates = ArrayList<Pivot>()

        for (i in radius until points.size - radius) {
            val point = points[i]
            val leftSide = points.subList(i - radius, i)
            val rightSide = points.subList(i + 1, i + radius + 1)
            val neighborhood = leftSide + rightSide
            val highestY = neighborhood.minOf { it.y }
            val lowestY = neighborhood.maxOf { it.y }
            val highProminence = min(leftSide.maxOf { it.y } - point.y, rightSide.maxOf { it.y } - point.y)
            val lowProminence = min(point.y - leftSide.minOf { it.y }, point.y - rightSide.minOf { it.y })

            if (point.y <= highestY && highProminence >= minProminence) {
                candidates += Pivot(point.x, point.y, PivotType.HIGH, highProminence)
            }
            if (point.y >= lowestY && lowProminence >= minProminence) {
                candidates += Pivot(point.x, point.y, PivotType.LOW, lowProminence)
            }
        }

        // Keep the most prominent candidate when several nearby pixels describe
        // the same turning point. This prevents a noisy cluster of duplicate pivots.
        val selected = ArrayList<Pivot>()
        for (candidate in candidates.sortedByDescending { it.prominencePx }) {
            if (selected.none {
                    it.type == candidate.type && abs(it.x - candidate.x) < minDistance
                }
            ) selected += candidate
        }
        return selected.sortedBy { it.x }
    }
}

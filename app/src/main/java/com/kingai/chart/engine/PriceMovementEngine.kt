package com.kingai.chart.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Second-stage price-movement interpreter.
 *
 * ChartVisionEngine remains the original chart-image guard and candle detector.
 * PricePathVisionEngine remains responsible for recovering a color-agnostic path.
 * This engine interprets that path as meaningful swings and drawable movement legs.
 *
 * It does not read symbol/timeframe labels, infer real prices, or emit trade signals.
 * All coordinates refer to the original input image.
 */
object PriceMovementEngine {
    enum class Direction { UP, DOWN }
    enum class LegRole { ADVANCE, RETRACEMENT, ALTERNATING }
    enum class StructureState { HIGHER_SWINGS, LOWER_SWINGS, MIXED, INSUFFICIENT }

    data class SwingPoint(
        val x: Int,
        val y: Double,
        val type: PricePathVisionEngine.PivotType,
        val importance: Double,
        val label: String
    )

    data class MovementLeg(
        val start: SwingPoint,
        val end: SwingPoint,
        val direction: Direction,
        val role: LegRole,
        val amplitudePx: Double,
        val horizontalDistancePx: Int,
        val relativeStrength: Double
    )

    data class DrawLine(
        val x1: Int,
        val y1: Double,
        val x2: Int,
        val y2: Double,
        val direction: Direction,
        val isMajor: Boolean
    )

    data class DrawMarker(
        val x: Int,
        val y: Double,
        val type: PricePathVisionEngine.PivotType,
        val label: String,
        val isMajor: Boolean
    )

    data class Result(
        val path: List<PricePathVisionEngine.Point>,
        val swings: List<SwingPoint>,
        val legs: List<MovementLeg>,
        val lines: List<DrawLine>,
        val markers: List<DrawMarker>,
        val structure: StructureState,
        val accepted: Boolean,
        val reason: String
    )

    fun analyze(image: PixelImage): Result = analyze(PricePathVisionEngine.analyze(image))

    fun analyze(path: PricePathVisionEngine.Result): Result {
        if (!path.accepted || path.points.size < 12 || path.pivots.size < 2) {
            return emptyResult(path.points, "مسیر قیمت با اطمینان کافی استخراج نشده است.")
        }

        val minAmplitude = max(7.0, (path.plotBottom - path.plotTop) * 0.035)
        val minHorizontal = max(5, (path.plotRight - path.plotLeft) / 90)
        val ordered = path.pivots.sortedBy { it.x }
        val alternating = enforceAlternation(ordered)
        val major = filterMajor(alternating, minAmplitude, minHorizontal)
        if (major.size < 2) {
            return emptyResult(path.points, "نوسان‌های اصلی از نویزهای کوچک با اطمینان کافی جدا نشدند.")
        }

        val labeled = labelSwings(major)
        val legs = buildLegs(labeled, minAmplitude)
        val lines = legs.map {
            DrawLine(
                x1 = it.start.x,
                y1 = it.start.y,
                x2 = it.end.x,
                y2 = it.end.y,
                direction = it.direction,
                isMajor = it.amplitudePx >= minAmplitude * 1.8
            )
        }
        val markers = labeled.map {
            DrawMarker(it.x, it.y, it.type, it.label, it.importance >= minAmplitude * 1.8)
        }
        val state = evaluateStructure(labeled)
        return Result(
            path = path.points,
            swings = labeled,
            legs = legs,
            lines = lines,
            markers = markers,
            structure = state,
            accepted = legs.isNotEmpty(),
            reason = if (legs.isNotEmpty()) "مسیر قیمت و موج‌های اصلی استخراج شدند؛ مختصات رسم به تصویر اصلی تعلق دارند."
            else "مسیر استخراج شد، اما موج اصلی قابل اتکایی جدا نشد."
        )
    }

    private fun enforceAlternation(
        pivots: List<PricePathVisionEngine.Pivot>
    ): List<PricePathVisionEngine.Pivot> {
        val result = ArrayList<PricePathVisionEngine.Pivot>()
        for (pivot in pivots) {
            val previous = result.lastOrNull()
            if (previous == null || previous.type != pivot.type) {
                result += pivot
            } else {
                val moreExtreme = when (pivot.type) {
                    PricePathVisionEngine.PivotType.HIGH -> pivot.y < previous.y
                    PricePathVisionEngine.PivotType.LOW -> pivot.y > previous.y
                }
                if (moreExtreme) result[result.lastIndex] = pivot
            }
        }
        return result
    }

    private fun filterMajor(
        pivots: List<PricePathVisionEngine.Pivot>,
        minAmplitude: Double,
        minHorizontal: Int
    ): List<PricePathVisionEngine.Pivot> {
        if (pivots.size < 2) return emptyList()
        val result = ArrayList<PricePathVisionEngine.Pivot>()
        result += pivots.first()
        for (index in 1 until pivots.size) {
            val candidate = pivots[index]
            val previous = result.last()
            val amplitude = abs(candidate.y - previous.y)
            val distance = candidate.x - previous.x
            if (amplitude >= minAmplitude && distance >= minHorizontal) {
                result += candidate
            } else if (candidate.type == previous.type) {
                val moreExtreme = if (candidate.type == PricePathVisionEngine.PivotType.HIGH) {
                    candidate.y < previous.y
                } else candidate.y > previous.y
                if (moreExtreme) result[result.lastIndex] = candidate
            }
        }
        return enforceAlternation(result)
    }

    private fun labelSwings(pivots: List<PricePathVisionEngine.Pivot>): List<SwingPoint> {
        val highs = ArrayList<Double>()
        val lows = ArrayList<Double>()
        return pivots.map { pivot ->
            val previous = when (pivot.type) {
                PricePathVisionEngine.PivotType.HIGH -> highs.lastOrNull()
                PricePathVisionEngine.PivotType.LOW -> lows.lastOrNull()
            }
            // Screen y is inverted relative to price: a smaller y is a higher price.
            val label = when {
                previous == null -> if (pivot.type == PricePathVisionEngine.PivotType.HIGH) "H" else "L"
                pivot.type == PricePathVisionEngine.PivotType.HIGH && pivot.y < previous -> "HH"
                pivot.type == PricePathVisionEngine.PivotType.HIGH && pivot.y > previous -> "LH"
                pivot.type == PricePathVisionEngine.PivotType.LOW && pivot.y > previous -> "HL"
                pivot.type == PricePathVisionEngine.PivotType.LOW && pivot.y < previous -> "LL"
                else -> if (pivot.type == PricePathVisionEngine.PivotType.HIGH) "EH" else "EL"
            }
            when (pivot.type) {
                PricePathVisionEngine.PivotType.HIGH -> highs += pivot.y
                PricePathVisionEngine.PivotType.LOW -> lows += pivot.y
            }
            SwingPoint(pivot.x, pivot.y, pivot.type, pivot.prominencePx, label)
        }
    }

    private fun buildLegs(swings: List<SwingPoint>, minAmplitude: Double): List<MovementLeg> {
        if (swings.size < 2) return emptyList()
        val amplitudes = (1 until swings.size).map { abs(swings[it].y - swings[it - 1].y) }
        val medianAmplitude = amplitudes.sorted().let { it[it.size / 2] }.coerceAtLeast(1.0)
        return (1 until swings.size).map { index ->
            val start = swings[index - 1]
            val end = swings[index]
            val direction = if (end.y < start.y) Direction.UP else Direction.DOWN
            val role = when {
                direction == Direction.UP && start.type == PricePathVisionEngine.PivotType.LOW -> LegRole.ADVANCE
                direction == Direction.DOWN && start.type == PricePathVisionEngine.PivotType.HIGH -> LegRole.ADVANCE
                else -> LegRole.RETRACEMENT
            }
            val amplitude = abs(end.y - start.y)
            MovementLeg(
                start = start,
                end = end,
                direction = direction,
                role = role,
                amplitudePx = amplitude,
                horizontalDistancePx = end.x - start.x,
                relativeStrength = (amplitude / medianAmplitude).coerceIn(0.0, 5.0)
            )
        }.filter { it.amplitudePx >= minAmplitude * 0.75 }
    }

    private fun evaluateStructure(swings: List<SwingPoint>): StructureState {
        val highs = swings.filter { it.type == PricePathVisionEngine.PivotType.HIGH }
        val lows = swings.filter { it.type == PricePathVisionEngine.PivotType.LOW }
        if (highs.size < 2 || lows.size < 2) return StructureState.INSUFFICIENT
        val higherHigh = highs.last().y < highs[highs.lastIndex - 1].y
        val higherLow = lows.last().y > lows[lows.lastIndex - 1].y
        val lowerHigh = highs.last().y > highs[highs.lastIndex - 1].y
        val lowerLow = lows.last().y < lows[lows.lastIndex - 1].y
        return when {
            higherHigh && higherLow -> StructureState.HIGHER_SWINGS
            lowerHigh && lowerLow -> StructureState.LOWER_SWINGS
            else -> StructureState.MIXED
        }
    }

    private fun emptyResult(
        points: List<PricePathVisionEngine.Point>,
        reason: String
    ) = Result(
        path = points,
        swings = emptyList(),
        legs = emptyList(),
        lines = emptyList(),
        markers = emptyList(),
        structure = StructureState.INSUFFICIENT,
        accepted = false,
        reason = reason
    )
}

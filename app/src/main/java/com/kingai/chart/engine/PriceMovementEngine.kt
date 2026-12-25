package com.kingai.chart.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Second-stage interpreter for the geometry recovered by PricePathVisionEngine.
 * It never changes ChartVisionEngine and never assumes candle colors, symbol or timeframe.
 * All drawing coordinates remain in the original image coordinate space.
 *
 * The output describes visible geometry only. It does not claim true order flow or issue trades.
 */
object PriceMovementEngine {
    enum class Direction { UP, DOWN }
    enum class LegRole { ADVANCE, RETRACEMENT, ALTERNATING }
    enum class StructureState { HIGHER_SWINGS, LOWER_SWINGS, MIXED, INSUFFICIENT }
    enum class EventType { BOS, CHOCH, FAILED_BREAKOUT }
    enum class BehaviorState { IMPROVING, WEAKENING, BALANCED, INSUFFICIENT }
    enum class ZoneType { SUPPORT, RESISTANCE }

    data class SwingPoint(
        val x: Int,
        val y: Double,
        val type: PricePathVisionEngine.PivotType,
        val importance: Double,
        val label: String
    )

    data class PriceZone(
        val type: ZoneType,
        val topY: Double,
        val bottomY: Double,
        val centerY: Double,
        val touches: Int,
        val firstTouchX: Int,
        val lastTouchX: Int,
        val endX: Int,
        val strength: Double
    )

    data class MovementLeg(
        val start: SwingPoint,
        val end: SwingPoint,
        val direction: Direction,
        val role: LegRole,
        val amplitudePx: Double,
        val horizontalDistancePx: Int,
        val relativeStrength: Double,
        val speedPxPerBar: Double,
        val retracementRatio: Double?
    )

    data class StructureEvent(
        val type: EventType,
        val direction: Direction,
        val x: Int,
        val y: Double,
        val brokenSwingX: Int,
        val brokenLevelY: Double
    )

    data class WaveAssessment(
        val direction: Direction,
        val amplitudePx: Double,
        val durationPx: Int,
        val speedPxPerBar: Double,
        val relativeStrength: Double,
        val retracementRatio: Double?,
        val isWeakerThanPrevious: Boolean
    )

    data class BehaviorSummary(
        val state: BehaviorState,
        val latestImpulseStrength: Double?,
        val previousImpulseStrength: Double?,
        val latestRetracementRatio: Double?,
        val momentumWeakening: Boolean,
        val explanation: String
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
        val zones: List<PriceZone>,
        val structure: StructureState,
        val events: List<StructureEvent>,
        val waveAssessments: List<WaveAssessment>,
        val behavior: BehaviorSummary,
        val accepted: Boolean,
        val reason: String
    )

    fun analyze(image: PixelImage): Result {
        val candleDetection = CandleVisionEngine.analyze(image)

        // If the image contains a candlestick field, never reinterpret a failed or
        // incomplete candle extraction as a line chart. That fallback could turn
        // partially detected candles into plausible-looking but unsupported zones.
        if (candleDetection.candles.isNotEmpty()) {
            val readabilityFailure = candleReadabilityFailure(candleDetection)
            if (readabilityFailure != null) {
                return emptyResult(emptyList(), readabilityFailure)
            }
            val candlePath = candlesToPath(candleDetection)
                ?: return emptyResult(
                    emptyList(),
                    "کندل‌ها به‌طور کامل و با اطمینان کافی قابل تفکیک نیستند. لطفاً کمی روی نمودار زوم کنید و دوباره تصویر بگیرید."
                )
            return analyze(candlePath)
        }

        // Preserve the existing line-chart route only when a candlestick field
        // has not been detected.
        return analyze(PricePathVisionEngine.analyze(image))
    }

    /**
     * Structure zones require a predominantly readable, continuous candlestick field.
     * Isolated local ambiguity is tolerated; clustered ambiguity or large sequence gaps
     * can hide a swing and materially change support/resistance locations.
     */
    private fun candleReadabilityFailure(
        detection: CandleVisionEngine.Result
    ): String? {
        val candles = detection.candles
        val zoomMessage =
            "کندل‌های نمودار به‌دلیل فشردگی زیاد یا وضوح ناکافی، در تمام محدوده به‌طور مطمئن قابل تشخیص نیستند. لطفاً کمی روی نمودار زوم کنید تا کندل‌ها واضح‌تر شوند و دوباره تصویر بگیرید."

        if (!detection.accepted || candles.size < 8) return zoomMessage

        // A small number of locally ambiguous candles should not invalidate an
        // otherwise readable chart. Their absence from the price path is tolerated
        // only while the sequence remains sufficiently continuous.
        val ambiguous = candles.filter {
            it.geometryAmbiguous || it.bodyTopY == null || it.bodyBottomY == null
        }
        val maximumAmbiguous = max(1, (candles.size * 0.08).toInt())
        if (ambiguous.size > maximumAmbiguous) return zoomMessage

        // Consecutive ambiguous candles hide too much local price movement even if
        // the overall percentage is small.
        var consecutiveAmbiguous = 0
        var maximumConsecutiveAmbiguous = 0
        for (candle in candles) {
            val isAmbiguous = candle.geometryAmbiguous ||
                candle.bodyTopY == null || candle.bodyBottomY == null
            consecutiveAmbiguous = if (isAmbiguous) consecutiveAmbiguous + 1 else 0
            maximumConsecutiveAmbiguous = max(maximumConsecutiveAmbiguous, consecutiveAmbiguous)
        }
        if (maximumConsecutiveAmbiguous > 1) return zoomMessage

        val readable = candles.filterNot { it in ambiguous }
        // Eight clearly readable candles may enter structural evaluation.
        // The later swing-count checks still prevent unsupported structure/zones.
        if (readable.size < 8 || readable.map { it.confidence }.average() < 0.52) {
            return zoomMessage
        }

        val gaps = candles.zipWithNext { first, second ->
            if (second.left <= first.right) -1 else second.centerX - first.centerX
        }
        if (gaps.size != candles.size - 1 || gaps.any { it <= 0 }) return zoomMessage

        val sortedGaps = gaps.sorted()
        val medianGap = sortedGaps[sortedGaps.size / 2].toDouble()
        if (medianGap <= 0.0) return zoomMessage

        val meanGap = gaps.average()
        val gapVariance = gaps.map { (it - meanGap) * (it - meanGap) }.average()
        val gapCoefficientOfVariation = kotlin.math.sqrt(gapVariance) / meanGap

        // Allow an isolated missed/ambiguous candle (roughly a 2x gap), but reject
        // larger discontinuities that could conceal a swing or shift a zone.
        if (gapCoefficientOfVariation > 0.85 ||
            gaps.any { it > medianGap * 2.25 }
        ) return zoomMessage

        return null
    }

    /**
     * Candlestick charts use wick extremes for pivots and candle closes for the
     * visible path. Non-candlestick images continue through the geometric path route.
     */
    private fun candlesToPath(detection: CandleVisionEngine.Result): PricePathVisionEngine.Result? {
        if (!detection.accepted || detection.candles.size < 8) return null
        val candles = detection.candles.filter {
            !it.geometryAmbiguous && it.bodyTopY != null && it.bodyBottomY != null
        }
        if (candles.size < 8 || candles.map { it.confidence }.average() < 0.52) return null

        val plotHeight = (detection.plotBottom - detection.plotTop).coerceAtLeast(1)
        val plotWidth = (detection.plotRight - detection.plotLeft).coerceAtLeast(1)
        val radius = (candles.size / 40).coerceIn(2, 5)
        val minimumProminence = max(4.0, plotHeight * 0.025)
        val candidates = ArrayList<PricePathVisionEngine.Pivot>()

        for (index in radius until candles.size - radius) {
            val current = candles[index]
            val left = candles.subList(index - radius, index)
            val right = candles.subList(index + 1, index + radius + 1)
            val neighbors = left + right

            val highProminence = min(
                left.maxOf { it.highY } - current.highY,
                right.maxOf { it.highY } - current.highY
            ).toDouble()
            val lowProminence = min(
                current.lowY - left.minOf { it.lowY },
                current.lowY - right.minOf { it.lowY }
            ).toDouble()

            val isHigh = neighbors.all { current.highY <= it.highY } &&
                highProminence >= minimumProminence
            val isLow = neighbors.all { current.lowY >= it.lowY } &&
                lowProminence >= minimumProminence

            // A single unusually large candle is not treated as both a swing high and low.
            if (isHigh xor isLow) {
                candidates += if (isHigh) {
                    PricePathVisionEngine.Pivot(
                        current.centerX, current.highY.toDouble(),
                        PricePathVisionEngine.PivotType.HIGH, highProminence
                    )
                } else {
                    PricePathVisionEngine.Pivot(
                        current.centerX, current.lowY.toDouble(),
                        PricePathVisionEngine.PivotType.LOW, lowProminence
                    )
                }
            }
        }

        val candleGaps = candles.zipWithNext { a, b -> b.centerX - a.centerX }.filter { it > 0 }
        val medianGap = candleGaps.sorted().let { if (it.isEmpty()) 1 else it[it.size / 2] }
        val minimumPivotDistance = max(3, medianGap * radius)
        val selected = ArrayList<PricePathVisionEngine.Pivot>()
        for (candidate in candidates.sortedByDescending { it.prominencePx }) {
            if (selected.none {
                    it.type == candidate.type &&
                        kotlin.math.abs(it.x - candidate.x) < minimumPivotDistance
                }
            ) selected += candidate
        }
        val pivots = selected.sortedBy { it.x }
        val points = candles.mapNotNull { candle ->
            val closeY = candle.closeY?.toDouble()
                ?: if (candle.isDoji) {
                    (candle.bodyTopY!!.toDouble() + candle.bodyBottomY!!.toDouble()) / 2.0
                } else null
            closeY?.let {
                val pointConfidence = if (candle.direction == CandleDirection.NEUTRAL) {
                    candle.confidence * if (candle.isDoji) 0.60 else 0.40
                } else candle.confidence
                PricePathVisionEngine.Point(candle.centerX, it, pointConfidence)
            }
        }
        if (points.size < 8) return null
        val coverage = points.size.toDouble() / plotWidth
        return PricePathVisionEngine.Result(
            points = points,
            pivots = pivots,
            plotLeft = detection.plotLeft,
            plotRight = detection.plotRight,
            plotTop = detection.plotTop,
            plotBottom = detection.plotBottom,
            coverage = coverage.coerceIn(0.0, 1.0),
            // Path readability and structural pivot sufficiency are separate concerns.
            // Eight reliable candle closes are enough to preserve the visible path; the
            // downstream structure stage decides whether there are enough pivots to label swings.
            accepted = points.size >= 8
        ).takeIf { it.accepted }
    }

    fun analyze(path: PricePathVisionEngine.Result): Result {
        if (!path.accepted || path.points.size < 8 || path.pivots.size < 2 ||
            path.plotRight <= path.plotLeft || path.plotBottom <= path.plotTop
        ) return emptyResult(path.points, "مسیر قیمت با اطمینان کافی استخراج نشده است.")

        val plotHeight = (path.plotBottom - path.plotTop).toDouble()
        val plotWidth = path.plotRight - path.plotLeft
        val minAmplitude = max(5.0, plotHeight * 0.025)
        val minHorizontal = max(4, plotWidth / 110)
        val alternating = enforceAlternation(path.pivots.sortedBy { it.x })
        val major = filterMajor(alternating, minAmplitude, minHorizontal)
        if (major.size < 3) {
            return emptyResult(path.points, "برای تفکیک موج‌های اصلی، نقاط چرخش کافی و قابل اتکا وجود ندارد.")
        }

        val swings = labelSwings(major)
        val structure = evaluateStructure(swings)
        val legs = buildLegs(swings, structure)
        val events = detectStructureEvents(path.points, swings, structure)
        val assessments = assessWaves(legs)
        val behavior = summarizeBehavior(legs, assessments)
        val medianAmplitude = median(legs.map { it.amplitudePx }).coerceAtLeast(1.0)
        val lines = legs.map { leg ->
            DrawLine(
                leg.start.x, leg.start.y, leg.end.x, leg.end.y, leg.direction,
                leg.amplitudePx >= medianAmplitude * 1.35
            )
        }
        val markers = swings.map { swing ->
            DrawMarker(
                swing.x, swing.y, swing.type, swing.label,
                swing.importance >= minAmplitude * 1.5
            )
        }
        val zones = buildZones(swings, path.plotTop, path.plotBottom, path.plotRight)
        return Result(
            path = path.points,
            swings = swings,
            legs = legs,
            lines = lines,
            markers = markers,
            zones = zones,
            structure = structure,
            events = events,
            waveAssessments = assessments,
            behavior = behavior,
            accepted = legs.size >= 2,
            reason = if (legs.size >= 2)
                "مسیر و موج‌ها استخراج شدند؛ ارزیابی رفتار فقط بر پایه هندسه قابل مشاهده تصویر است."
            else "مسیر استخراج شد، اما برای تحلیل رفتار موج‌ها شواهد کافی نیست."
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
                val moreExtreme = if (pivot.type == PricePathVisionEngine.PivotType.HIGH)
                    pivot.y < previous.y else pivot.y > previous.y
                if (moreExtreme) result[result.lastIndex] = pivot
            }
        }
        return result
    }

    /** Filters small swings while preserving alternating turning points. */
    private fun filterMajor(
        pivots: List<PricePathVisionEngine.Pivot>,
        minAmplitude: Double,
        minHorizontal: Int
    ): List<PricePathVisionEngine.Pivot> {
        if (pivots.size < 3) return emptyList()
        val result = ArrayList<PricePathVisionEngine.Pivot>()
        result += pivots.first()
        for (candidate in pivots.drop(1)) {
            val previous = result.last()
            val amplitude = abs(candidate.y - previous.y)
            val distance = candidate.x - previous.x
            if (amplitude >= minAmplitude && distance >= minHorizontal) {
                result += candidate
            } else if (candidate.type == previous.type) {
                val moreExtreme = if (candidate.type == PricePathVisionEngine.PivotType.HIGH)
                    candidate.y < previous.y else candidate.y > previous.y
                if (moreExtreme) result[result.lastIndex] = candidate
            }
        }
        return enforceAlternation(result)
    }

    private fun labelSwings(pivots: List<PricePathVisionEngine.Pivot>): List<SwingPoint> {
        var previousHigh: Double? = null
        var previousLow: Double? = null
        return pivots.map { pivot ->
            val previous = if (pivot.type == PricePathVisionEngine.PivotType.HIGH)
                previousHigh else previousLow
            val label = when {
                previous == null -> if (pivot.type == PricePathVisionEngine.PivotType.HIGH) "H" else "L"
                pivot.type == PricePathVisionEngine.PivotType.HIGH && pivot.y < previous -> "HH"
                pivot.type == PricePathVisionEngine.PivotType.HIGH && pivot.y > previous -> "LH"
                pivot.type == PricePathVisionEngine.PivotType.LOW && pivot.y < previous -> "HL"
                pivot.type == PricePathVisionEngine.PivotType.LOW && pivot.y > previous -> "LL"
                else -> if (pivot.type == PricePathVisionEngine.PivotType.HIGH) "EH" else "EL"
            }
            if (pivot.type == PricePathVisionEngine.PivotType.HIGH) previousHigh = pivot.y
            else previousLow = pivot.y
            SwingPoint(pivot.x, pivot.y, pivot.type, pivot.prominencePx, label)
        }
    }

    /**
     * Classifies each alternating leg against the prevailing swing structure.
     * Pivot type alone cannot distinguish an impulse from a pullback: every
     * LOW-to-HIGH leg is geometrically UP, including counter-trend rallies.
     */
    private fun buildLegs(
        swings: List<SwingPoint>,
        structure: StructureState
    ): List<MovementLeg> {
        if (swings.size < 2) return emptyList()
        val amplitudes = (1 until swings.size).map { abs(swings[it].y - swings[it - 1].y) }
        val baseline = median(amplitudes).coerceAtLeast(1.0)

        // Resolve mixed structures using the net displacement of the visible swing path.
        // Image y grows downward, so a lower final y means price moved upward.
        val prevailingDirection = when (structure) {
            StructureState.HIGHER_SWINGS -> Direction.UP
            StructureState.LOWER_SWINGS -> Direction.DOWN
            StructureState.MIXED, StructureState.INSUFFICIENT ->
                if (swings.last().y < swings.first().y) Direction.UP else Direction.DOWN
        }

        val result = ArrayList<MovementLeg>()
        var previousAdvanceAmplitude: Double? = null
        for (index in 1 until swings.size) {
            val start = swings[index - 1]
            val end = swings[index]
            val distance = (end.x - start.x).coerceAtLeast(1)
            val direction = if (end.y < start.y) Direction.UP else Direction.DOWN
            val role = if (direction == prevailingDirection) LegRole.ADVANCE
                else LegRole.RETRACEMENT
            val amplitude = abs(end.y - start.y)
            val priorImpulse = previousAdvanceAmplitude
            val retracement = if (role == LegRole.RETRACEMENT && priorImpulse != null) {
                amplitude / priorImpulse.coerceAtLeast(1.0)
            } else null

            result += MovementLeg(
                start, end, direction, role, amplitude, distance,
                (amplitude / baseline).coerceIn(0.0, 8.0),
                amplitude / distance,
                retracement
            )
            if (role == LegRole.ADVANCE) previousAdvanceAmplitude = amplitude
        }
        return result
    }

    private fun evaluateStructure(swings: List<SwingPoint>): StructureState {
        val highs = swings.filter { it.type == PricePathVisionEngine.PivotType.HIGH }
        val lows = swings.filter { it.type == PricePathVisionEngine.PivotType.LOW }
        if (highs.size < 2 || lows.size < 2) return StructureState.INSUFFICIENT
        val higherHigh = highs.last().y < highs[highs.lastIndex - 1].y
        val higherLow = lows.last().y < lows[lows.lastIndex - 1].y
        val lowerHigh = highs.last().y > highs[highs.lastIndex - 1].y
        val lowerLow = lows.last().y > lows[lows.lastIndex - 1].y
        return when {
            higherHigh && higherLow -> StructureState.HIGHER_SWINGS
            lowerHigh && lowerLow -> StructureState.LOWER_SWINGS
            else -> StructureState.MIXED
        }
    }

    /**
     * Detects a visible path crossing a previously confirmed swing level after that swing.
     * Since a pixel path has no candle bodies, this is a geometric break, not a candle-close BOS.
     */
    private fun detectStructureEvents(
        points: List<PricePathVisionEngine.Point>,
        swings: List<SwingPoint>,
        structure: StructureState
    ): List<StructureEvent> {
        if (swings.size < 4) return emptyList()

        val highs = swings.filter { it.type == PricePathVisionEngine.PivotType.HIGH }
        val lows = swings.filter { it.type == PricePathVisionEngine.PivotType.LOW }
        if (highs.size < 2 || lows.size < 2) return emptyList()

        fun firstCrossing(level: SwingPoint, direction: Direction): PricePathVisionEngine.Point? =
            points.asSequence()
                .filter { it.x > level.x && it.confidence >= 0.55 }
                .firstOrNull { point ->
                    if (direction == Direction.UP) point.y < level.y else point.y > level.y
                }

        fun failedBreak(level: SwingPoint, direction: Direction): PricePathVisionEngine.Point? {
            val penetration = max(2.0, level.importance * 0.08)
            var crossedAtX: Int? = null
            for (point in points) {
                if (point.x <= level.x || point.confidence < 0.55) continue
                val beyond = if (direction == Direction.UP) {
                    point.y < level.y - penetration
                } else {
                    point.y > level.y + penetration
                }
                val returned = if (direction == Direction.UP) {
                    point.y > level.y + penetration
                } else {
                    point.y < level.y - penetration
                }
                if (crossedAtX == null && beyond) {
                    crossedAtX = point.x
                } else if (crossedAtX != null && returned && point.x - crossedAtX >= 2) {
                    return point
                }
            }
            return null
        }

        fun eventAtLevel(
            level: SwingPoint,
            direction: Direction,
            continuation: Boolean
        ): StructureEvent? {
            val failed = failedBreak(level, direction)
            if (failed != null) {
                return StructureEvent(
                    EventType.FAILED_BREAKOUT, direction, failed.x, failed.y, level.x, level.y
                )
            }
            val crossing = firstCrossing(level, direction) ?: return null
            return StructureEvent(
                if (continuation) EventType.BOS else EventType.CHOCH,
                direction, crossing.x, crossing.y, level.x, level.y
            )
        }

        val candidates = ArrayList<StructureEvent>()
        when (structure) {
            StructureState.HIGHER_SWINGS -> {
                eventAtLevel(highs[highs.lastIndex - 1], Direction.UP, true)?.let(candidates::add)
                eventAtLevel(lows.last(), Direction.DOWN, false)?.let(candidates::add)
            }
            StructureState.LOWER_SWINGS -> {
                eventAtLevel(lows[lows.lastIndex - 1], Direction.DOWN, true)?.let(candidates::add)
                eventAtLevel(highs.last(), Direction.UP, false)?.let(candidates::add)
            }
            StructureState.MIXED, StructureState.INSUFFICIENT -> Unit
        }

        // Report only the latest visible structural event to keep the overlay readable.
        return candidates.maxByOrNull { it.x }?.let(::listOf) ?: emptyList()
    }

    private fun buildZones(
        swings: List<SwingPoint>,
        plotTop: Int,
        plotBottom: Int,
        plotRight: Int
    ): List<PriceZone> {
        if (swings.size < 4 || plotBottom <= plotTop) return emptyList()
        val tolerance = max(4.0, (plotBottom - plotTop) * 0.025)
        val margin = max(2.0, tolerance * 0.20)
        val zones = ArrayList<PriceZone>()

        for (type in listOf(ZoneType.RESISTANCE, ZoneType.SUPPORT)) {
            val pivotType = if (type == ZoneType.RESISTANCE)
                PricePathVisionEngine.PivotType.HIGH else PricePathVisionEngine.PivotType.LOW
            val candidates = swings.filter { it.type == pivotType }.sortedBy { it.y }
            val clusters = ArrayList<MutableList<SwingPoint>>()

            for (swing in candidates) {
                val cluster = clusters.lastOrNull()
                if (cluster != null && abs(swing.y - cluster.map { it.y }.average()) <= tolerance) {
                    cluster += swing
                } else {
                    clusters += mutableListOf(swing)
                }
            }

            for (cluster in clusters) {
                if (cluster.size < 2) continue
                val rawTop = cluster.minOf { it.y }
                val rawBottom = cluster.maxOf { it.y }
                val top = (rawTop - margin).coerceAtLeast(plotTop.toDouble())
                val bottom = (rawBottom + margin).coerceAtMost(plotBottom.toDouble())
                zones += PriceZone(
                    type = type,
                    topY = top,
                    bottomY = bottom,
                    centerY = (rawTop + rawBottom) / 2.0,
                    touches = cluster.size,
                    firstTouchX = cluster.minOf { it.x },
                    lastTouchX = cluster.maxOf { it.x },
                    endX = plotRight,
                    strength = (cluster.size / 4.0).coerceIn(0.0, 1.0)
                )
            }
        }
        return zones.sortedBy { it.centerY }
    }

    private fun assessWaves(legs: List<MovementLeg>): List<WaveAssessment> {
        val impulses = ArrayList<MovementLeg>()
        return legs.map { leg ->
            val previous = impulses.lastOrNull { it.direction == leg.direction }
            val weaker = leg.role == LegRole.ADVANCE && previous != null &&
                (leg.amplitudePx < previous.amplitudePx * 0.88 ||
                    leg.speedPxPerBar < previous.speedPxPerBar * 0.82)
            if (leg.role == LegRole.ADVANCE) impulses += leg
            WaveAssessment(
                leg.direction, leg.amplitudePx, leg.horizontalDistancePx,
                leg.speedPxPerBar, leg.relativeStrength, leg.retracementRatio, weaker
            )
        }
    }

    private fun summarizeBehavior(
        legs: List<MovementLeg>,
        assessments: List<WaveAssessment>
    ): BehaviorSummary {
        val impulses = legs.filter { it.role == LegRole.ADVANCE }
        if (impulses.size < 2) return BehaviorSummary(
            BehaviorState.INSUFFICIENT, null, null, null, false,
            "برای مقایسه قدرت موج‌های پیشرو، حداقل دو موج لازم است."
        )
        val latest = impulses.last()
        val previous = impulses.dropLast(1).lastOrNull { it.direction == latest.direction }
        val latestRetracement = legs.lastOrNull {
            it.role == LegRole.RETRACEMENT && it.start.x >= latest.end.x
        }?.retracementRatio
        if (previous == null) return BehaviorSummary(
            BehaviorState.INSUFFICIENT, latest.relativeStrength, null, latestRetracement, false,
            "موج پیشروی قبلی در همین جهت برای مقایسه وجود ندارد."
        )
        val weaker = latest.amplitudePx < previous.amplitudePx * 0.88 ||
            latest.speedPxPerBar < previous.speedPxPerBar * 0.82
        val state = when {
            weaker -> BehaviorState.WEAKENING
            latest.amplitudePx > previous.amplitudePx * 1.12 &&
                latest.speedPxPerBar > previous.speedPxPerBar * 1.08 -> BehaviorState.IMPROVING
            else -> BehaviorState.BALANCED
        }
        val explanation = when (state) {
            BehaviorState.WEAKENING -> "موج پیشروی اخیر نسبت به موج هم‌جهت قبلی از نظر دامنه یا سرعت ضعیف‌تر است."
            BehaviorState.IMPROVING -> "موج پیشروی اخیر نسبت به موج هم‌جهت قبلی دامنه و سرعت بیشتری دارد."
            else -> "قدرت موج اخیر تغییر معناداری نسبت به موج هم‌جهت قبلی نشان نمی‌دهد."
        }
        return BehaviorSummary(
            state, latest.relativeStrength, previous.relativeStrength,
            latestRetracement, weaker, explanation
        )
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    private fun emptyResult(
        points: List<PricePathVisionEngine.Point>,
        reason: String
    ) = Result(
        path = points, swings = emptyList(), legs = emptyList(), lines = emptyList(),
        markers = emptyList(), zones = emptyList(), structure = StructureState.INSUFFICIENT,
        events = emptyList(), waveAssessments = emptyList(),
        behavior = BehaviorSummary(
            BehaviorState.INSUFFICIENT, null, null, null, false,
            "داده کافی برای تحلیل رفتار موج‌ها وجود ندارد."
        ),
        accepted = false, reason = reason
    )
}

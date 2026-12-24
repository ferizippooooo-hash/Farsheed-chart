package com.kingai.chart.engine

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Converts vertical chart coordinates into price values using numeric ticks
 * recovered from the chart's visible price axis.
 *
 * The calibration deliberately refuses to guess the scale type when the
 * visible ticks do not distinguish linear from logarithmic scaling.
 */
object PriceScaleCalibrationEngine {
    enum class ScaleType { LINEAR, LOGARITHMIC }
    enum class Status { ACCEPTED, INSUFFICIENT_TICKS, AMBIGUOUS_SCALE, INVALID_TICKS }

    data class AxisTick(val y: Double, val price: Double)

    data class Calibration(
        val status: Status,
        val scaleType: ScaleType?,
        val slope: Double?,
        val intercept: Double?,
        val minY: Double,
        val maxY: Double,
        val normalizedError: Double,
        val fitQuality: Double,
        val tickCount: Int
    ) {
        fun priceAt(y: Double): Double? {
            if (status != Status.ACCEPTED || y !in minY..maxY) return null
            val a = slope ?: return null
            val b = intercept ?: return null
            val value = when (scaleType) {
                ScaleType.LINEAR -> a * y + b
                ScaleType.LOGARITHMIC -> exp(a * y + b)
                null -> return null
            }
            return value.takeIf {
                it.isFinite() && (scaleType == ScaleType.LINEAR || it > 0.0)
            }
        }
    }

    private data class Fit(
        val scaleType: ScaleType,
        val slope: Double,
        val intercept: Double,
        val normalizedError: Double
    )

    fun calibrate(
        ticks: List<AxisTick>,
        requestedScale: ScaleType? = null
    ): Calibration {
        val sorted = ticks
            .filter { it.y.isFinite() && it.price.isFinite() }
            .distinctBy { it.y }
            .sortedBy { it.y }

        if (sorted.size < 2) return invalid(Status.INSUFFICIENT_TICKS, sorted.size)
        if (sorted.zipWithNext().any { (upper, lower) -> lower.price >= upper.price }) {
            return invalid(Status.INVALID_TICKS, sorted.size)
        }
        if (sorted.last().price >= sorted.first().price) {
            return invalid(Status.INVALID_TICKS, sorted.size)
        }
        val logarithmicPossible = sorted.all { it.price > 0.0 }
        if (requestedScale == ScaleType.LOGARITHMIC && !logarithmicPossible) {
            return invalid(Status.INVALID_TICKS, sorted.size)
        }
        if (requestedScale == null && logarithmicPossible && sorted.size < 3) {
            return invalid(Status.AMBIGUOUS_SCALE, sorted.size)
        }

        val linear = fit(sorted, ScaleType.LINEAR)
        val logarithmic = if (logarithmicPossible) fit(sorted, ScaleType.LOGARITHMIC) else null
        val chosen = when (requestedScale) {
            ScaleType.LINEAR -> linear
            ScaleType.LOGARITHMIC -> logarithmic ?: return invalid(Status.INVALID_TICKS, sorted.size)
            null -> if (!logarithmicPossible) {
                linear
            } else {
                val logFit = logarithmic ?: return invalid(Status.INVALID_TICKS, sorted.size)
                when {
                    linear.normalizedError + 0.015 < logFit.normalizedError -> linear
                    logFit.normalizedError + 0.015 < linear.normalizedError -> logFit
                    else -> return invalid(Status.AMBIGUOUS_SCALE, sorted.size)
                }
            }
        }

        if (!chosen.normalizedError.isFinite() || chosen.normalizedError > 0.08) {
            return invalid(Status.INVALID_TICKS, sorted.size)
        }

        return Calibration(
            status = Status.ACCEPTED,
            scaleType = chosen.scaleType,
            slope = chosen.slope,
            intercept = chosen.intercept,
            minY = sorted.first().y,
            maxY = sorted.last().y,
            normalizedError = chosen.normalizedError,
            fitQuality = (1.0 - chosen.normalizedError / 0.08).coerceIn(0.0, 1.0),
            tickCount = sorted.size
        )
    }

    private fun fit(ticks: List<AxisTick>, type: ScaleType): Fit {
        val values = ticks.map {
            if (type == ScaleType.LINEAR) it.price else ln(it.price)
        }
        val meanY = ticks.map { it.y }.average()
        val meanValue = values.average()
        val denominator = ticks.sumOf { (it.y - meanY) * (it.y - meanY) }
        if (denominator <= 0.0) {
            return Fit(type, Double.NaN, Double.NaN, Double.POSITIVE_INFINITY)
        }
        val slope = ticks.indices.sumOf {
            (ticks[it].y - meanY) * (values[it] - meanValue)
        } / denominator
        val intercept = meanValue - slope * meanY
        val rmse = sqrt(ticks.indices.sumOf { index ->
            val predicted = slope * ticks[index].y + intercept
            val error = values[index] - predicted
            error * error
        } / ticks.size)
        val valueRange = (values.maxOrNull() ?: meanValue) - (values.minOrNull() ?: meanValue)
        val normalized = if (valueRange > 0.0) rmse / valueRange else Double.POSITIVE_INFINITY
        return Fit(type, slope, intercept, normalized)
    }

    private fun invalid(status: Status, count: Int) = Calibration(
        status = status,
        scaleType = null,
        slope = null,
        intercept = null,
        minY = Double.NaN,
        maxY = Double.NaN,
        normalizedError = Double.POSITIVE_INFINITY,
        fitQuality = 0.0,
        tickCount = count
    )
}

/** Price-valued candles reconstructed from the visible candle geometry and axis calibration. */
object CandlePriceMapper {
    data class CalibratedCandle(
        val centerX: Int,
        val open: Double?,
        val high: Double,
        val low: Double,
        val close: Double?,
        val direction: CandleVisionEngine.CandleDirection,
        val confidence: Double,
        val isDoji: Boolean,
        val isWeakBody: Boolean,
        val geometryAmbiguous: Boolean,
        val usableForIndicators: Boolean
    )

    fun map(
        candles: List<CandleVisionEngine.Candle>,
        calibration: PriceScaleCalibrationEngine.Calibration
    ): List<CalibratedCandle> {
        if (calibration.status != PriceScaleCalibrationEngine.Status.ACCEPTED) return emptyList()
        return candles.mapNotNull { candle ->
            val high = calibration.priceAt(candle.highY.toDouble()) ?: return@mapNotNull null
            val low = calibration.priceAt(candle.lowY.toDouble()) ?: return@mapNotNull null
            if (high <= low) return@mapNotNull null
            val dojiBodyCenterY = if (candle.isDoji && candle.bodyTopY != null && candle.bodyBottomY != null) {
                (candle.bodyTopY + candle.bodyBottomY) / 2.0
            } else null
            val open = candle.openY?.let { calibration.priceAt(it.toDouble()) }
                ?: dojiBodyCenterY?.let { calibration.priceAt(it) }
            val close = candle.closeY?.let { calibration.priceAt(it.toDouble()) }
                ?: dojiBodyCenterY?.let { calibration.priceAt(it) }
            val confidence = (candle.confidence * calibration.fitQuality).coerceIn(0.0, 1.0)
            val usable = close != null && !candle.geometryAmbiguous && confidence >= 0.50
            CalibratedCandle(
                centerX = candle.centerX,
                open = open,
                high = high,
                low = low,
                close = close,
                direction = candle.direction,
                confidence = confidence,
                isDoji = candle.isDoji,
                isWeakBody = candle.isWeakBody,
                geometryAmbiguous = candle.geometryAmbiguous,
                usableForIndicators = usable
            )
        }
    }
}

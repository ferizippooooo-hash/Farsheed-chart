package com.kingai.chart.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Common moving-average calculations over a sequential close-price series. */
object MovingAverageCalculator {
    enum class Type { SMA, EMA, WMA, DEMA, HMA }

    fun calculate(values: List<Double>, type: Type, length: Int): List<Double?> {
        require(length > 0) { "Moving-average length must be positive." }
        return when (type) {
            Type.SMA -> sma(values, length)
            Type.EMA -> ema(values, length)
            Type.WMA -> wma(values, length)
            Type.DEMA -> {
                val first = ema(values, length)
                val second = emaNullable(first, length)
                values.indices.map { index ->
                    val a = first[index]
                    val b = second[index]
                    if (a == null || b == null) null else 2.0 * a - b
                }
            }
            Type.HMA -> {
                val halfLength = max(1, length / 2)
                val rootLength = max(1, sqrt(length.toDouble()).roundToInt())
                val half = wmaNullable(values.map { it as Double? }, halfLength)
                val full = wmaNullable(values.map { it as Double? }, length)
                val difference = values.indices.map { index ->
                    val h = half[index]
                    val f = full[index]
                    if (h == null || f == null) null else 2.0 * h - f
                }
                wmaNullable(difference, rootLength)
            }
        }
    }

    private fun sma(values: List<Double>, length: Int): List<Double?> {
        val result = MutableList<Double?>(values.size) { null }
        if (values.size < length) return result
        var sum = values.take(length).sum()
        result[length - 1] = sum / length
        for (index in length until values.size) {
            sum += values[index] - values[index - length]
            result[index] = sum / length
        }
        return result
    }

    private fun ema(values: List<Double>, length: Int): List<Double?> {
        val result = MutableList<Double?>(values.size) { null }
        if (values.size < length) return result
        val alpha = 2.0 / (length + 1.0)
        var current = values.take(length).average()
        result[length - 1] = current
        for (index in length until values.size) {
            current = alpha * values[index] + (1.0 - alpha) * current
            result[index] = current
        }
        return result
    }

    private fun emaNullable(values: List<Double?>, length: Int): List<Double?> {
        val result = MutableList<Double?>(values.size) { null }
        val alpha = 2.0 / (length + 1.0)
        var validCount = 0
        var seedSum = 0.0
        var current: Double? = null
        values.forEachIndexed { index, value ->
            if (value != null) {
                if (current == null) {
                    validCount++
                    seedSum += value
                    if (validCount == length) {
                        current = seedSum / length
                        result[index] = current
                    }
                } else {
                    current = alpha * value + (1.0 - alpha) * current!!
                    result[index] = current
                }
            }
        }
        return result
    }

    private fun wma(values: List<Double>, length: Int): List<Double?> =
        wmaNullable(values.map { it as Double? }, length)

    private fun wmaNullable(values: List<Double?>, length: Int): List<Double?> {
        val result = MutableList<Double?>(values.size) { null }
        if (values.size < length) return result
        val weightSum = length * (length + 1) / 2.0
        for (index in length - 1 until values.size) {
            var weighted = 0.0
            var complete = true
            for (offset in 0 until length) {
                val value = values[index - length + 1 + offset]
                if (value == null) {
                    complete = false
                    break
                }
                weighted += value * (offset + 1)
            }
            if (complete) result[index] = weighted / weightSum
        }
        return result
    }
}

/**
 * Reproduces the saved FERI_POWER_Fixed DEMA-ATR trailing-band calculation.
 * No extra smoothing is applied after the trailingRaw line.
 */
object DemaAtrCalculator {
    enum class Status { READY, INSUFFICIENT_HISTORY, INVALID_INPUT }
    enum class Direction { UP, DOWN, FLAT }

    data class Point(
        val candleIndex: Int,
        val centerX: Int,
        val demaBasis: Double,
        val atr: Double,
        val upperBand: Double,
        val lowerBand: Double,
        val trailingLine: Double,
        val direction: Direction
    )

    data class Result(
        val status: Status,
        val points: List<Point>,
        val validCandleCount: Int,
        val minimumRequiredCandles: Int,
        val reason: String
    ) {
        val latest: Point? get() = points.lastOrNull()
    }

    fun calculate(
        candles: List<CandlePriceMapper.CalibratedCandle>,
        demaLength: Int = 7,
        atrLength: Int = 14,
        atrFactor: Double = 1.6,
        warmupMultiplier: Int = 3
    ): Result {
        if (demaLength < 1 || atrLength < 1 || atrFactor <= 0.0 ||
            !atrFactor.isFinite() || warmupMultiplier < 1
        ) {
            return Result(Status.INVALID_INPUT, emptyList(), 0, 0, "تنظیمات DEMA ATR معتبر نیستند.")
        }

        val ordered = candles.sortedBy { it.centerX }
        val validSuffix = ordered.asReversed()
            .takeWhile {
                it.usableForIndicators && it.close != null &&
                    it.high.isFinite() && it.low.isFinite() && it.close.isFinite() &&
                    it.high > it.low
            }
            .reversed()
        val baseWarmup = max(2 * demaLength - 1, atrLength)
        val minimumRequired = baseWarmup * warmupMultiplier
        if (validSuffix.size < minimumRequired) {
            return Result(
                Status.INSUFFICIENT_HISTORY,
                emptyList(),
                validSuffix.size,
                minimumRequired,
                "برای محاسبه قابل اتکای DEMA ATR تاریخچه کندلی کافی وجود ندارد."
            )
        }

        val closes = validSuffix.map { it.close!! }
        val highs = validSuffix.map { it.high }
        val lows = validSuffix.map { it.low }
        val ema1 = MovingAverageCalculator.calculate(closes, MovingAverageCalculator.Type.EMA, demaLength)
        val ema2 = emaNullable(ema1, demaLength)
        val atr = wilderAtr(highs, lows, closes, atrLength)

        val points = ArrayList<Point>()
        var trailing: Double? = null
        for (index in validSuffix.indices) {
            val firstEma = ema1[index] ?: continue
            val secondEma = ema2[index] ?: continue
            val atrValue = atr[index] ?: continue
            val basis = 2.0 * firstEma - secondEma
            val upper = basis + atrValue * atrFactor
            val lower = basis - atrValue * atrFactor
            val previousTrailing = trailing
            val nextTrailing = when {
                previousTrailing == null -> basis
                lower > previousTrailing -> lower
                upper < previousTrailing -> upper
                else -> previousTrailing
            }
            val direction = when {
                previousTrailing == null -> Direction.FLAT
                nextTrailing > previousTrailing -> Direction.UP
                nextTrailing < previousTrailing -> Direction.DOWN
                else -> Direction.FLAT
            }
            points += Point(
                candleIndex = index,
                centerX = validSuffix[index].centerX,
                demaBasis = basis,
                atr = atrValue,
                upperBand = upper,
                lowerBand = lower,
                trailingLine = nextTrailing,
                direction = direction
            )
            trailing = nextTrailing
        }

        if (points.isEmpty()) {
            return Result(
                Status.INSUFFICIENT_HISTORY, emptyList(), validSuffix.size, minimumRequired,
                "داده کافی برای مقداردهی اولیه DEMA و ATR وجود ندارد."
            )
        }
        return Result(
            Status.READY,
            points,
            validSuffix.size,
            minimumRequired,
            "محاسبه DEMA ATR بر اساس قیمت‌های بازسازی‌شده انجام شد."
        )
    }

    private fun emaNullable(values: List<Double?>, length: Int): List<Double?> {
        val result = MutableList<Double?>(values.size) { null }
        val alpha = 2.0 / (length + 1.0)
        var validCount = 0
        var seedSum = 0.0
        var current: Double? = null
        values.forEachIndexed { index, value ->
            if (value != null) {
                if (current == null) {
                    validCount++
                    seedSum += value
                    if (validCount == length) {
                        current = seedSum / length
                        result[index] = current
                    }
                } else {
                    current = alpha * value + (1.0 - alpha) * current!!
                    result[index] = current
                }
            }
        }
        return result
    }

    private fun wilderAtr(
        highs: List<Double>,
        lows: List<Double>,
        closes: List<Double>,
        length: Int
    ): List<Double?> {
        val trueRanges = highs.indices.map { index ->
            val range = highs[index] - lows[index]
            if (index == 0) range
            else max(
                range,
                max(
                    abs(highs[index] - closes[index - 1]),
                    abs(lows[index] - closes[index - 1])
                )
            )
        }
        val result = MutableList<Double?>(highs.size) { null }
        if (trueRanges.size < length) return result
        var current = trueRanges.take(length).average()
        result[length - 1] = current
        for (index in length until trueRanges.size) {
            current = (current * (length - 1) + trueRanges[index]) / length
            result[index] = current
        }
        return result
    }
}

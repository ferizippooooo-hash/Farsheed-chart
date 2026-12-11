package com.kingai.chart.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Standard indicator calculations over approximate OHLC values recovered from the screenshot. */
object TechnicalAnalysisEngine {
    private data class Pivot(val index: Int, val value: Double)
    private data class DmiResult(val adx: Double, val plusDi: Double, val minusDi: Double)

    fun analyze(candles: List<ExtractedCandle>, visiblePlotHeight: Double): TechnicalMetrics {
        val closes = candles.map { it.close }
        val ema9 = ema(closes, 9)
        val ema21 = ema(closes, 21)
        val rsi = rsi(closes, 14)
        val atr = atr(candles, 14)
        val dmi = dmi(candles, 14)
        val structure = marketStructure(candles, atr ?: 0.0)
        val latestClose = closes.last()
        val movingAverageLabel = when {
            ema9 == null || ema21 == null -> "داده کافی برای مقایسه EMA ۹ و EMA ۲۱ وجود ندارد"
            ema9 > ema21 && latestClose > ema9 -> "EMA ۹ بالاتر از EMA ۲۱ است و آخرین بسته‌شدن بالای EMA ۹ قرار دارد"
            ema9 < ema21 && latestClose < ema9 -> "EMA ۹ پایین‌تر از EMA ۲۱ است و آخرین بسته‌شدن زیر EMA ۹ قرار دارد"
            ema9 > ema21 -> "EMA ۹ بالاتر از EMA ۲۱ است، اما آخرین بسته‌شدن زیر EMA ۹ قرار دارد"
            else -> "EMA ۹ پایین‌تر از EMA ۲۱ است، اما آخرین بسته‌شدن بالای EMA ۹ قرار دارد"
        }

        var score = 0
        when (structure.first) {
            TrendBias.BULLISH -> score += 42
            TrendBias.BEARISH -> score -= 42
            TrendBias.NEUTRAL -> Unit
        }
        if (ema9 != null && ema21 != null) {
            if (ema9 > ema21) score += 24 else if (ema9 < ema21) score -= 24
            if (latestClose > ema9) score += 8 else if (latestClose < ema9) score -= 8
        }
        if (rsi != null) {
            if (rsi >= 55.0) score += 13 else if (rsi <= 45.0) score -= 13
        }
        if (dmi != null && dmi.adx >= 18.0) {
            if (dmi.plusDi > dmi.minusDi) score += 13 else if (dmi.minusDi > dmi.plusDi) score -= 13
        }

        val bias = when {
            score >= 30 -> TrendBias.BULLISH
            score <= -30 -> TrendBias.BEARISH
            else -> TrendBias.NEUTRAL
        }
        val rsiLabel = when {
            rsi == null -> "داده کافی برای RSI وجود ندارد"
            rsi >= 70.0 -> "مومنتوم بالا؛ این عدد به‌تنهایی دستور فروش نیست"
            rsi <= 30.0 -> "مومنتوم پایین؛ این عدد به‌تنهایی دستور خرید نیست"
            rsi >= 55.0 -> "مومنتوم مثبت در بخش قابل مشاهده"
            rsi <= 45.0 -> "مومنتوم منفی در بخش قابل مشاهده"
            else -> "مومنتوم میانی یا خنثی"
        }

        val relativeAtr = if (atr != null && visiblePlotHeight > 0.0) atr / visiblePlotHeight * 100.0 else null
        val volatilityLabel = when {
            relativeAtr == null -> "داده کافی برای سنجش نوسان وجود ندارد"
            relativeAtr < 1.4 -> "فشرده در مقیاس محدوده تصویر"
            relativeAtr < 3.2 -> "متوسط در مقیاس محدوده تصویر"
            else -> "گسترده در مقیاس محدوده تصویر"
        }

        val rangePosition = rangePosition(candles)
        val breakoutLabel = detectBreakout(candles, structure.first, atr ?: 0.0)
        val explanation = when (bias) {
            TrendBias.BULLISH -> "در کندل‌های استخراج‌شده، کفه شواهد به نفع حرکت صعودی است؛ این برداشت فقط مربوط به محدوده قابل مشاهده تصویر است."
            TrendBias.BEARISH -> "در کندل‌های استخراج‌شده، کفه شواهد به نفع حرکت نزولی است؛ این برداشت فقط مربوط به محدوده قابل مشاهده تصویر است."
            TrendBias.NEUTRAL -> "شواهد ساختار، میانگین‌ها و مومنتوم هم‌جهت نیستند؛ جهت غالب از این تصویر با اطمینان کافی جدا نمی‌شود."
        }

        return TechnicalMetrics(
            candles = candles,
            bias = bias,
            biasScore = score.coerceIn(-100, 100),
            structureLabel = structure.second,
            structureDetail = structure.third,
            movingAverageLabel = movingAverageLabel,
            rsi14 = rsi,
            adx14 = dmi?.adx,
            plusDi14 = dmi?.plusDi,
            minusDi14 = dmi?.minusDi,
            relativeAtrPercent = relativeAtr,
            momentumLabel = rsiLabel,
            volatilityLabel = volatilityLabel,
            rangePositionLabel = rangePosition,
            breakoutLabel = breakoutLabel,
            explanation = explanation,
            limitations = listOf(
                "قیمت عددی، نماد، صرافی و تایم‌فریم از روی تصویر با قطعیت خوانده نشده‌اند.",
                "مقیاس خطی یا لگاریتمی محور قیمت تشخیص داده نشده است؛ محاسبات تصویری ممکن است از مقادیر واقعی فاصله داشته باشند.",
                "RSI و DMI/ADX روی OHLC تقریبیِ استخراج‌شده از پیکسل‌ها محاسبه شده‌اند؛ با داده خام صرافی یکسان فرض نشوند.",
                "حجم، دفتر سفارش، فاندینگ، نقدشوندگی و داده‌های مشتقه در این تصویرسنجی محاسبه نشده‌اند.",
                "خطوط و اندیکاتورهای رسم‌شده روی نمودار هنوز به‌صورت مستقل شناسایی یا راستی‌آزمایی نمی‌شوند."
            )
        )
    }

    private fun ema(values: List<Double>, period: Int): Double? {
        if (values.size < period) return null
        val alpha = 2.0 / (period + 1.0)
        var current = values.first()
        for (i in 1 until values.size) current += alpha * (values[i] - current)
        return current
    }

    private fun rsi(values: List<Double>, period: Int): Double? {
        if (values.size <= period) return null
        var gain = 0.0
        var loss = 0.0
        for (i in 1..period) {
            val change = values[i] - values[i - 1]
            if (change >= 0.0) gain += change else loss -= change
        }
        var averageGain = gain / period
        var averageLoss = loss / period
        for (i in (period + 1) until values.size) {
            val change = values[i] - values[i - 1]
            val currentGain = max(change, 0.0)
            val currentLoss = max(-change, 0.0)
            averageGain = (averageGain * (period - 1) + currentGain) / period
            averageLoss = (averageLoss * (period - 1) + currentLoss) / period
        }
        if (averageLoss == 0.0) return if (averageGain == 0.0) 50.0 else 100.0
        val rs = averageGain / averageLoss
        return 100.0 - 100.0 / (1.0 + rs)
    }

    private fun atr(candles: List<ExtractedCandle>, period: Int): Double? {
        if (candles.size <= period) return null
        val trueRanges = ArrayList<Double>(candles.size - 1)
        for (i in 1 until candles.size) {
            val current = candles[i]
            val previousClose = candles[i - 1].close
            trueRanges += max(
                current.high - current.low,
                max(abs(current.high - previousClose), abs(current.low - previousClose))
            )
        }
        var result = trueRanges.take(period).average()
        for (i in period until trueRanges.size) result = (result * (period - 1) + trueRanges[i]) / period
        return result
    }

    private fun dmi(candles: List<ExtractedCandle>, period: Int): DmiResult? {
        if (candles.size < period * 2 + 1) return null
        val tr = ArrayList<Double>(candles.size - 1)
        val plusDm = ArrayList<Double>(candles.size - 1)
        val minusDm = ArrayList<Double>(candles.size - 1)

        for (i in 1 until candles.size) {
            val current = candles[i]
            val previous = candles[i - 1]
            val upMove = current.high - previous.high
            val downMove = previous.low - current.low
            plusDm += if (upMove > downMove && upMove > 0.0) upMove else 0.0
            minusDm += if (downMove > upMove && downMove > 0.0) downMove else 0.0
            tr += max(
                current.high - current.low,
                max(abs(current.high - previous.close), abs(current.low - previous.close))
            )
        }

        var smoothedTr = tr.take(period).sum()
        var smoothedPlus = plusDm.take(period).sum()
        var smoothedMinus = minusDm.take(period).sum()
        val dxValues = ArrayList<Double>()

        fun currentDx(): Pair<Double, Pair<Double, Double>> {
            if (smoothedTr <= 0.0) return 0.0 to (0.0 to 0.0)
            val plusDi = 100.0 * smoothedPlus / smoothedTr
            val minusDi = 100.0 * smoothedMinus / smoothedTr
            val denominator = plusDi + minusDi
            val dx = if (denominator <= 0.0) 0.0 else 100.0 * abs(plusDi - minusDi) / denominator
            return dx to (plusDi to minusDi)
        }

        dxValues += currentDx().first
        for (i in period until tr.size) {
            smoothedTr = smoothedTr - smoothedTr / period + tr[i]
            smoothedPlus = smoothedPlus - smoothedPlus / period + plusDm[i]
            smoothedMinus = smoothedMinus - smoothedMinus / period + minusDm[i]
            dxValues += currentDx().first
        }
        if (dxValues.size < period) return null
        var adx = dxValues.take(period).average()
        for (i in period until dxValues.size) adx = (adx * (period - 1) + dxValues[i]) / period
        val latest = currentDx().second
        return DmiResult(adx.coerceIn(0.0, 100.0), latest.first, latest.second)
    }

    private fun marketStructure(
        candles: List<ExtractedCandle>,
        atrValue: Double
    ): Triple<TrendBias, String, String> {
        val span = 2
        val highs = ArrayList<Pivot>()
        val lows = ArrayList<Pivot>()
        for (i in span until candles.size - span) {
            val high = candles[i].high
            val low = candles[i].low
            val neighbors = (i - span..i + span).filter { it != i }
            if (neighbors.all { high >= candles[it].high } && neighbors.any { high > candles[it].high }) {
                highs += Pivot(i, high)
            }
            if (neighbors.all { low <= candles[it].low } && neighbors.any { low < candles[it].low }) {
                lows += Pivot(i, low)
            }
        }

        if (highs.size < 2 || lows.size < 2) {
            return Triple(TrendBias.NEUTRAL, "ساختار کافی شناسایی نشد", "برای مقایسه سقف‌ها و کف‌های نوسانی، کندل‌های بیشتری لازم است.")
        }
        val previousHigh = highs[highs.lastIndex - 1]
        val latestHigh = highs.last()
        val previousLow = lows[lows.lastIndex - 1]
        val latestLow = lows.last()
        val tolerance = max(1.0, atrValue * 0.10)
        val higherHigh = latestHigh.value > previousHigh.value + tolerance
        val lowerHigh = latestHigh.value < previousHigh.value - tolerance
        val higherLow = latestLow.value > previousLow.value + tolerance
        val lowerLow = latestLow.value < previousLow.value - tolerance

        return when {
            higherHigh && higherLow -> Triple(TrendBias.BULLISH, "سقف بالاتر و کف بالاتر", "آخرین دو سقف و کف نوسانیِ استخراج‌شده هر دو رو به بالا هستند.")
            lowerHigh && lowerLow -> Triple(TrendBias.BEARISH, "سقف پایین‌تر و کف پایین‌تر", "آخرین دو سقف و کف نوسانیِ استخراج‌شده هر دو رو به پایین هستند.")
            else -> Triple(TrendBias.NEUTRAL, "ساختار ترکیبی یا رنج", "سقف‌ها و کف‌ها هم‌جهت نیستند یا اختلاف آن‌ها از آستانه تشخیص کمتر است.")
        }
    }

    private fun rangePosition(candles: List<ExtractedCandle>): String {
        val window = candles.takeLast(20)
        val ceiling = window.maxOf { it.high }
        val floor = window.minOf { it.low }
        val span = ceiling - floor
        if (span <= 0.0) return "جایگاه در دامنه قابل مشاهده مشخص نیست"
        val position = (window.last().close - floor) / span
        return when {
            position >= 0.78 -> "نزدیک بخش بالایی دامنه ۲۰ کندل اخیر؛ مقاومت احتمالی باید با واکنش قیمت سنجیده شود"
            position <= 0.22 -> "نزدیک بخش پایینی دامنه ۲۰ کندل اخیر؛ حمایت احتمالی باید با واکنش قیمت سنجیده شود"
            else -> "در میانه دامنه ۲۰ کندل اخیر"
        }
    }

    private fun detectBreakout(candles: List<ExtractedCandle>, structureBias: TrendBias, atrValue: Double): String {
        if (candles.size < 8) return "تعداد کندل برای ارزیابی شکست کافی نیست"
        val latest = candles.last()
        val previous = candles[candles.lastIndex - 1]
        val history = candles.dropLast(2).takeLast(12)
        val recentHigh = history.maxOfOrNull { it.high } ?: return "شکست قابل ارزیابی نیست"
        val recentLow = history.minOfOrNull { it.low } ?: return "شکست قابل ارزیابی نیست"
        val margin = max(1.0, atrValue * 0.08)
        return when {
            latest.high > recentHigh + margin && latest.close <= recentHigh ->
                "سایه از سقف کوتاه‌مدت عبور کرده اما بسته‌شدن زیر آن مانده؛ احتمال جمع‌آوری نقدینگی/شکست ناموفق، نیازمند کندل تأییدی"
            latest.low < recentLow - margin && latest.close >= recentLow ->
                "سایه از کف کوتاه‌مدت عبور کرده اما بسته‌شدن بالای آن مانده؛ احتمال جمع‌آوری نقدینگی/شکست ناموفق، نیازمند کندل تأییدی"
            previous.close > recentHigh + margin && latest.low <= recentHigh + margin && latest.close >= recentHigh ->
                "بازآزمایی صعودیِ سطح شکسته‌شده محتمل است؛ تثبیت و حفظ سطح باید بررسی شود"
            previous.close < recentLow - margin && latest.high >= recentLow - margin && latest.close <= recentLow ->
                "بازآزمایی نزولیِ سطح شکسته‌شده محتمل است؛ تثبیت زیر سطح باید بررسی شود"
            latest.close > recentHigh + margin ->
                if (structureBias == TrendBias.BEARISH) "عبور صعودی خلاف ساختار نزولی کوتاه‌مدت؛ احتمال شکست نامعتبر را جدی بگیر"
                else "عبور قیمتِ استخراج‌شده از سقف کوتاه‌مدت؛ برای تأیید به بسته‌شدن و پولبک نیاز است"
            latest.close < recentLow - margin ->
                if (structureBias == TrendBias.BULLISH) "عبور نزولی خلاف ساختار صعودی کوتاه‌مدت؛ احتمال شکست نامعتبر را جدی بگیر"
                else "عبور قیمتِ استخراج‌شده از کف کوتاه‌مدت؛ برای تأیید به بسته‌شدن و پولبک نیاز است"
            else -> "شکست واضحی نسبت به سقف/کف کوتاه‌مدتِ استخراج‌شده دیده نشد"
        }
    }
}

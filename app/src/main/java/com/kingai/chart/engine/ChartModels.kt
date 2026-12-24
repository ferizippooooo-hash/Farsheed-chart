package com.kingai.chart.engine

/** A compact, platform-independent RGB image used by the chart vision pipeline. */
data class PixelImage(
    val width: Int,
    val height: Int,
    val pixels: IntArray
) {
    init {
        require(width > 0 && height > 0) { "Image dimensions must be positive." }
        require(pixels.size == width * height) { "Pixel buffer size does not match image dimensions." }
    }

    fun pixel(x: Int, y: Int): Int = pixels[y * width + x]
}

enum class ChartGuardStatus {
    ACCEPTED,
    REJECTED_NOT_CHART,
    REJECTED_LOW_QUALITY,
    UNSUPPORTED_CANDLE_STYLE
}

enum class CandleDirection { BULLISH, BEARISH, NEUTRAL }
enum class TrendBias { BULLISH, BEARISH, NEUTRAL }

data class ExtractedCandle(
    val x: Int,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val direction: CandleDirection,
    val bodyHeightPx: Int,
    val fullRangePx: Int
)

data class ChartGuardResult(
    val status: ChartGuardStatus,
    /** Heuristic image-readability score, not a probability that the analysis is correct. */
    val qualityScore: Int,
    val reason: String,
    val detectedCandleCount: Int,
    val bullishCandles: Int,
    val bearishCandles: Int,
    val neutralCandles: Int,
    /** Heuristic candle-geometry score; not a probability of a correct analysis. */
    val candleDetectionScore: Int = 0
) {
    val accepted: Boolean get() = status == ChartGuardStatus.ACCEPTED
}

data class TechnicalMetrics(
    val candles: List<ExtractedCandle>,
    val bias: TrendBias,
    val biasScore: Int,
    val structureLabel: String,
    val structureDetail: String,
    val movingAverageLabel: String,
    val rsi14: Double?,
    val adx14: Double?,
    val plusDi14: Double?,
    val minusDi14: Double?,
    val relativeAtrPercent: Double?,
    val momentumLabel: String,
    val volatilityLabel: String,
    val rangePositionLabel: String,
    val breakoutLabel: String,
    val explanation: String,
    val limitations: List<String>
)

data class ChartAnalysisResult(
    val guard: ChartGuardResult,
    val metrics: TechnicalMetrics? = null
)

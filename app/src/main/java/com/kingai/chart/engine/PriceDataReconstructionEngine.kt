package com.kingai.chart.engine

import android.graphics.Bitmap

/**
 * Joins geometric candle extraction with right-axis OCR and price-scale calibration.
 * It returns explicit failure states rather than inventing price values when the
 * axis labels or candle geometry are insufficient.
 */
object PriceDataReconstructionEngine {
    enum class Status {
        ACCEPTED,
        CANDLE_GEOMETRY_UNRELIABLE,
        AXIS_LABELS_UNREADABLE,
        AXIS_SCALE_AMBIGUOUS,
        AXIS_SCALE_INCONSISTENT,
        PRICE_MAPPING_UNRELIABLE
    }

    data class Result(
        val status: Status,
        val candleCount: Int,
        val usableCandleCount: Int,
        val candles: List<CandlePriceMapper.CalibratedCandle>,
        val calibration: PriceScaleCalibrationEngine.Calibration?,
        val recognizedAxisLabels: List<String>,
        val reason: String
    ) {
        val accepted: Boolean get() = status == Status.ACCEPTED
    }

    suspend fun analyze(
        bitmap: Bitmap,
        requestedScale: PriceScaleCalibrationEngine.ScaleType? = null
    ): Result {
        if (bitmap.width < 160 || bitmap.height < 120) {
            return failure(Status.CANDLE_GEOMETRY_UNRELIABLE, "تصویر برای استخراج قیمت کندل‌ها کافی نیست.")
        }
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val geometry = CandleVisionEngine.analyze(PixelImage(bitmap.width, bitmap.height, pixels))
        if (!geometry.accepted) {
            return failure(
                Status.CANDLE_GEOMETRY_UNRELIABLE,
                "بدنه و سایه کندل‌ها با اطمینان کافی جدا نشدند."
            ).copy(candleCount = geometry.candles.size)
        }

        val axis = PriceAxisOcrEngine.readRightAxis(bitmap, geometry.plotTop, geometry.plotBottom, geometry.plotRight)
        if (axis.ticks.size < 2) {
            return failure(
                Status.AXIS_LABELS_UNREADABLE,
                "برچسب‌های قیمت در محور سمت راست به تعداد کافی خوانده نشدند."
            ).copy(candleCount = geometry.candles.size, recognizedAxisLabels = axis.recognizedLabels)
        }
        return reconstructFromTicks(
            candles = geometry.candles,
            ticks = axis.ticks,
            requestedScale = requestedScale,
            recognizedLabels = axis.recognizedLabels
        )
    }

    fun reconstructFromTicks(
        candles: List<CandleVisionEngine.Candle>,
        ticks: List<PriceScaleCalibrationEngine.AxisTick>,
        requestedScale: PriceScaleCalibrationEngine.ScaleType? = null,
        recognizedLabels: List<String> = emptyList()
    ): Result {
        if (candles.isEmpty()) {
            return failure(Status.CANDLE_GEOMETRY_UNRELIABLE, "هیچ کندل قابل استفاده‌ای شناسایی نشد.")
        }
        if (ticks.size < 2) {
            return failure(Status.AXIS_LABELS_UNREADABLE, "برای محاسبه قیمت، حداقل دو برچسب محور لازم است.")
                .copy(candleCount = candles.size, recognizedAxisLabels = recognizedLabels)
        }

        val calibration = PriceScaleCalibrationEngine.calibrate(ticks, requestedScale)
        when (calibration.status) {
            PriceScaleCalibrationEngine.Status.INSUFFICIENT_TICKS ->
                return failure(Status.AXIS_LABELS_UNREADABLE, "برچسب‌های قیمت کافی نیستند.")
                    .copy(candleCount = candles.size, recognizedAxisLabels = recognizedLabels)
            PriceScaleCalibrationEngine.Status.AMBIGUOUS_SCALE ->
                return failure(Status.AXIS_SCALE_AMBIGUOUS, "نوع مقیاس قیمت خطی یا لگاریتمی از تصویر قابل تشخیص قطعی نیست.")
                    .copy(candleCount = candles.size, recognizedAxisLabels = recognizedLabels)
            PriceScaleCalibrationEngine.Status.INVALID_TICKS ->
                return failure(Status.AXIS_SCALE_INCONSISTENT, "اعداد خوانده‌شده از محور قیمت با یک مقیاس سازگار نیستند.")
                    .copy(candleCount = candles.size, recognizedAxisLabels = recognizedLabels)
            PriceScaleCalibrationEngine.Status.ACCEPTED -> Unit
        }
        if (calibration.fitQuality < 0.50) {
            return failure(Status.PRICE_MAPPING_UNRELIABLE, "تطبیق مختصات تصویر با قیمت‌ها دقت کافی ندارد.")
                .copy(
                    candleCount = candles.size,
                    calibration = calibration,
                    recognizedAxisLabels = recognizedLabels
                )
        }

        val mapped = CandlePriceMapper.map(candles, calibration)
        val usable = mapped.count { it.usableForIndicators }
        if (mapped.isEmpty() || usable == 0) {
            return failure(Status.PRICE_MAPPING_UNRELIABLE, "قیمت قابل اتکایی از کندل‌های تصویر بازسازی نشد.")
                .copy(
                    candleCount = candles.size,
                    calibration = calibration,
                    recognizedAxisLabels = recognizedLabels
                )
        }

        return Result(
            status = Status.ACCEPTED,
            candleCount = candles.size,
            usableCandleCount = usable,
            candles = mapped,
            calibration = calibration,
            recognizedAxisLabels = recognizedLabels,
            reason = "قیمت کندل‌ها با محور قابل مشاهده تصویر تطبیق داده شد."
        )
    }

    private fun failure(status: Status, reason: String) = Result(
        status = status,
        candleCount = 0,
        usableCandleCount = 0,
        candles = emptyList(),
        calibration = null,
        recognizedAxisLabels = emptyList(),
        reason = reason
    )
}

package com.kingai.chart.engine

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Reads numeric price labels from the right-hand price axis.
 * OCR only supplies tick text and vertical positions; calibration is handled separately.
 */
object PriceAxisOcrEngine {
    enum class Status { READ, NO_NUMERIC_LABELS, INSUFFICIENT_TICKS }

    data class ReadResult(
        val status: Status,
        val ticks: List<PriceScaleCalibrationEngine.AxisTick>,
        val recognizedLabels: List<String>
    )

    suspend fun readRightAxis(
        bitmap: Bitmap,
        plotTop: Int? = null,
        plotBottom: Int? = null,
        plotRight: Int? = null
    ): ReadResult {
        if (bitmap.width < 160 || bitmap.height < 120) {
            return ReadResult(Status.INSUFFICIENT_TICKS, emptyList(), emptyList())
        }

        val horizontalPadding = (bitmap.width * 0.01f).toInt()
        val cropLeft = ((plotRight ?: (bitmap.width * 0.90f).toInt()) - horizontalPadding)
            .coerceIn(0, bitmap.width - 1)
        val verticalPadding = (bitmap.height * 0.02f).toInt()
        val cropTop = ((plotTop ?: (bitmap.height * 0.06f).toInt()) - verticalPadding)
            .coerceIn(0, bitmap.height - 1)
        val cropBottom = ((plotBottom ?: (bitmap.height * 0.94f).toInt()) + verticalPadding)
            .coerceIn(cropTop + 1, bitmap.height)
        val crop = Bitmap.createBitmap(
            bitmap,
            cropLeft,
            cropTop,
            bitmap.width - cropLeft,
            cropBottom - cropTop
        )
        val scale = 2
        val enlarged = Bitmap.createScaledBitmap(
            crop,
            crop.width * scale,
            crop.height * scale,
            true
        )
        if (enlarged !== crop) crop.recycle()

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val cleaned = AtomicBoolean(false)
        fun cleanup() {
            if (cleaned.compareAndSet(false, true)) {
                if (!enlarged.isRecycled) enlarged.recycle()
                recognizer.close()
            }
        }

        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cleanup() }
            recognizer.process(InputImage.fromBitmap(enlarged, 0))
                .addOnSuccessListener { visionText ->
                    val labels = ArrayList<String>()
                    val ticks = visionText.textBlocks
                        .flatMap { it.lines }
                        .mapNotNull { line ->
                            val box = line.boundingBox ?: return@mapNotNull null
                            val price = parsePrice(line.text) ?: return@mapNotNull null
                            labels += line.text
                            PriceScaleCalibrationEngine.AxisTick(
                                y = cropTop + box.exactCenterY().toDouble() / scale.toDouble(),
                                price = price
                            )
                        }
                        .sortedBy { it.y }
                        .distinctBy { it.y.toInt() }

                    cleanup()
                    if (continuation.isActive) {
                        val status = when {
                            ticks.isEmpty() -> Status.NO_NUMERIC_LABELS
                            ticks.size < 2 -> Status.INSUFFICIENT_TICKS
                            else -> Status.READ
                        }
                        continuation.resume(ReadResult(status, ticks, labels))
                    }
                }
                .addOnFailureListener {
                    cleanup()
                    if (continuation.isActive) {
                        continuation.resume(ReadResult(Status.NO_NUMERIC_LABELS, emptyList(), emptyList()))
                    }
                }
        }
    }

    /** Parses common chart-axis formats such as 95,234.5, 1.08450, 1.234,56 and 95.3K. */
    fun parsePrice(raw: String): Double? {
        val text = raw.trim().map { char ->
            when (char) {
                '۰' -> '0'; '۱' -> '1'; '۲' -> '2'; '۳' -> '3'; '۴' -> '4'
                '۵' -> '5'; '۶' -> '6'; '۷' -> '7'; '۸' -> '8'; '۹' -> '9'
                '٠' -> '0'; '١' -> '1'; '٢' -> '2'; '٣' -> '3'; '٤' -> '4'
                '٥' -> '5'; '٦' -> '6'; '٧' -> '7'; '٨' -> '8'; '٩' -> '9'
                '٫' -> '.'; '٬' -> ','; '−', '–' -> '-'
                else -> char
            }
        }.joinToString("").uppercase()
        if (text.isEmpty()) return null
        val suffix = text.lastOrNull()?.takeIf { it in "KMBT" }
        var numeric = text.filter { it.isDigit() || it == '.' || it == ',' || it == '-' || it == '+' }
        if (numeric.isEmpty()) return null

        val hasDot = '.' in numeric
        val hasComma = ',' in numeric
        numeric = when {
            hasDot && hasComma -> {
                val decimal = if (numeric.lastIndexOf('.') > numeric.lastIndexOf(',')) '.' else ','
                val grouping = if (decimal == '.') ',' else '.'
                numeric.replace(grouping.toString(), "").let {
                    if (decimal == ',') it.replace(',', '.') else it
                }
            }
            hasComma -> {
                val parts = numeric.split(',')
                when {
                    parts.size > 2 -> parts.joinToString("")
                    parts.last().length == 3 && parts.first().length in 1..3 -> numeric.replace(",", "")
                    else -> numeric.replace(',', '.')
                }
            }
            hasDot -> {
                val parts = numeric.split('.')
                if (parts.size > 2 && parts.drop(1).all { it.length == 3 }) {
                    parts.joinToString("")
                } else if (parts.size > 2) {
                    parts.dropLast(1).joinToString("") + "." + parts.last()
                } else numeric
            }
            else -> numeric
        }

        val value = numeric.toDoubleOrNull() ?: return null
        val multiplier = when (suffix) {
            'K' -> 1_000.0
            'M' -> 1_000_000.0
            'B' -> 1_000_000_000.0
            'T' -> 1_000_000_000_000.0
            else -> 1.0
        }
        return (value * multiplier).takeIf { it.isFinite() }
    }
}

package com.kingai.chart.engine

import kotlin.math.abs

/**
 * Small, versioned bank of labeled candle-shape examples.
 *
 * The examples describe normalized geometry rather than absolute pixels, so they can be
 * reused across screenshots with different resolutions. This is an example-based classifier,
 * not a claim that neural-network weights have been trained.
 */
internal object CandleShapeKnowledge {
    enum class Label { DOJI, VERY_SMALL_BODY, SMALL_BODY, MEDIUM_BODY, LARGE_BODY, UNRESOLVED }

    enum class WickProfile { NO_LONG_WICK, LONG_UPPER, LONG_LOWER, LONG_BOTH, UNRESOLVED }

    data class Features(
        val bodyToRange: Double,
        val upperWickToRange: Double,
        val lowerWickToRange: Double,
        val widthToRange: Double
    )

    data class LabeledExample(
        val id: String,
        val label: Label,
        val features: Features
    )

    // Curated geometry prototypes. Multiple wick configurations prevent the classifier
    // from learning that a doji must have balanced or equally long shadows.
    val examples: List<LabeledExample> = listOf(
        sample("doji-balanced", Label.DOJI, 0.02, 0.48, 0.50, 0.12),
        sample("doji-long-upper", Label.DOJI, 0.03, 0.78, 0.19, 0.10),
        sample("doji-long-lower", Label.DOJI, 0.04, 0.16, 0.80, 0.11),
        sample("doji-short-wicks", Label.DOJI, 0.06, 0.45, 0.49, 0.16),
        sample("doji-asymmetric", Label.DOJI, 0.05, 0.88, 0.07, 0.10),

        sample("very-small-centered", Label.VERY_SMALL_BODY, 0.11, 0.43, 0.46, 0.12),
        sample("very-small-upper", Label.VERY_SMALL_BODY, 0.14, 0.72, 0.14, 0.11),
        sample("very-small-lower", Label.VERY_SMALL_BODY, 0.15, 0.12, 0.73, 0.13),
        sample("very-small-short-wicks", Label.VERY_SMALL_BODY, 0.16, 0.40, 0.44, 0.15),

        sample("small-balanced", Label.SMALL_BODY, 0.25, 0.36, 0.39, 0.13),
        sample("small-upper-wick", Label.SMALL_BODY, 0.29, 0.58, 0.13, 0.12),
        sample("small-lower-wick", Label.SMALL_BODY, 0.31, 0.12, 0.57, 0.14),
        sample("small-long-upper", Label.SMALL_BODY, 0.28, 0.58, 0.14, 0.12),
        sample("small-long-lower", Label.SMALL_BODY, 0.28, 0.14, 0.58, 0.12),

        sample("medium-balanced", Label.MEDIUM_BODY, 0.43, 0.27, 0.30, 0.14),
        sample("medium-short-wicks", Label.MEDIUM_BODY, 0.52, 0.22, 0.26, 0.16),
        sample("medium-upper", Label.MEDIUM_BODY, 0.48, 0.40, 0.12, 0.13),
        sample("medium-long-upper", Label.MEDIUM_BODY, 0.42, 0.50, 0.08, 0.13),
        sample("medium-long-lower", Label.MEDIUM_BODY, 0.42, 0.08, 0.50, 0.13),
        sample("medium-long-both", Label.MEDIUM_BODY, 0.38, 0.31, 0.31, 0.13),

        sample("large-balanced", Label.LARGE_BODY, 0.68, 0.15, 0.17, 0.15),
        sample("large-short-wicks", Label.LARGE_BODY, 0.84, 0.08, 0.08, 0.17),
        sample("large-upper", Label.LARGE_BODY, 0.72, 0.22, 0.06, 0.13)
    )

    data class Classification(val label: Label, val agreement: Double, val nearestExampleIds: List<String>)

    /**
     * Wick morphology is classified independently from body size. This allows a small
     * or medium body to retain its body class while also carrying a long-upper/lower-wick
     * descriptor useful to later context analysis.
     */
    fun classifyWickProfile(
        bodyToRange: Double,
        upperWickToRange: Double,
        lowerWickToRange: Double
    ): WickProfile {
        val values = listOf(bodyToRange, upperWickToRange, lowerWickToRange)
        if (values.any { !it.isFinite() || it < 0.0 } ||
            bodyToRange > 1.0 ||
            upperWickToRange + bodyToRange + lowerWickToRange > 1.25
        ) return WickProfile.UNRESOLVED

        val longUpper = upperWickToRange >= 0.30 &&
            upperWickToRange >= bodyToRange * 0.80
        val longLower = lowerWickToRange >= 0.30 &&
            lowerWickToRange >= bodyToRange * 0.80
        return when {
            longUpper && longLower -> WickProfile.LONG_BOTH
            longUpper -> WickProfile.LONG_UPPER
            longLower -> WickProfile.LONG_LOWER
            else -> WickProfile.NO_LONG_WICK
        }
    }

    fun classify(features: Features): Classification {
        val values = listOf(
            features.bodyToRange,
            features.upperWickToRange,
            features.lowerWickToRange,
            features.widthToRange
        )
        if (values.any { !it.isFinite() || it < 0.0 } ||
            features.bodyToRange > 1.0 ||
            features.upperWickToRange + features.bodyToRange + features.lowerWickToRange > 1.25
        ) return Classification(Label.UNRESOLVED, 0.0, emptyList())

        // Body proportion is the primary discriminator; wick proportions and candle
        // width provide secondary evidence. K-nearest labeled examples make the bank
        // directly extensible without changing the classifier implementation.
        val nearest = examples.map { example ->
            val candidate = example.features
            val distance = abs(features.bodyToRange - candidate.bodyToRange) * 2.4 +
                abs(features.upperWickToRange - candidate.upperWickToRange) * 0.55 +
                abs(features.lowerWickToRange - candidate.lowerWickToRange) * 0.55 +
                abs(features.widthToRange - candidate.widthToRange) * 0.25
            example to distance
        }.sortedBy { it.second }.take(3)

        val votes = nearest.groupBy { it.first.label }
            .mapValues { (_, matches) -> matches.sumOf { 1.0 / (it.second + 0.04) } }
        val winner = votes.maxByOrNull { it.value }
            ?: return Classification(Label.UNRESOLVED, 0.0, emptyList())
        val total = votes.values.sum().coerceAtLeast(0.0001)
        return Classification(
            label = winner.key,
            agreement = (winner.value / total).coerceIn(0.0, 1.0),
            nearestExampleIds = nearest.map { it.first.id }
        )
    }

    private fun sample(
        id: String,
        label: Label,
        body: Double,
        upper: Double,
        lower: Double,
        width: Double
    ) = LabeledExample(id, label, Features(body, upper, lower, width))
}

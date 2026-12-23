package com.kingai.chart.engine

/**
 * Hardware-aware execution policy for the on-device chart pipeline.
 *
 * This class selects processing budgets only. It does not claim that a neural
 * model or a hardware accelerator is present on the device.
 */
enum class ComputeTier { LITE, BALANCED, HIGH }
enum class DeviceThermalState { NORMAL, WARM, HOT, CRITICAL }

data class HardwareSnapshot(
    val totalMemoryMb: Long,
    val availableProcessors: Int,
    val isLowRamDevice: Boolean,
    val isPowerSaveMode: Boolean = false,
    val thermalState: DeviceThermalState = DeviceThermalState.NORMAL
)

data class RuntimeBudget(
    val tier: ComputeTier,
    val maxImageDimension: Int,
    val visionPasses: Int,
    val maxConcurrentTasks: Int,
    val enableDetailedGeometry: Boolean,
    val enableAdvancedPatternPass: Boolean,
    val reason: String
)

object AdaptiveRuntimeEngine {
    fun select(snapshot: HardwareSnapshot): RuntimeBudget {
        val baseTier = when {
            snapshot.isLowRamDevice ||
                snapshot.totalMemoryMb < 3_000L ||
                snapshot.availableProcessors < 4 -> ComputeTier.LITE

            snapshot.totalMemoryMb < 6_000L ||
                snapshot.availableProcessors < 8 -> ComputeTier.BALANCED

            else -> ComputeTier.HIGH
        }

        val thermalSteps = when (snapshot.thermalState) {
            DeviceThermalState.NORMAL -> 0
            DeviceThermalState.WARM -> 1
            DeviceThermalState.HOT -> 2
            DeviceThermalState.CRITICAL -> 3
        }
        val powerSaveSteps = if (snapshot.isPowerSaveMode) 1 else 0
        val selectedTier = downgrade(baseTier, maxOf(thermalSteps, powerSaveSteps))

        return when (selectedTier) {
            ComputeTier.LITE -> RuntimeBudget(
                tier = ComputeTier.LITE,
                maxImageDimension = 960,
                visionPasses = 1,
                maxConcurrentTasks = 1,
                enableDetailedGeometry = false,
                enableAdvancedPatternPass = false,
                reason = reasonFor(snapshot, "حالت سبک برای حفظ پاسخ‌گویی و مصرف منابع پایین انتخاب شد.")
            )
            ComputeTier.BALANCED -> RuntimeBudget(
                tier = ComputeTier.BALANCED,
                maxImageDimension = 1280,
                visionPasses = 2,
                maxConcurrentTasks = 1,
                enableDetailedGeometry = true,
                enableAdvancedPatternPass = false,
                reason = reasonFor(snapshot, "حالت متعادل برای پردازش دقیق‌تر با کنترل مصرف منابع انتخاب شد.")
            )
            ComputeTier.HIGH -> RuntimeBudget(
                tier = ComputeTier.HIGH,
                maxImageDimension = 1600,
                visionPasses = 3,
                maxConcurrentTasks = 2,
                enableDetailedGeometry = true,
                enableAdvancedPatternPass = true,
                reason = reasonFor(snapshot, "حالت پردازش پیشرفته بر اساس ظرفیت سخت‌افزاری انتخاب شد.")
            )
        }
    }

    private fun downgrade(tier: ComputeTier, steps: Int): ComputeTier {
        val index = (tier.ordinal - steps).coerceAtLeast(ComputeTier.LITE.ordinal)
        return ComputeTier.entries[index]
    }

    private fun reasonFor(snapshot: HardwareSnapshot, base: String): String {
        val thermal = when (snapshot.thermalState) {
            DeviceThermalState.NORMAL -> null
            DeviceThermalState.WARM -> "به‌دلیل گرم‌شدن دستگاه، سطح پردازش کاهش یافته است."
            DeviceThermalState.HOT -> "به‌دلیل دمای بالای دستگاه، پردازش سنگین محدود شده است."
            DeviceThermalState.CRITICAL -> "برای محافظت از پایداری دستگاه، فقط پردازش سبک فعال است."
        }
        val power = if (snapshot.isPowerSaveMode) "حالت ذخیره انرژی نیز در انتخاب سطح پردازش لحاظ شده است." else null
        return listOfNotNull(base, thermal, power).joinToString(" ")
    }
}

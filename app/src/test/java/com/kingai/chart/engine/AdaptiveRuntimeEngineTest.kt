package com.kingai.chart.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveRuntimeEngineTest {
    @Test
    fun lowMemoryOrLowRamDeviceSelectsLiteBudget() {
        val budget = AdaptiveRuntimeEngine.select(
            HardwareSnapshot(
                totalMemoryMb = 2_500,
                availableProcessors = 8,
                isLowRamDevice = false
            )
        )
        assertEquals(ComputeTier.LITE, budget.tier)
        assertEquals(960, budget.maxImageDimension)
        assertFalse(budget.enableAdvancedPatternPass)
    }

    @Test
    fun midRangeDeviceSelectsBalancedBudget() {
        val budget = AdaptiveRuntimeEngine.select(
            HardwareSnapshot(
                totalMemoryMb = 4_000,
                availableProcessors = 6,
                isLowRamDevice = false
            )
        )
        assertEquals(ComputeTier.BALANCED, budget.tier)
        assertTrue(budget.enableDetailedGeometry)
        assertFalse(budget.enableAdvancedPatternPass)
    }

    @Test
    fun capableDeviceSelectsHighBudget() {
        val budget = AdaptiveRuntimeEngine.select(
            HardwareSnapshot(
                totalMemoryMb = 8_000,
                availableProcessors = 8,
                isLowRamDevice = false
            )
        )
        assertEquals(ComputeTier.HIGH, budget.tier)
        assertTrue(budget.enableAdvancedPatternPass)
        assertEquals(1600, budget.maxImageDimension)
    }

    @Test
    fun thermalPressureReducesProcessingTier() {
        val budget = AdaptiveRuntimeEngine.select(
            HardwareSnapshot(
                totalMemoryMb = 8_000,
                availableProcessors = 8,
                isLowRamDevice = false,
                thermalState = DeviceThermalState.HOT
            )
        )
        assertEquals(ComputeTier.LITE, budget.tier)
        assertTrue(budget.reason.contains("دمای بالای دستگاه"))
    }

    @Test
    fun powerSaveModeNeverIncreasesProcessingTier() {
        val normal = AdaptiveRuntimeEngine.select(
            HardwareSnapshot(8_000, 8, false)
        )
        val powerSave = AdaptiveRuntimeEngine.select(
            HardwareSnapshot(8_000, 8, false, isPowerSaveMode = true)
        )
        assertTrue(powerSave.tier.ordinal <= normal.tier.ordinal)
    }

    @Test
    fun criticalThermalStateAlwaysFallsBackToLite() {
        val budget = AdaptiveRuntimeEngine.select(
            HardwareSnapshot(
                totalMemoryMb = 12_000,
                availableProcessors = 12,
                isLowRamDevice = false,
                thermalState = DeviceThermalState.CRITICAL
            )
        )
        assertEquals(ComputeTier.LITE, budget.tier)
        assertEquals(1, budget.visionPasses)
    }
}

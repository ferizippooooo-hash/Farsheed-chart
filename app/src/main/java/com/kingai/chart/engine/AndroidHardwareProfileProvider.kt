package com.kingai.chart.engine

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager

/** Reads public Android device signals and converts them into a portable hardware snapshot. */
object AndroidHardwareProfileProvider {
    fun read(context: Context): HardwareSnapshot {
        val appContext = context.applicationContext
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)

        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        val thermalState = readThermalState(powerManager)

        return HardwareSnapshot(
            totalMemoryMb = (memoryInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1L),
            availableProcessors = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            isLowRamDevice = activityManager.isLowRamDevice,
            isPowerSaveMode = powerManager.isPowerSaveMode,
            thermalState = thermalState
        )
    }

    private fun readThermalState(powerManager: PowerManager): DeviceThermalState {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return DeviceThermalState.NORMAL
        return when (powerManager.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_LIGHT -> DeviceThermalState.WARM
            PowerManager.THERMAL_STATUS_MODERATE -> DeviceThermalState.WARM
            PowerManager.THERMAL_STATUS_SEVERE -> DeviceThermalState.HOT
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> DeviceThermalState.CRITICAL
            else -> DeviceThermalState.NORMAL
        }
    }
}

package com.fahadali.oneos.pixeldsu

import java.util.Locale

enum class BootloaderState(val label: String) {
    LOCKED("Locked"),
    UNLOCKED("Unlocked"),
    UNKNOWN("Unknown"),
}

enum class OemUnlockHint(val label: String) {
    ALLOWED("OEM unlocking enabled"),
    DISABLED_OR_CARRIER_LOCKED("Off or locked by carrier"),
    UNSUPPORTED("Not supported"),
    UNKNOWN("Check in Developer Options"),
}

enum class CheckSeverity {
    PASS,
    ACTION_NEEDED,
    WARNING,
    BLOCKED,
}

data class CheckItem(
    val id: String,
    val title: String,
    val detail: String,
    val severity: CheckSeverity,
)

data class DeviceSnapshot(
    val manufacturer: String,
    val model: String,
    val device: String,
    val androidRelease: String,
    val sdkInt: Int,
    val securityPatch: String,
    val freeBytes: Long,
    val totalBytes: Long,
    val dynamicPartitions: Boolean,
    val bootloaderState: BootloaderState,
    val verifiedBootState: String,
    val oemUnlockHint: OemUnlockHint,
    val developerOptionsEnabled: Boolean,
    val usbDebuggingEnabled: Boolean,
    val dynSystemInstalled: Boolean,
    val shizukuInstalled: Boolean,
    val runningInDsu: Boolean,
) {
    val isPixel10ProXl: Boolean
        get() = device.equals("mustang", ignoreCase = true) ||
            model.contains("Pixel 10 Pro XL", ignoreCase = true)

    val isPixelDevice: Boolean
        get() = manufacturer.equals("Google", ignoreCase = true) &&
            model.contains("Pixel", ignoreCase = true)

    val displayName: String
        get() = when {
            isPixel10ProXl -> "Pixel 10 Pro XL"
            model.isNotBlank() -> model
            else -> "Android Device"
        }

    val freeGbText: String
        get() = formatBytes(freeBytes)

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 GB"
            val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
            return String.format(Locale.US, "%.1f GB", gb)
        }
    }
}

data class DsuReadinessReport(
    val headline: String,
    val subtitle: String,
    val bannerSeverity: CheckSeverity,
    val canUseBuiltInDsuLoader: Boolean,
    val canUseCustomGsiDsu: Boolean,
    val customGsiBlockReason: String?,
    val checks: List<CheckItem>,
)

data class DsuImageSpec(
    val fileName: String,
    val devicePath: String,
    val systemBytes: Long,
    val userdataBytes: Long,
)

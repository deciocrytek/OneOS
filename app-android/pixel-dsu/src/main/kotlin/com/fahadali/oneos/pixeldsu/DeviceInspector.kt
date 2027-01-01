package com.fahadali.oneos.pixeldsu

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import java.io.BufferedReader
import java.io.InputStreamReader

object SystemProps {
    fun get(key: String): String {
        // 1. Try SystemProperties reflection first (fast, read-only, no root).
        runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val method = clazz.getMethod("get", String::class.java, String::class.java)
            val result = method.invoke(null, key, "") as? String
            if (!result.isNullOrEmpty()) return result.trim()
        }
        // 2. Fallback to /system/bin/getprop (read-only, allowed for normal apps on public props).
        return runCatching {
            val proc = ProcessBuilder("/system/bin/getprop", key)
                .redirectErrorStream(true)
                .start()
            val value = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readLine().orEmpty() }
            proc.waitFor()
            value.trim()
        }.getOrDefault("")
    }
}

object DeviceInspector {
    private const val DYNSYSTEM_PACKAGE = "com.android.dynsystem"
    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    fun inspect(context: Context): DeviceSnapshot {
        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val freeBytes = stat?.availableBytes ?: 0L
        val totalBytes = stat?.totalBytes ?: 0L

        val dynamicProp = SystemProps.get("ro.boot.dynamic_partitions")
        val dynamicRetrofit = SystemProps.get("ro.boot.dynamic_partitions_retrofit")
        val dynamicPartitions = dynamicProp.equals("true", ignoreCase = true) ||
            dynamicRetrofit.equals("true", ignoreCase = true) ||
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

        val flashLocked = SystemProps.get("ro.boot.flash.locked")
        val verifiedBoot = SystemProps.get("ro.boot.verifiedbootstate").lowercase()
        val bootloaderState = parseBootloaderState(flashLocked, verifiedBoot)

        val oemSupported = SystemProps.get("ro.oem_unlock_supported")
        val oemAllowed = SystemProps.get("sys.oem_unlock_allowed")
        val oemUnlockHint = parseOemUnlockHint(oemSupported, oemAllowed)

        val devOptions = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)

        val adbEnabled = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)

        val dynSystemInstalled = isPackageInstalled(context.packageManager, DYNSYSTEM_PACKAGE)
        val shizukuInstalled = isPackageInstalled(context.packageManager, SHIZUKU_PACKAGE)

        val gsidRunning = SystemProps.get("ro.gsid.image_running")
        val runningInDsu = gsidRunning == "1" || gsidRunning.equals("true", ignoreCase = true)

        return DeviceSnapshot(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty(),
            freeBytes = freeBytes,
            totalBytes = totalBytes,
            dynamicPartitions = dynamicPartitions,
            bootloaderState = bootloaderState,
            verifiedBootState = verifiedBoot.ifBlank { "unknown" },
            oemUnlockHint = oemUnlockHint,
            developerOptionsEnabled = devOptions,
            usbDebuggingEnabled = adbEnabled,
            dynSystemInstalled = dynSystemInstalled,
            shizukuInstalled = shizukuInstalled,
            runningInDsu = runningInDsu,
        )
    }

    internal fun parseBootloaderState(flashLocked: String, verifiedBootState: String): BootloaderState {
        return when {
            flashLocked == "0" || verifiedBootState.equals("orange", ignoreCase = true) -> BootloaderState.UNLOCKED
            flashLocked == "1" || verifiedBootState.equals("green", ignoreCase = true) -> BootloaderState.LOCKED
            else -> BootloaderState.UNKNOWN
        }
    }

    internal fun parseOemUnlockHint(supported: String, allowed: String): OemUnlockHint {
        return when {
            supported == "0" -> OemUnlockHint.UNSUPPORTED
            allowed == "1" -> OemUnlockHint.ALLOWED
            allowed == "0" -> OemUnlockHint.DISABLED_OR_CARRIER_LOCKED
            else -> OemUnlockHint.UNKNOWN
        }
    }

    private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
            true
        }.getOrDefault(false)
    }
}

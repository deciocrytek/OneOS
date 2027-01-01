package com.fahadali.oneos.pixeldsu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelDsuTest {

    private fun pixel10ProXl(
        freeGb: Long = 64L,
        bootloader: BootloaderState = BootloaderState.LOCKED,
        devOptions: Boolean = true,
        dynamicPartitions: Boolean = true,
        dynSystemInstalled: Boolean = true,
        runningInDsu: Boolean = false,
    ): DeviceSnapshot = DeviceSnapshot(
        manufacturer = "Google",
        model = "Pixel 10 Pro XL",
        device = "mustang",
        androidRelease = "16",
        sdkInt = 36,
        securityPatch = "2026-12-05",
        freeBytes = freeGb * 1024L * 1024L * 1024L,
        totalBytes = 256L * 1024L * 1024L * 1024L,
        dynamicPartitions = dynamicPartitions,
        bootloaderState = bootloader,
        verifiedBootState = if (bootloader == BootloaderState.UNLOCKED) "orange" else "green",
        oemUnlockHint = if (bootloader == BootloaderState.UNLOCKED) OemUnlockHint.ALLOWED else OemUnlockHint.DISABLED_OR_CARRIER_LOCKED,
        developerOptionsEnabled = devOptions,
        usbDebuggingEnabled = false,
        dynSystemInstalled = dynSystemInstalled,
        shizukuInstalled = false,
        runningInDsu = runningInDsu,
    )

    @Test
    fun pixel10ProXlLockedAllowsBuiltInDsuAndBlocksCustomGsi() {
        val snap = pixel10ProXl(bootloader = BootloaderState.LOCKED)
        assertTrue(snap.isPixel10ProXl)
        assertTrue(snap.isPixelDevice)

        val report = DsuSafetyEvaluator.evaluate(snap)
        assertTrue(report.canUseBuiltInDsuLoader)
        assertFalse(report.canUseCustomGsiDsu)
        assertNotNull(report.customGsiBlockReason)
        assertTrue(report.customGsiBlockReason!!.contains("locked", ignoreCase = true))
        assertEquals(CheckSeverity.PASS, report.bannerSeverity)
    }

    @Test
    fun pixel10ProXlUnlockedAllowsBuiltInAndCustomGsiWithoutRoot() {
        val snap = pixel10ProXl(bootloader = BootloaderState.UNLOCKED)
        val report = DsuSafetyEvaluator.evaluate(snap)

        assertTrue(report.canUseBuiltInDsuLoader)
        assertTrue(report.canUseCustomGsiDsu)
        assertNull(report.customGsiBlockReason)
        assertEquals(CheckSeverity.PASS, report.bannerSeverity)
    }

    @Test
    fun lowStorageBlocksBothBuiltInAndCustomDsu() {
        val snap = pixel10ProXl(freeGb = 4L, bootloader = BootloaderState.UNLOCKED)
        val report = DsuSafetyEvaluator.evaluate(snap)

        assertFalse(report.canUseBuiltInDsuLoader)
        assertFalse(report.canUseCustomGsiDsu)
        assertEquals(CheckSeverity.BLOCKED, report.bannerSeverity)
    }

    @Test
    fun developerOptionsOffPromptsActionNeeded() {
        val snap = pixel10ProXl(devOptions = false)
        val report = DsuSafetyEvaluator.evaluate(snap)

        assertTrue(report.canUseBuiltInDsuLoader)
        assertEquals(CheckSeverity.ACTION_NEEDED, report.bannerSeverity)
    }

    @Test
    fun activeDsuGuestIsDetectedClearly() {
        val snap = pixel10ProXl(runningInDsu = true)
        val report = DsuSafetyEvaluator.evaluate(snap)

        assertTrue(report.headline.contains("DSU"))
        assertEquals(CheckSeverity.PASS, report.bannerSeverity)
    }

    @Test
    fun unknownBootloaderFailsClosedForCustomGsi() {
        val snap = pixel10ProXl(bootloader = BootloaderState.UNKNOWN)
        val report = DsuSafetyEvaluator.evaluate(snap)

        assertTrue(report.canUseBuiltInDsuLoader)
        assertFalse(report.canUseCustomGsiDsu)
    }

    @Test
    fun bootloaderAndOemParsersHandleStandardValues() {
        assertEquals(BootloaderState.LOCKED, DeviceInspector.parseBootloaderState("1", "green"))
        assertEquals(BootloaderState.UNLOCKED, DeviceInspector.parseBootloaderState("0", "orange"))
        assertEquals(BootloaderState.UNKNOWN, DeviceInspector.parseBootloaderState("", ""))

        assertEquals(OemUnlockHint.ALLOWED, DeviceInspector.parseOemUnlockHint("1", "1"))
        assertEquals(OemUnlockHint.DISABLED_OR_CARRIER_LOCKED, DeviceInspector.parseOemUnlockHint("1", "0"))
        assertEquals(OemUnlockHint.UNSUPPORTED, DeviceInspector.parseOemUnlockHint("0", "0"))
    }

    @Test
    fun commandBuilderQuotesPathsAndBuildsValidCommand() {
        val spec = DsuImageSpec(
            fileName = "my gsi's image.gz",
            devicePath = "/storage/emulated/0/Download/my gsi's image.gz",
            systemBytes = 3_500_000_000L,
            userdataBytes = 8L * DsuCommandBuilder.BYTES_PER_GIB,
        )
        val cmd = DsuCommandBuilder.buildStartInstallCommand(spec)

        assertTrue(cmd.contains("com.android.dynsystem/com.android.dynsystem.VerificationActivity"))
        assertTrue(cmd.contains("android.os.image.action.START_INSTALL"))
        assertTrue(cmd.contains("--el KEY_SYSTEM_SIZE 3500000000"))
        assertTrue(cmd.contains("--el KEY_USERDATA_SIZE ${8L * DsuCommandBuilder.BYTES_PER_GIB}"))
        assertTrue(cmd.contains("file:///storage/emulated/0/Download/my gsi'\"'\"'s image.gz"))
    }

    @Test
    fun parseGzipIsizeReadsLittleEndianUint32() {
        // 0x80000000 = 2,147,483,648 (2 GiB) -> little endian bytes: 00 00 00 80
        val bytes = byteArrayOf(0x00, 0x00, 0x00, 0x80.toByte())
        assertEquals(2_147_483_648L, DsuCommandBuilder.parseGzipIsize(bytes))
    }
}

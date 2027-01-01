package com.fahadali.oneos.pixeldsu

object DsuCommandBuilder {
    const val DEFAULT_USERDATA_GB: Int = 8
    const val BYTES_PER_GIB: Long = 1024L * 1024L * 1024L

    /**
     * Generates the official non-root ADB command to start Android's DSU
     * VerificationActivity for a staged system image on the phone.
     *
     * Only use with unsigned/custom GSIs on an UNLOCKED bootloader.
     */
    fun buildStartInstallCommand(spec: DsuImageSpec): String {
        require(spec.devicePath.startsWith("/")) { "Device path must be absolute: ${spec.devicePath}" }
        require(spec.systemBytes > 0L) { "System image size must be positive" }
        require(spec.userdataBytes >= BYTES_PER_GIB) { "Userdata size must be at least 1 GiB" }

        val uri = "file://${spec.devicePath}"
        return buildString {
            append("adb shell am start-activity \\\n")
            append("  -n com.android.dynsystem/com.android.dynsystem.VerificationActivity \\\n")
            append("  -a android.os.image.action.START_INSTALL \\\n")
            append("  -d ").append(shellQuote(uri)).append(" \\\n")
            append("  --el KEY_SYSTEM_SIZE ").append(spec.systemBytes).append(" \\\n")
            append("  --el KEY_USERDATA_SIZE ").append(spec.userdataBytes)
        }
    }

    fun checkDsuStatusCommand(): String = "adb shell gsi_tool status"

    fun disableDsuCommand(): String = "adb shell gsi_tool disable"

    fun wipeDsuCommand(): String = "adb shell gsi_tool wipe"

    fun openDsuLoaderCommand(): String =
        "adb shell am start -n com.android.settings/.development.DSULoader"

    /**
     * Reads the RFC 1952 gzip ISIZE trailer (little-endian uint32 of uncompressed
     * size mod 2^32). Useful as an automatic estimate for `.gz` system images
     * under 4 GiB; for images >= 4 GiB, callers should fall back to an explicit size.
     */
    fun parseGzipIsize(trailer: ByteArray): Long {
        require(trailer.size == 4) { "Expected 4-byte gzip ISIZE trailer" }
        val b0 = trailer[0].toLong() and 0xFFL
        val b1 = trailer[1].toLong() and 0xFFL
        val b2 = trailer[2].toLong() and 0xFFL
        val b3 = trailer[3].toLong() and 0xFFL
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"
}

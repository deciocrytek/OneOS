package com.fahadali.oneos.pixeldsu

object DsuSafetyEvaluator {
    const val MIN_FREE_BYTES: Long = 8L * 1024L * 1024L * 1024L
    const val RECOMMENDED_FREE_BYTES: Long = 16L * 1024L * 1024L * 1024L

    fun evaluate(s: DeviceSnapshot): DsuReadinessReport {
        val checks = mutableListOf<CheckItem>()

        // 1. Active DSU guest detection
        checks += if (s.runningInDsu) {
            CheckItem(
                id = "dsu_active",
                title = "Temporary Android (DSU) is active",
                detail = "You are currently booted inside a temporary DSU system. Restart your phone anytime to return to your normal Pixel system.",
                severity = CheckSeverity.PASS,
            )
        } else {
            CheckItem(
                id = "dsu_active",
                title = "Normal phone system",
                detail = "Running your primary Android installation (no temporary DSU system active right now).",
                severity = CheckSeverity.PASS,
            )
        }

        // 2. Dynamic partitions
        checks += if (s.dynamicPartitions) {
            CheckItem(
                id = "dynamic_partitions",
                title = "Dynamic Partitions supported",
                detail = "Your phone supports Android's built-in non-root Dynamic System Updates (DSU).",
                severity = CheckSeverity.PASS,
            )
        } else {
            CheckItem(
                id = "dynamic_partitions",
                title = "Dynamic Partitions not detected",
                detail = "This device did not report ro.boot.dynamic_partitions=true. DSU requires Dynamic Partitions.",
                severity = CheckSeverity.BLOCKED,
            )
        }

        // 3. Built-in DSU service
        checks += if (s.dynSystemInstalled) {
            CheckItem(
                id = "dynsystem",
                title = "Android DSU service ready",
                detail = "Built-in Dynamic System Update service (com.android.dynsystem) is installed.",
                severity = CheckSeverity.PASS,
            )
        } else {
            CheckItem(
                id = "dynsystem",
                title = "Android DSU service missing",
                detail = "Could not find com.android.dynsystem on this device.",
                severity = CheckSeverity.BLOCKED,
            )
        }

        // 4. Storage check
        val hasEnoughSpace = s.freeBytes >= MIN_FREE_BYTES
        checks += when {
            s.freeBytes >= RECOMMENDED_FREE_BYTES -> CheckItem(
                id = "storage",
                title = "Plenty of free storage (${s.freeGbText})",
                detail = "More than 16 GB free — enough room for a temporary second Android and its apps.",
                severity = CheckSeverity.PASS,
            )
            hasEnoughSpace -> CheckItem(
                id = "storage",
                title = "Storage OK (${s.freeGbText} free)",
                detail = "At least 8 GB free. Keep the temporary system's storage at 8 GB or free up a bit more space.",
                severity = CheckSeverity.WARNING,
            )
            else -> CheckItem(
                id = "storage",
                title = "Low free storage (${s.freeGbText} free)",
                detail = "DSU needs at least 8 GB of free space to store the temporary system without touching your data.",
                severity = CheckSeverity.BLOCKED,
            )
        }

        // 5. Developer Options
        checks += if (s.developerOptionsEnabled) {
            CheckItem(
                id = "dev_options",
                title = "Developer Options enabled",
                detail = "You can open Android's built-in DSU Loader right from Developer Options.",
                severity = CheckSeverity.PASS,
            )
        } else {
            CheckItem(
                id = "dev_options",
                title = "Turn on Developer Options",
                detail = "Go to Settings → About phone and tap Build number 7 times to reveal DSU Loader.",
                severity = CheckSeverity.ACTION_NEEDED,
            )
        }

        // 6. Bootloader lock state
        checks += when (s.bootloaderState) {
            BootloaderState.LOCKED -> CheckItem(
                id = "bootloader",
                title = "Bootloader is Locked",
                detail = "Safe for Google's built-in DSU Loader (official signed Android images). Custom third-party ROMs are blocked to prevent bootloops.",
                severity = CheckSeverity.WARNING,
            )
            BootloaderState.UNLOCKED -> CheckItem(
                id = "bootloader",
                title = "Bootloader is Unlocked",
                detail = "Both Google's built-in DSU Loader and custom Android GSI images (via ADB without root) are supported.",
                severity = CheckSeverity.PASS,
            )
            BootloaderState.UNKNOWN -> CheckItem(
                id = "bootloader",
                title = "Bootloader status could not be read",
                detail = "Treating bootloader as locked for safety. Use Google's built-in DSU Loader unless you know your bootloader is unlocked.",
                severity = CheckSeverity.WARNING,
            )
        }

        val canUseBuiltInDsu = s.dynamicPartitions && s.dynSystemInstalled && hasEnoughSpace

        val customGsiBlockReason: String? = when {
            !s.dynamicPartitions -> "Dynamic Partitions are not reported on this device."
            !s.dynSystemInstalled -> "Android's built-in DSU service is missing."
            !hasEnoughSpace -> "Free up at least 8 GB of storage first."
            s.bootloaderState != BootloaderState.UNLOCKED ->
                "Blocked for safety: your bootloader is locked. Loading an unsigned custom Android image on a locked Pixel fails Verified Boot and can cause a bootloop. Use Google's built-in DSU Loader above instead."
            else -> null
        }

        val canUseCustomGsi = customGsiBlockReason == null

        val (headline, subtitle, severity) = when {
            s.runningInDsu -> Triple(
                "Running Temporary Android (DSU)",
                "Your normal ${s.displayName} setup is untouched. Restart anytime to switch back.",
                CheckSeverity.PASS,
            )
            !canUseBuiltInDsu -> Triple(
                "Setup Needed Before Switching",
                "Check the items highlighted below (such as free storage or DSU support) before starting DSU.",
                CheckSeverity.BLOCKED,
            )
            !s.developerOptionsEnabled -> Triple(
                "Almost Ready — 1 Step Left",
                "Turn on Developer Options to open your ${s.displayName}'s built-in DSU Loader (no root needed).",
                CheckSeverity.ACTION_NEEDED,
            )
            s.bootloaderState == BootloaderState.UNLOCKED -> Triple(
                "Ready for DSU (Built-in & Custom)",
                "Your ${s.displayName} can run both Google's built-in DSU Loader and custom Android GSIs without root.",
                CheckSeverity.PASS,
            )
            else -> Triple(
                "Ready for Built-in Google DSU",
                "Your locked ${s.displayName} can safely boot official Google-signed Android test images without root.",
                CheckSeverity.PASS,
            )
        }

        return DsuReadinessReport(
            headline = headline,
            subtitle = subtitle,
            bannerSeverity = severity,
            canUseBuiltInDsuLoader = canUseBuiltInDsu,
            canUseCustomGsiDsu = canUseCustomGsi,
            customGsiBlockReason = customGsiBlockReason,
            checks = checks,
        )
    }

    fun lockAndRootExplanation(s: DeviceSnapshot): String = when (s.bootloaderState) {
        BootloaderState.UNLOCKED ->
            "Your bootloader is already unlocked. That means you can install custom GSIs via DSU without root, or root later if you want—just keep in mind rooting breaks some banking/Wallet apps and pauses automatic monthly updates."
        BootloaderState.LOCKED, BootloaderState.UNKNOWN -> buildString {
            append("Your bootloader is currently locked. Whether it can ever be unlocked or rooted depends on where the phone came from:\n\n")
            append("• Carrier-locked (especially Verizon): The \"OEM unlocking\" switch in Developer Options is permanently grayed out. Even after paying off the phone, a Verizon Pixel cannot be unlocked or rooted.\n\n")
            append("• T-Mobile / AT&T financed: \"OEM unlocking\" stays grayed out until the phone is paid off and SIM-unlocked by the carrier.\n\n")
            append("• Factory-unlocked (Google Store / unlocked retail): \"OEM unlocking\" can be turned on. Unlocking is doable with a computer, but it factory-resets the phone and rooting breaks Google Wallet, banking apps, and one-tap Pixel updates.\n\n")
            append("Tap \"Check OEM Unlocking\" below to see right away whether the toggle on your phone is grayed out or available.")
        }
    }
}

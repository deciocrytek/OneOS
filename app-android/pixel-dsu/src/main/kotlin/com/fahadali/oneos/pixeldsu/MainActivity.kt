package com.fahadali.oneos.pixeldsu

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.DynamicColors

class MainActivity : AppCompatActivity() {

    private lateinit var heroCard: MaterialCardView
    private lateinit var heroBadge: TextView
    private lateinit var heroTitle: TextView
    private lateinit var heroSubtitle: TextView
    private lateinit var heroDeviceMeta: TextView

    private lateinit var btnDevOptionsStep: MaterialButton
    private lateinit var btnOpenDsuLoader: MaterialButton
    private lateinit var step1Status: TextView

    private lateinit var checksContainer: LinearLayout

    private lateinit var customSafetyBanner: MaterialCardView
    private lateinit var customSafetyText: TextView
    private lateinit var customControlsContainer: LinearLayout
    private lateinit var btnPickImage: MaterialButton
    private lateinit var pickedFileLabel: TextView
    private lateinit var userdataChipGroup: ChipGroup
    private lateinit var adbCommandBox: TextView
    private lateinit var btnCopyAdbCommand: MaterialButton
    private lateinit var btnCopyWipeCommand: MaterialButton

    private lateinit var lockGuideText: TextView
    private lateinit var btnCheckOemUnlock: MaterialButton

    private var lastSnapshot: DeviceSnapshot? = null
    private var selectedImageName: String? = null
    private var selectedImagePath: String? = null
    private var selectedImageBytes: Long = 0L
    private var selectedUserdataGb: Int = DsuCommandBuilder.DEFAULT_USERDATA_GB

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            handlePickedImage(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        val root = findViewById<View>(R.id.rootContainer)
        val toolbar = findViewById<MaterialToolbar>(R.id.topAppBar)
        val scroll = findViewById<View>(R.id.contentScroll)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            toolbar.updatePadding(top = bars.top)
            scroll.updatePadding(bottom = bars.bottom + dp(24))
            insets
        }

        toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_refresh) {
                refreshState(showToast = true)
                true
            } else {
                false
            }
        }

        heroCard = findViewById(R.id.heroCard)
        heroBadge = findViewById(R.id.heroBadge)
        heroTitle = findViewById(R.id.heroTitle)
        heroSubtitle = findViewById(R.id.heroSubtitle)
        heroDeviceMeta = findViewById(R.id.heroDeviceMeta)

        btnDevOptionsStep = findViewById(R.id.btnDevOptionsStep)
        btnOpenDsuLoader = findViewById(R.id.btnOpenDsuLoader)
        step1Status = findViewById(R.id.step1Status)

        checksContainer = findViewById(R.id.checksContainer)

        customSafetyBanner = findViewById(R.id.customSafetyBanner)
        customSafetyText = findViewById(R.id.customSafetyText)
        customControlsContainer = findViewById(R.id.customControlsContainer)
        btnPickImage = findViewById(R.id.btnPickImage)
        pickedFileLabel = findViewById(R.id.pickedFileLabel)
        userdataChipGroup = findViewById(R.id.userdataChipGroup)
        adbCommandBox = findViewById(R.id.adbCommandBox)
        btnCopyAdbCommand = findViewById(R.id.btnCopyAdbCommand)
        btnCopyWipeCommand = findViewById(R.id.btnCopyWipeCommand)

        lockGuideText = findViewById(R.id.lockGuideText)
        btnCheckOemUnlock = findViewById(R.id.btnCheckOemUnlock)

        btnDevOptionsStep.setOnClickListener { openAboutPhoneOrDevOptions() }
        btnOpenDsuLoader.setOnClickListener { openDsuLoaderOrDeveloperOptions() }
        btnCheckOemUnlock.setOnClickListener { openDeveloperOptionsWithHint(getString(R.string.hint_check_oem_unlock)) }

        btnPickImage.setOnClickListener {
            pickImageLauncher.launch(arrayOf("*/*"))
        }

        userdataChipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedUserdataGb = when (checkedIds.firstOrNull()) {
                R.id.chip16gb -> 16
                R.id.chip32gb -> 32
                else -> 8
            }
            updateAdbCommandPreview()
        }

        btnCopyAdbCommand.setOnClickListener {
            val cmd = adbCommandBox.text.toString()
            if (cmd.isNotBlank()) {
                copyToClipboard("OneOS DSU Install", cmd)
                Toast.makeText(this, R.string.toast_command_copied, Toast.LENGTH_SHORT).show()
            }
        }

        btnCopyWipeCommand.setOnClickListener {
            val cmd = "${DsuCommandBuilder.disableDsuCommand()}\n${DsuCommandBuilder.wipeDsuCommand()}"
            copyToClipboard("OneOS DSU Reset", cmd)
            Toast.makeText(this, R.string.toast_reset_copied, Toast.LENGTH_SHORT).show()
        }

        refreshState(showToast = false)
    }

    override fun onResume() {
        super.onResume()
        refreshState(showToast = false)
    }

    private fun refreshState(showToast: Boolean) {
        val snapshot = DeviceInspector.inspect(this)
        lastSnapshot = snapshot
        val report = DsuSafetyEvaluator.evaluate(snapshot)

        renderHero(snapshot, report)
        renderQuickStart(snapshot, report)
        renderChecks(report.checks)
        renderCustomGsiSection(report)
        lockGuideText.text = DsuSafetyEvaluator.lockAndRootExplanation(snapshot)

        if (showToast) {
            Toast.makeText(this, R.string.toast_refreshed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderHero(s: DeviceSnapshot, r: DsuReadinessReport) {
        heroTitle.text = r.headline
        heroSubtitle.text = r.subtitle
        heroDeviceMeta.text = getString(
            R.string.device_meta_format,
            s.displayName,
            s.device.ifBlank { "unknown" },
            s.androidRelease.ifBlank { "?" },
            s.bootloaderState.label,
            s.freeGbText,
        )

        val (badgeText, badgeBg, badgeFg) = when (r.bannerSeverity) {
            CheckSeverity.PASS -> Triple(
                if (s.runningInDsu) getString(R.string.badge_in_dsu) else getString(R.string.badge_ready),
                R.color.status_pass_bg,
                R.color.status_pass_fg,
            )
            CheckSeverity.ACTION_NEEDED -> Triple(
                getString(R.string.badge_action),
                R.color.status_action_bg,
                R.color.status_action_fg,
            )
            CheckSeverity.WARNING -> Triple(
                getString(R.string.badge_caution),
                R.color.status_warn_bg,
                R.color.status_warn_fg,
            )
            CheckSeverity.BLOCKED -> Triple(
                getString(R.string.badge_blocked),
                R.color.status_block_bg,
                R.color.status_block_fg,
            )
        }
        heroBadge.text = badgeText
        heroBadge.background.setTint(ContextCompat.getColor(this, badgeBg))
        heroBadge.setTextColor(ContextCompat.getColor(this, badgeFg))
    }

    private fun renderQuickStart(s: DeviceSnapshot, r: DsuReadinessReport) {
        if (s.developerOptionsEnabled) {
            step1Status.text = getString(R.string.step1_done)
            step1Status.setTextColor(ContextCompat.getColor(this, R.color.status_pass_fg))
            btnDevOptionsStep.text = getString(R.string.btn_open_dev_options)
        } else {
            step1Status.text = getString(R.string.step1_todo)
            step1Status.setTextColor(ContextCompat.getColor(this, R.color.status_action_fg))
            btnDevOptionsStep.text = getString(R.string.btn_open_about_phone)
        }

        btnOpenDsuLoader.isEnabled = r.canUseBuiltInDsuLoader
    }

    private fun renderChecks(checks: List<CheckItem>) {
        checksContainer.removeAllViews()
        val inflater = LayoutInflater.from(this)
        checks.forEachIndexed { index, item ->
            val row = inflater.inflate(R.layout.item_check_row, checksContainer, false)
            val pill = row.findViewById<TextView>(R.id.checkPill)
            val title = row.findViewById<TextView>(R.id.checkTitle)
            val detail = row.findViewById<TextView>(R.id.checkDetail)
            val divider = row.findViewById<View>(R.id.checkDivider)

            title.text = item.title
            detail.text = item.detail

            val (label, bg, fg) = when (item.severity) {
                CheckSeverity.PASS -> Triple("OK", R.color.status_pass_bg, R.color.status_pass_fg)
                CheckSeverity.ACTION_NEEDED -> Triple("STEP", R.color.status_action_bg, R.color.status_action_fg)
                CheckSeverity.WARNING -> Triple("INFO", R.color.status_warn_bg, R.color.status_warn_fg)
                CheckSeverity.BLOCKED -> Triple("STOP", R.color.status_block_bg, R.color.status_block_fg)
            }
            pill.text = label
            pill.background.setTint(ContextCompat.getColor(this, bg))
            pill.setTextColor(ContextCompat.getColor(this, fg))

            divider.visibility = if (index == checks.lastIndex) View.GONE else View.VISIBLE
            checksContainer.addView(row)
        }
    }

    private fun renderCustomGsiSection(r: DsuReadinessReport) {
        if (r.canUseCustomGsiDsu) {
            customSafetyBanner.visibility = View.GONE
            customControlsContainer.visibility = View.VISIBLE
            updateAdbCommandPreview()
        } else {
            customSafetyBanner.visibility = View.VISIBLE
            customControlsContainer.visibility = View.GONE
            customSafetyText.text = r.customGsiBlockReason.orEmpty()
        }
    }

    private fun handlePickedImage(uri: Uri) {
        var displayName = "system.img.gz"
        var fileSize = 0L

        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = c.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) fileSize = c.getLong(sizeIdx)
                }
            }
        }

        val estimatedSystemBytes = estimateSystemBytes(uri, displayName, fileSize)
        selectedImageName = displayName
        selectedImagePath = "/storage/emulated/0/Download/$displayName"
        selectedImageBytes = estimatedSystemBytes

        pickedFileLabel.text = getString(
            R.string.picked_file_format,
            displayName,
            DeviceSnapshot.formatBytes(estimatedSystemBytes),
        )
        updateAdbCommandPreview()
    }

    private fun estimateSystemBytes(uri: Uri, name: String, rawFileSize: Long): Long {
        if (name.endsWith(".gz", ignoreCase = true) && rawFileSize > 4L) {
            runCatching {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    val len = afd.length
                    if (len > 4L) {
                        afd.createInputStream().use { input ->
                            var remaining = len - 4L
                            while (remaining > 0L) {
                                val skipped = input.skip(remaining)
                                if (skipped <= 0L) break
                                remaining -= skipped
                            }
                            val trailer = ByteArray(4)
                            if (input.read(trailer) == 4) {
                                val isize = DsuCommandBuilder.parseGzipIsize(trailer)
                                if (isize > rawFileSize) return isize
                            }
                        }
                    }
                }
            }
        }
        return if (rawFileSize > 0L) rawFileSize else 4L * DsuCommandBuilder.BYTES_PER_GIB
    }

    private fun updateAdbCommandPreview() {
        val path = selectedImagePath
        val bytes = selectedImageBytes
        if (path == null || bytes <= 0L) {
            adbCommandBox.text = getString(R.string.adb_command_placeholder)
            btnCopyAdbCommand.isEnabled = false
            return
        }
        val spec = DsuImageSpec(
            fileName = selectedImageName ?: "system.img.gz",
            devicePath = path,
            systemBytes = bytes,
            userdataBytes = selectedUserdataGb.toLong() * DsuCommandBuilder.BYTES_PER_GIB,
        )
        adbCommandBox.text = DsuCommandBuilder.buildStartInstallCommand(spec)
        btnCopyAdbCommand.isEnabled = true
    }

    private fun openAboutPhoneOrDevOptions() {
        val snap = lastSnapshot
        if (snap?.developerOptionsEnabled == true) {
            openDeveloperOptionsWithHint(getString(R.string.hint_scroll_dsu_loader))
        } else {
            val opened = runCatching {
                startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
                true
            }.getOrDefault(false)
            if (opened) {
                Toast.makeText(this, R.string.hint_tap_build_number, Toast.LENGTH_LONG).show()
            } else {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }

    private fun openDsuLoaderOrDeveloperOptions() {
        val snap = lastSnapshot
        if (snap != null && !snap.developerOptionsEnabled) {
            openAboutPhoneOrDevOptions()
            return
        }

        // Direct launch of DSULoader works on some builds; otherwise fall back cleanly to Developer Options.
        val directLaunched = runCatching {
            val intent = Intent().apply {
                component = ComponentName("com.android.settings", "com.android.settings.development.DSULoader")
            }
            startActivity(intent)
            true
        }.getOrDefault(false)

        if (!directLaunched) {
            openDeveloperOptionsWithHint(getString(R.string.hint_scroll_dsu_loader))
        }
    }

    private fun openDeveloperOptionsWithHint(hint: String) {
        val opened = runCatching {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            true
        }.getOrDefault(false)
        if (opened) {
            Toast.makeText(this, hint, Toast.LENGTH_LONG).show()
        } else {
            runCatching { startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
            Toast.makeText(this, R.string.hint_tap_build_number, Toast.LENGTH_LONG).show()
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

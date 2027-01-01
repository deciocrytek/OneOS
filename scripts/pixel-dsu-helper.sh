#!/usr/bin/env bash
# OneOS Pixel Edition — Non-Root DSU Helper (macOS / Linux)
# Works over USB Debugging (ADB) without root.
set -euo pipefail

ADB="${ADB:-$(command -v adb 2>/dev/null || echo "$HOME/Library/Android/sdk/platform-tools/adb")}"
if [ ! -x "$ADB" ]; then
    echo "Error: adb not found. Install Android Platform-Tools or set ADB=/path/to/adb." >&2
    exit 1
fi

usage() {
    cat <<'EOF'
Usage: scripts/pixel-dsu-helper.sh <command>

Commands:
  status                         Inspect connected Pixel (model, lock state, DSU status)
  open-dsu                       Open Android's built-in DSU Loader on the phone
  return                         Disable and wipe any installed temporary DSU system
  install <image.gz> [gb=8]      Stage & start a custom GSI via DSU (UNLOCKED bootloader only; no root)
EOF
}

require_device() {
    local count
    count=$("$ADB" devices | awk 'NR>1 && $2=="device" {c++} END {print c+0}')
    if [ "$count" -eq 0 ]; then
        echo "No authorized Android device detected over USB." >&2
        echo "Turn on USB debugging in Developer Options and tap Allow on your phone." >&2
        exit 1
    fi
}

cmd_status() {
    require_device
    local model device android_ver flash_locked vboot dyn_part oem_allowed gsi_status
    model=$("$ADB" shell getprop ro.product.model | tr -d '\r')
    device=$("$ADB" shell getprop ro.product.device | tr -d '\r')
    android_ver=$("$ADB" shell getprop ro.build.version.release | tr -d '\r')
    flash_locked=$("$ADB" shell getprop ro.boot.flash.locked | tr -d '\r')
    vboot=$("$ADB" shell getprop ro.boot.verifiedbootstate | tr -d '\r')
    dyn_part=$("$ADB" shell getprop ro.boot.dynamic_partitions | tr -d '\r')
    oem_allowed=$("$ADB" shell getprop sys.oem_unlock_allowed | tr -d '\r')
    gsi_status=$("$ADB" shell gsi_tool status 2>&1 | tr -d '\r' || true)

    echo "Phone:               $model ($device)"
    echo "Android version:     $android_ver"
    echo "Dynamic Partitions:  ${dyn_part:-unknown}"
    echo "Bootloader locked:   ${flash_locked:-unknown} (verifiedboot=${vboot:-unknown})"
    echo "OEM unlock allowed:  ${oem_allowed:-unknown}"
    echo "DSU (gsi_tool):      ${gsi_status:-unknown}"
    echo ""
    if [ "$flash_locked" = "0" ] || [ "$vboot" = "orange" ]; then
        echo "Verdict: Bootloader is UNLOCKED. Both built-in Google DSU and custom GSIs via DSU are allowed (no root)."
    else
        echo "Verdict: Bootloader is LOCKED. Use built-in Google DSU Loader only (safe, signed images)."
        echo "         Custom unsigned GSIs are blocked to prevent bootloops."
    fi
}

cmd_open_dsu() {
    require_device
    echo "Opening DSU Loader on your phone..."
    if ! "$ADB" shell am start -n com.android.settings/.development.DSULoader >/dev/null 2>&1; then
        echo "Direct launch restricted; opening Developer Options instead (scroll to DSU Loader)..."
        "$ADB" shell am start -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS >/dev/null 2>&1
    fi
}

cmd_return() {
    require_device
    echo "Disabling and removing any temporary DSU partition..."
    "$ADB" shell gsi_tool disable || true
    "$ADB" shell gsi_tool wipe || true
    echo "Done. Your primary Pixel OS is untouched."
}

cmd_install() {
    require_device
    local img="${1:-}"
    local userdata_gb="${2:-8}"
    if [ -z "$img" ] || [ ! -f "$img" ]; then
        echo "Error: provide a valid local .gz or .img file." >&2
        usage
        exit 1
    fi

    local flash_locked vboot
    flash_locked=$("$ADB" shell getprop ro.boot.flash.locked | tr -d '\r')
    vboot=$("$ADB" shell getprop ro.boot.verifiedbootstate | tr -d '\r')
    if [ "$flash_locked" != "0" ] && [ "$vboot" != "orange" ]; then
        echo "REFUSED FOR SAFETY: Bootloader is LOCKED (flash.locked=$flash_locked, verifiedboot=$vboot)." >&2
        echo "Booting a custom unsigned GSI on a locked Pixel fails Verified Boot and can cause a bootloop." >&2
        echo "Use 'scripts/pixel-dsu-helper.sh open-dsu' for official Google-signed DSU images instead." >&2
        exit 2
    fi

    local base remote sys_bytes ud_bytes
    base=$(basename "$img")
    remote="/storage/emulated/0/Download/$base"
    ud_bytes=$((userdata_gb * 1024 * 1024 * 1024))

    if [[ "$base" == *.gz ]]; then
        sys_bytes=$(gzip -l "$img" | awk 'NR==2 {print $2}')
    else
        sys_bytes=$(stat -f '%z' "$img" 2>/dev/null || stat -c '%s' "$img")
    fi

    echo "Pushing $base to $remote ..."
    "$ADB" push "$img" "$remote"
    echo "Starting non-root DSU install (system=$sys_bytes bytes, userdata=${userdata_gb} GB)..."
    "$ADB" shell am start-activity \
        -n com.android.dynsystem/com.android.dynsystem.VerificationActivity \
        -a android.os.image.action.START_INSTALL \
        -d "file://$remote" \
        --el KEY_SYSTEM_SIZE "$sys_bytes" \
        --el KEY_USERDATA_SIZE "$ud_bytes"
    echo "Check your phone screen to confirm the DSU install."
}

case "${1:-}" in
    status) cmd_status ;;
    open-dsu) cmd_open_dsu ;;
    return) cmd_return ;;
    install) shift; cmd_install "$@" ;;
    *) usage; exit 1 ;;
esac

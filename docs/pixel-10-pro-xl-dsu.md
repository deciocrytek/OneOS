# OneOS Pixel Edition (Non-Root DSU)

This fork adds **`OneOS Pixel`** (`app-android/pixel-dsu`) and a USB helper (`scripts/pixel-dsu-helper.sh`) designed for **Google Pixel 10 Pro XL** (and other modern Pixel / Android devices with Dynamic Partitions) **without root**.

## Why DSU instead of upstream OneOS's container switcher?

Upstream OneOS switches a **rooted Samsung Galaxy** by stopping One UI's `zygote`/`system_server`, setting SELinux to permissive, entering PID 1's mount namespace, and bind-mounting patched framework images as root. Android's security model prevents any unrooted app (and ADB/Shizuku) from doing that.

On an unrooted Pixel 10 Pro XL, Android's built-in **Dynamic System Updates (DSU)** is the official, non-root way to boot a temporary second Android system without wiping your primary OS.

## What works on a Locked vs. Unlocked Pixel 10 Pro XL

| Feature | Locked Bootloader (No Root) | Unlocked Bootloader (No Root) |
| --- | --- | --- |
| Built-in **Google DSU Loader** (official Google-signed AOSP GSI) | **Supported** | **Supported** |
| Custom / third-party Android GSI via DSU (ADB) | **Blocked for safety** (fails Verified Boot and risks a bootloop) | **Supported** |
| Return to normal Pixel OS without wiping data | Restart phone (or tap **Restart** / **Discard** in the DSU notification) | Restart phone (or tap **Restart** / **Discard** in the DSU notification) |

## Quick start on your Pixel 10 Pro XL

1. Install `OneOS-Pixel-DSU-1.0.0.apk` on your Pixel 10 Pro XL.
2. Open **OneOS Pixel** to check your phone's DSU readiness, free storage, and bootloader lock state.
3. Tap **Open About Phone** (if Developer Options is off) and tap **Build number** 7 times.
4. Return to **OneOS Pixel** and tap **Open DSU Loader** (scroll down to **DSU Loader** inside Developer Options).
5. Choose an official Google-signed GSI image, wait for the download notification, and tap **Restart**.
6. To come right back to your normal Pixel setup, pull down the notification shade and tap **Restart** (or **Discard** to reclaim the space).

## Building from source

```sh
cd app-android
./gradlew :pixel-dsu:testDebugUnitTest
./gradlew :pixel-dsu:assembleRelease
```

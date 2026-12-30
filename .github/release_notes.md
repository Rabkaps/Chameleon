# Chameleon v1.10.1 Release Notes

Chameleon v1.10.1 introduces a built-in GitHub Releases APK updater with automatic ABI matching, download progress, SHA-256 checksum verification, and silent daily update checks.

## What's New

### ⬆️ Built-In App Updater
* **Automatic ABI & Flavor Matching**: Automatically downloads the right APK (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`, or `universal`) matching your device and build flavor (`standard` vs `special`).
* **In-App Download & Progress**: Streams updates inside a Material 3 bottom sheet with live progress, file size, and cancellation support.
* **SHA-256 Verification & Safe Install**: Generates and publishes `SHA256SUMS.txt` on every release, verifies the downloaded APK checksum before launching Android's package installer via `FileProvider`, and cleans up cached APKs on next launch.
* **Silent Daily Checks & Controls**: Checks GitHub Releases once every 24h in the background (with **Auto-check for updates** toggle in Settings, manual **Check for Updates**, and **Skip version**).

---
Thank you for using Chameleon!

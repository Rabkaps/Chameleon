# Chameleon v1.10.2 Release Notes

Chameleon v1.10.2 hardens the built-in GitHub Releases APK updater to enforce stricter integrity and transport checks before installing updates.

## What's Changed

### 🔒 Updater Hardening
* **Fail-Closed SHA-256 Verification**: Refuses in-app updates if `SHA256SUMS.txt` or the matching APK checksum entry is missing, deleting the temporary file and surfacing the GitHub Releases fallback.
* **Download Size Validation**: Verifies the downloaded APK byte count matches the expected asset size before hashing.
* **HTTPS-Only Redirects**: Blocks non-HTTPS URLs and `http://` downgrades when following update and checksum redirects.

---
Thank you for using Chameleon!

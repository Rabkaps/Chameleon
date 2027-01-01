# Chameleon v1.11.0 Release Notes

Chameleon v1.11.0 adds optional **Shevery (ADB)** privilege integration (`Shevery-API 14.7.0`) for non-root power-user features—all 100% optional with graceful fallback when Shevery is not installed or running.

## What's Changed

### 🛠️ Shevery (ADB) Integration
* **Optional Privilege Bridge**: Connect to Shevery (`com.hamondev.shevery`) from the new **Shevery (ADB)** section in Settings using direct `argv` `execFast` calls and serialized `settings` writes.
* **Automatic Private DNS Conflict Mitigation**: Safely snapshots Android's `private_dns_mode` and `private_dns_specifier` when connecting, disables Private DNS to avoid port-853 conflicts, and restores your exact previous setting on disconnect, shutdown, or next launch. Includes a *Strict mode only* sub-toggle.
* **Non-VPN Global HTTP Proxy Mode**: Runs `sing-box` with only `mixed-in` (`127.0.0.1:<port>`, or `0.0.0.0:<port>` when LAN sharing is enabled) without occupying Android's single `VpnService` slot, letting you coexist with another VPN. Includes readiness probing before applying `http_proxy`, `:0` broadcast cleanup, `ACTION_SHUTDOWN` / `BOOT_COMPLETED` handling, startup recovery, and manual reset buttons.
* **Deep Network Diagnostics**: New diagnostics sheet (accessible from both Settings and the Logs toolbar) inspecting system proxy/Private DNS conflicts, active interfaces & MTU, `ip route` / `ip rule` policy routing, DNS resolver validation, local proxy/control ports, and active server censorship probes—with expandable raw output, 1-tap fixes, and copyable reports.
* **Bootstrap Deadlock Fix**: Pre-connect DoH resolution (`resolveDomainViaDoh`) now explicitly bypasses the system HTTP proxy (`Proxy.NO_PROXY`).

---
Thank you for using Chameleon!
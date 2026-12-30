# Chameleon v1.10.0 Release Notes

Chameleon v1.10.0 upgrades the VPN core to `sing-box-lx v1.14.11-lx.61`, adds built-in Cloudflare WARP MASQUE account building, introduces selectable multi-outbound Domain Routing Rules, and enables optimistic persistent DNS caching.

## What's New

### 🛡️ Core Upgrade (`sing-box-lx v1.14.11-lx.61`)
* **New `sing-box-lx` Core**: Migrated from `sing-box-extended` to `sing-box-lx v1.14.11-lx.61` with updated `libbox` 1.14 TUN/Command interfaces.
* **Schema & Protocol Alignment**: Updated `snell://` parsing to v4 schema, flattened AmneziaWG options onto top-level `wireguard` endpoints, removed deprecated `independent_cache` / `store_warp_config` fields, and removed the deprecated Telegram MTProxy feature.

### 🌐 Cloudflare WARP MASQUE
* **Built-in Account Registration**: Added EC P-256 SEC1 MASQUE registration with **Build & Save MASQUE Server** and **New Account** actions directly in the app.
* **Transport & SNI Controls**: Added selectable `Auto`, `HTTP/2`, and `HTTP/3` (`vhttp`) transport modes plus SNI presets (`chatgpt.com`, `chess.com`, `Default`).
* **Port Normalization Fix**: Normalized Cloudflare enrollment endpoints returning port `0` (e.g. `162.159.198.2:0`) to `:443`.

### 🧭 Selectable Domain Routing Rules
* **Multi-Rule Management**: Added a new two-tab **WARP & Domain Routing** sheet (accessible from both the Dashboard and **Settings → WARP & Domain Routing**).
* **Premade Templates & Custom Domains**: Includes ready-to-toggle templates for **Gemini & Google AI**, **OpenAI & Claude**, and **Streaming (Netflix / Spotify)**, plus full custom domain support.
* **5 Selectable Outbounds**: Route each rule independently through a **Custom Server**, **WARP MASQUE**, **WARP WireGuard**, **Direct**, or **Block**, with per-rule **Proxy** / **Direct** detour options.

### ⚡ DNS & Performance
* **Optimistic & Persistent DNS Caching**: Enabled `dns.optimistic` and `experimental.cache_file.store_dns` for instant repeat lookups and faster reconnects.
* **DNS & Gaming Mode Fixes**: Fixed direct DNS detour validation errors and ensured `dns-shecan` is included in gaming mode when Bypass Iran is enabled.

---
Thank you for using Chameleon!

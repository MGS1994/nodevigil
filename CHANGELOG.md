# Changelog

All notable changes to **NodeVigil** (formerly **Server Monitor**) are documented here.

## [5.1.3] - 2026-12-29
### Added & Improved
- **Optional Kernel Byte Counters Mode (`server_agent.py` `v5.1.3`, Android, `:8085`)**: Added a 3-way **`ntopng` | `Kernel` | `Off`** selector inside **Settings → Integrations → LAN Monitor** and the **Network Devices** Configure modal. Kernel mode uses lightweight Linux `iptables` (`NODEVIGIL_LAN`) counters + Pi-hole DHCP names with zero extra RAM, shows `ip_forward` / `iptables` status pills with a 1-tap setup command copy button, and reuses `lan_device_data_usage_daily`.
- **New Device Joined Alert (`server_agent.py`, Android)**: Added `known_lan_devices` tracking (silently seeds on first poll) and fires existing webhooks (`ntfy` / Telegram / Discord / Gotify) whenever a never-seen-before MAC joins the LAN. Toggleable via **New Device Joined Alert** in **Settings → Alerts & Webhooks**.
- **Per-Device 14-Day History & Custom Nicknames (`server_agent.py`, Android, `:8085`)**: Tapping any LAN device row opens an Obsidian **Device Detail** dialog with IP, MAC, Last Seen, a **Custom Nickname** editor (overrides both `ntopng` and Pi-hole DHCP names), and a 14-day stacked Download/Upload bar chart.
- **ISP Billing Cycle Start Day & 80% / 95% Cap Alerts (`server_agent.py`, Android, `:8085`)**: Configure your billing cycle start day (`1–28`) in **Set Limit** alongside your monthly GB cap. Totals and cycle labels reflect the active billing period, and webhook warnings fire once per cycle at **80%** and **95%**.
- **CI Auto-Release Tag Fix (`.github/workflows/ci-release.yml`)**: Removed `[skip ci]` from the bot's `chore: update server_agent.py.sig` commit and guarded `test-and-build` with `github.actor != 'github-actions[bot]'` so tag pushes on signed `main` commits automatically trigger releases without looping.

## [5.1.2] - 2026-12-29
### Added & Fixed
- **SQLite Daily Persistence for LAN Devices (`server_agent.py` `v5.1.2`)**: Added `lan_device_data_usage_daily` table (90-day retention, keyed by `(day, device_key)` using server local timezone e.g. IST) with restart-safe 60s delta recording and background polling so idle devices stay visible and totals survive `ntopng` restarts.
- **Tab-Specific Data Usage KPIs & Exact Byte Precision (`ServerModels.kt`, `HttpServerRepository.kt`, `OverviewTab.kt`, `:8085`)**: Switched **Today / 7 Days / Month** KPIs and legend to match the active tab (**Services** vs **LAN Devices**), added `formatLanBytes()` / upgraded `fmtDevBytes()` (`KB` / `MB` / `GB` — no more `0 MB` rounding), sorted LAN devices by total usage descending, and showed live speed inline (`• X.X Mbps`).
- **Complete Router / AP IP Filtering (`server_agent.py`)**: Automatically removes default gateway IPs (`ip route show default`, optional `excludedIps` in `ntopng_config.json`) and unnamed static `.254` AP nodes from LAN Devices while keeping named DHCP clients at `.254`.
- **Single-NIC Gateway Double-Count Fix (`server_agent.py`)**: Added `_adjust_gateway_net_deltas()` so forwarded LAN traffic on a single-NIC gateway (e.g. `eno1`) is not double-counted in `data_usage_daily`.
- **WoL Placeholder Wrap Fix (`ServerConfigSheet.kt`)**: Stacked **WoL MAC** and **Broadcast** fields vertically at full width and clamped `BentoField` placeholders to a single line with ellipsis overflow.
- **Automated CI Agent Signing (`.github/workflows/ci-release.yml`)**: Automatically signs `server-agent/server_agent.py.sig` using `AGENT_SIGNING_KEY_PEM` on non-PR runs (`chmod 600` + `if: always()` cleanup), verifies it strictly, and commits the refreshed `.sig` back to `main` (`[skip ci]`).

## [5.1.1] - 2026-12-27
### Fixed
- **Fixed Overlapping Rows on Settings Hub (`ServerConfigSheet.kt`)**: Wrapped `BentoGroup` `Surface` content in a vertical `Column` so grouped Settings rows stack cleanly without overlapping.
- **Restored Missing Settings Options (`ServerConfigSheet.kt`)**: Restored **Health & Resource Alerts** toggle (with immediate save) inside **Alerts & Webhooks**, **Telegram URL format hint** under Webhook URL, **Agent Capabilities** card + **Cleartext HTTP notice** + inline **Test Connection diagnostics** inside **Connection & Auth**, and **Server Agent Updates** card inside **App & Diagnostics**.

## [5.1.0] - 2026-12-27
### Added & Redesigned
- **7 Dedicated Obsidian Settings Sub-Pages From Scratch (`ServerConfigSheet.kt`)**: Completely rebuilt **Server Profiles**, **Connection & Auth**, **Integrations** (Uptime Kuma + `ntopng`), **Alerts & Webhooks** (with **`15m | 30m` Background Checks**, **Mute Alerts**, Quiet Hours, and Webhooks), **Backups & Recovery**, **Security & Appearance**, and **App & Diagnostics** — using soft `#161E30` borderless filled inputs, grouped `#101624` cards, and `BackHandler` so swipe-back always returns to the Settings Hub.
- **Test Connection Result on Hub + All Servers Grid Link**: Displays live latency/auth diagnostics right inside the Settings Hub Hero card and adds a direct **All Servers Grid →** shortcut inside **Server Profiles**.
- **Redesigned GPU Details Sheet & Compact CPU/Memory Rings (`ServerOverviewCard.kt`)**: Shrunk CPU/Memory rings (`74dp`) so CPU, Memory, GPU, and Network all fit cleanly above the fold, and replaced the plain GPU popup with an Obsidian **GPU Details** sheet.
- **Services Tab Search & Inline Filter Redesign (`ServicesTab.kt`)**: Replaced the separate filter-chip row with a unified `#121A2B` search bar featuring an inline **`[ All ▾ ]`** filter dropdown (with amber update indicator) and **`[ ⇅ ]`** sort icon, plus a clickable `Updates Ready` banner.
### Fixed
- **Prefer `ntopng` Custom Alias Over Pi-hole DHCP (`server_agent.py` `v5.1.0`)**: Devices renamed in `ntopng` (e.g., `iQOO neo 10`) now override generic Pi-hole DHCP hardware hostnames (`I2405`).

## [5.0.1] - 2026-12-27
### Fixed & Polished (Matching Obsidian Bento Mockups)
- **GPU Card Moved Right Under CPU & Memory (`ServerOverviewCard.kt`)**: Stacked the 16-bar illuminated GPU equalizer card directly below **CPU** and **Memory** rings (above **Network**).
- **Cleaned Storage Card (`ServerOverviewCard.kt`)**: Mapped raw `/dev/*` paths to clean labels (**`eMMC`**, **`NVMe`**, **`SATA`**, **`Cloud`**), replaced Material 3 `LinearProgressIndicator` (stop-dot artifact) with custom rounded capsule bars, and removed the redundant legacy S.M.A.R.T. list + Docker Images/Cleanup block underneath.
- **Side-by-Side `Data Usage` Card (`OverviewTab.kt`)**: Bold total & legend on the left paired with the 12-bar dark-track stacked **Sky Cyan / Soft Indigo** chart on the right.
- **Equal-Width `Uptime Kuma` Pills & Bolder `Network Devices` Bars (`OverviewTab.kt`)**: Side-by-side equal-width Kuma status pills (`● Name  XXms`) and `8dp` rounded split bars on `#1D2638` tracks for LAN devices.
- **Cleaner Top of Overview (`OverviewTab.kt`)**: Removed the `Mute Alerts` / `BG Checks` row from Overview and compared `agentOutdated` against minimum required agent `4.5.0` (no false green update banner on app-only bumps).

## [5.0.0] - 2026-12-27
### Redesigned (Obsidian Bento v5.0)
- **Settings Hub Full Obsidian Redesign (`ServerConfigSheet.kt`)**: Deep `#07090F` obsidian canvas, **Hero Server Status card** (`MGS`, URL, `● Online • Agent vX.Y.Z`, `Test Connection` + `Update Agent` pills), grouped inset frosted bento cards with **36dp tinted icon squircles**, inset hairline dividers, and inline status pills (`● Active`, `● On`, `Material You`).
- **16-Bar Illuminated GPU Equalizer Card (`OverviewTab.kt`)**: Replaced the plain progress bar and awkward chip underneath with a symmetrical **16-bar cyan/teal equalizer meter** and an inline **`N app(s) ›`** pill in the header opening a **GPU Details** sheet listing all attached/active containers.
- **3-Column Elevated Storage Sub-Cards (`ServerOverviewCard.kt`)**: Replaced stacked drive rows with 3 side-by-side frosted sub-cards (`/`, `drive1`, `cloud`), filesystem pills, bold `%`, thick glowing bars, total used/capacity headline, and a clickable **`● SMART Passed`** emerald pill.
- **Redesigned `Data Usage` Dialog (`OverviewTab.kt`)**: Frosted Obsidian modal with `Set Limit` pill, **3 KPI pills** (`Today` / `7 Days` / `Month`), Download/Upload legend, **`Services | LAN Devices`** segmented tabs, and proportional **Sky Cyan / Soft Indigo** split bars.
- **Horizontal `Uptime Kuma` Pills & 2-Column `Bookmarks` Grid (`OverviewTab.kt`, `BookmarksCard.kt`)**: Compact side-by-side status pills and quick-launch tiles keeping Overview calm and scannable.

## [4.5.0] - 2026-12-27
### Added & Redesigned
- **Full-Screen Categorized Settings Hub (Option A)**: Replaced the long scrollable Settings bottom sheet with a clean full-screen **Settings** hub featuring grouped bento rows (**Connection & Agent**, **Alerts & Webhooks**, **Backups & Recovery**, **Security & Appearance**, **About & App Updates**) and focused sub-pages with back navigation.
- **Compact `Customize Overview` Dialog with Presets**: Replaced the cluttered inline layout mode with a sleek **`Customize`** button under a `Modules` header, featuring **1-tap presets** (`Minimal`, `Homelab`, `Full`), compact single-line reorder rows (`↑` / `↓`), and **Show / Hide** switches.
### Fixed
- **`ntopng 7.0` Empty LAN Devices Fix (`server_agent.py`)**: Removed the incorrect `is_broadcast_domain` exclusion (in `ntopng 7.0`, `is_broadcast_domain` is `true` for real Layer 2 LAN clients like `I2405` and `Google TV`).
- **Cleaner Device Names (`server_agent.py`)**: Strips noisy mDNS/Cast UUID prefixes such as `$b6804cc0-... [Google TV]` → `Google TV`.
- **Cleaner Overview Preview**: Caps the **Network Devices (LAN)** Overview card to the top 6 devices to keep Overview scannable.

## [4.4.1] - 2026-12-27
### Fixed
- **`ntopng 7.0` Exact Field Parsing (`server_agent.py`)**: Fixed download bytes key (`bytes.recvd` instead of `rcvd`) so full device downloads show accurately in **Sky Cyan (`#38BDF8`)**, fixed live host throughput key (`thpt.bps`), and computed live **`LAN`** RX/TX Mbps from `interface/data.lua` `bytes_download` / `bytes_upload` deltas (falling back to `throughput_bps`).
- **Client LAN Devices Only Filter (`server_agent.py`)**: Excludes remote internet IPs (`is_localhost: false`, `dns.google`, CDNs), broadcast/multicast, Tailscale (`100.64.0.0/10`), and the host server's own IP so **Network Devices (LAN)** shows only your actual LAN client devices.

## [4.4.0] - 2026-12-27
### Added
- **LAN Network Devices & Real-Time Throughput (`ntopng` + Pi-hole DHCP)**:
  - Added optional `ntopng` integration (`GET/POST /api/ntopng/config`, `GET /api/network/devices`) supporting **API Token** (`Authorization: Token <TOKEN>`) or optional username/password, with secrets auto-masked in diagnostic logs.
  - Enriches device IPs/MACs with friendly hostnames from Pi-hole's `/etc/pihole/dhcp.leases` (local file or `docker exec pihole`), falling back gracefully to `ntopng`'s resolved name or IP.
  - Added a **`Server` | `LAN` toggle** inside the **Network** card (Android) and **Network Telemetry** card (`:8085` Command Deck) showing live network-wide `↓/↑ Mbps` and a **Top Live Devices** strip.
  - Added a draggable **Network Devices (LAN)** Overview tile (with **Configure / Clear** modal/dialog and Sky Cyan `#38BDF8` / Soft Indigo `#818CF8` split bars) and a **Network Devices** section inside **Data Usage Breakdown**.

## [4.3.2] - 2026-12-27
### Fixed & Improved
- **Per-Service Data Usage Recording (`server_agent.py`)**: Feed raw integer `rx_b, tx_b` counters from `get_stats_map()` directly into `_record_service_data_usage()` (and strip `↓`/`↑` arrows in `_parse_size_to_bytes()` fallback), fixing the bug where real container `netSummary` strings silently recorded `0` bytes.
- **Data Usage Chart Palette & 14-Day Layout (`:8085` + Android)**: Switched to **Sky Cyan (`#38BDF8`)** for Download and **Soft Indigo (`#818CF8`, matching the Memory gauge)** for Upload with subtle top-to-bottom opacity fade, always-14-day slot padding (so day 1 never stretches full-width), rounded pill caps, `2px` gap, faint gridlines, and tighter modal height.
- **Faster Live GPU Refresh (`server_agent.py`)**: Lowered `_GPU_CACHE` TTL from `5.0s` to `1.5s` so GPU updates on every 2s snapshot tick, and preferred Intel iGPU `gt_act_freq_mhz` with `gt_cur_freq_mhz` fallback.
- **GPU Active Services Detection (`:8085` + Android)**: Detects containers using the GPU via `/proc/<pid>/fd` + `/proc/<pid>/cgroup` + `/proc/<pid>/fdinfo` for **Intel/AMD** (`/dev/dri`, with `HostConfig.Devices` `passthrough` fallback for non-root agents) and `nvidia-smi --query-compute-apps` for **NVIDIA**, rendered as compact chips inside the **GPU** card and summary line in **Host → System**.

## [4.3.1] - 2026-12-26
### Added & Redesigned
- **Uptime Kuma API Key Mode (`GET /metrics`) & In-App `Configure` UI**: Paste an optional Uptime Kuma API key (reads `/metrics` via HTTP Basic Auth without needing a public status page) alongside existing Status Page slug mode, with clear HTTP `404`/`401` error messages and an in-app **Configure / Clear** button directly on Android's **Uptime Kuma** card and `:8085` modal.
- **Drag-and-Drop Editable Overview Tiles (Android + `:8085` Command Deck)**: Tap **Edit Layout** to enter edit mode, long-press & drag tiles directly into any order (native Compose drag gestures on Android + HTML5 drag-and-drop on `:8085`), hide/show tiles, and **Reset** anytime.
- **Enhanced Data Usage & Redesigned Bento Tile**: Added per-container SQLite tracking (`service_data_usage_daily`) with restart-safe deltas, a redesigned frosted Bento tile with a **14-day Download (cyan) vs. Upload (emerald) daily bar graph** (keeping live `↓/↑` Mbps strictly in the Network tile), and a tappable **Data Usage Breakdown** dialog/modal showing **Top Services**.
- **Modern Storage (Drives) Tile Redesign (Android + `:8085`)**: Individual rounded drive sub-cards with filesystem / `Cloud` pills, `used / total GB` + `free GB` readouts, and cyan/amber/rose threshold progress bars.
- **Auto-Detected GPU Utilization (`NVIDIA / AMD / Intel iGPU`)**: Auto-detects `nvidia-smi`, AMD sysfs, and Intel iGPU frequency fallback (auto-hides when no GPU is present) on **Overview**, **Host → System**, and `:8085`.
- **Bonus Fix**: Ensured `_check_alert_webhooks` runs when a webhook URL is saved only in `webhook_config.json` (even when `WEBHOOK_URL` env var is unset).

## [4.3.0] - 2026-12-26
### Added & Redesigned
- **Obsidian Command Deck Desktop Web UI (`:8085`)**: Full layout redesign with left sidebar navigation (collapsing cleanly on mobile), sharper frosted Bento cards, crisp inline SVG icons, and **collapsible Compose Stack Groups** with stack-level **Start / Restart / Stop / Update Stack** controls.
- **Monthly Server Data Usage & ISP Cap Tracker (`GET /api/network/usage`, `POST /api/network/usage/config`)**: Persists cumulative `RX`/`TX` bytes daily in SQLite (`data_usage_daily`) across reboots with **Today / 7d / Monthly** totals and an optional GB cap bar on both Android **Overview** and `:8085` Command Deck.
- **Crash-Loop Detection (`restartCount` / `crashLoop`)**: Flags containers repeatedly restarting with a **`Crash Loop (N×)`** badge, 1-tap **Rollback**, and webhook alert.
- **Redacted Diagnostic Log Export (`GET /api/diagnostics/logs`)**: 1-click download of recent agent logs with tokens and passwords automatically masked.
- **Optional Uptime Kuma Integration (`GET/POST /api/kuma/config`, `GET /api/kuma/status`)**: Read-only `/api/status-page/<slug>` integration displaying external monitors, latency, and 24h uptime % alongside built-in bookmark probes.
- **CI Hygiene**: Upgraded `actions/setup-java@v4` → `v5`.

## [4.2.9] - 2026-12-25
### Fixed
- **Automatic Push Webhooks Using In-App Saved URL (`server_agent.py`)**: Fixed `_emit_webhook_with_cooldown` and `send_push_webhook` to read the webhook URL saved in **Server Settings** (`webhook_config.json`) in addition to `WEBHOOK_URL` from `agent.env`. Automatic CPU, Memory, Disk, OOM, Update, S.M.A.R.T., Bookmark Probe, and Power alerts now deliver reliably even when configured only inside the app.

## [4.2.8] - 2026-12-22
### Fixed
- **Reliable `:latest` Update Detection (`server_agent.py`)**: Raised `docker manifest inspect -v` timeout (`10s` → `25s`) and `docker image inspect` timeout (`5s` → `10s`), stopped caching failed/timed-out checks for 15 minutes (60s retry backoff instead), and added warning logs when manifest inspection fails.

## [4.2.7] - 2026-12-22
### Fixed
- **`lscr.io` & 4-Part `*arr` / LinuxServer.io Update Detection (`server_agent.py`)**: Mapped `lscr.io/linuxserver/*` mirrors to Docker Hub (`linuxserver/*`), expanded semver tag matching to 4-part versions with optional `-lsNNN` suffixes (e.g. `3.1.0.5799-ls170` → `3.2.1.5871-ls172`), and increased tag scan depth (`page_size=100`) so pinned CasaOS apps like **Prowlarr**, **Sonarr**, and **Radarr** report updates immediately.
- **Crisp Server Power Icons (Android & Desktop Web UI)**: Replaced Unicode `⏻` (missing-glyph box on Android) and `↻` with Material/vector icons (`ic_power_settings_new`, `Icons.Default.Refresh`) in **Host → System** and inline SVGs on the `:8085` Desktop Web UI.

## [4.2.6] - 2026-12-21
### Added
- **Per-Service "Open In App" (Native Homelab Clients)**: Choose between **Browser (URL)** or a native Android app per service in **Service Detail** — auto-detecting **NotJustFin** (`com.notjustfin.android`), **ArrDock** (`io.github.arrdock`), **Jellyfin**, **Findroid**, **Streamyfin**, **Audiobookshelf**, **Immich**, **Home Assistant**, **Nextcloud**, and **Bitwarden/Vaultwarden**, plus a **Choose Any Installed App** picker with automatic URL fallback.
- **Server Reboot & Shutdown (`ALLOW_POWER=false` by default)**: Added `POST /api/host/power` (`reboot` / `shutdown`) with `READ_ONLY` block, audit log, push webhook alert, 1.5s delay after `202 Accepted`, narrow `sudoers` setup hint, and two-step confirmation dialogs on Android **Host → System** and Desktop Web UI (`:8085`).

## [4.2.5] - 2026-12-20
### Added
- **Built-In Uptime Probes (No Uptime Kuma Required)**: `server_agent.py` now checks all saved **Homelab Bookmarks** every 60 seconds in the background using stdlib HTTP/HTTPS probes, storing latency (`ms`), status code, and up/down state in SQLite (`probe_history`, 7-day retention).
- **24h Uptime % & Down/Recovery Alerts (`GET /api/probes`)**: Computes 24-hour uptime percentage and fires existing push webhooks (`ntfy` / Discord / Gotify / Telegram) after 2 consecutive failures and again on recovery.
- **Live Status Badges on Android & Desktop Web UI (`:8085`)**: Displays green/red dots, response latency (`XXms`), and 24h uptime % directly on **Homelab Bookmarks** cards.

## [4.2.4] - 2026-12-20
### Added & Improved
- **Desktop Web UI (`:8085`) PWA Support (`GET /manifest.json`, `GET /icon.svg`)**: Install `http://<server>:8085` as a standalone desktop app window on Windows, Linux, and macOS (Chrome, Edge, Brave).
- **Web UI Services Filter Chips & Resource Limits**: Added `All / Running / Stopped / Updates` filter chips, `⚠ Unlimited RAM` warning badge, custom `UI ↗` URL support, and a **Limits** modal (`POST /api/services/<id>/limits`).
- **Web UI Multi-Logs Live Tail & Export**: Added **Live/Pause** auto-tail, **Word Wrap** toggle, and **Download `.txt`** export.
- **Web UI Backup Manager & Webhook Settings Modals**: Manage `/config` snapshots (`GET /api/backups`, `run-pinned`, `delete`) and configure/test push webhooks (`GET/POST /api/webhooks/config`) directly from a desktop browser.
- **Web UI Top Disk Consumers & Operation Progress Banner**: Added on-demand folder size scanning (`GET /api/host/disk-usage`) in **Host & S.M.A.R.T.**, live `/api/jobs/latest` progress banner, and keyboard shortcuts (`1`–`4`, `/`, `r`, `Esc`).

## [4.2.3] - 2026-12-20
### Added & Improved
- **Android App Shortcuts**: Long-press the **NodeVigil** launcher icon to jump straight to **Services**, **Host & S.M.A.R.T.**, or **All Servers Grid**.
- **Wake-on-LAN in All Servers Grid**: Added a 1-tap **Wake** button directly on offline server cards that have a saved `wolMac`.
- **Container Resource Limits & Restart Policy (`POST /api/services/<id>/limits`)**: View and update memory limits and restart policies (`unless-stopped`, `always`, `on-failure`, `no`) in **Service Detail**, with an `⚠ Unlimited RAM` warning badge.
- **Top Disk Consumers (`GET /api/host/disk-usage`)**: On-demand folder size breakdown (`/var/lib/docker`, `/var/log`, `/opt`, `/home`, `/DATA`, `/mnt`, `/tmp`) in **Host → System**.
- **Severity Filters & Search in `systemd` Logs**: Shared `ALL / WARN+ / ERR` filtering, search, and share support in `systemd` unit logs.

## [4.2.2] - 2026-12-18
### Added & Improved
- **Central Backup Manager (`GET /api/backups`, `POST /api/backups/delete`, `POST /api/backups/run-pinned`)**: View all `/config` `.tar.gz` snapshots across services, total disk size, and run **Backup All Pinned**, **Restore**, or **Delete** from **Server Settings → Manage All Backups**.
- **Quiet Hours for Alerts**: Mute routine alerts overnight (e.g. `22–06`, `23–07`, `00–08`) in **Server Settings**, with an optional bypass for critical `OOMKilled` / offline / SMART alerts.
- **Adaptive 2-Column Bento Layout**: Services automatically switch to a responsive 2-column grid on tablets, foldables, and landscape screens (`>= 720dp`).
- **Container Exec Copy Output & Telegram Hint Polish**: Added a 1-tap **Copy Output** button under Exec terminal output and clarified the Telegram webhook URL hint (*no `<` `>` brackets*).

## [4.2.1] - 2026-12-18
### Added & Improved
- **Obsidian Bento Desktop Web UI + Live SSE (`GET /api/events`)**: Upgraded the Desktop Web UI to match the Android app's `#07090F` frosted Bento theme with SVG radial gauges, live area sparklines, `Live / 1h / 24h / 7d` history, Storage drive bars, branded service cards, and real-time SSE streaming.
- **Custom `UI ↗` URL Overrides per Service**: Set custom reverse-proxy or Tailscale HTTPS URLs for any container right inside **Service Detail**.
- **1-Tap Auto-Rollback (`POST /api/services/<id>/rollback`)**: Tracks the pre-update image ID & `/config` backup before updating so you can roll back in 1 tap from Service Detail or the Web UI.
- **OS Security Updates & "Reboot Required" Badge**: Displays pending `apt` updates and `/var/run/reboot-required` on Android **Host → System** and the Desktop Web UI Overview.

## [4.2.0] - 2026-12-17
### Added & Improved
- **Desktop Web UI Stack Deploy & Compose / `.env` Editor**: Added **`+ Deploy Stack`** and an interactive **`compose.yaml` + `.env` Editor** with **Save & Apply (`up -d`)** directly inside the Desktop Web UI (`GET /`), and fixed the `/api/stacks/<project>/compose` endpoint path.
- **Home-Screen Widget Multi-Server Polish**: Tapping the server name on the NodeVigil home-screen widget now opens the app directly into the **All Servers Grid** when multiple server profiles are configured.
- **Code Cleanup Phase 2 & Expanded Android Tests**: Extracted `MultiServerGridFetcher.kt` (parallelizing multi-server grid polling) and added unit tests for `SnapshotJsonParser` (`SnapshotJsonParserTest.kt`).

## [4.1.1] - 2026-12-14
### Fixed & Added
- **Fix False `New image` on `ghcr.io` / OCI Index Images**: `check_image_update` now checks `local_image_id` (`config.digest`) alongside `RepoDigests`, eliminating repeated false update alerts on GHCR images such as Audiobookshelf.
- **Telegram Push Webhooks & In-App Webhook Config**: Auto-detects `api.telegram.org/bot.../sendMessage?chat_id=...` alongside ntfy, Discord, and Gotify, with **Save Webhook** + custom CPU/RAM/Disk thresholds, update alerts, and backup-failure alerts right inside **Server Settings**.
- **Manual "Update Server Agent Now" in Server Settings**: Pull signed `server_agent.py` updates anytime in 1 tap—even when the app and agent share the same version.
- **Live Streaming Multi-Container Logs & Desktop Web UI Polish**: Added Live/Pause streaming in `MultiLogsDialog`, fixed Web UI Multi-Logs (`r.logs`), and added auto-refresh selector, Compose YAML viewer, `systemd` units, and **Tailscale Mesh Peers** to both the Desktop Web UI and Android **Host → Tools**.
- **Code Modularization**: Extracted `SnapshotJsonParser.kt`, `OverviewTab.kt`, and `ServicesTab.kt` for cleaner maintainability.

## [4.1.0] - 2026-12-14
### Added
- **NodeVigil Web UI (Desktop Browser for Windows / Linux / macOS)**: `server_agent.py` now serves an Obsidian Bento Web Dashboard directly at `GET /` (e.g. `http://<server>:8085`), protected by your existing `API_TOKEN` in `localStorage`—with live Host Telemetry, Container controls (Start / Stop / Restart / Update), Custom Bookmarks, and Combined Multi-Container Logs.
- **Custom Homelab Bookmarks (Homepage Parity)**: Pin non-Docker links (Router, Proxmox, NAS, CasaOS) via `GET/POST /api/bookmarks` synced between the Android **Overview** tab (`BookmarksCard`) and the Desktop Web UI.
- **Combined Multi-Container Log Feed (Dozzle Parity)**: Inspect logs from multiple containers side-by-side in **Services → Multi-Logs** (`MultiLogsDialog`) and the Desktop Web UI **Multi-Logs** tab, with live `ALL` / `WARN+` / `ERR` severity filtering and search.

## [4.0.1] - 2026-12-14
### Fixed & Cleaned Up
- **Clean `install.sh` Paths for Fresh vs. Existing Installs**: Fresh installs now cleanly use `~/nodevigil`, `/etc/nodevigil/agent.env`, `nodevigil-agent.service` (`Description=NodeVigil Docker Agent`), and `-subj "/CN=nodevigil-agent"`, while existing `Server Monitor` setups (`~/server-monitor`, `/etc/server-monitor/agent.env`, `server-monitor-agent.service`) are automatically detected and upgraded in place.
- **Full `io.github.mgs1994.nodevigil` Namespace & Package Refactor**: Refactored `namespace`, Kotlin source folders, `Theme.NodeVigil`, `NodeVigilWidgetProvider`, `@xml/nodevigil_widget_info`, `proguard-rules.pro`, and `AppUpdater` prefs (`nodevigil_updater`) while keeping user profile/history storage intact. *(If you already placed the home-screen widget on `v4.0.0`, re-add it once after updating.)*
- **Updated Docs & Hints**: Synced `README.md` upgrade/uninstall commands and in-app UFW/Stack hints to `nodevigil-agent`.

## [4.0.0] - 2026-12-14
### Added & Rebranded
- **Rebranded to NodeVigil (`io.github.mgs1994.nodevigil`)**: Unified F-Droid-ready package ID across flavors, new Obsidian (`#07090F`) cyan-emerald status ring & pulse launcher icon, updated widget/Quick Settings tile/notification branding, and backward-compatible `/etc/nodevigil/agent.env` → `/etc/server-monitor/agent.env` fallback on the Linux agent.
- **Encrypted Profile Export/Import (`NV1`)**: Passphrase-encrypted AES-256-GCM export/import for migrating server profiles, tokens, and SSH configs safely (backward-compatible with plain JSON).
- **25 Homelab Presets & Beginner-Friendly Quick Form**: Expanded presets with search & category filters (*Monitoring*, *Network*, *Media*, *Productivity*), plain-English Port/Volume helpers, 1-tap `+ TZ=UTC` / `+ PUID/PGID=1000` chips, and live YAML preview.
- **30+ Homelab App Icons & Plain-English Crash Hints**: Expanded `ServiceBrandBadge` to 30+ homelab apps and surfaced clear exit-code explanations (`137 = Out of Memory`, `127 = Binary not found`, etc.) on stopped containers.
- **Scheduled Automated `/config` Backups**: Added `/api/backups/schedule` and a Settings toggle for automated 12h / Daily / 72h backups of pinned/starred services (respecting `BACKUP_RETENTION_COUNT=5`).
- **Beginner Connection Diagnostics Tips**: Added actionable UFW (`8085/tcp`), Tailscale, and `--qr` token hints in Test Connection & Latency.

## [3.1.1] - 2026-12-10
### Fixed & Added
- **Connection Diagnostics & Health Probe Fix**: Added `GET /api/health` to `server_agent.py` and `/api/status` fallback in `HttpServerRepository` so **Test Connection & Latency** and probe-before-flip fallback work seamlessly on both `v3.1.0` and `v3.1.1+` agents.
- **Automated CI Signature Check**: Added CI verification of `server_agent.py.sig` against `server_agent.py` so self-updates are always validly signed.
- **Accurate `1h` / `24h` / `7d` Network History (`Avg + Peak`)**: Displays historical `RX Avg` / `TX Avg` in the Network card header and true `Peak` from `netInPeak` / `netOutPeak`, keeping 2-second Live samples separate from server-aggregated history.
- **WorkManager Background Job Notifications & Recovery**: Schedules `JobWatcherWorker` when Update / Deploy / Remove / Cleanup starts so notifications fire even when minimized or swiped closed, plus `GET /api/jobs/latest` recovery on reopen.
- **Dynamic Inactivity-Based `docker pull` Timeout**: Replaced fixed `180s` timeouts on `docker compose pull` and Watchtower with a streaming inactivity timeout that resets on every progress line, preventing mid-download timeouts on multi-GB images.
- **Per-Service Storage Breakdown & Clean Logs**: Shows image, writable layer, and `/config` data size under `Network I/O` in Service Detail, and strips raw ANSI color codes from `Recent Logs` and `Full Logs`.
- **Fresh-Launch App Update Pop-Up**: Automatically checks GitHub Releases on every fresh app launch (with **Later** and **Skip** options) so newly published APKs surface immediately.

## [3.1.0] - 2026-12-10
### Added & Improved
- **Reliable Container Updates (CasaOS, Compose & Standalone)**: Smart `/config` backup exclusions (`cache`, `transcodes`, `*.log`), root-owned Docker tar fallback, `600s` pull/update timeouts, Watchtower pre-pull, full async job error logging, and `GET /api/jobs/latest` recovery.
- **SSE Minimize Crash Fix & Background Notifications**: Wrapped `streamJobProgress` cleanly with `.catch` and foreground `GET /api/jobs/<id>` recovery, plus local Android notifications when an update/deploy finishes while the app is minimized.
- **Frosted Snackbar Styling, Clean Version Labels & Probe-Before-Flip**: Styled `SnackbarHost` to match the frosted glass UI, formatted non-numeric tags cleanly (`New image`, `latest` instead of `vnew-image`/`vlatest`), and probed `/api/health` before flipping `activeBaseUrl`.
- **1-Tap Connection & Latency Diagnostics**: Test LAN vs. Tailscale reachability, latency (ms), Bearer token validity, and Agent version directly from Server Settings.
- **Multi-Server Summary Grid**: Added an **All Servers Grid** view to monitor CPU, RAM, disk, and online status across all saved server profiles at a glance.
- **Agent Push Webhooks (`ntfy` / Gotify / Discord)**: Added configurable webhook alerts in `server_agent.py` for container crashes, disk full, and S.M.A.R.T. wear/temp spikes, plus a **Send Test Alert** button in Settings.
- **`.env` Editor & `docker run` → Compose Converter**: Edit `.env` alongside `compose.yaml` (`GET/POST /api/stacks/<project>/env` with `.env.bak` backup) and convert pasted `docker run` commands directly into `compose.yaml` in `+ Stack`.
- **Android Quick Settings Tile**: Added a Quick Settings tile (`ServerTileService`) for instant server status & 1-tap launch.

## [3.0.1] - 2026-12-09
### Fixed & Improved
- **Animated Disk Cleanup Progress & Summary**: Streams cleanup progress into `OperationProgressCard` showing what was cleaned and space freed (no raw `sha256` hash dump).
- **Direct Deep-Link to Host `SMART & Units`**: Tapping **Details →** on Overview's S.M.A.R.T. card opens the `SMART & Units` sub-tab directly.
- **Auto-Scroll to Operation Progress**: Starting an Update, Deploy, Remove, or Cleanup job automatically switches to the tab and scrolls smoothly to `OperationProgressCard`.
- **Root-Owned Stack Data Cleanup**: Removing a service with `Also delete app data` falls back to scoped Docker cleanup if root-owned files cause `PermissionError`.
- **Broader Backup Mount Detection**: Detects `/DATA/` (CasaOS), `:ro` config/HTML mounts, and stack directories so services like `nginx` offer `/config` backup before updating.
- **`install.sh` Custom Env Preservation**: Keeps `ALLOW_STACK_DEPLOY`, `ALLOW_EXEC`, `STACKS_DIR`, and custom env vars intact when updating the agent.
- **Silent Fallback & HTTP Error Clarity**: `HttpServerRepository` no longer masks `4xx`/`5xx` server responses or transient SSE reconnects with fallback IP timeout toasts.

## [3.0.0] - 2026-12-09
### Added & Redesigned
- **Unified Frosted Top Bar & Floating Pill Design**: Top App Bar redesigned as a matching frosted header with live server health dot, route selector, and circular Settings/Refresh buttons.
- **Silent LAN / Tailscale Switching**: `observeSnapshots()` now follows `activeBaseUrl` and switches silently across fallback URLs without flashing stale timeout toasts.
- **Overview + Storage & S.M.A.R.T.**: Storage & S.M.A.R.T. Drive Health moved directly onto Overview; Overview tiles (`Updates`, `Containers`, `Top Consumer`, `Storage`) are now tappable drill-downs.
- **Docker Tab Overhaul**: Matches the frosted 2-row header and `20dp` card style of Services, with an **`Unused only`** filter chip and compact **`Cleanup`** action.
- **Services Polish**: Distinct **Check Updates** icon (replacing duplicate `↻`) and clickable on-card **`↑ Update`** / **`Restarting`** pills.
- **Remove Service + Backup & Data Cleanup**: Remove dialog adds `Backup /config before deleting` and `Also delete app data & Compose stack` (safely scoped to `STACKS_DIR`), streamed via `OperationProgressCard`.
- **Smart Presets & Agent Capabilities**: `+ Stack` Presets hide/badge already-running apps (`✓ Installed`), warn with a copyable command if `ALLOW_STACK_DEPLOY` is off, and Settings displays live **Agent Capabilities**.

## [2.13.0] - 2026-12-09
### Added & Improved
- **Live Step-by-Step Progress (Updates & New Stacks)**: Real-time SSE job progress card (`Backup /config` → `Pull image` → `Recreate/Start` → `Verify health`) with animated progress bar and error recovery (`Edit & Retry` / `Retry` / `View Logs`).
- **Real App Icons & Capitalized Service Names**: Bundled crisp vector brand icons (Sonarr, Radarr, Prowlarr, Jellyfin, qBittorrent, Pi-hole, Uptime Kuma, Redis, MariaDB, Nginx, Vaultwarden, Portainer) and smart title-case formatting (`Sonarr`, `Uptime Kuma`, `Pi-hole`).
- **Automatic Port Conflict Detection**: Agent reports bound host ports (`/api/ports/used` & snapshot) and `+ Stack` warns when a port is in use with a 1-tap `Use <free port>` suggestion.
- **Redesigned Services Header**: Clean 2-row header with compact `+` & `↻` icon buttons and a contextual `Update All` banner when updates are ready.

## [2.12.0] - 2026-12-09
### Added
- **Deploy New Stack & Service Wizard (`+ Stack`)**: Deploy new Docker Compose stacks directly from the Services tab using **Quick Form**, **Homelab App Presets** (Uptime Kuma, Vaultwarden, Pi-hole, Jellyfin, Nginx), or raw **YAML**.
- **Security Guardrails (`ALLOW_STACK_DEPLOY=false` by default)**: Stack deployment is opt-in via `/etc/server-monitor/agent.env`, enforces `realpath` containment inside `STACKS_DIR`, validates syntax with `docker compose config -q`, and blocks dangerous directives (`privileged: true`, host namespaces, `SYS_ADMIN`/`ALL`, and sensitive host mounts).

## [2.11.0] - 2026-12-09
### Added
- **Versioned `/config` Backups & Retention**: Timestamped `<service>-<YYYYMMDD-HHMMSS>.tar.gz` archives with automatic `BACKUP_RETENTION_COUNT` (default `5`) pruning and snapshot selection in the Restore dialog.
- **`compose.yaml` Viewer & Safe Editor**: Inspect and edit `docker-compose.yml` from Compose stack headers with `docker compose config -q` syntax validation, `.bak` backup, and optional `up -d` apply.
- **Major-Version Tag Detection & Safe Upgrade**: Detects major-version Docker Hub tag shifts (e.g., `uptime-kuma:latest` on `1.x` while `:2` exists), displays an amber `⚠ Major :<tag>` pill (excluded from `Update All`), and provides a confirmed **Backup & Switch** flow.

## [2.10.0] - 2026-12-07
### Added
- **Live Streaming Container Logs (`docker logs -f`)**: New SSE endpoint `GET /api/services/<id>/logs/stream` in `server_agent.py` and a **Stream / ● Live** toggle in `ServiceLogsDialog` for real-time container log tailing.
- **First-Run Onboarding**: Clean welcome dialog guiding new users to connect via **Server Agent (QR/URL)**, **Agentless SSH (TOFU)**, or **Demo Mode**.
- **Material You Dynamic Colors & Predictive Back**: Added optional **Dynamic Colors** toggle in Server Settings and enabled `android:enableOnBackInvokedCallback="true"`.
- **Visual Consistency Pass**: Unified frosted-glass bento containers across Settings & Log dialogs in Light and Dark Mode.

## [2.9.0] - 2026-12-07
### Added & Fixed
- **Accurate `24h` & `7d` Network History**: `server_agent.py` now records 60-second RX/TX byte-delta averages and uses SQL `AVG`/`MAX` bucket aggregation instead of stride slicing.
- **HTTPS Self-Signed TOFU Certificate Pinning**: Added `HttpTlsKeyStore` (`EncryptedSharedPreferences`) and `X509ExtendedTrustManager` TOFU pinning with a **TLS Certificate Changed** warning dialog.
- **1-Tap Bearer Token Rotation**: Added `POST /api/agent/rotate-token` and **Rotate Agent Bearer Token** in Server Settings.

## [2.8.0] - 2026-12-04
### Security
- **Opt-In Container Shell (`ALLOW_EXEC=true`)** with in-app command confirmation dialog.
- **Per-IP Auth Rate Limiting (`429` cooldown)** and `_redact_secrets()` in agent audit logs.
- **Connection Exposure Badge & LAN HTTP Warning** (`SSH (TOFU)`, `Agent • HTTPS`, `Agent • Tailscale`, `Agent • LAN HTTP`).

## [2.7.0] - 2026-12-02
- **Hybrid Services UI**, **fail-closed auth**, **removed debug signing fallback**, **transactional Tar-Slip-safe backup restore**, **ECDSA-signed agent updates**, and **security regression tests**.

## [2.2.0] - 2026-11-30
### Added
- **Permanent Release Signing + `SHA256SUMS.txt`**: Signed with a dedicated release keystore (no longer debug-signed) with verifiable SHA-256 checksums attached to releases.
- **Automatic In-App Update Pop-Up**: Silently checks GitHub `releases/latest` on launch (every 12h in the `github` flavor) and pops up a **What's New** dialog with **Download & Install** and **Later**.
- **More Overview Bento Tiles**: Added **Containers** (`up / total`, connection mode, clickable `N updates` pill) and **Top Consumer** (highest CPU/RAM container) tiles.
- **Google Play Store Prep (`play` flavor + `PRIVACY_POLICY.md`)**: Dedicated `play` flavor stripping `REQUEST_INSTALL_PACKAGES` and GitHub self-update, plus a full Privacy Policy.
- **Widget Polish & Lock Screen (`keyguard`) Support**: Added `home_screen|keyguard` widget category and threshold color-coding on widget CPU/RAM/Disk metrics.

### Fixed
- **Saved Server Profile Editing**: Editing an existing profile's name, URL, fallback URL, or token now updates that profile in-place instead of creating duplicates or ignoring changes.

## [2.1.0] - 2026-11-29
### Added
- **Responsive Bento Home Screen Widget (`4×1`, `4×2` Default, `4×3`)**: Homelab Dark widget with live CPU + temp, RAM, Disk mini progress bars, Network RX/TX, running/updates pills, pinned services strip (`4×3`), and 1-tap Refresh (`↻`).
- **Smart LAN-to-Tailscale Auto-Failover**: Configure an optional Fallback URL per server profile (e.g. Tailscale `100.x.x.x:8085`) for seamless switching when leaving home Wi-Fi.
- **OOMKilled & Exit Code Badges**: Highlights containers killed by the Linux OOM killer (`OOM Killed`) or exiting with non-zero exit codes directly on service cards.
- **Lifecycle-Aware SSE**: Automatically pauses the `/api/events` SSE stream when the app goes to the background and resumes on foreground.
- **`HOST` Interface Binding & `docker` Group Pre-Flight**: Bind `server_agent.py` to a specific interface (`HOST=100.x.x.x` or `127.0.0.1`), and warn in `install.sh` if the user is not yet in the `docker` group.
- **Safer Agent Self-Update**: Saves `server_agent.py.bak` before atomic `os.replace` and exits cleanly under `systemd` (`Restart=always`).

## [2.0.0] - 2026-11-29
### Added
- **Homelab Dark Bento UI & 4-Tab Navigation**: Dedicated **Overview**, **Services**, **Docker**, and **Host** tabs, circular CPU/Memory arc gauges, and tabular numerals (`tnum`).
- **Compact Service Cards + 1-Tap Inline Action Pills**: Service monogram badges, 2-line telemetry, ★ Pin & `↑`/`↓` reorder, and slim `30dp` inline action pills.
- **Top-Bar Server Switcher Pill** & **Terminal / Live-Tail Log Upgrades**.
- **SSH Private Key Auth** (Ed25519 / RSA + passphrase) in Agentless SSH mode.
- **1-Tap Agent Self-Update (`POST /api/agent/self-update`)** & **Token-Safe `install.sh`**.

## [1.5.0] - 2026-11-29
- Pin / Favorite & Sort Filter for services, Docker Resources Manager (Images/Volumes/Networks + `docker rm`), Interactive Container Shell (`docker exec`), and Agentless SSH Mode.

## [1.4.0] - 2026-11-28
- Adaptive App Icon, Pinned-Tag Version Checking (with writable Compose tag bumping), and Configurable Refresh Interval (`2s`–`1m`).

## [1.3.0] - 2026-11-28
- Stop button (`docker stop`), Per-Service Network I/O, Combined Multi-Drive Disk Bar (tap to expand), System & CPU Info, Redesigned Host Tools, Pre-Update Backup & Restore, and In-App APK Self-Update.

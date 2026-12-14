# NodeVigil (Android + Docker Agent)

[![Release](https://img.shields.io/github/v/release/MGS1994/nodevigil)](https://github.com/MGS1994/nodevigil/releases/latest)
[![License](https://img.shields.io/github/license/MGS1994/nodevigil)](LICENSE)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84)
![Python](https://img.shields.io/badge/Agent-Python%203.8%2B%20(Zero%20Deps)-3776AB)

**Stop juggling Portainer, Grafana, and SSH on a 6-inch screen.**

| Before | After (NodeVigil) |
| --- | --- |
| Opening 3 browser tabs + Termius just to check CPU, container updates, and logs | **One native Obsidian Bento cockpit** with live gauges, `1h`/`24h`/`7d` history, S.M.A.R.T. health, and 1-tap container updates |
| Guessing why a container crashed or if a host port is already taken | **Plain-English crash hints** (`137 = OOM`), live port-conflict auto-fix, and 25 one-tap homelab presets |
| Worrying an update will break `/config` | **Automatic `/config` snapshots** verified with `tar`, scheduled backups, and 1-tap restore |

## Screenshots

| Overview (Bento Gauges & Network) | Storage & S.M.A.R.T. Health | Services (Branded Icons & Actions) |
| :---: | :---: | :---: |
| <img src="docs/screenshots/dashboard.jpg" width="210" alt="Overview Dashboard" /> | <img src="docs/screenshots/overview-smart.jpg" width="210" alt="Storage and SMART Health" /> | <img src="docs/screenshots/services.jpg" width="210" alt="Services" /> |

## Download

Grab the latest pre-built Android APK (`nodevigil-v*.apk`) and `server_agent.py` from **[GitHub Releases](https://github.com/MGS1994/nodevigil/releases/latest)**.

> **Migrating from Server Monitor (`v3.x`)?** `v4.0.0` switches to the permanent package ID `io.github.mgs1994.nodevigil` (F-Droid ready), so **NodeVigil** installs cleanly side-by-side. Export your encrypted backup in Settings (or scan `server_agent.py --qr`) before uninstalling the old app.

## Privacy & Security

Read the full **[Privacy Policy](PRIVACY_POLICY.md)**. Before installing, here is exactly what **NodeVigil** does with your data:

- **Zero Telemetry or Tracking:** The app contains **no** analytics, ads, crash trackers, or developer-hosted servers.
- **100% Local Encrypted Storage:** Server URLs, bearer tokens, SSH passwords/private keys, profiles, and metrics history stay strictly on your phone (encrypted via Android `EncryptedSharedPreferences` AES-256-GCM and a local Room SQLite database).
- **Direct Connections Only:** The app communicates **only** with the server IP/URL or SSH host you configure (plus optional read-only checks to `api.github.com` in the GitHub APK build for new releases).
- **Verifiable Releases:** Official GitHub APKs are signed with a dedicated release keystore and ship with `SHA256SUMS.txt`.

## Requirements

- **Android:** Android 8.0+ (API 26+)
- **Linux Docker Host:** Python 3.8+, Docker CLI, and your user in the `docker` group (`sudo usermod -aG docker $USER`)
- **Why does `server_agent.py` run natively on the host?** Running directly on the host lets the agent read `/proc` CPU/RAM/network stats, mounted local/cloud drives, `tailscale status`, and `docker compose` files without extra container privileges (or you can skip the agent completely and use **Agentless SSH Mode**).

## Choose Your Connection Mode

| Feature | Server Agent (`server_agent.py`) | Agentless SSH |
| --- | :---: | :---: |
| Live Dashboard, CPU/RAM/Disk & Controls | Yes | Yes |
| Container Logs, Inspector, `docker exec` & Resources | Yes | Yes |
| Real-Time SSE Streaming | Yes | Polling (`2s`–`1m`) |
| `1h` / `24h` / `7d` SQLite History Charts | Yes | Live sparklines only |
| Pre-Update `/config` Backup & Restore | Yes | — |
| Pinned-Tag & `:latest` Update Detection | Yes | — |
| `READ_ONLY` / `DISABLE_EXEC` Guardrails | Yes | Host SSH user permissions |

## Screenshots

| Overview (Bento Gauges & Network) | Storage & S.M.A.R.T. Health | Services (Branded Icons & Actions) |
| :---: | :---: | :---: |
| <img src="docs/screenshots/dashboard.jpg" width="210" alt="Overview Dashboard" /> | <img src="docs/screenshots/overview-smart.jpg" width="210" alt="Storage and SMART Health" /> | <img src="docs/screenshots/services.jpg" width="210" alt="Services" /> |

| Deploy New Stack Wizard | Pre-Update `/config` Backup | Docker Resources & Cleanup |
| :---: | :---: | :---: |
| <img src="docs/screenshots/deploy-stack.jpg" width="210" alt="Deploy New Stack" /> | <img src="docs/screenshots/update-backup.jpg" width="210" alt="Pre-Update Backup" /> | <img src="docs/screenshots/docker-resources.jpg" width="210" alt="Docker Resources" /> |

| Host Processes & Tools | Server Connection & Settings | Onboarding & Demo Mode |
| :---: | :---: | :---: |
| <img src="docs/screenshots/host-processes.jpg" width="210" alt="Host Processes" /> | <img src="docs/screenshots/connection-settings.jpg" width="210" alt="Server Connection & Settings" /> | <img src="docs/screenshots/onboarding.jpg" width="210" alt="Welcome Onboarding" /> |

## Features

- **Unified Obsidian Bento UI & Floating Navigation**: Deep `#07090F` obsidian theme (plus Material You Dynamic Colors toggle and Light Mode) with a matching frosted top header (live health dot, 1-tap server switcher, Settings & Refresh), floating pill bottom bar (**Overview**, **Services**, **Docker**, **Host**), glowing Activity-ring CPU/Memory gauges, and live Network RX/TX sparklines.
- **Storage & S.M.A.R.T. Drive Health on Overview**: View combined and per-drive storage usage alongside S.M.A.R.T. drive health & temperatures directly on **Overview**, with tappable drill-down tiles (`Updates →`, `Containers`, `Top Consumer`, `S.M.A.R.T. Details →`).
- **Branded Homelab App Icons & Capitalized Names**: Crisp built-in vector icons and smart brand casing (`Sonarr`, `Jellyfin`, `qBittorrent`, `Pi-hole`, `Uptime Kuma`, `Prowlarr`, `Radarr`, `Nginx`, `Vaultwarden`, `Redis`, `MariaDB`, `Portainer`) with status rings and monogram fallbacks.
- **Deploy New Stack Wizard (`+ Stack`) & Port Conflict Detection**: Create and deploy new Docker Compose stacks directly from the app using **Quick Form**, **Smart Homelab App Presets** (auto-hiding/badging already-running apps), or raw **YAML** — with real-time host port conflict detection, `docker compose config -q` syntax validation, dangerous-YAML policy blocking (`privileged: true`, host namespaces, `SYS_ADMIN`/`ALL`, sensitive host mounts), and opt-in `ALLOW_STACK_DEPLOY=true`.
- **Live Step-by-Step Progress Cards (`OperationProgressCard`)**: Real-time SSE progress tracking for **Container Updates**, **New Stack Deploys**, **Safe Service Removal** (with optional `Backup /config before deleting` and scoped root-owned data cleanup), and **Animated Disk Cleanup** (freed-space summary instead of raw SHA-256 logs), with auto-scroll and `Edit & Retry` / `View Logs` recovery.
- **Real-Time Updates (SSE), Silent LAN/Tailscale Failover & Configurable Refresh**: Streams live host metrics and container states over Server-Sent Events (`GET /api/events`) with silent primary/fallback URL switching, or polls at a configurable interval (`2s`–`1m`).
- **Agentless SSH Mode with Connection Pooling & TOFU Verification**: Connect directly to your Linux/Docker host over SSH (`host`, `user`, `port`, password or Ed25519/RSA private key + passphrase) without installing `server_agent.py`. Reuses a persistent pooled SSH session, verifies host keys via **Trust-On-First-Use (TOFU)** in `EncryptedSharedPreferences`, and caches metrics in Room for `1h`/`24h`/`7d` charts.
- **Background Health & OOM Alerts (`WorkManager`) + Incident Timeline**: Optional 15- or 30-minute background checks notify you on **High CPU (≥ 90%)**, **High RAM (≥ 90%)**, **Disk (≥ 85%)**, **OOM-kills (`ExitCode 137`)**, or **unhealthy/stopped** containers, with **1h / 4h / 24h Mute**, **Test Alert**, and a local **Incident Timeline** in Room.
- **Safe Mode Previews, Biometric Lock & Verified Versioned Backups**: Keeps timestamped `/config` backups (`BACKUP_RETENTION_COUNT=5`) verified with `tar -tzf`, snapshot selection on restore, optional **Biometric / PIN lock**, and confirmation previews before destructive actions.
- **Whole-Stack Compose Actions, `compose.yaml` Safe Editor & Major-Tag Detection**: Start, Stop, Restart, or Update entire Compose stacks in 1 tap, edit `compose.yaml` safely (`docker compose config -q` + `.bak` backup), spot containers exceeding `85%` memory limit (`OOM RISK`), and catch major-version tag shifts (`⚠ Major :2`) with a confirmed **Backup & Switch** flow.
- **Docker Resources Manager & `Unused only` Cleanup**: Inspect and delete unused **Images**, **Volumes**, and **Networks** with an **`Unused only`** filter chip and **One-Tap Disk Cleanup**.
- **Interactive Container Shell (`docker exec`), Live Streaming Logs (`docker logs -f`) & Host Tools**: Run confirmed quick commands, tail live logs with `ERROR`/`WARN` highlighting, manage `systemd` units + `journalctl` logs, wake sleeping servers via **Wake-on-LAN (WoL)**, and onboard via `server_agent.py --qr`.
- **Security & Guardrails**: Fail-closed Bearer token auth (`hmac.compare_digest` + per-IP `429` rate limiting + 1-tap token rotation), `systemd` service with `chmod 600` env file (custom flags preserved across `install.sh` updates), `READ_ONLY=true`, opt-in `ALLOW_EXEC=true` / `ALLOW_STACK_DEPLOY=true`, secret-redacted audit logs, HTTPS self-signed **TOFU** cert pinning, and TLS 1.2+.
- **In-App Updater, Home Screen Widget & Play Flavor**: Automatic GitHub release checks with **What's New** pop-up, home screen widget, and a Google Play-compliant `play` flavor (`PRIVACY_POLICY.md`).

---

## 1. Server Setup (`server_agent.py`)

`server_agent.py` uses only the Python 3 standard library and the `docker` CLI (no `pip install` needed).

### Quick 1-Line Install (Recommended — `systemd` + token-safe updates)
Run this on your Linux Docker host — it downloads `server_agent.py`, generates a secure `API_TOKEN` in `/etc/server-monitor/agent.env` (`chmod 600`), sets up a `systemd` service (`Restart=always`), and preserves your existing token on re-runs:
```bash
curl -fsSL https://raw.githubusercontent.com/MGS1994/nodevigil/main/server-agent/install.sh | bash
```
*(Or inspect first: `curl -fsSLO https://raw.githubusercontent.com/MGS1994/nodevigil/main/server-agent/install.sh && less install.sh && bash install.sh`)*
*(Optional `/etc/server-monitor/agent.env` flags: `HOST=127.0.0.1 PORT=8085 API_TOKEN=... READ_ONLY=true ALLOW_EXEC=true ALLOW_STACK_DEPLOY=true STACKS_DIR=/opt/stacks BACKUP_RETENTION_COUNT=5 ENABLE_TLS=true` — `install.sh` auto-detects your Tailscale/LAN IP and preserves your token & custom flags on re-runs)*

### Manual Setup
1. Download or copy `server-agent/server_agent.py` to your Linux Docker host.
2. Start the agent:
   ```bash
   PORT=8085 API_TOKEN=your-secret-token python3 server_agent.py
   ```
   *(Optional TLS: add `TLS_CERT=/path/to/cert.pem TLS_KEY=/path/to/key.pem` to serve HTTPS.)*
3. If you use `ufw`, allow port `8085`:
   ```bash
   sudo ufw allow 8085/tcp
   ```

### Uninstall Agent
```bash
sudo systemctl disable --now server-monitor-agent 2>/dev/null || pkill -f server_agent.py || true
sudo rm -rf /etc/systemd/system/server-monitor-agent.service /etc/server-monitor ~/server-monitor
sudo systemctl daemon-reload 2>/dev/null || true
```

---

## 2. Android App Installation

### Option A: Install Pre-built APK (or use In-App Updater / Obtainium)
1. Download `nodevigil-v4.0.0.apk` (and optionally `SHA256SUMS.txt` to verify the checksum) from **[Releases](https://github.com/MGS1994/nodevigil/releases/latest)** onto your Android phone (or use **Settings → App Updates → Check for Update** in-app, or **Obtainium**).
2. Open it in your phone's **Files** app and allow **Install unknown apps** if prompted.
   - *Upgrading from `v2.1.0` or earlier:* Starting with `v2.2.0`, APKs are signed with a permanent release keystore instead of a debug key, so please **uninstall the older debug build once** before installing `v2.2.0` (all future updates from `v2.2.0+` will install in-place).
   - *Note on Google Play Protect:* Because GitHub APKs are sideloaded outside the Play Store, Android may still show *"Unrecognized developer"*. Tap **More details → Install anyway** (or build directly from source below).

### Option B: Build from Source
Requirements: JDK 17 and Android SDK (API 35).

```bash
./gradlew testDebugUnitTest assembleDebug
```

The APK will be generated at:
`app/build/outputs/apk/github/release/nodevigil-v<versionName>.apk`

---

## 3. Connecting the App

### Option A: Server Agent Mode (Recommended)
1. Open **Server Monitor** on your phone and tap the **Settings (gear)** icon in the top-right bar.
2. Keep **Server Agent** selected and enter your **Server IP or URL** (e.g. `http://192.168.1.100:8085` or your Tailscale IP `http://100.x.x.x:8085`).
3. Enter the **Bearer Token** matching your `API_TOKEN`.
4. *(Optional)* Enter a **Profile Name** (e.g. `Home Wi-Fi`) and tap **Save Profile**.
5. Tap **Connect**.

### Option B: Agentless SSH Mode (No Server Install Needed)
1. Open **Settings (gear)** and switch the top chip to **Agentless SSH**.
2. Enter your **SSH Host / IP**, **SSH User**, **Port** (default `22`), and either your **SSH Password** or paste an **Ed25519 / RSA Private Key** (with optional passphrase).
3. Tap **Connect**.

---

## Agent API Endpoints

| Method | Endpoint | Description |
| --- | --- | --- |
| `GET` | `/api/status` | Cached host metrics and container list |
| `GET` | `/api/events` | SSE real-time snapshot stream (`text/event-stream`) |
| `GET` | `/api/history?range=1h\|24h\|7d` | Historical host metrics from SQLite |
| `GET` | `/api/services/{id}/logs?tail=200` | Fetch container logs |
| `GET` | `/api/services/{id}/inspect` | Inspect container networks, mounts & masked env |
| `GET` | `/api/services/{id}/backup-info` | Estimate `/config` backup size, free disk space & archive verification |
| `GET` | `/api/services/{id}/backup-verify` | Verify `/config` backup archive integrity (`tar -tzf`) & entry count |
| `GET` | `/api/docker/resources` | List Docker images, volumes, and networks |
| `GET` | `/api/disk-cleanup/preview` | Inspect cleanable Docker, journal & backup items (in-use vs unused) |
| `GET` | `/api/host/processes` | Top 15 host processes by CPU |
| `GET` | `/api/host/tools` | `df -h`, memory/swap, and `tailscale status` |
| `GET` | `/api/host/smart` | S.M.A.R.T. drive health & temperatures (`smartctl`) |
| `GET` | `/api/systemd` | List configured host `systemd` units & states |
| `GET` | `/api/systemd/{unit}/logs` | Fetch `journalctl` logs for a `systemd` unit |
| `POST` | `/api/host/wake` | Send a Wake-on-LAN UDP magic packet on LAN |
| `POST` | `/api/host/quick-command` | Run a quick host command |
| `POST` | `/api/systemd/{unit}/{action}` | `start`, `stop`, or `restart` a host `systemd` unit |
| `POST` | `/api/stacks/{project}/{action}` | `start`, `stop`, `restart`, or `update` a Compose stack |
| `POST` | `/api/services/{id}/start` | Start or unpause container |
| `POST` | `/api/services/{id}/pause` | Pause container |
| `POST` | `/api/services/{id}/stop` | Stop container |
| `POST` | `/api/services/{id}/restart` | Restart container |
| `POST` | `/api/services/{id}/update?backup=true\|false` | Optional `/config` backup + update container |
| `POST` | `/api/services/{id}/restore` | Restore latest `/config` backup |
| `POST` | `/api/services/{id}/remove` | Remove container (`docker rm -f`) |
| `POST` | `/api/services/{id}/exec` | Run a shell command inside container (`docker exec`) |
| `POST` | `/api/agent/self-update` | Download latest `server_agent.py`, verify syntax & restart |
| `POST` | `/api/docker/prune` | Run `docker image prune -a -f` |
| `POST` | `/api/docker/check-updates` | Force-refresh container image update checks |
| `POST` | `/api/disk-cleanup/execute` | Execute selected disk cleanup & backup removal items |
| `POST` | `/api/docker/images/delete?id=...` | Delete an unused Docker image |
| `POST` | `/api/docker/volumes/delete?name=...` | Delete an unused Docker volume |
| `POST` | `/api/docker/networks/delete?id=...` | Delete an unused Docker network |

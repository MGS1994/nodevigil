# NodeVigil

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" width="84" alt="NodeVigil Icon" />
</p>

<p align="center">
  <a href="https://github.com/MGS1994/nodevigil/releases/latest"><img src="https://img.shields.io/github/v/release/MGS1994/nodevigil" alt="Release" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-blue.svg" alt="License: MIT" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Agent-Python%203.8%2B%20(Zero%20Deps)-3776AB" alt="Python 3.8+" />
</p>

**Stop juggling Portainer, Grafana, and SSH on a 6-inch screen.**

**NodeVigil** *(formerly Server Monitor)* turns your Android phone—and any desktop browser (Windows, Linux, macOS)—into a fast, privacy-first homelab cockpit for Linux, Docker, `systemd`, and S.M.A.R.T. drives over LAN HTTP/HTTPS, Tailscale, or Agentless SSH.

| Before | With NodeVigil |
| --- | --- |
| Opening 3 browser tabs + Termius just to check CPU, updates, and logs | **One Obsidian Bento cockpit** with live gauges, `1h`/`24h`/`7d` history (`Avg + Peak`), S.M.A.R.T. drive health, and 1-tap updates |
| Guessing why a container crashed or whether a host port is already taken | **Plain-English crash hints** (`137 = Out of Memory`), live port-conflict auto-fix, and **25 one-tap homelab presets** |
| Worrying an update will break `/config` | **Automatic `/config` snapshots** verified with `tar`, scheduled backups for pinned apps, and 1-tap restore |

## Screenshots

| Overview (Obsidian Bento v5) | Services (Inline Filter & Updates) | Settings Hub (7 Categories) |
| :---: | :---: | :---: |
| <img src="docs/screenshots/dashboard.jpg" width="210" alt="Overview Dashboard" /> | <img src="docs/screenshots/services.jpg" width="210" alt="Services" /> | <img src="docs/screenshots/settings-hub.jpg" width="210" alt="Settings Hub" /> |

<details>
<summary>More Screenshots (Alerts, Security, Storage &amp; S.M.A.R.T., Stack Wizard, Backups &amp; Host Tools)</summary>

| Alerts & Webhooks | Security & Appearance | Storage & S.M.A.R.T. Health |
| :---: | :---: | :---: |
| <img src="docs/screenshots/settings-alerts.jpg" width="210" alt="Alerts and Webhooks" /> | <img src="docs/screenshots/settings-security.jpg" width="210" alt="Security and Appearance" /> | <img src="docs/screenshots/overview-smart.jpg" width="210" alt="Storage and SMART Health" /> |

| Deploy Stack (25 Presets) | Beginner Quick Form | Pre-Update `/config` Backup |
| :---: | :---: | :---: |
| <img src="docs/screenshots/deploy-stack.jpg" width="210" alt="Deploy Stack Presets" /> | <img src="docs/screenshots/deploy-quick-form.jpg" width="210" alt="Beginner Quick Form" /> | <img src="docs/screenshots/update-backup.jpg" width="210" alt="Pre-Update Backup" /> |

| Docker Resources & Cleanup | Host Processes & Tools | Host Quick Actions |
| :---: | :---: | :---: |
| <img src="docs/screenshots/docker-resources.jpg" width="210" alt="Docker Resources" /> | <img src="docs/screenshots/host-processes.jpg" width="210" alt="Host Processes" /> | <img src="docs/screenshots/host-tools.jpg" width="210" alt="Host Quick Actions" /> |

| Server Connection & Settings | Onboarding & Demo Mode |
| :---: | :---: |
| <img src="docs/screenshots/connection-settings.jpg" width="210" alt="Server Connection & Settings" /> | <img src="docs/screenshots/onboarding.jpg" width="210" alt="Welcome Onboarding" /> |

</details>

---

## Download & Migration

Grab the latest signed APK (`nodevigil-v5.1.1.apk`), `server_agent.py`, and `SHA256SUMS.txt` from **[GitHub Releases](https://github.com/MGS1994/nodevigil/releases/latest)** (or use the built-in updater / **Obtainium**).

> **Upgrading from Server Monitor (`v3.x`)?**
> `v4.0.0` rebrands the app to **NodeVigil** and switches to the permanent package ID `io.github.mgs1994.nodevigil` for F-Droid readiness, so it **installs cleanly alongside the old app**. Reconnect in 5 seconds via `python3 ~/server-monitor/server_agent.py --qr` or **Settings → Export / Import Encrypted Backup (`NV1`)**, then uninstall the old `Server Monitor` APK.

---

## Key Features

- **Obsidian Bento v5 Redesign & Customizable Overview**: Compact `74dp` CPU/Memory rings, a **16-bar illuminated GPU equalizer** with active/passthrough container detection and a GPU Details sheet, **3-column elevated Storage sub-cards** (`eMMC`/`NVMe`/`SATA`/`Cloud` + `● SMART Passed`), **side-by-side Data Usage** (14-day Sky Cyan / Soft Indigo chart + per-service tracking + `Services | LAN Devices` breakdown sheet), a **unified Services search bar** with inline `[ All ▾ ]` filter dropdown, **7 dedicated Settings sub-pages** with swipe-back navigation, and **Customize Overview** drag-and-drop with `Minimal` / `Homelab` / `Full` presets.
- **Obsidian Command Deck (`http://<server>:8085`)**: Installable PWA desktop dashboard with left sidebar navigation, collapsible **Compose stack groups**, drag-and-drop Overview layout, synced **custom bookmarks** (Router, Proxmox, NAS), combined multi-container logs (`ALL` / `WARN+` / `ERR`), redacted diagnostic `.log` export, and opt-in **Server Reboot / Shutdown** (`ALLOW_POWER=true`).
- **Optional `ntopng` + Pi-hole DHCP LAN Monitoring**: Per-device LAN download/upload tracking, custom `ntopng` alias priority over Pi-hole DHCP names, and a live **`Server` | `LAN` throughput toggle** on both Android and `:8085`.
- **Uptime Kuma Integration & Multi-Server Grid**: Monitor services via Uptime Kuma (**Status Page slug** or **API Key `/metrics`** mode) alongside built-in bookmark probes, switch fast with the **All Servers Grid**, and keep status handy via the **Quick Settings Tile** and **Home Screen Widget**.
- **25 Homelab Presets, Beginner Quick Form & `.env` Editor**: Deploy Compose stacks directly from the app with search/category filters, plain-English `ServerPort:AppPort` helpers, live port-conflict auto-fix, `docker run` → Compose YAML conversion, and `.env` editing.
- **Safe Updates & Scheduled `/config` Backups**: Pre-update `/config` snapshots verified with `tar -tzf`, major-version tag warnings (`⚠ Major :2`), WorkManager background job notifications (even when minimized/closed), and automated **12h / Daily / 72h** backups for pinned services.
- **30+ App Icons, Crash Hints & Per-Service Storage**: Branded badges for Jellyfin, Immich, Pi-hole, AdGuard Home, Sonarr, Radarr, Uptime Kuma, Vaultwarden, Paperless-ngx, and more—plus plain-English exit-code hints (`137 = OOM`), crash-loop detection, and image/layer/data size breakdown.
- **Push Webhooks, Background Alerts & Two Connection Modes**: Agent-side webhooks (`ntfy` / Gotify / Discord / Telegram) and Android `WorkManager` alerts (`15m` / `30m` checks, Quiet Hours, Mute) over real-time SSE **Server Agent** (`server_agent.py` with `1h`/`24h`/`7d` SQLite history) **or Agentless SSH** (TOFU host-key verification—zero server install required).

---

## Privacy & Security

Read the full **[Privacy Policy](PRIVACY_POLICY.md)**.

- **Zero Telemetry:** No analytics, ads, crash trackers, or developer-hosted servers.
- **Local Encrypted Storage:** Tokens, SSH keys, and server profiles stay on your device (`EncryptedSharedPreferences` AES-256-GCM + Room SQLite), with optional passphrase-encrypted `NV1` backup exports.
- **Server Guardrails:** Fail-closed Bearer auth (`hmac.compare_digest` + `429` rate limiting), `chmod 600` `agent.env`, `READ_ONLY=true`, opt-in `ALLOW_EXEC` / `ALLOW_STACK_DEPLOY`, HTTPS TOFU cert pinning, and ECDSA-signed agent self-updates (`server_agent.py.sig`).

---

## 1. Server Setup (`server_agent.py`)

Requires Python 3.8+ (stdlib only, no `pip install`) and Docker CLI (`sudo usermod -aG docker $USER`).

### Quick 1-Line Install (`systemd` + token-safe updates)
```bash
curl -fsSL https://raw.githubusercontent.com/MGS1994/nodevigil/main/server-agent/install.sh | bash
```
*(Or inspect first: `curl -fsSLO https://raw.githubusercontent.com/MGS1994/nodevigil/main/server-agent/install.sh && less install.sh && bash install.sh`)*

- Fresh installs use `~/nodevigil`, `/etc/nodevigil/agent.env` (`chmod 600`), and `nodevigil-agent.service`; existing `Server Monitor` installs (`~/server-monitor`, `/etc/server-monitor/agent.env`, `server-monitor-agent.service`) are automatically detected and upgraded in place.
- Optional env flags: `HOST`, `PORT` (`8085`), `READ_ONLY=true`, `ALLOW_EXEC=true`, `ALLOW_STACK_DEPLOY=true`, `ALLOW_POWER=true`, `STACKS_DIR`, `BACKUP_RETENTION_COUNT=5`, `WEBHOOK_URL`, `ENABLE_TLS=true`.
- If you use `ufw`: `sudo ufw allow 8085/tcp`.

<details>
<summary>Manual Setup & Uninstall</summary>

**Manual Start:**
```bash
PORT=8085 API_TOKEN=your-secret-token python3 server_agent.py
```

**Uninstall Agent:**
```bash
sudo systemctl disable --now nodevigil-agent server-monitor-agent 2>/dev/null || pkill -f server_agent.py || true
sudo rm -rf /etc/systemd/system/nodevigil-agent.service /etc/systemd/system/server-monitor-agent.service /etc/nodevigil /etc/server-monitor ~/nodevigil ~/server-monitor
sudo systemctl daemon-reload 2>/dev/null || true
```

</details>

---

## 2. Android App Installation & Connecting

1. Download **`nodevigil-v5.1.1.apk`** from **[Releases](https://github.com/MGS1994/nodevigil/releases/latest)** and install it *(tap **More details → Install anyway** if Play Protect prompts for sideloaded APKs)*.
2. Open **NodeVigil** and choose:
   - **Scan QR / URI (`server_agent.py --qr`)** or enter your LAN/Tailscale URL (`http://192.168.1.x:8085`) + Bearer Token.
   - **Agentless SSH** (host, user, port, password or Ed25519/RSA key).
   - **Demo Mode** to explore the UI offline.

---

## 3. Desktop Web UI (Windows / Linux / macOS)

No extra containers (no Homepage or Dozzle required)—[`server_agent.py`](server-agent/server_agent.py) serves the built-in **NodeVigil Obsidian Command Deck** (installable PWA) directly from your server:

1. Open **`http://<your-server-ip>:8085`** (or `https://` if `ENABLE_TLS=true`) in any desktop browser on Windows, Linux, or macOS.
2. Paste your agent **`API_TOKEN`** once (saved locally in browser `localStorage`; view it anytime with `sudo cat /etc/nodevigil/agent.env` or `python3 ~/nodevigil/server_agent.py --qr`).
3. Manage your homelab from your desktop:
   - **Overview & Telemetry**: Live CPU, Memory, GPU utilization, Network (`Server | LAN` live throughput toggle with `ntopng`), 14-day Data Usage, Storage, and S.M.A.R.T. drive health with drag-and-drop tiles.
   - **Services, Compose Stack Groups & YAML/`.env` Editor**: Filter containers by collapsible Compose stack groups, start/stop/restart/update services, deploy new Compose stacks (`+ Deploy Stack`), and edit `compose.yaml` or `.env` with **Save & Apply (`up -d`)**.
   - **Integrations & Custom Bookmarks**: View **Uptime Kuma** monitors, **ntopng** LAN devices, and pin non-Docker links (Router, Proxmox, NAS, CasaOS) synced directly with your Android **Overview** tab.
   - **Multi-Logs, Power & Diagnostics**: Select multiple containers side-by-side with `ALL` / `WARN+` / `ERR` severity filters, download redacted diagnostic `.log` bundles, and trigger Reboot/Shutdown when `ALLOW_POWER=true`.

---

## 4. Push Webhooks (`ntfy` / Discord / Gotify / Telegram)

NodeVigil's agent can send instant server-side alerts for high CPU/RAM/Disk, `OOMKilled` containers, S.M.A.R.T. wear/temp spikes, backup failures, and container updates—even when the Android app is closed.

Configure your **`WEBHOOK_URL`** directly in **App → Settings → Alerts & Webhooks → Agent Push Webhooks → Save Webhook** (or set `WEBHOOK_URL=...` in `/etc/nodevigil/agent.env` / `/etc/server-monitor/agent.env`):

| Provider | Example `WEBHOOK_URL` | Where You Receive Alerts |
| --- | --- | --- |
| **ntfy** | `https://ntfy.sh/my-secret-homelab-topic` | Free **ntfy** Android/iOS app or `ntfy.sh` browser tab |
| **Discord** | `https://discord.com/api/webhooks/123.../abc...` | Discord channel (desktop & mobile) |
| **Gotify** | `https://gotify.example.com/message?token=APP_TOKEN` | Self-hosted Gotify Android/web app |
| **Telegram** | `https://api.telegram.org/bot<TOKEN>/sendMessage?chat_id=<CHAT_ID>` | Telegram Bot chat / group |

<details>
<summary>Build from Source (JDK 17 + Android SDK 35)</summary>

```bash
./gradlew testGithubDebugUnitTest assembleGithubDebug
```
Release APK path: `app/build/outputs/apk/github/release/nodevigil-v<versionName>.apk`

</details>

---

## Agent API Reference

<details>
<summary>View all Server Agent HTTP/SSE endpoints</summary>

| Method | Endpoint | Description |
| --- | --- | --- |
| `GET` | `/api/health` | Unauthenticated reachability & `agentVersion` probe |
| `GET` | `/api/status` | Cached host metrics, ports & container list |
| `GET` | `/api/events` | SSE real-time snapshot stream |
| `GET` | `/api/history?range=1h\|24h\|7d` | Historical host metrics (`Avg + Peak`) from SQLite |
| `GET` | `/api/jobs/latest` / `/api/jobs/{id}/stream` | Async job status, recovery & SSE progress |
| `GET` | `/api/services/{id}/inspect` | Networks, mounts, masked env & storage breakdown |
| `GET` | `/api/services/{id}/logs` / `logs/stream` | Container logs & live `docker logs -f` stream |
| `GET` | `/api/services/{id}/backup-info` / `backup-verify` | Backup size estimate & `tar -tzf` integrity check |
| `GET/POST` | `/api/backups/schedule` | Automated `/config` backup schedule for pinned services |
| `GET/POST` | `/api/stacks/{project}/env` | View & save Compose `.env` with `.env.bak` backup |
| `POST` | `/api/stacks/deploy/start` | Validate & deploy a new Compose stack (`ALLOW_STACK_DEPLOY`) |
| `POST` | `/api/services/{id}/{start\|pause\|stop\|restart\|update\|restore\|remove\|exec}` | Container lifecycle & backup actions |
| `POST` | `/api/docker/{check-updates\|prune}` & `GET /api/docker/resources` | Update checks & Docker image/volume/network cleanup |
| `GET/POST` | `/api/network/usage` & `/api/network/usage/config` | 14-day upload/download & per-service data usage |
| `GET` | `/api/network/devices` | Per-device LAN usage & live throughput via `ntopng` |
| `GET/POST` | `/api/ntopng/config` | Configure `ntopng` URL, token & Pi-hole DHCP name lookup |
| `GET/POST` | `/api/kuma/config` & `GET /api/kuma/status` | Uptime Kuma status page slug or API key (`/metrics`) |
| `GET/POST` | `/api/host/{processes\|tools\|smart\|wake\|quick-command\|power}` | Host metrics, S.M.A.R.T., WoL, quick commands & power (`ALLOW_POWER`) |
| `GET` | `/api/diagnostics/logs` | Redacted diagnostic `.log` export |
| `POST` | `/api/webhooks/test` & `/api/agent/{rotate-token\|self-update}` | Webhook test, token rotation & signed self-update |

</details>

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

**Stop juggling Portainer, Grafana, ntopng, and SSH on a 6-inch screen.**

**NodeVigil** *(formerly Server Monitor)* turns your Android phone—and any desktop browser (Windows, Linux, macOS)—into a fast, privacy-first homelab cockpit for Linux, Docker, `systemd`, S.M.A.R.T. drives, and per-device LAN data usage over LAN HTTP/HTTPS, Tailscale, or Agentless SSH.

| Before | With NodeVigil |
| --- | --- |
| Opening 3 browser tabs + Termius just to check CPU, updates, and logs | **One Obsidian Bento cockpit** with live gauges, `1h`/`24h`/`7d` history (`Avg + Peak`), S.M.A.R.T. health, and 1-tap updates |
| Running heavy `ntopng` + Redis just to see which phone/TV used data today | **Built-in Kernel Byte Counters** (`iptables` + Pi-hole DHCP) with zero extra RAM—plus optional `ntopng` mode if you want deeper inspection |
| Guessing why a container crashed or whether a host port is already taken | **Plain-English crash hints** (`137 = Out of Memory`), live port-conflict auto-fix, and **25 one-tap homelab presets** |
| Worrying an update will break `/config` | **Automatic `/config` snapshots** verified with `tar`, scheduled backups for pinned apps, and 1-tap restore |

## Screenshots

*NodeVigil v5.2.0 — Obsidian Dark & Clean Light Bento UI*

| Overview Dashboard | Services & Updates | Data Usage & LAN Devices |
| :---: | :---: | :---: |
| <img src="docs/screenshots/02-overview.jpg" width="220" alt="Overview Dashboard" /> | <img src="docs/screenshots/03-services.jpg" width="220" alt="Services" /> | <img src="docs/screenshots/10-data-usage.jpg" width="220" alt="Data Usage" /> |

| LAN Devices & Bookmarks | Docker Resources | Settings Hub |
| :---: | :---: | :---: |
| <img src="docs/screenshots/09-devices-bookmarks.jpg" width="220" alt="LAN Devices and Bookmarks" /> | <img src="docs/screenshots/05-docker.jpg" width="220" alt="Docker Resources" /> | <img src="docs/screenshots/08-settings.jpg" width="220" alt="Settings Hub" /> |

<details>
<summary>More Screenshots (Onboarding, Update Backup, Host Processes &amp; S.M.A.R.T.)</summary>

| Onboarding | Pre-Update Backup | Host Processes | S.M.A.R.T. & Systemd |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/01-onboarding.jpg" width="180" alt="Onboarding" /> | <img src="docs/screenshots/04-update-backup.jpg" width="180" alt="Pre-Update Backup" /> | <img src="docs/screenshots/06-host-processes.jpg" width="180" alt="Host Processes" /> | <img src="docs/screenshots/07-host-smart.jpg" width="180" alt="Host SMART and Systemd" /> |

</details>

---

## Download & Migration

Grab the latest signed APK (`nodevigil-v5.2.0.apk`), `server_agent.py`, `server_agent.py.sig`, and `SHA256SUMS.txt` from **[GitHub Releases](https://github.com/MGS1994/nodevigil/releases/latest)** (or use the built-in updater / **Obtainium**).

> **Upgrading from Server Monitor (`v3.x`)?**
> `v4.0.0+` rebrands the app to **NodeVigil** and uses the permanent package ID `io.github.mgs1994.nodevigil`, so it **installs cleanly alongside the old app**. Reconnect in seconds via `python3 ~/server-monitor/server_agent.py --qr` or **Settings → Export / Import Encrypted Backup (`NV1`)**, then uninstall the old `Server Monitor` APK.

---

## Key Features

- **Obsidian Dark & Clean Light Bento UI (`v5.2.0`)**: Semantic Light/Dark theme tokens across every screen, sheet, and modal. Features compact CPU/Memory rings, **16-bar GPU equalizer**, **3-column Storage sub-cards** (`● SMART Passed`), **Incidents timeline**, **Expanding Bento Server Deck** switcher, drag-and-drop **Customize Overview** modal, redesigned **Docker** & **Host** tabs, and **Settings** sub-pages with safe-area padding & **2×2 capability status chips**.
- **Frosted Glass Ring Deck Home-Screen Widget (`v5.2.0`)**: Automatic **Day/Night** translucent frosted glass widget with **3 crisp circular arc ring gauges** (`CPU`, `RAM`, `DISK`), live throughput & uptime/sync footer pills, singular/plural update badge, and **3 tappable `4×3` shortcut chips** (`● <pinned>`, `Docker`, `Host`).
- **Redesigned Modals & Log Viewers (`v5.2.0`)**: Sleek **Service Detail** (`Open UI`, `Details | Logs | Inspect`, `Open In App`), full-height **Service Logs** (Copy / Share / `Issues` badge / `Tail | Stream`), color-coded **Multi-Container Logs** (container pills matching `[container]` log prefixes), grouped Bento **Deploy New Stack** (`Quick Form | Presets | YAML`), **LAN Monitor**, **Backups & Rollback**, and pre-update `/config` backup dialog.
- **Zero-RAM Kernel Byte Counters & Optional `ntopng`**: Choose **`ntopng` | `Kernel` | `Off`** right inside **Settings → Integrations → LAN Monitor** (and Desktop `:8085`). Kernel mode counts exact per-IP bytes via Linux `iptables` (`NODEVIGIL_LAN`) + Pi-hole DHCP names with **per-IP (`mac|ip`) restart-safe delta tracking** (preventing dual-IP ping-pong spikes on DHCP lease changes), 90-day SQLite persistence (`lan_device_data_usage_daily`), exact `KB`/`MB`/`GB` precision, and automatic router/AP filtering.
- **Per-Device 14-Day History & Custom Nicknames**: Tap any device in **LAN Devices** (on Android or `:8085`) to see its IP, MAC, last seen time, **14-day Download/Upload bar chart**, and set a friendly **custom nickname** (overrides both `ntopng` and Pi-hole DHCP).
- **ISP Billing Cycle, Cap Alerts & New Device Alerts**: Set your ISP **billing cycle reset day (`1–28`)** alongside your monthly GB cap—totals follow your billing period and webhook alerts fire once per cycle at **80%** and **95%**. Plus a **New Device Joined Alert** whenever a never-seen-before MAC appears on your LAN.
- **Obsidian Command Deck (`http://<server>:8085`)**: Installable PWA desktop dashboard with flat unified **Services grid** + brand logos, redesigned centered modals, **Active Devices** overview card, drag-and-drop layout, synced **custom bookmarks**, multi-container logs, redacted diagnostic `.log` export, and opt-in **Server Reboot / Shutdown** (`ALLOW_POWER=true`).
- **Channel-Aware Updates & Two Connection Modes**: Real-time SSE **Server Agent** (`server_agent.py` with `1h`/`24h`/`7d` SQLite history, push webhooks, and channel-aware **Update Agent** banner for `main` / `beta`) **or Agentless SSH** (TOFU host-key verification—zero server install required).

---

## Privacy & Security

Read the full **[Privacy Policy](PRIVACY_POLICY.md)**.

- **Zero Telemetry:** No analytics, ads, crash trackers, or developer-hosted servers.
- **Local Encrypted Storage:** Tokens, SSH keys, and server profiles stay on your device (`EncryptedSharedPreferences` AES-256-GCM + Room SQLite), with optional passphrase-encrypted `NV1` backup exports.
- **Server Guardrails:** Fail-closed Bearer auth (`hmac.compare_digest` + `429` rate limiting), `chmod 600` `agent.env`, `READ_ONLY=true`, opt-in `ALLOW_EXEC` / `ALLOW_STACK_DEPLOY` / `ALLOW_POWER`, HTTPS TOFU cert pinning, and ECDSA-SHA256-signed agent self-updates (`server_agent.py.sig`, auto-signed in CI).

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

## 2. Data Usage & LAN Monitoring Setup Guide

NodeVigil tracks **two kinds of data usage** independently:
1. **Services (Server / Docker)** — works **out of the box** with zero extra setup, tracking each container and total server traffic in `data_usage_daily`.
2. **LAN Devices (Phones, TVs, Laptops)** — optional per-device tracking when your Linux server acts as your LAN gateway/router. Pick **`Kernel`** (recommended, zero extra RAM), **`ntopng`**, or **`Off`**.

### Option A (Recommended): Kernel Byte Counters (Zero Extra RAM)

Counts forwarded per-IP bytes directly in the Linux kernel using an isolated `iptables` chain (`NODEVIGIL_LAN`) and reads device names from Pi-hole's `/etc/pihole/dhcp.leases` (if installed).

#### Step 1: Make sure your server forwards LAN traffic
Your server should have a **static LAN IP** (e.g. `192.168.1.7`), `ip_forward=1`, `send_redirects=0`, and NAT `MASQUERADE` on its network interface (replace `eno1` with your interface name from `ip -br link`):

```bash
# Persist sysctl settings
printf "net.ipv4.ip_forward=1\nnet.ipv4.conf.all.send_redirects=0\nnet.ipv4.conf.eno1.send_redirects=0\n" | sudo tee /etc/sysctl.d/99-gateway.conf && sudo sysctl --system

# Add NAT MASQUERADE rule (persist via /etc/network/interfaces post-up or iptables-persistent)
sudo iptables -t nat -C POSTROUTING -s 192.168.1.0/24 -o eno1 -j MASQUERADE 2>/dev/null || sudo iptables -t nat -A POSTROUTING -s 192.168.1.0/24 -o eno1 -j MASQUERADE
```

Then configure your LAN DHCP (e.g. **Pi-hole** in `host` network mode with router DHCP disabled) to hand out your server's static IP as the **Default Gateway** and **DNS Server**.

#### Step 2: Permissions (Kernel Data Usage, S.M.A.R.T. & Processes)
Fresh installs (or re-running [`install.sh`](server-agent/install.sh)) **automatically configure all required permissions**. For **existing installs**, run the commands below:

- **Processes:** Requires **no extra permissions**.
- **Kernel Data Usage (`CAP_NET_ADMIN CAP_NET_RAW`):** Because `server_agent.py` calls `iptables` directly (without `sudo`), give its `systemd` unit the capability it needs via a drop-in override (**do not** set `CapabilityBoundingSet=`, as that blocks `sudo` for `smartctl`):

```bash
SVC=$(systemctl list-unit-files --type=service | awk '/^(server-monitor-agent|nodevigil-agent)\.service/{print $1; exit}') && sudo mkdir -p "/etc/systemd/system/${SVC}.d" && printf '[Service]\nAmbientCapabilities=CAP_NET_ADMIN CAP_NET_RAW\nNoNewPrivileges=false\nEnvironment=PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin\n' | sudo tee "/etc/systemd/system/${SVC}.d/kernel-lan.conf" && sudo systemctl daemon-reload && sudo systemctl restart "$SVC" && sudo systemctl is-active "$SVC"
```

You should see **`active`**.

- **HDD S.M.A.R.T. Health (`smartctl`):** If your HDD shows `NO SMART` when the agent runs as a non-root user, grant passwordless `sudo` for `smartctl` only:

```bash
echo "$USER ALL=(ALL) NOPASSWD: /usr/sbin/smartctl" | sudo tee /etc/sudoers.d/nodevigil-smartctl && sudo chmod 440 /etc/sudoers.d/nodevigil-smartctl && sudo visudo -cf /etc/sudoers.d/nodevigil-smartctl
```

> **Troubleshooting `iptables permission denied` or `NO SMART`:**
> Ensure `NoNewPrivileges=false` is set, `CapabilityBoundingSet=` is **not** present in `kernel-lan.conf`, and `/usr/sbin` is in `PATH` (Debian keeps `iptables` and `smartctl` in `/usr/sbin`). Check with:
> `sudo systemctl status "$SVC" --no-pager -n 10`

#### Step 3: Enable Kernel Mode in NodeVigil
- **Android:** **Settings → Integrations → LAN Monitor** → tap **`Kernel`** → leave interface blank for auto-detect (or enter `eno1`) → **Save Mode**.
- **Desktop (`:8085`):** **LAN Monitor → Configure** → select **`Kernel`** → **Save**.

Wait ~10–60 seconds for the first poll to populate `NODEVIGIL_LAN` and display connected devices.

> **Note:** Router/gateway IPs (`ip route show default`) and unnamed static `.254` AP IPs are filtered out automatically, while named DHCP clients stay visible. Forwarded LAN traffic is also subtracted from raw host NIC counters so your server's **Data Usage** total is never double-counted.

---

### Option B: Optional `ntopng` Mode

Use `ntopng` only if you want deeper flow/protocol inspection outside NodeVigil:

1. Run `ntopng` with `--net=host`, persistent volumes (`ntopng_data`, `ntopng_redis`), and your local timezone (`/etc/localtime` or `/usr/share/zoneinfo`).
2. In **Settings → Integrations → LAN Monitor**, select **`ntopng`**, enter your URL (e.g. `http://127.0.0.1:3000`), `ifid` (`0`), and API token (or username/password) → **Save Mode**.

<details>
<summary>Switching from <code>ntopng</code> to Kernel Mode &amp; Removing <code>ntopng</code> Cleanly</summary>

1. First switch NodeVigil to **`Kernel`** mode (Settings → Integrations → LAN Monitor → **Kernel** → **Save Mode**).
2. Remove only the `ntopng` container, volumes, and image (**does not affect Pi-hole DHCP or your other `redis` container**):
   ```bash
   docker rm -f ntopng
   docker volume ls | grep -i ntopng
   docker volume rm ntopng_data ntopng_redis
   docker rmi ntop/ntopng:latest
   ```
3. Verify your other containers and freed RAM:
   ```bash
   docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Networks}}" && free -h
   ```

*(Do **not** remove `ip_forward=1`, `send_redirects=0`, or your `MASQUERADE` rule—Kernel Counters and LAN routing depend on them.)*

</details>

---

### Billing Cycle, Data Cap Alerts & New Device Alerts

- **Billing Cycle & Cap Warnings:** Open **Overview → Data Usage → Set Limit**. Enter your monthly cap in **GB** (`0` to clear) and your **Billing Cycle Start Day (`1–28`)**. Totals follow that cycle automatically, and push webhooks fire once per cycle at **80%** (warning) and **95%** (critical).
- **Custom Device Nicknames & 14-Day History:** Tap any device row under **LAN Devices** (app or `:8085`) to inspect its IP, MAC, last seen timestamp, 14-day Download/Upload bars, and save a custom nickname (takes priority over both `ntopng` and Pi-hole DHCP).
- **New Device Joined Alert:** On the first poll, NodeVigil silently seeds all existing MACs in `known_lan_devices`. Afterward, any never-seen-before MAC fires a webhook alert. Toggle anytime in **Settings → Alerts & Webhooks → New Device Joined Alert**.

---

## 3. Android App Installation & Connecting

1. Download **`nodevigil-v5.2.0.apk`** from **[Releases](https://github.com/MGS1994/nodevigil/releases/latest)** and install it *(tap **More details → Install anyway** if Play Protect prompts for sideloaded APKs)*.
2. Open **NodeVigil** and choose:
   - **Scan QR / URI (`server_agent.py --qr`)** or enter your LAN/Tailscale URL (`http://192.168.1.x:8085`) + Bearer Token.
   - **Agentless SSH** (host, user, port, password or Ed25519/RSA key).
   - **Demo Mode** to explore the UI offline.

---

## 4. Desktop Web UI (Windows / Linux / macOS)

No extra containers required—[`server_agent.py`](server-agent/server_agent.py) serves the built-in **NodeVigil Obsidian Command Deck** (installable PWA) directly from your server:

1. Open **`http://<your-server-ip>:8085`** (or `https://` if `ENABLE_TLS=true`) in any desktop browser.
2. Paste your agent **`API_TOKEN`** once (stored locally in browser `localStorage`; view it anytime with `sudo cat /etc/nodevigil/agent.env` or `python3 ~/nodevigil/server_agent.py --qr`).
3. Manage your homelab from your desktop:
   - **Overview & Telemetry**: Live CPU, Memory, GPU utilization, Network (`Server | LAN` live throughput toggle), 14-day Data Usage with billing cycle support, clickable LAN devices with history/nickname modal, Storage, and S.M.A.R.T. health.
   - **Services, Compose Stack Groups & YAML/`.env` Editor**: Collapsible stack groups, container actions/updates, `+ Deploy Stack`, and `compose.yaml` / `.env` editing with **Save & Apply (`up -d`)**.
   - **Integrations & Bookmarks**: **Uptime Kuma** monitors, **LAN Monitor** (`ntopng` | `Kernel` | `Off`), and synced custom bookmarks.
   - **Multi-Logs, Power & Diagnostics**: Combined container logs (`ALL` / `WARN+` / `ERR`), redacted diagnostic `.log` bundles, and opt-in Reboot/Shutdown (`ALLOW_POWER=true`).

---

## 5. Push Webhooks (`ntfy` / Discord / Gotify / Telegram)

Receive instant server-side alerts for high CPU/RAM/Disk, `OOMKilled` containers, S.M.A.R.T. wear/temp spikes, backup failures, container updates, **80% / 95% data caps**, and **new LAN devices**—even when the app is closed.

Configure **`WEBHOOK_URL`** in **App → Settings → Alerts & Webhooks → Push Webhooks → Save Webhook** (or in `/etc/nodevigil/agent.env` / `/etc/server-monitor/agent.env`):

| Provider | Example `WEBHOOK_URL` | Where You Receive Alerts |
| --- | --- | --- |
| **ntfy** | `https://ntfy.sh/my-secret-homelab-topic` | Free **ntfy** Android/iOS app or `ntfy.sh` browser tab |
| **Discord** | `https://discord.com/api/webhooks/123.../abc...` | Discord channel (desktop & mobile) |
| **Gotify** | `https://gotify.example.com/message?token=APP_TOKEN` | Self-hosted Gotify Android/web app |
| **Telegram** | `https://api.telegram.org/bot<TOKEN>/sendMessage?chat_id=<CHAT_ID>` | Telegram Bot chat / group *(no `< >` brackets)* |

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
| `GET/POST` | `/api/network/usage` & `/api/network/usage/config` | 14-day usage, per-service totals, `capGb` & `cycleStartDay` (`1–28`) |
| `GET` | `/api/network/devices` | Per-device LAN usage & live throughput (`kernel` or `ntopng`) |
| `GET` | `/api/network/devices/{key}/history?days=14` | Per-device daily Download/Upload history & metadata |
| `POST` | `/api/network/devices/{key}/alias` | Set or clear custom nickname for a LAN device |
| `GET/POST` | `/api/ntopng/config` | Switch `lanSource` (`ntopng` \| `kernel` \| `off`), `kernelIface` & `ntopng` auth |
| `GET/POST` | `/api/kuma/config` & `GET /api/kuma/status` | Uptime Kuma status page slug or API key (`/metrics`) |
| `GET/POST` | `/api/host/{processes\|tools\|smart\|wake\|quick-command\|power}` | Host metrics, S.M.A.R.T., WoL, quick commands & power (`ALLOW_POWER`) |
| `GET` | `/api/diagnostics/logs` | Redacted diagnostic `.log` export |
| `GET/POST` | `/api/webhooks/config` & `POST /api/webhooks/test` | Webhook URL, thresholds, `notifyNewDevice`, updates & backup alerts |
| `POST` | `/api/agent/{rotate-token\|self-update}` | Token rotation & ECDSA-signed self-update |

</details>

#!/usr/bin/env bash
set -euo pipefail

SUDO=""
if [ "$(id -u)" -ne 0 ] && command -v sudo >/dev/null 2>&1; then
  SUDO="sudo"
fi

RAW_URL="https://raw.githubusercontent.com/MGS1994/nodevigil/main/server-agent/server_agent.py"

# Keep legacy Server Monitor paths if already installed; use clean NodeVigil paths for fresh installs
if $SUDO test -f /etc/systemd/system/server-monitor-agent.service 2>/dev/null \
  || $SUDO test -f /etc/server-monitor/agent.env 2>/dev/null \
  || [ -f "$HOME/server-monitor/server_agent.py" ]; then
  INSTALL_DIR="${INSTALL_DIR:-$HOME/server-monitor}"
  SERVICE_NAME="server-monitor-agent"
  ENV_DIR="/etc/server-monitor"
  SERVICE_DESC="Server Monitor Docker Agent"
  TLS_CN="server-monitor-agent"
else
  INSTALL_DIR="${INSTALL_DIR:-$HOME/nodevigil}"
  SERVICE_NAME="nodevigil-agent"
  ENV_DIR="/etc/nodevigil"
  SERVICE_DESC="NodeVigil Docker Agent"
  TLS_CN="nodevigil-agent"
fi
ENV_FILE="$ENV_DIR/agent.env"
UNIT_FILE="/etc/systemd/system/${SERVICE_NAME}.service"

# Preserve existing env settings when updating an existing installation
EXTRA_ENV_LINES=""
if $SUDO test -f "$ENV_FILE" 2>/dev/null; then
  EXTRA_ENV_LINES="$($SUDO grep -Ev '^(HOST|PORT|API_TOKEN|READ_ONLY|DISABLE_EXEC|TLS_CERT|TLS_KEY)=|^$' "$ENV_FILE" 2>/dev/null || true)"
  if [ -z "${HOST:-}" ]; then
    HOST="$($SUDO grep -E '^HOST=' "$ENV_FILE" 2>/dev/null | head -n1 | cut -d= -f2- || true)"
  fi
  if [ -z "${PORT:-}" ]; then
    PORT="$($SUDO grep -E '^PORT=' "$ENV_FILE" 2>/dev/null | head -n1 | cut -d= -f2- || true)"
  fi
  if [ -z "${API_TOKEN:-}" ]; then
    API_TOKEN="$($SUDO grep -E '^API_TOKEN=' "$ENV_FILE" 2>/dev/null | head -n1 | cut -d= -f2- || true)"
  fi
  if [ -z "${READ_ONLY:-}" ]; then
    READ_ONLY="$($SUDO grep -E '^READ_ONLY=' "$ENV_FILE" 2>/dev/null | head -n1 | cut -d= -f2- || true)"
  fi
  if [ -z "${DISABLE_EXEC:-}" ]; then
    DISABLE_EXEC="$($SUDO grep -E '^DISABLE_EXEC=' "$ENV_FILE" 2>/dev/null | head -n1 | cut -d= -f2- || true)"
  fi
  if [ -z "${TLS_CERT:-}" ]; then
    TLS_CERT="$($SUDO grep -E '^TLS_CERT=' "$ENV_FILE" 2>/dev/null | head -n1 | cut -d= -f2- || true)"
  fi
  if [ -z "${TLS_KEY:-}" ]; then
    TLS_KEY="$($SUDO grep -E '^TLS_KEY=' "$ENV_FILE" 2>/dev/null | head -n1 | cut -d= -f2- || true)"
  fi
fi

# Prefer Tailscale IP or primary LAN IP over wildcard 0.0.0.0
DETECTED_IP=""
if command -v tailscale >/dev/null 2>&1; then
  DETECTED_IP="$(tailscale ip -4 2>/dev/null | head -n1 || true)"
fi
if [ -z "$DETECTED_IP" ]; then
  DETECTED_IP="$(hostname -I 2>/dev/null | awk '{print $1}' || true)"
fi

HOST="${HOST:-${DETECTED_IP:-127.0.0.1}}"
PORT="${PORT:-8085}"
READ_ONLY="${READ_ONLY:-false}"
DISABLE_EXEC="${DISABLE_EXEC:-false}"
ENABLE_TLS="${ENABLE_TLS:-false}"
TLS_CERT="${TLS_CERT:-}"
TLS_KEY="${TLS_KEY:-}"

if [ -z "${API_TOKEN:-}" ]; then
  if command -v openssl >/dev/null 2>&1; then
    API_TOKEN="$(openssl rand -hex 16)"
  else
    API_TOKEN="$(python3 -c 'import secrets; print(secrets.token_hex(16))')"
  fi
fi

mkdir -p "$INSTALL_DIR"
curl -fsSL "$RAW_URL" -o "$INSTALL_DIR/server_agent.py"
chmod +x "$INSTALL_DIR/server_agent.py"

# Stop any previously running manual/nohup instance
pkill -f "$INSTALL_DIR/server_agent.py" 2>/dev/null || pkill -f "[s]erver_agent.py" 2>/dev/null || true

if [ "$ENABLE_TLS" = "true" ] && [ -z "$TLS_CERT" ] && [ -z "$TLS_KEY" ] && command -v openssl >/dev/null 2>&1; then
  TLS_DIR="$ENV_DIR/tls"
  $SUDO mkdir -p "$TLS_DIR"
  TLS_CERT="$TLS_DIR/cert.pem"
  TLS_KEY="$TLS_DIR/key.pem"
  SAN_IP="${DETECTED_IP:-127.0.0.1}"
  $SUDO openssl req -x509 -newkey rsa:2048 -nodes -days 825 \
    -keyout "$TLS_KEY" -out "$TLS_CERT" \
    -subj "/CN=${TLS_CN}" \
    -addext "subjectAltName=IP:${SAN_IP},IP:127.0.0.1,DNS:localhost" >/dev/null 2>&1
  $SUDO chmod 600 "$TLS_KEY"
  $SUDO chmod 644 "$TLS_CERT"
fi

USED_SYSTEMD=false
if command -v systemctl >/dev/null 2>&1 && [ -d /run/systemd/system ]; then
  SUDO=""
  if [ "$(id -u)" -ne 0 ] && command -v sudo >/dev/null 2>&1; then
    SUDO="sudo"
  fi
  if [ "$(id -u)" -eq 0 ] || [ -n "$SUDO" ]; then
    $SUDO mkdir -p "$ENV_DIR"
    $SUDO tee "$ENV_FILE" >/dev/null <<EOF
HOST=$HOST
PORT=$PORT
API_TOKEN=$API_TOKEN
READ_ONLY=$READ_ONLY
DISABLE_EXEC=$DISABLE_EXEC
TLS_CERT=$TLS_CERT
TLS_KEY=$TLS_KEY
EOF
    if [ -n "$EXTRA_ENV_LINES" ]; then
      printf '%s\n' "$EXTRA_ENV_LINES" | $SUDO tee -a "$ENV_FILE" >/dev/null
    fi
    $SUDO chmod 600 "$ENV_FILE"

    RUN_USER="$(id -un)"
    $SUDO tee "$UNIT_FILE" >/dev/null <<EOF
[Unit]
Description=$SERVICE_DESC
After=network-online.target docker.service
Wants=network-online.target

[Service]
Type=simple
User=$RUN_USER
WorkingDirectory=$INSTALL_DIR
EnvironmentFile=$ENV_FILE
Environment=PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
AmbientCapabilities=CAP_NET_ADMIN CAP_NET_RAW
NoNewPrivileges=false
ExecStart=/usr/bin/python3 $INSTALL_DIR/server_agent.py
Restart=always
RestartSec=5
StandardOutput=append:$INSTALL_DIR/server_agent.log
StandardError=append:$INSTALL_DIR/server_agent.log

[Install]
WantedBy=multi-user.target
EOF

    # Allow passwordless smartctl for HDD S.M.A.R.T. health when running as a non-root user
    SMARTCTL_BIN="$(command -v smartctl 2>/dev/null || ([ -x /usr/sbin/smartctl ] && echo /usr/sbin/smartctl) || true)"
    if [ "$RUN_USER" != "root" ] && [ -n "$SMARTCTL_BIN" ] && [ -n "$SUDO" ] && command -v visudo >/dev/null 2>&1; then
      SMART_SUDOERS="/etc/sudoers.d/nodevigil-smartctl"
      echo "$RUN_USER ALL=(ALL) NOPASSWD: $SMARTCTL_BIN" | $SUDO tee "$SMART_SUDOERS" >/dev/null
      $SUDO chmod 440 "$SMART_SUDOERS"
      if ! $SUDO visudo -cf "$SMART_SUDOERS" >/dev/null 2>&1; then
        $SUDO rm -f "$SMART_SUDOERS"
        echo "⚠️  Skipped S.M.A.R.T. sudoers setup (visudo validation failed)."
      fi
    fi

    $SUDO systemctl daemon-reload
    $SUDO systemctl enable --now "$SERVICE_NAME"
    $SUDO systemctl restart "$SERVICE_NAME"
    USED_SYSTEMD=true
  fi
fi

if [ "$USED_SYSTEMD" = false ]; then
  cd "$INSTALL_DIR"
  nohup env HOST="$HOST" PORT="$PORT" API_TOKEN="$API_TOKEN" READ_ONLY="$READ_ONLY" DISABLE_EXEC="$DISABLE_EXEC" \
    python3 "$INSTALL_DIR/server_agent.py" > "$INSTALL_DIR/server_agent.log" 2>&1 &

  CRON_LINE="@reboot cd $INSTALL_DIR && HOST=$HOST PORT=$PORT API_TOKEN=$API_TOKEN READ_ONLY=$READ_ONLY DISABLE_EXEC=$DISABLE_EXEC /usr/bin/python3 $INSTALL_DIR/server_agent.py > $INSTALL_DIR/server_agent.log 2>&1"
  (crontab -l 2>/dev/null | grep -v "server_agent.py" || true; echo "$CRON_LINE") | crontab -
fi

if [ "$(id -u)" -ne 0 ] && ! id -nG "$(id -un)" | grep -qw docker; then
  echo ""
  echo "⚠️  User '$(id -un)' is not in the 'docker' group yet."
  echo "   Run: sudo usermod -aG docker $(id -un) && newgrp docker"
  echo "   (Note: membership in the 'docker' group grants root-equivalent host privileges.)"
fi

SCHEME="http"
if [ -n "$TLS_CERT" ] && [ -n "$TLS_KEY" ]; then
  SCHEME="https"
fi
LAN_IP="${DETECTED_IP:-$(hostname -I 2>/dev/null | awk '{print $1}')}"
echo ""
echo "✅ NodeVigil Agent is running!"
if [ "$USED_SYSTEMD" = true ]; then
  echo "   Mode        : systemd ($SERVICE_NAME, env: $ENV_FILE)"
else
  echo "   Mode        : nohup + @reboot cron fallback"
fi
echo "   Install dir : $INSTALL_DIR"
echo "   Bind host   : $HOST:$PORT"
echo "   Server URL  : ${SCHEME}://${LAN_IP:-<YOUR_SERVER_IP>}:$PORT"
echo "   Bearer Token: $API_TOKEN"
echo ""
echo "If you use UFW firewall, allow port $PORT:"
echo "   sudo ufw allow $PORT/tcp"

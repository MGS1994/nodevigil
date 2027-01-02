#!/usr/bin/env python3
"""
Lightweight Docker Server Monitor Agent for the Server Monitor Android app.
Zero external dependencies (Python 3 standard library + docker CLI).

Usage:
  PORT=8085 API_TOKEN=my-secret python3 server_agent.py
"""

import base64
from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import glob
from collections import deque
import hashlib
import hmac
import json
import logging
import os
import pathlib
import platform
import py_compile
import re
import secrets
import shutil
import socket
import sqlite3
import ssl
import subprocess
import sys
import tarfile
import tempfile
import threading
import time
import urllib.error
import urllib.request
from urllib.parse import parse_qs, urlparse

AGENT_VERSION = "5.1.16.beta"
HOST = os.environ.get("HOST", "127.0.0.1").strip() or "127.0.0.1"
PORT = int(os.environ.get("PORT", "8085"))
API_TOKEN = os.environ.get("API_TOKEN", "").strip()
TLS_CERT = os.environ.get("TLS_CERT", "").strip()
TLS_KEY = os.environ.get("TLS_KEY", "").strip()
READ_ONLY = os.environ.get("READ_ONLY", "false").strip().lower() in ("1", "true", "yes")
DISABLE_EXEC = os.environ.get("DISABLE_EXEC", "false").strip().lower() in ("1", "true", "yes")
ALLOW_EXEC = os.environ.get("ALLOW_EXEC", "false").strip().lower() in ("1", "true", "yes")
EXEC_ENABLED = ALLOW_EXEC and not DISABLE_EXEC and not READ_ONLY
ALLOW_POWER = os.environ.get("ALLOW_POWER", "false").strip().lower() in ("1", "true", "yes")
POWER_ENABLED = ALLOW_POWER and not READ_ONLY
ALLOW_STACK_DEPLOY = os.environ.get("ALLOW_STACK_DEPLOY", "false").strip().lower() in ("1", "true", "yes")
STACK_DEPLOY_ENABLED = ALLOW_STACK_DEPLOY and not READ_ONLY
STACKS_DIR = os.environ.get("STACKS_DIR", "").strip()
BACKUP_RETENTION_COUNT = max(1, int(os.environ.get("BACKUP_RETENTION_COUNT", "5")))
AUTO_BACKUP_ENABLED = os.environ.get("AUTO_BACKUP_ENABLED", "false").strip().lower() in ("1", "true", "yes")
AUTO_BACKUP_INTERVAL_HOURS = max(1, int(os.environ.get("AUTO_BACKUP_INTERVAL_HOURS", "24")))
AUTO_BACKUP_SERVICES = [s.strip() for s in os.environ.get("AUTO_BACKUP_SERVICES", "").split(",") if s.strip()]
WEBHOOK_URL = os.environ.get("WEBHOOK_URL", "").strip()
WEBHOOK_TYPE = os.environ.get("WEBHOOK_TYPE", "auto").strip().lower() or "auto"
WEBHOOK_COOLDOWN_SEC = max(60, int(os.environ.get("WEBHOOK_COOLDOWN_SEC", "900")))
ALLOW_INSECURE_NO_AUTH = os.environ.get("ALLOW_INSECURE_NO_AUTH", "false").strip().lower() in ("1", "true", "yes")
ALLOW_UNSIGNED_AGENT_UPDATE = os.environ.get("ALLOW_UNSIGNED_AGENT_UPDATE", "false").strip().lower() in ("1", "true", "yes")

_AUTH_RATE_LOCK = threading.Lock()
_AUTH_FAILURES = {}
_AUTH_BLOCKED_UNTIL = {}
_AUTH_MAX_FAILURES = 10
_AUTH_WINDOW_SECONDS = 60.0
_AUTH_LOCKOUT_SECONDS = 60.0


def _redact_secrets(text):
    if text is None:
        return ""
    s = str(text)
    if API_TOKEN:
        s = s.replace(API_TOKEN, "[REDACTED]")
    s = re.sub(r"(?i)(Bearer\s+)[^\s\"']+", r"\1[REDACTED]", s)
    s = re.sub(r"(?i)(Token\s+)[^\s\"']+", r"\1[REDACTED]", s)
    s = re.sub(r"(?i)(API_TOKEN|TOKEN|PASSWORD|SECRET)=([^\s&]+)", r"\1=[REDACTED]", s)
    return s


def _check_auth_rate_limit(client_ip):
    now = time.monotonic()
    with _AUTH_RATE_LOCK:
        blocked_until = _AUTH_BLOCKED_UNTIL.get(client_ip, 0.0)
        if blocked_until > now:
            return False, max(1, int(blocked_until - now))
        if client_ip in _AUTH_BLOCKED_UNTIL:
            _AUTH_BLOCKED_UNTIL.pop(client_ip, None)
        return True, 0


def _record_auth_failure(client_ip):
    now = time.monotonic()
    with _AUTH_RATE_LOCK:
        attempts = [t for t in _AUTH_FAILURES.get(client_ip, []) if now - t <= _AUTH_WINDOW_SECONDS]
        attempts.append(now)
        _AUTH_FAILURES[client_ip] = attempts
        if len(attempts) >= _AUTH_MAX_FAILURES:
            _AUTH_BLOCKED_UNTIL[client_ip] = now + _AUTH_LOCKOUT_SECONDS
            _AUTH_FAILURES.pop(client_ip, None)


def _clear_auth_failures(client_ip):
    with _AUTH_RATE_LOCK:
        _AUTH_FAILURES.pop(client_ip, None)
        _AUTH_BLOCKED_UNTIL.pop(client_ip, None)

AGENT_SIGNING_PUBKEY_PEM = """-----BEGIN PUBLIC KEY-----
MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE7Ogn1Ny3p0UWd9VCYTNHkU6eWZSt
yGBVdNytno4sD7qfkd8iNRNHHNISvsEXEPeFUt9pJUIaRKGriWBa8E/b5A==
-----END PUBLIC KEY-----
"""

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(message)s",
)
logger = logging.getLogger("server_agent")

_DIAG_LOG_RING = deque(maxlen=250)


class _RingBufferLogHandler(logging.Handler):
    def emit(self, record):
        try:
            msg = self.format(record)
            _DIAG_LOG_RING.append(_redact_secrets(msg))
        except Exception:
            pass


_ring_handler = _RingBufferLogHandler()
_ring_handler.setFormatter(logging.Formatter("%(asctime)s [%(levelname)s] %(message)s"))
logger.addHandler(_ring_handler)


def validate_service_id(service_id):
    if not re.match(r"^[a-zA-Z0-9][a-zA-Z0-9_.-]*$", service_id):
        raise ValueError("Invalid container name")
    rc, out, _ = run_cmd(["docker", "ps", "-a", "--format", "{{.Names}}"], timeout=5)
    if rc != 0:
        raise RuntimeError("Failed to list containers")
    valid = {line.strip() for line in out.splitlines() if line.strip()}
    if service_id not in valid:
        raise LookupError(f"Unknown container: {service_id}")

_cpu_lock = threading.Lock()
_prev_cpu_sample = None

_net_lock = threading.Lock()
_prev_net_sample = None
_prev_svc_net = {}

_cache_lock = threading.Lock()
_snapshot_cond = threading.Condition(_cache_lock)
_cached_snapshot = None
_cached_snapshot_ts = 0.0
_snapshot_seq = 0
_executor = ThreadPoolExecutor(max_workers=6)

_HISTORY_DB_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "metrics_history.db")
_history_lock = threading.Lock()
_last_history_record_ts = 0.0

_update_check_lock = threading.Lock()
# image -> (checked_ts, available_update_str_or_None)
_update_cache = {}
_major_update_cache = {}
_UPDATE_CHECK_INTERVAL_SEC = 900.0  # 15 minutes


def _read_proc_stat():
    with open("/proc/stat", "r", encoding="utf-8") as f:
        parts = f.readline().split()
    # cpu user nice system idle iowait irq softirq steal
    vals = [int(x) for x in parts[1:9]]
    idle = vals[3] + (vals[4] if len(vals) > 4 else 0)
    total = sum(vals)
    return total, idle


def get_cpu_percent():
    global _prev_cpu_sample
    try:
        with _cpu_lock:
            now_sample = _read_proc_stat()
            if _prev_cpu_sample is None:
                _prev_cpu_sample = now_sample
                time.sleep(0.15)
                now_sample = _read_proc_stat()
            prev_total, prev_idle = _prev_cpu_sample
            _prev_cpu_sample = now_sample
            total_delta = now_sample[0] - prev_total
            idle_delta = now_sample[1] - prev_idle
            if total_delta <= 0:
                return 0.0
            return round(((total_delta - idle_delta) / total_delta) * 100.0, 1)
    except Exception:
        return 0.0


def run_cmd(args, timeout=15, cwd=None):
    res = subprocess.run(args, capture_output=True, text=True, timeout=timeout, cwd=cwd)
    return res.returncode, res.stdout.strip(), res.stderr.strip()


def run_cmd_streaming_idle(args, idle_timeout=180, max_timeout=3600, cwd=None, line_cb=None):
    """Run a command with an inactivity timeout that resets whenever output is produced."""
    import queue

    proc = subprocess.Popen(
        args,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
        bufsize=1,
        cwd=cwd,
    )
    q = queue.Queue()

    def _reader():
        try:
            assert proc.stdout is not None
            for line in proc.stdout:
                q.put(line)
        finally:
            q.put(None)

    t = threading.Thread(target=_reader, daemon=True)
    t.start()
    lines = []
    start_ts = time.time()
    last_activity_ts = start_ts
    eof = False
    while not eof:
        now = time.time()
        if now - start_ts > max_timeout:
            proc.kill()
            proc.wait(timeout=5)
            return 124, "\n".join(lines[-25:]), f"Command exceeded maximum timeout ({max_timeout}s)"
        remaining_idle = idle_timeout - (now - last_activity_ts)
        if remaining_idle <= 0:
            proc.kill()
            proc.wait(timeout=5)
            return 124, "\n".join(lines[-25:]), f"Command stalled with no output for {idle_timeout}s"
        try:
            item = q.get(timeout=min(2.0, remaining_idle))
        except queue.Empty:
            if proc.poll() is not None and q.empty():
                break
            continue
        if item is None:
            eof = True
        else:
            last_activity_ts = time.time()
            stripped = item.rstrip("\r\n")
            if stripped:
                lines.append(stripped)
                if len(lines) > 100:
                    lines = lines[-100:]
                if line_cb:
                    try:
                        line_cb(stripped)
                    except Exception:
                        pass

    rc = proc.wait(timeout=10)
    if proc.stdout is not None:
        try:
            proc.stdout.close()
        except Exception:
            pass
    out = "\n".join(lines)
    return rc, out, ("" if rc == 0 else out)


def get_docker_disk_summary():
    rc, out, _ = run_cmd(
        ["docker", "system", "df", "--format", "{{.Type}}: {{.Size}} ({{.Reclaimable}} reclaimable)"],
        timeout=5,
    )
    if rc != 0 or not out:
        return None
    parts = [line.strip() for line in out.splitlines() if line.strip()]
    return " • ".join(parts[:2]) if parts else None


def _read_net_bytes():
    rx_total = 0
    tx_total = 0
    with open("/proc/net/dev", "r", encoding="utf-8") as f:
        lines = f.readlines()[2:]
    for line in lines:
        if ":" not in line:
            continue
        iface, data = line.split(":", 1)
        iface = iface.strip()
        if iface == "lo" or iface.startswith(("veth", "docker", "br-")):
            continue
        cols = data.split()
        if len(cols) >= 9:
            rx_total += int(cols[0])
            tx_total += int(cols[8])
    return rx_total, tx_total


def get_network_mbps():
    global _prev_net_sample
    try:
        with _net_lock:
            now = time.time()
            rx_now, tx_now = _read_net_bytes()
            if _prev_net_sample is None:
                _prev_net_sample = (now, rx_now, tx_now)
                return 0.0, 0.0
            prev_t, prev_rx, prev_tx = _prev_net_sample
            dt = now - prev_t
            _prev_net_sample = (now, rx_now, tx_now)
            if dt <= 0.05:
                return 0.0, 0.0
            in_mbps = round((max(0, rx_now - prev_rx) * 8.0) / (dt * 1_000_000.0), 2)
            out_mbps = round((max(0, tx_now - prev_tx) * 8.0) / (dt * 1_000_000.0), 2)
            return in_mbps, out_mbps
    except Exception:
        return 0.0, 0.0


def get_disks_info():
    disks = []
    rc, out, _ = run_cmd(
        ["df", "-B1", "-x", "tmpfs", "-x", "devtmpfs", "-x", "overlay", "-x", "squashfs", "-x", "efivarfs"],
        timeout=5,
    )
    if rc == 0 and out:
        for line in out.splitlines()[1:]:
            parts = line.split()
            if len(parts) < 6:
                continue
            fs = parts[0]
            mount = parts[5]
            if mount.startswith("/boot"):
                continue
            try:
                total_gb = round(int(parts[1]) / (1024**3), 1)
                used_gb = round(int(parts[2]) / (1024**3), 1)
                free_gb = round(int(parts[3]) / (1024**3), 1)
            except ValueError:
                continue
            is_local = fs.startswith("/dev/")
            disks.append({
                "mountPoint": mount,
                "filesystem": fs,
                "usedGb": used_gb,
                "totalGb": total_gb,
                "freeGb": free_gb,
                "isLocal": is_local,
            })

    local_disks = [d for d in disks if d["isLocal"]]
    if local_disks:
        comb_used = round(sum(d["usedGb"] for d in local_disks), 1)
        comb_total = round(sum(d["totalGb"] for d in local_disks), 1)
        comb_free = round(sum(d["freeGb"] for d in local_disks), 1)
    else:
        disk = shutil.disk_usage("/")
        comb_total = round(disk.total / (1024**3), 1)
        comb_used = round(disk.used / (1024**3), 1)
        comb_free = round(disk.free / (1024**3), 1)
    return comb_used, comb_total, comb_free, disks


def get_cpu_info():
    model = ""
    try:
        with open("/proc/cpuinfo", "r", encoding="utf-8") as f:
            for line in f:
                if ":" in line:
                    k, v = line.split(":", 1)
                    key = k.strip().lower()
                    if key in ("model name", "hardware", "processor") and v.strip():
                        val = v.strip()
                        if not val.isdigit():
                            model = val
                            break
    except Exception:
        pass
    cores = os.cpu_count() or 1
    arch = platform.machine() or ""
    temp_c = None
    try:
        for path in sorted(glob.glob("/sys/class/thermal/thermal_zone*/temp")):
            with open(path, "r", encoding="utf-8") as f:
                raw = f.read().strip()
            if raw:
                val = float(raw)
                if val > 1000:
                    val /= 1000.0
                if 5.0 <= val <= 125.0:
                    temp_c = round(val, 1)
                    break
    except Exception:
        pass
    return model, cores, arch, temp_c


def get_host_metrics():
    cpu_pct = get_cpu_percent()
    net_in_mbps, net_out_mbps = get_network_mbps()

    mem_total_gb, mem_used_gb = 1.0, 0.0
    try:
        info = {}
        with open("/proc/meminfo", "r", encoding="utf-8") as f:
            for line in f:
                k, v = line.split(":", 1)
                info[k.strip()] = int(v.strip().split()[0])
        total_kb = info.get("MemTotal", 1)
        avail_kb = info.get("MemAvailable", info.get("MemFree", 0))
        mem_total_gb = round(total_kb / (1024 * 1024), 2)
        mem_used_gb = round(max(0, total_kb - avail_kb) / (1024 * 1024), 2)
    except Exception:
        pass

    disk_used_gb, disk_total_gb, disk_free_gb, disks = get_disks_info()
    cpu_model, cpu_cores, cpu_arch, cpu_temp_c = get_cpu_info()

    uptime_str = "—"
    try:
        with open("/proc/uptime", "r", encoding="utf-8") as f:
            secs = int(float(f.read().split()[0]))
        days, rem = divmod(secs, 86400)
        hours, rem = divmod(rem, 3600)
        mins, _ = divmod(rem, 60)
        uptime_str = f"{days}d {hours:02d}h {mins:02d}m"
    except Exception:
        pass

    os_upd = get_os_update_status()
    return {
        "agentVersion": AGENT_VERSION,
        "osUpdatesCount": os_upd["osUpdatesCount"],
        "rebootRequired": os_upd["rebootRequired"],
        "gpu": get_gpu_status(),
        "readOnly": READ_ONLY,
        "execDisabled": not EXEC_ENABLED,
        "execEnabled": EXEC_ENABLED,
        "stackDeployEnabled": STACK_DEPLOY_ENABLED,
        "powerEnabled": POWER_ENABLED,
        "tlsEnabled": bool(TLS_CERT and TLS_KEY),
        "name": socket.gethostname(),
        "host": socket.gethostname(),
        "osInfo": f"{platform.system()} {platform.release()}",
        "uptime": uptime_str,
        "health": "ONLINE",
        "cpuUsagePercent": cpu_pct,
        "cpuModel": cpu_model,
        "cpuCores": cpu_cores,
        "cpuArch": cpu_arch,
        "cpuTempC": cpu_temp_c,
        "memoryUsedGb": mem_used_gb,
        "memoryTotalGb": mem_total_gb,
        "diskUsedGb": disk_used_gb,
        "diskTotalGb": disk_total_gb,
        "diskFreeGb": disk_free_gb,
        "disks": disks,
        "networkInMbps": net_in_mbps,
        "networkOutMbps": net_out_mbps,
        "dockerDiskSummary": get_docker_disk_summary(),
    }


_OS_UPD_CACHE_LOCK = threading.Lock()
_OS_UPD_CACHE = (0.0, {"osUpdatesCount": 0, "rebootRequired": False})


def get_top_disk_consumers():
    candidates = ["/var/lib/docker", "/var/log", "/opt", "/home", "/DATA", "/mnt", "/tmp"]
    existing = [p for p in candidates if os.path.isdir(p)]
    results = []
    for path in existing:
        rc, out, _ = run_cmd(["du", "-sm", path], timeout=6)
        if rc == 0 and out:
            first_line = out.strip().splitlines()[0]
            parts = first_line.split(None, 1)
            if parts and parts[0].isdigit():
                results.append({"path": path, "sizeMb": int(parts[0])})
    results.sort(key=lambda x: x["sizeMb"], reverse=True)
    return {"folders": results}


_ALLOWED_RESTART_POLICIES = {"no", "always", "unless-stopped", "on-failure"}


def _execute_host_power(action):
    act = str(action or "").strip().lower()
    if act == "reboot":
        candidates = [
            ["systemctl", "reboot"],
            ["sudo", "-n", "systemctl", "reboot"],
            ["sudo", "-n", "/sbin/reboot"],
            ["/sbin/reboot"],
        ]
    elif act == "shutdown":
        candidates = [
            ["systemctl", "poweroff"],
            ["sudo", "-n", "systemctl", "poweroff"],
            ["sudo", "-n", "/sbin/shutdown", "-h", "now"],
            ["/sbin/shutdown", "-h", "now"],
        ]
    else:
        raise ValueError(f"Unsupported power action: {action}")
    last_err = ""
    for cmd in candidates:
        rc, _, err = run_cmd(cmd, timeout=10)
        if rc == 0:
            return cmd
        last_err = (err or "").strip()
    logger.error("Host power action '%s' failed: %s", act, last_err or "permission denied")
    return None


def _update_container_limits(service_id, memory_limit_mb=None, restart_policy=None):
    cmd = ["docker", "update"]
    applied = []
    if restart_policy is not None and str(restart_policy).strip():
        rp = str(restart_policy).strip().lower()
        if rp not in _ALLOWED_RESTART_POLICIES:
            raise ValueError(f"Unsupported restart policy: {rp}")
        cmd.append(f"--restart={rp}")
        applied.append(f"restart={rp}")
    if memory_limit_mb is not None:
        mem = int(memory_limit_mb)
        if mem == 0:
            pass
        elif mem < 16 or mem > 1_048_576:
            raise ValueError("Memory limit must be 0 (unchanged) or between 16 and 1048576 MB")
        else:
            cmd.extend([f"--memory={mem}m", f"--memory-swap={mem}m"])
            applied.append(f"memory={mem}MB")
    if not applied:
        raise ValueError("Specify memoryLimitMb or restartPolicy to update")
    cmd.append(service_id)
    rc, _, err = run_cmd(cmd, timeout=20)
    if rc != 0:
        raise RuntimeError(err or "docker update failed")
    return f"Updated {service_id} ({', '.join(applied)})"


def get_os_update_status():
    global _OS_UPD_CACHE
    now = time.time()
    with _OS_UPD_CACHE_LOCK:
        if now - _OS_UPD_CACHE[0] < 1800.0:
            return dict(_OS_UPD_CACHE[1])
    reboot_req = os.path.exists("/var/run/reboot-required")
    updates_cnt = 0
    if shutil.which("apt-get"):
        rc, out, _ = run_cmd(["apt-get", "-s", "-o", "Debug::NoLocking=true", "upgrade"], timeout=4)
        if rc == 0 and out:
            updates_cnt = sum(1 for ln in out.splitlines() if ln.startswith("Inst "))
    res = {"osUpdatesCount": updates_cnt, "rebootRequired": reboot_req}
    with _OS_UPD_CACHE_LOCK:
        _OS_UPD_CACHE = (now, res)
    return dict(res)


def parse_mem_mb(mem_str):
    part = mem_str.split("/")[0].strip()
    m = re.match(r"([0-9.]+)\s*([KMG]i?B)", part, re.I)
    if not m:
        return 0
    val = float(m.group(1))
    unit = m.group(2).lower()
    if unit.startswith("g"):
        return int(val * 1024)
    if unit.startswith("k"):
        return int(val / 1024)
    return int(val)


def _parse_size_bytes(size_str):
    m = re.match(r"([0-9.]+)\s*([KMGT]?i?B)", size_str.strip(), re.I)
    if not m:
        return 0
    val = float(m.group(1))
    unit = m.group(2).lower()
    if unit.startswith("t"):
        return int(val * (1024**4))
    if unit.startswith("g"):
        return int(val * (1024**3))
    if unit.startswith("m"):
        return int(val * (1024**2))
    if unit.startswith("k"):
        return int(val * 1024)
    return int(val)


def get_stats_map():
    rc, out, _ = run_cmd(
        ["docker", "stats", "--no-stream", "--format", "{{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.NetIO}}"],
        timeout=15,
    )
    stats = {}
    if rc != 0 or not out:
        return stats
    now = time.time()
    for line in out.splitlines():
        parts = line.split("\t")
        if len(parts) >= 3:
            name = parts[0].strip()
            cpu = float(parts[1].replace("%", "").strip() or 0.0)
            mem_raw = parts[2]
            mem_mb = parse_mem_mb(mem_raw)
            mem_limit_mb = parse_mem_mb(mem_raw.split("/", 1)[1]) if "/" in mem_raw else 0
            net_raw = parts[3].strip() if len(parts) > 3 else ""
            net_in_mbps, net_out_mbps = 0.0, 0.0
            net_summary = ""
            if "/" in net_raw:
                rx_str, tx_str = net_raw.split("/", 1)
                rx_b = _parse_size_bytes(rx_str)
                tx_b = _parse_size_bytes(tx_str)
                net_summary = f"{rx_str.strip()} ↓ / {tx_str.strip()} ↑"
                prev = _prev_svc_net.get(name)
                _prev_svc_net[name] = (now, rx_b, tx_b)
                if prev is not None:
                    dt = now - prev[0]
                    if dt > 0.1:
                        net_in_mbps = round((max(0, rx_b - prev[1]) * 8.0) / (dt * 1_000_000.0), 2)
                        net_out_mbps = round((max(0, tx_b - prev[2]) * 8.0) / (dt * 1_000_000.0), 2)
            stats[name] = (cpu, mem_mb, mem_limit_mb, net_in_mbps, net_out_mbps, net_summary)
    return stats


def get_logs(name, tail=5):
    rc, out, err = run_cmd(["docker", "logs", "--tail", str(tail), name], timeout=8)
    text = "\n".join(part for part in (out, err) if part)
    return [line for line in text.splitlines()[-tail:] if line.strip()] if rc == 0 else []


def map_status(raw_status):
    s = raw_status.lower()
    if "paused" in s:
        return "PAUSED"
    if s.startswith("up"):
        return "RUNNING"
    if "restarting" in s:
        return "UPDATING"
    if "exited" in s or "created" in s:
        return "STOPPED"
    return "ERROR"


def extract_first_host_port(ports_str):
    tcp_mappings = re.findall(r":(\d+)->(\d+)/tcp", ports_str)
    if tcp_mappings:
        preferred_cports = {"80", "8080", "8096", "8989", "9696", "3001", "8190"}
        for host_p, cont_p in tcp_mappings:
            if cont_p in preferred_cports:
                return int(host_p)
        for host_p, cont_p in tcp_mappings:
            if host_p not in ("53", "67", "123") and cont_p not in ("53", "67", "123"):
                return int(host_p)
        return int(tcp_mappings[0][0])
    m = re.search(r":(\d+)->", ports_str)
    if m:
        return int(m.group(1))
    m2 = re.search(r"(\d+)/tcp", ports_str)
    return int(m2.group(1)) if m2 else None


def fetch_json_quick(url, timeout=0.8):
    try:
        req = urllib.request.Request(url, headers={"Accept": "application/json"})
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            if 200 <= resp.status < 300:
                return json.loads(resp.read().decode("utf-8"))
    except Exception:
        return None
    return None


def get_extra_summary(name, status):
    if status != "RUNNING":
        return None
    if name == "pihole":
        data = fetch_json_quick("http://127.0.0.1:8800/admin/api.php?summary")
        if isinstance(data, dict) and "dns_queries_today" in data:
            return f"{data.get('dns_queries_today')} queries • {data.get('ads_percentage_today')}% blocked"
    elif name == "jellyfin":
        data = fetch_json_quick("http://127.0.0.1:8097/System/Info/Public")
        if isinstance(data, dict) and data.get("Version"):
            return f"Jellyfin v{data.get('Version')}"
    return None


def get_container_version_and_digest(name, fallback_tag):
    rc, out, _ = run_cmd(
        [
            "docker",
            "inspect",
            "-f",
            '{{.Image}}|||{{index .Config.Labels "org.opencontainers.image.version"}}|||{{.State.OOMKilled}}|||{{.State.ExitCode}}|||{{index .Config.Labels "com.docker.compose.project"}}|||{{.HostConfig.NetworkMode}}|||{{index .Config.Labels "com.docker.compose.depends_on"}}|||{{.RestartCount}}',
            name,
        ],
        timeout=5,
    )
    if rc != 0 or not out:
        return fallback_tag, None, False, 0, None, None, [], 0
    parts = out.split("|||")
    image_id = parts[0].strip() if parts else ""
    raw_ver = parts[1].strip() if len(parts) > 1 else ""
    oom_killed = (parts[2].strip().lower() == "true") if len(parts) > 2 else False
    try:
        exit_code = int(parts[3].strip()) if len(parts) > 3 else 0
    except ValueError:
        exit_code = 0

    raw_project = parts[4].strip() if len(parts) > 4 else ""
    compose_project = None if (not raw_project or raw_project == "<no value>") else raw_project

    raw_net_mode = parts[5].strip() if len(parts) > 5 else ""
    network_parent = None
    if raw_net_mode.startswith("container:"):
        parent_ref = raw_net_mode.split(":", 1)[1].strip()
        if parent_ref:
            network_parent = parent_ref

    raw_depends = parts[6].strip() if len(parts) > 6 else ""
    depends_on = []
    if raw_depends and raw_depends != "<no value>":
        for entry in raw_depends.split(","):
            svc_name = entry.split(":", 1)[0].strip()
            if svc_name and svc_name not in depends_on:
                depends_on.append(svc_name)

    try:
        restart_count = int(parts[7].strip()) if len(parts) > 7 else 0
    except ValueError:
        restart_count = 0

    if not raw_ver or raw_ver == "<no value>" or raw_ver.startswith("sha256:"):
        return fallback_tag, image_id, oom_killed, exit_code, compose_project, network_parent, depends_on, restart_count
    # Strip leading 'v' or 'version-' and LinuxServer '-lsXXX' suffix for clean display
    clean = re.sub(r"^(version-|v)", "", raw_ver, flags=re.I)
    clean = re.sub(r"-ls\d+$", "", clean)
    return (clean or fallback_tag), image_id, oom_killed, exit_code, compose_project, network_parent, depends_on, restart_count


_SEMVER_TAG_RE = re.compile(r"^v?(\d+(?:\.\d+){0,3})(?:-ls\d+)?$")


def _parse_semver_tuple(tag_str):
    m = _SEMVER_TAG_RE.match(tag_str.strip())
    if not m:
        return None
    return tuple(int(x) for x in m.group(1).split("."))


def _resolve_dockerhub_repo(image_no_tag):
    """Map image name to a Docker Hub repository slug, including lscr.io mirrors."""
    parts = image_no_tag.split("/", 1)
    if len(parts) == 2:
        registry, rest = parts
        if registry == "lscr.io" and "/" in rest:
            return rest
        if "." in registry or ":" in registry or registry == "localhost":
            return None
        return image_no_tag
    return f"library/{image_no_tag}"


def _check_dockerhub_newer_tag(image_no_tag, current_tag):
    cur_ver = _parse_semver_tuple(current_tag)
    if not cur_ver:
        return None
    repo = _resolve_dockerhub_repo(image_no_tag)
    if not repo:
        return None
    url = f"https://hub.docker.com/v2/repositories/{repo}/tags?page_size=100&ordering=last_updated"
    data = fetch_json_quick(url, timeout=4.0)
    if not isinstance(data, dict):
        return None
    best_ver = cur_ver
    best_name = None
    for item in data.get("results") or []:
        tname = (item.get("name") or "").strip()
        cand = _parse_semver_tuple(tname)
        if not cand or len(cand) != len(cur_ver):
            continue
        if cand > best_ver:
            best_ver = cand
            best_name = tname.lstrip("v")
    return best_name


def check_image_update(image, tag, local_image_id):
    now = time.time()
    with _update_check_lock:
        cached = _update_cache.get(image)
        ttl = _UPDATE_CHECK_INTERVAL_SEC if tag == "latest" else 1800.0
        if cached and (now - cached[0]) < ttl:
            return cached[1]

    available = None
    check_ok = False
    try:
        if tag == "latest":
            rc1, local_digests, err1 = run_cmd(
                ["docker", "image", "inspect", "-f", "{{json .RepoDigests}}", local_image_id or image],
                timeout=10,
            )
            rc2, manifest_out, err2 = run_cmd(
                ["docker", "manifest", "inspect", "-v", image],
                timeout=25,
            )
            if rc1 == 0 and rc2 == 0 and manifest_out:
                remote_digests = set(re.findall(r"sha256:[a-f0-9]{64}", manifest_out))
                local_list = json.loads(local_digests or "[]") or []
                local_hashes = {d.split("@")[-1] for d in local_list if "@" in d}
                if local_image_id and str(local_image_id).strip().startswith("sha256:"):
                    local_hashes.add(str(local_image_id).strip())
                if remote_digests and local_hashes:
                    check_ok = True
                    if local_hashes.isdisjoint(remote_digests):
                        available = "new-image"
            else:
                logger.warning(
                    "Update check failed for %s (rc1=%s rc2=%s): %s",
                    image,
                    rc1,
                    rc2,
                    ((err2 or err1 or "").strip()[:160]),
                )
        else:
            image_no_tag = image.rsplit(":", 1)[0] if ":" in image else image
            available = _check_dockerhub_newer_tag(image_no_tag, tag)
            check_ok = True
    except Exception as e:
        logger.warning("Update check exception for %s: %s", image, e)
        available = None

    with _update_check_lock:
        ttl = _UPDATE_CHECK_INTERVAL_SEC if tag == "latest" else 1800.0
        cache_ts = now if check_ok else (now - ttl + 60.0)
        _update_cache[image] = (cache_ts, available)
    return available


def _check_dockerhub_major_tag(image_no_tag, running_version):
    cur_ver = _parse_semver_tuple(running_version)
    if not cur_ver:
        return None, None
    repo = _resolve_dockerhub_repo(image_no_tag)
    if not repo:
        return None, None
    url = f"https://hub.docker.com/v2/repositories/{repo}/tags?page_size=100&ordering=last_updated"
    data = fetch_json_quick(url, timeout=4.0)
    if not isinstance(data, dict):
        return None, None
    best_major = cur_ver[0]
    best_sem = cur_ver
    short_major_tag = None
    best_sem_tag = None
    for item in data.get("results") or []:
        tname = (item.get("name") or "").strip()
        if re.match(r"^\d+$", tname):
            maj = int(tname)
            if maj > cur_ver[0] and maj >= best_major:
                best_major = maj
                short_major_tag = tname
            continue
        cand = _parse_semver_tuple(tname)
        if cand and cand[0] > cur_ver[0] and cand > best_sem:
            best_sem = cand
            best_sem_tag = tname.lstrip("v")
    if best_sem > cur_ver or short_major_tag:
        target_tag = short_major_tag if (short_major_tag and int(short_major_tag) >= best_sem[0]) else best_sem_tag
        target_ver = best_sem_tag or target_tag
        return target_tag, target_ver
    return None, None


def check_major_image_update(image, tag, running_version):
    if tag != "latest" and not re.match(r"^v?\d+$", tag.strip()):
        return None, None
    image_no_tag = image.rsplit(":", 1)[0] if ":" in image else image
    cache_key = (image_no_tag, str(running_version))
    now = time.time()
    with _update_check_lock:
        cached = _major_update_cache.get(cache_key)
        if cached and (now - cached[0]) < 1800.0:
            return cached[1]
    res = (None, None)
    try:
        res = _check_dockerhub_major_tag(image_no_tag, running_version)
    except Exception:
        res = (None, None)
    with _update_check_lock:
        _major_update_cache[cache_key] = (now, res)
    return res


def get_services(include_logs=True):
    rc, out, err = run_cmd(
        ["docker", "ps", "-a", "--format", "{{.Names}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}"]
    )
    if rc != 0:
        raise RuntimeError(err or "Failed to run docker ps")

    stats_map = get_stats_map()
    rows = []
    for line in out.splitlines():
        parts = line.split("\t")
        if len(parts) < 3:
            continue
        rows.append((
            parts[0].strip(),
            parts[1].strip(),
            parts[2].strip(),
            parts[3].strip() if len(parts) > 3 else "",
        ))

    def build_service(row):
        name, image, raw_status, ports = row
        tag = image.split(":")[-1] if ":" in image else "latest"
        current_ver, local_img_id, oom_killed, exit_code, compose_project, network_parent, depends_on, restart_count = get_container_version_and_digest(name, tag)
        available_update = check_image_update(image, tag, local_img_id)
        major_tag, major_ver = check_major_image_update(image, tag, current_ver)
        cpu, mem_mb, mem_limit_mb, net_in_mbps, net_out_mbps, net_summary = stats_map.get(name, (0.0, 0, 0, 0.0, 0.0, ""))
        health_match = re.search(r"\((healthy|unhealthy|health: starting)\)", raw_status)
        health_note = health_match.group(1) if health_match else None
        mapped_status = map_status(raw_status)
        crash_loop = ("restarting" in raw_status.lower()) or (
            restart_count >= 3 and (mapped_status != "RUNNING" or "second" in raw_status.lower())
        )
        return {
            "id": name,
            "name": name,
            "description": image,
            "image": image,
            "portsSummary": ports,
            "healthNote": health_note,
            "extraSummary": get_extra_summary(name, mapped_status),
            "status": mapped_status,
            "oomKilled": oom_killed,
            "exitCode": exit_code,
            "restartCount": restart_count,
            "crashLoop": crash_loop,
            "composeProject": compose_project,
            "networkParent": network_parent,
            "dependsOn": depends_on,
            "currentVersion": current_ver,
            "availableUpdateVersion": available_update,
            "majorUpdateTag": major_tag,
            "majorUpdateVersion": major_ver,
            "port": extract_first_host_port(ports),
            "pid": None,
            "cpuPercent": cpu,
            "memoryMb": mem_mb,
            "memoryLimitMb": mem_limit_mb,
            "netInMbps": net_in_mbps,
            "netOutMbps": net_out_mbps,
            "netSummary": net_summary,
            "uptime": raw_status,
            "recentLogs": get_logs(name, tail=5) if include_logs else [],
        }

    return list(_executor.map(build_service, rows))


def _init_history_db():
    with sqlite3.connect(_HISTORY_DB_PATH) as conn:
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS metrics_history (
                ts_ms INTEGER PRIMARY KEY,
                cpu REAL NOT NULL,
                mem REAL NOT NULL,
                disk REAL NOT NULL,
                net_in REAL NOT NULL,
                net_out REAL NOT NULL
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS probe_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                bookmark_id TEXT NOT NULL,
                ts_ms INTEGER NOT NULL,
                ok INTEGER NOT NULL,
                latency_ms INTEGER NOT NULL,
                status_code INTEGER NOT NULL
            )
            """
        )
        conn.execute("CREATE INDEX IF NOT EXISTS idx_probe_bm_ts ON probe_history (bookmark_id, ts_ms)")
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS data_usage_daily (
                day TEXT PRIMARY KEY,
                rx_bytes INTEGER NOT NULL DEFAULT 0,
                tx_bytes INTEGER NOT NULL DEFAULT 0
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS service_data_usage_daily (
                day TEXT NOT NULL,
                service_id TEXT NOT NULL,
                rx_bytes INTEGER NOT NULL DEFAULT 0,
                tx_bytes INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (day, service_id)
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS lan_device_data_usage_daily (
                day TEXT NOT NULL,
                device_key TEXT NOT NULL,
                ip TEXT NOT NULL DEFAULT '',
                mac TEXT NOT NULL DEFAULT '',
                hostname TEXT NOT NULL DEFAULT '',
                rx_bytes INTEGER NOT NULL DEFAULT 0,
                tx_bytes INTEGER NOT NULL DEFAULT 0,
                last_seen_ms INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (day, device_key)
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS known_lan_devices (
                mac TEXT PRIMARY KEY,
                ip TEXT NOT NULL DEFAULT '',
                hostname TEXT NOT NULL DEFAULT '',
                first_seen_ms INTEGER NOT NULL DEFAULT 0,
                last_seen_ms INTEGER NOT NULL DEFAULT 0
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS device_aliases (
                device_key TEXT PRIMARY KEY,
                alias TEXT NOT NULL DEFAULT ''
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS data_usage_alerts_sent (
                alert_key TEXT PRIMARY KEY,
                sent_ms INTEGER NOT NULL DEFAULT 0
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS kernel_last_counters (
                device_key TEXT PRIMARY KEY,
                rx_bytes INTEGER NOT NULL DEFAULT 0,
                tx_bytes INTEGER NOT NULL DEFAULT 0,
                updated_ms INTEGER NOT NULL DEFAULT 0
            )
            """
        )
        conn.commit()


_prev_history_net_bytes = None


def _record_history_sample(server_metrics):
    global _last_history_record_ts, _prev_history_net_bytes
    now = time.time()
    if now - _last_history_record_ts < 60.0:
        return
    _last_history_record_ts = now
    ts_ms = int(now * 1000)
    mem_total = max(0.01, float(server_metrics.get("memoryTotalGb", 1.0)))
    mem_pct = round((float(server_metrics.get("memoryUsedGb", 0.0)) / mem_total) * 100.0, 1)
    disk_total = max(0.01, float(server_metrics.get("diskTotalGb", 1.0)))
    disk_pct = round((float(server_metrics.get("diskUsedGb", 0.0)) / disk_total) * 100.0, 1)

    net_in_avg = float(server_metrics.get("networkInMbps", 0.0))
    net_out_avg = float(server_metrics.get("networkOutMbps", 0.0))
    try:
        rx_now, tx_now = _read_net_bytes()
        if _prev_history_net_bytes is not None:
            prev_t, prev_rx, prev_tx = _prev_history_net_bytes
            dt = now - prev_t
            if dt >= 1.0:
                rx_delta = max(0, rx_now - prev_rx)
                tx_delta = max(0, tx_now - prev_tx)
                _lan_cfg = _get_ntopng_config()
                if _lan_cfg.get("lanSource") in ("ntopng", "kernel"):
                    try:
                        _fetch_ntopng_devices()
                    except Exception:
                        pass
                adj_rx, adj_tx = _adjust_gateway_net_deltas(rx_delta, tx_delta)
                net_in_avg = round((adj_rx * 8.0) / (dt * 1_000_000.0), 2)
                net_out_avg = round((adj_tx * 8.0) / (dt * 1_000_000.0), 2)
                _record_data_usage_delta(adj_rx, adj_tx)
        _prev_history_net_bytes = (now, rx_now, tx_now)
    except Exception:
        pass

    cutoff_ms = ts_ms - (7 * 86400 * 1000)
    try:
        with _history_lock:
            with sqlite3.connect(_HISTORY_DB_PATH) as conn:
                conn.execute(
                    "INSERT OR REPLACE INTO metrics_history (ts_ms, cpu, mem, disk, net_in, net_out) VALUES (?, ?, ?, ?, ?, ?)",
                    (
                        ts_ms,
                        float(server_metrics.get("cpuUsagePercent", 0.0)),
                        mem_pct,
                        disk_pct,
                        net_in_avg,
                        net_out_avg,
                    ),
                )
                conn.execute("DELETE FROM metrics_history WHERE ts_ms < ?", (cutoff_ms,))
                conn.commit()
    except Exception:
        logger.exception("Failed to record history sample")


def get_history_samples(range_key):
    now_ms = int(time.time() * 1000)
    window_ms = {
        "1h": 3600 * 1000,
        "24h": 24 * 3600 * 1000,
        "7d": 7 * 24 * 3600 * 1000,
    }.get(range_key, 3600 * 1000)
    since_ms = now_ms - window_ms
    bucket_ms = max(60_000, window_ms // 180)
    with _history_lock:
        with sqlite3.connect(_HISTORY_DB_PATH) as conn:
            if range_key == "1h":
                rows = conn.execute(
                    "SELECT ts_ms, cpu, mem, disk, net_in, net_out, net_in, net_out "
                    "FROM metrics_history WHERE ts_ms >= ? ORDER BY ts_ms ASC",
                    (since_ms,),
                ).fetchall()
            else:
                rows = conn.execute(
                    "SELECT MAX(ts_ms), ROUND(AVG(cpu), 1), ROUND(AVG(mem), 1), ROUND(AVG(disk), 1), "
                    "ROUND(AVG(net_in), 2), ROUND(AVG(net_out), 2), ROUND(MAX(net_in), 2), ROUND(MAX(net_out), 2) "
                    "FROM metrics_history WHERE ts_ms >= ? "
                    "GROUP BY (ts_ms / ?) ORDER BY 1 ASC",
                    (since_ms, bucket_ms),
                ).fetchall()

    return [
        {
            "ts": r[0],
            "cpu": r[1],
            "mem": r[2],
            "disk": r[3],
            "netIn": r[4],
            "netOut": r[5],
            "netInPeak": r[6],
            "netOutPeak": r[7],
        }
        for r in rows
    ]


def refresh_snapshot_cache():
    global _cached_snapshot, _cached_snapshot_ts, _snapshot_seq
    server_metrics = get_host_metrics()
    server_metrics["usedHostPorts"] = get_used_host_ports()
    _record_history_sample(server_metrics)
    services = get_services(include_logs=True)
    _record_service_data_usage(services)
    snapshot = {
        "server": server_metrics,
        "services": services,
    }
    with _snapshot_cond:
        _cached_snapshot = snapshot
        _cached_snapshot_ts = time.time()
        _snapshot_seq += 1
        _snapshot_cond.notify_all()
    if WEBHOOK_URL or _get_webhook_config().get("webhookUrl"):
        threading.Thread(target=_check_alert_webhooks, args=(snapshot,), daemon=True).start()
    return snapshot


_JOBS_LOCK = threading.Lock()
_JOBS_COND = threading.Condition(_JOBS_LOCK)
_JOBS = {}
_JOBS_ORDER = []


def _create_job(kind, target, steps):
    job_id = secrets.token_hex(8)
    job = {
        "id": job_id,
        "kind": kind,
        "target": target,
        "status": "running",
        "step": 0,
        "steps": list(steps),
        "detail": steps[0] if steps else "",
        "error": None,
        "message": None,
        "updatedAt": time.time(),
    }
    with _JOBS_COND:
        _JOBS[job_id] = job
        _JOBS_ORDER.append(job_id)
        while len(_JOBS_ORDER) > 50:
            old = _JOBS_ORDER.pop(0)
            _JOBS.pop(old, None)
        _JOBS_COND.notify_all()
    return job_id


def _update_job(job_id, step=None, status=None, detail=None, error=None, message=None):
    with _JOBS_COND:
        job = _JOBS.get(job_id)
        if not job:
            return
        if step is not None:
            job["step"] = step
        if status is not None:
            job["status"] = status
        if detail is not None:
            job["detail"] = detail
        if error is not None:
            job["error"] = error
        if message is not None:
            job["message"] = message
        job["updatedAt"] = time.time()
        _JOBS_COND.notify_all()


def _get_job(job_id):
    with _JOBS_LOCK:
        job = _JOBS.get(job_id)
        return dict(job) if job else None


def _get_latest_job():
    with _JOBS_LOCK:
        if not _JOBS_ORDER:
            return None
        job = _JOBS.get(_JOBS_ORDER[-1])
        return dict(job) if job else None


_WEBHOOK_LOCK = threading.Lock()
_WEBHOOK_LAST_SENT = {}
_LAST_SMART_CHECK_TS = 0.0
_LAST_SMART_DRIVES = []


def send_push_webhook(title, body, priority="default", webhook_url=None, webhook_type=None):
    url = (webhook_url or _get_webhook_config().get("webhookUrl") or WEBHOOK_URL or "").strip()
    if not url:
        raise ValueError("WEBHOOK_URL is not configured")
    wtype = (webhook_type or WEBHOOK_TYPE or "auto").strip().lower()
    if wtype == "auto":
        lower = url.lower()
        if "discord.com/api/webhooks" in lower or "discordapp.com/api/webhooks" in lower:
            wtype = "discord"
        elif "api.telegram.org/bot" in lower:
            wtype = "telegram"
        elif "/message" in lower and "token=" in lower:
            wtype = "gotify"
        else:
            wtype = "ntfy"

    if wtype == "discord":
        payload = json.dumps({"content": f"**{title}**\n{body}"}).encode("utf-8")
        headers = {"Content-Type": "application/json", "User-Agent": "NodeVigilAgent/4.1"}
    elif wtype == "telegram":
        parsed_tg = urlparse(url)
        qs_tg = parse_qs(parsed_tg.query)
        chat_id = (qs_tg.get("chat_id", [""])[0] or os.environ.get("TELEGRAM_CHAT_ID", "")).strip()
        if not chat_id:
            raise ValueError("Telegram webhook URL requires ?chat_id=<CHAT_ID>")
        url = url.split("?", 1)[0]
        payload = json.dumps({"chat_id": chat_id, "text": f"*{title}*\n{body}", "parse_mode": "Markdown"}).encode("utf-8")
        headers = {"Content-Type": "application/json", "User-Agent": "NodeVigilAgent/4.1"}
    elif wtype == "gotify":
        prio = 8 if priority == "high" else 5
        payload = json.dumps({"title": title, "message": body, "priority": prio}).encode("utf-8")
        headers = {"Content-Type": "application/json", "User-Agent": "NodeVigilAgent/4.1"}
    else:
        payload = body.encode("utf-8")
        headers = {
            "Title": title,
            "Priority": "high" if priority == "high" else "default",
            "User-Agent": "NodeVigilAgent/4.1",
        }
    req = urllib.request.Request(url, data=payload, headers=headers, method="POST")
    with urllib.request.urlopen(req, timeout=8) as resp:
        return resp.status


_WEBHOOK_CONFIG_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "webhook_config.json")
_WEBHOOK_CONFIG_LOCK = threading.Lock()


def _get_webhook_config():
    cfg = {
        "webhookUrl": WEBHOOK_URL,
        "cpuThreshold": 92,
        "memThreshold": 92,
        "diskThreshold": 90,
        "notifyUpdates": False,
        "notifyBackupFailure": True,
        "notifyNewDevice": True,
    }
    with _WEBHOOK_CONFIG_LOCK:
        if os.path.isfile(_WEBHOOK_CONFIG_PATH):
            try:
                with open(_WEBHOOK_CONFIG_PATH, "r", encoding="utf-8") as f:
                    data = json.load(f)
                if isinstance(data, dict):
                    cfg["cpuThreshold"] = max(50, min(99, int(data.get("cpuThreshold", 92))))
                    cfg["memThreshold"] = max(50, min(99, int(data.get("memThreshold", 92))))
                    cfg["diskThreshold"] = max(50, min(99, int(data.get("diskThreshold", 90))))
                    cfg["notifyUpdates"] = bool(data.get("notifyUpdates", False))
                    cfg["notifyBackupFailure"] = bool(data.get("notifyBackupFailure", True))
                    cfg["notifyNewDevice"] = bool(data.get("notifyNewDevice", True))
                    if data.get("webhookUrl") is not None and not WEBHOOK_URL:
                        cfg["webhookUrl"] = str(data.get("webhookUrl") or "").strip()
            except Exception:
                pass
    return cfg


def _save_webhook_config(webhook_url, cpu_thr=92, mem_thr=92, disk_thr=90, notify_updates=False, notify_backup_failure=True, notify_new_device=True):
    global WEBHOOK_URL
    clean_url = str(webhook_url or "").strip()
    if clean_url and not (clean_url.startswith("http://") or clean_url.startswith("https://")):
        raise ValueError("Webhook URL must start with http:// or https://")
    cfg = {
        "webhookUrl": clean_url,
        "cpuThreshold": max(50, min(99, int(cpu_thr))),
        "memThreshold": max(50, min(99, int(mem_thr))),
        "diskThreshold": max(50, min(99, int(disk_thr))),
        "notifyUpdates": bool(notify_updates),
        "notifyBackupFailure": bool(notify_backup_failure),
        "notifyNewDevice": bool(notify_new_device),
    }
    with _WEBHOOK_CONFIG_LOCK:
        with open(_WEBHOOK_CONFIG_PATH, "w", encoding="utf-8") as f:
            json.dump(cfg, f, indent=2)
        WEBHOOK_URL = clean_url
    env_path = _resolve_agent_env_path()
    try:
        if os.path.isfile(env_path) and os.access(env_path, os.W_OK):
            with open(env_path, "r", encoding="utf-8") as f:
                lines = f.read().splitlines()
            updated = False
            out = []
            for ln in lines:
                if ln.startswith("WEBHOOK_URL="):
                    out.append(f"WEBHOOK_URL={clean_url}")
                    updated = True
                else:
                    out.append(ln)
            if not updated:
                out.append(f"WEBHOOK_URL={clean_url}")
            with open(env_path, "w", encoding="utf-8") as f:
                f.write("\n".join(out) + "\n")
    except Exception:
        pass
    return cfg


def get_tailscale_status():
    rc, out, err = run_cmd(["tailscale", "status", "--json"], timeout=4)
    if rc != 0 or not out:
        return {"installed": False, "selfIp": None, "selfDns": None, "peers": [], "error": err or None}
    try:
        data = json.loads(out)
    except Exception as e:
        return {"installed": False, "selfIp": None, "selfDns": None, "peers": [], "error": str(e)}
    self_node = data.get("Self") or {}
    self_ips = self_node.get("TailscaleIPs") or []
    peers = []
    for _, peer in (data.get("Peer") or {}).items():
        if not isinstance(peer, dict):
            continue
        p_ips = peer.get("TailscaleIPs") or []
        peers.append({
            "name": (peer.get("HostName") or peer.get("DNSName") or "peer").rstrip("."),
            "ip": p_ips[0] if p_ips else "",
            "os": peer.get("OS") or "",
            "online": bool(peer.get("Online", False)),
            "relay": peer.get("Relay") or "",
            "curAddr": peer.get("CurAddr") or "",
            "rxBytes": int(peer.get("RxBytes") or 0),
            "txBytes": int(peer.get("TxBytes") or 0),
        })
    peers.sort(key=lambda p: (not p["online"], p["name"].lower()))
    return {
        "installed": True,
        "selfIp": self_ips[0] if self_ips else None,
        "selfDns": (self_node.get("DNSName") or "").rstrip(".") or None,
        "peers": peers,
    }


def _emit_webhook_with_cooldown(key, title, body, priority="default"):
    target_url = (_get_webhook_config().get("webhookUrl") or WEBHOOK_URL or "").strip()
    if not target_url:
        return
    now = time.time()
    with _WEBHOOK_LOCK:
        last = _WEBHOOK_LAST_SENT.get(key, 0.0)
        if now - last < WEBHOOK_COOLDOWN_SEC:
            return
        _WEBHOOK_LAST_SENT[key] = now
    try:
        send_push_webhook(title, body, priority=priority, webhook_url=target_url)
    except Exception as ex:
        logger.warning("Webhook delivery failed (%s): %s", key, ex)


def _check_alert_webhooks(snapshot):
    cfg = _get_webhook_config()
    if not (cfg.get("webhookUrl") or WEBHOOK_URL):
        return
    global _LAST_SMART_CHECK_TS, _LAST_SMART_DRIVES
    srv = snapshot.get("server") or {}
    host = srv.get("name") or "server"
    cpu = float(srv.get("cpuUsagePercent") or 0.0)
    mem_tot = float(srv.get("memoryTotalGb") or 0.0)
    mem_used = float(srv.get("memoryUsedGb") or 0.0)
    mem_pct = (mem_used / mem_tot * 100.0) if mem_tot > 0 else 0.0
    disk_tot = float(srv.get("diskTotalGb") or 0.0)
    disk_used = float(srv.get("diskUsedGb") or 0.0)
    disk_pct = (disk_used / disk_tot * 100.0) if disk_tot > 0 else 0.0

    if cpu >= float(cfg["cpuThreshold"]):
        _emit_webhook_with_cooldown("high_cpu", f"[{host}] High CPU ({cpu:.0f}%)", f"CPU usage reached {cpu:.1f}%", "high")
    if mem_pct >= float(cfg["memThreshold"]):
        _emit_webhook_with_cooldown("high_mem", f"[{host}] High Memory ({mem_pct:.0f}%)", f"Memory {mem_used:.1f}/{mem_tot:.1f} GB", "high")
    if disk_pct >= float(cfg["diskThreshold"]):
        _emit_webhook_with_cooldown("high_disk", f"[{host}] High Disk ({disk_pct:.0f}%)", f"Storage {disk_used:.0f}/{disk_tot:.0f} GB", "high")

    updatable = []
    for svc in snapshot.get("services") or []:
        if svc.get("oomKilled"):
            _emit_webhook_with_cooldown(f"oom_{svc.get('id')}", f"[{host}] OOMKilled: {svc.get('name')}", "Container was killed due to out-of-memory (ExitCode 137).", "high")
        if svc.get("crashLoop"):
            rc_n = int(svc.get("restartCount") or 0)
            _emit_webhook_with_cooldown(f"crashloop_{svc.get('id')}", f"[{host}] Crash Loop: {svc.get('name')}", f"Container is repeatedly restarting ({rc_n} restarts).", "high")
        if svc.get("availableUpdateVersion"):
            updatable.append(svc.get("name") or svc.get("id"))
    if cfg.get("notifyUpdates") and updatable:
        _emit_webhook_with_cooldown("updates_avail", f"[{host}] {len(updatable)} Container Update(s)", f"Updates ready: {', '.join(updatable[:8])}", "default")

    now = time.time()
    if now - _LAST_SMART_CHECK_TS >= 300.0:
        _LAST_SMART_CHECK_TS = now
        try:
            _LAST_SMART_DRIVES = get_smart_drives()
        except Exception:
            pass
    for drv in _LAST_SMART_DRIVES:
        dev = drv.get("device") or "drive"
        health = str(drv.get("health") or "").upper()
        temp = drv.get("tempC")
        if health == "FAILED":
            _emit_webhook_with_cooldown(f"smart_fail_{dev}", f"[{host}] SMART FAILED: {dev}", f"Drive {dev} reported SMART failure!", "high")
        if temp is not None and int(temp) >= 60:
            _emit_webhook_with_cooldown(f"smart_temp_{dev}", f"[{host}] High Drive Temp: {dev}", f"Drive {dev} temperature reached {temp}°C", "high")


def get_used_host_ports():
    ports = set()
    # 1. Read listening TCP/UDP sockets from /proc/net/* (no external tool required)
    for proc_file in ("/proc/net/tcp", "/proc/net/tcp6", "/proc/net/udp", "/proc/net/udp6"):
        try:
            with open(proc_file, "r", encoding="utf-8", errors="ignore") as f:
                lines = f.readlines()[1:]
            for line in lines:
                parts = line.split()
                if len(parts) < 4:
                    continue
                local_addr = parts[1]
                st = parts[3]
                # For tcp, 0A is TCP_LISTEN; for udp, 07 is UDP_CLOSE/unconnected bound
                if proc_file.endswith(("tcp", "tcp6")) and st != "0A":
                    continue
                if ":" in local_addr:
                    port_hex = local_addr.rsplit(":", 1)[1]
                    try:
                        p = int(port_hex, 16)
                        if 1 <= p <= 65535:
                            ports.add(p)
                    except ValueError:
                        pass
        except OSError:
            pass
    # 2. Also include Docker published host ports
    rc, out, _ = run_cmd(["docker", "ps", "--format", "{{.Ports}}"], timeout=4)
    if rc == 0 and out:
        for m in re.finditer(r":(\d+)->\d+", out):
            try:
                p = int(m.group(1))
                if 1 <= p <= 65535:
                    ports.add(p)
            except ValueError:
                pass
    return sorted(ports)


def get_cached_snapshot():
    with _cache_lock:
        snap = _cached_snapshot
    if snap is not None:
        return snap
    return refresh_snapshot_cache()


def _background_collector():
    while True:
        try:
            refresh_snapshot_cache()
            _maybe_run_scheduled_backups()
        except Exception:
            pass
        time.sleep(2.0)


_SENSITIVE_ENV_RE = re.compile(r"(PASS|PWD|TOKEN|SECRET|KEY|AUTH|CREDENTIAL)", re.I)


_BACKUP_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "backups")


def _find_config_mount(service_id):
    rc, out, _ = run_cmd(["docker", "inspect", service_id], timeout=5)
    if rc != 0 or not out:
        return None
    data = json.loads(out)
    if not data:
        return None
    mounts = data[0].get("Mounts") or []
    # Prefer /config bind mount, otherwise writable/config bind mount under homelab paths
    for m in mounts:
        if m.get("Type") == "bind" and m.get("Destination") == "/config" and m.get("Source"):
            return m["Source"]
    allowed_prefixes = ("/home/", "/mnt/", "/opt/", "/srv/", "/DATA/", "/var/")
    excluded_prefixes = ("/var/run/docker.sock", "/run/docker.sock", "/var/lib/docker")
    for m in mounts:
        src = (m.get("Source") or "").strip()
        if (
            m.get("Type") == "bind"
            and m.get("RW", True)
            and src.startswith(allowed_prefixes)
            and not src.startswith(excluded_prefixes)
        ):
            return src
    for m in mounts:
        src = (m.get("Source") or "").strip()
        if (
            m.get("Type") == "bind"
            and src.startswith(allowed_prefixes)
            and not src.startswith(excluded_prefixes)
        ):
            return src
    labels = (data[0].get("Config") or {}).get("Labels") or {}
    working_dir = (labels.get("com.docker.compose.project.working_dir") or "").strip()
    if working_dir and os.path.isdir(working_dir):
        base_dir = _resolve_stacks_dir()
        real_wd = os.path.realpath(working_dir)
        if os.path.commonpath([base_dir, real_wd]) == base_dir and real_wd != base_dir:
            return real_wd
    return None


def _safe_backup_path(service_id, filename=None):
    if not service_id or not re.match(r"^[a-zA-Z0-9][a-zA-Z0-9_.-]*$", service_id):
        raise ValueError("Invalid service name for backup")
    backup_dir_real = os.path.realpath(_BACKUP_DIR)
    if filename:
        fname = os.path.basename(filename.strip())
        if fname != filename.strip() or not fname.startswith(f"{service_id}-") or not fname.endswith(".tar.gz"):
            raise ValueError("Invalid backup filename")
    else:
        fname = f"{service_id}-latest.tar.gz"
    candidate = os.path.realpath(os.path.join(backup_dir_real, fname))
    if os.path.commonpath([backup_dir_real, candidate]) != backup_dir_real:
        raise ValueError("Unsafe backup path")
    return candidate


def _list_service_backup_files(service_id):
    if not service_id or not re.match(r"^[a-zA-Z0-9][a-zA-Z0-9_.-]*$", service_id):
        raise ValueError("Invalid service name for backup")
    if not os.path.isdir(_BACKUP_DIR):
        return []
    prefix = f"{service_id}-"
    matches = []
    for fname in os.listdir(_BACKUP_DIR):
        if fname.startswith(prefix) and fname.endswith(".tar.gz"):
            fpath = _safe_backup_path(service_id, fname)
            if os.path.isfile(fpath):
                matches.append((os.stat(fpath).st_mtime, fname, fpath))
    matches.sort(key=lambda item: item[0], reverse=True)
    return matches


def _validate_tar_archive(backup_file, target_dir):
    target_real = os.path.realpath(target_dir)
    count = 0
    with tarfile.open(backup_file, "r:gz") as tf:
        for member in tf.getmembers():
            count += 1
            if member.isdev() or member.isfifo():
                raise ValueError(f"Unsafe special file in archive: {member.name}")
            posix_parts = pathlib.PurePosixPath(member.name).parts
            if os.path.isabs(member.name) or member.name.startswith("/") or ".." in posix_parts:
                raise ValueError(f"Unsafe path traversal in archive: {member.name}")
            member_dest = os.path.realpath(os.path.join(target_real, member.name))
            if os.path.commonpath([target_real, member_dest]) != target_real:
                raise ValueError(f"Archive entry escapes target directory: {member.name}")
            if member.issym() or member.islnk():
                if os.path.isabs(member.linkname) or member.linkname.startswith("/"):
                    raise ValueError(f"Unsafe absolute link target in archive: {member.name} -> {member.linkname}")
                base_dir = target_real if member.islnk() else os.path.dirname(member_dest)
                link_dest = os.path.realpath(os.path.join(base_dir, member.linkname))
                if os.path.commonpath([target_real, link_dest]) != target_real:
                    raise ValueError(f"Archive link escapes target directory: {member.name} -> {member.linkname}")
    return count


def _verify_service_backup_archive(backup_file):
    if not os.path.isfile(backup_file):
        return False, 0, "Backup archive not found"
    try:
        count = _validate_tar_archive(backup_file, "/tmp/verify_root")
        return True, count, f"Verified • {count} entries"
    except Exception as e:
        return False, 0, str(e) or "Archive integrity check failed"


def _get_service_backup_info(service_id):
    config_path = _find_config_mount(service_id)
    est_mb = 0.0
    if config_path and os.path.isdir(config_path):
        rc, out, _ = run_cmd(["du", "-sm", config_path], timeout=8)
        if rc == 0 and out:
            try:
                est_mb = float(out.split()[0])
            except ValueError:
                est_mb = 0.0
    os.makedirs(_BACKUP_DIR, exist_ok=True)
    free_gb = round(shutil.disk_usage(_BACKUP_DIR).free / (1024**3), 1)
    entries = _list_service_backup_files(service_id)
    backups = []
    for mtime, fname, fpath in entries:
        st = os.stat(fpath)
        ok, fcount, _ = _verify_service_backup_archive(fpath)
        backups.append({
            "filename": fname,
            "timestamp": time.strftime("%Y-%m-%d %H:%M", time.localtime(mtime)),
            "sizeMb": round(st.st_size / (1024 * 1024), 1),
            "verified": ok,
            "fileCount": fcount,
        })
    has_backup = bool(entries)
    backup_ts = backups[0]["timestamp"] if has_backup else None
    backup_mb = backups[0]["sizeMb"] if has_backup else 0.0
    verified = backups[0]["verified"] if has_backup else False
    file_count = backups[0]["fileCount"] if has_backup else 0
    verify_msg = (f"Verified • {file_count} entries" if verified else "Archive integrity check failed") if has_backup else None
    return {
        "hasConfig": bool(config_path and os.path.isdir(config_path)),
        "configPath": config_path or "",
        "estimatedMb": est_mb,
        "freeGb": free_gb,
        "hasBackup": has_backup,
        "backupTimestamp": backup_ts,
        "backupSizeMb": backup_mb,
        "verified": verified,
        "backupFileCount": file_count,
        "verifyMessage": verify_msg,
        "backups": backups,
    }


_BACKUP_EXCLUDE_ARGS = [
    "--ignore-failed-read",
    "--exclude=cache",
    "--exclude=Cache",
    "--exclude=transcodes",
    "--exclude=metadata/People",
    "--exclude=.cache",
    "--exclude=*.log",
]


def _create_service_backup(service_id):
    config_path = _find_config_mount(service_id)
    if not config_path or not os.path.isdir(config_path):
        raise RuntimeError(f"No writable config directory found for {service_id}")
    os.makedirs(_BACKUP_DIR, exist_ok=True)
    stamp = time.strftime("%Y%m%d-%H%M%S", time.localtime())
    backup_file = _safe_backup_path(service_id, f"{service_id}-{stamp}.tar.gz")
    tmp_backup = f"{backup_file}.tmp.{os.getpid()}"
    try:
        rc, _, err = run_cmd(
            ["tar", "-czf", tmp_backup] + _BACKUP_EXCLUDE_ARGS + ["-C", config_path, "."],
            timeout=600,
        )
        if rc != 0 and ("Permission denied" in (err or "") or "Cannot open" in (err or "")):
            # Fallback via Docker when container /config contains root-owned files
            tmp_name = os.path.basename(tmp_backup)
            rc, _, err = run_cmd(
                [
                    "docker", "run", "--rm",
                    "-v", f"{config_path}:/src:ro",
                    "-v", f"{_BACKUP_DIR}:/dst",
                    "alpine",
                    "tar", "-czf", f"/dst/{tmp_name}",
                ] + _BACKUP_EXCLUDE_ARGS + ["-C", "/src", "."],
                timeout=600,
            )
        if rc != 0:
            raise RuntimeError(err or "tar backup failed")
        ok, _, vmsg = _verify_service_backup_archive(tmp_backup)
        if not ok:
            raise RuntimeError(f"Backup verification failed: {vmsg}")
        os.replace(tmp_backup, backup_file)
        # Prune older backups beyond BACKUP_RETENTION_COUNT
        existing = _list_service_backup_files(service_id)
        for _, _, old_path in existing[BACKUP_RETENTION_COUNT:]:
            try:
                os.remove(old_path)
            except OSError:
                pass
        return backup_file
    except Exception:
        if os.path.exists(tmp_backup):
            os.remove(tmp_backup)
        raise


def _list_all_backups():
    if not os.path.isdir(_BACKUP_DIR):
        return {"backups": [], "totalSizeMb": 0.0}
    items = []
    total_bytes = 0
    for fname in os.listdir(_BACKUP_DIR):
        if not fname.endswith(".tar.gz") or "/" in fname or "\\" in fname or ".." in fname:
            continue
        full = os.path.join(_BACKUP_DIR, fname)
        if not os.path.isfile(full):
            continue
        try:
            st = os.stat(full)
        except OSError:
            continue
        total_bytes += st.st_size
        m = re.match(r"^(.+)-(\d{8}-\d{6})\.tar\.gz$", fname)
        svc_name = m.group(1) if m else fname.replace(".tar.gz", "")
        ts_str = time.strftime("%Y-%m-%d %H:%M", time.localtime(st.st_mtime))
        items.append({
            "filename": fname,
            "serviceId": svc_name,
            "sizeMb": round(st.st_size / (1024 * 1024), 2),
            "timestamp": ts_str,
            "mtime": st.st_mtime,
        })
    items.sort(key=lambda x: x["mtime"], reverse=True)
    for it in items:
        it.pop("mtime", None)
    return {"backups": items, "totalSizeMb": round(total_bytes / (1024 * 1024), 2)}


def _delete_backup_file(filename):
    fname = os.path.basename(str(filename or "").strip())
    if not fname or fname != str(filename or "").strip() or not fname.endswith(".tar.gz") or ".." in fname:
        raise ValueError("Invalid backup filename")
    root = os.path.realpath(_BACKUP_DIR)
    full = os.path.realpath(os.path.join(_BACKUP_DIR, fname))
    if not full.startswith(root + os.sep) or not os.path.isfile(full):
        raise FileNotFoundError(f"Backup not found: {fname}")
    os.remove(full)
    return fname


_BACKUP_SCHEDULE_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "backup_schedule.json")
_BACKUP_SCHEDULE_LOCK = threading.Lock()
_BACKUP_SCHED_RUNNING = False


def _get_backup_schedule():
    default_cfg = {
        "enabled": AUTO_BACKUP_ENABLED,
        "intervalHours": AUTO_BACKUP_INTERVAL_HOURS,
        "services": list(AUTO_BACKUP_SERVICES),
        "lastRunTs": 0.0,
        "lastStatus": "",
    }
    with _BACKUP_SCHEDULE_LOCK:
        if os.path.isfile(_BACKUP_SCHEDULE_PATH):
            try:
                with open(_BACKUP_SCHEDULE_PATH, "r", encoding="utf-8") as f:
                    loaded = json.load(f) or {}
                default_cfg.update({
                    "enabled": bool(loaded.get("enabled", default_cfg["enabled"])),
                    "intervalHours": max(1, int(loaded.get("intervalHours", default_cfg["intervalHours"]))),
                    "services": [str(s).strip() for s in (loaded.get("services") or []) if str(s).strip()],
                    "lastRunTs": float(loaded.get("lastRunTs", 0.0) or 0.0),
                    "lastStatus": str(loaded.get("lastStatus", "")),
                })
            except Exception:
                pass
    return default_cfg


def _save_backup_schedule(enabled, interval_hours, services):
    cur = _get_backup_schedule()
    clean_services = []
    for svc in (services or []):
        s = str(svc).strip()
        if s and re.match(r"^[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}$", s):
            clean_services.append(s)
    cur["enabled"] = bool(enabled)
    cur["intervalHours"] = max(1, min(720, int(interval_hours or 24)))
    cur["services"] = clean_services
    with _BACKUP_SCHEDULE_LOCK:
        with open(_BACKUP_SCHEDULE_PATH, "w", encoding="utf-8") as f:
            json.dump(cur, f, indent=2)
    return cur


def _run_scheduled_backups_worker(services):
    global _BACKUP_SCHED_RUNNING
    ok_count = 0
    err_msgs = []
    try:
        for svc in services:
            try:
                validate_service_id(svc)
                _create_service_backup(svc)
                ok_count += 1
            except Exception as ex:
                err_msgs.append(f"{svc}: {ex}")
        status_msg = f"Backed up {ok_count}/{len(services)} service(s)"
        if err_msgs:
            status_msg += f" ({len(err_msgs)} skipped/failed)"
            if _get_webhook_config().get("notifyBackupFailure"):
                _emit_webhook_with_cooldown(
                    "backup_failure",
                    f"[{socket.gethostname()}] Scheduled Backup Failed",
                    "; ".join(err_msgs[:3]),
                    "high",
                )
        with _BACKUP_SCHEDULE_LOCK:
            cur = {}
            if os.path.isfile(_BACKUP_SCHEDULE_PATH):
                try:
                    with open(_BACKUP_SCHEDULE_PATH, "r", encoding="utf-8") as f:
                        cur = json.load(f) or {}
                except Exception:
                    cur = {}
            cur.setdefault("enabled", True)
            cur.setdefault("intervalHours", AUTO_BACKUP_INTERVAL_HOURS)
            cur.setdefault("services", list(services))
            cur["lastRunTs"] = time.time()
            cur["lastStatus"] = status_msg
            with open(_BACKUP_SCHEDULE_PATH, "w", encoding="utf-8") as f:
                json.dump(cur, f, indent=2)
    finally:
        _BACKUP_SCHED_RUNNING = False


def _maybe_run_scheduled_backups():
    global _BACKUP_SCHED_RUNNING
    if _BACKUP_SCHED_RUNNING or READ_ONLY:
        return
    cfg = _get_backup_schedule()
    if not cfg.get("enabled") or not cfg.get("services"):
        return
    interval_sec = max(1, int(cfg.get("intervalHours", 24))) * 3600.0
    if time.time() - float(cfg.get("lastRunTs", 0.0)) < interval_sec:
        return
    _BACKUP_SCHED_RUNNING = True
    threading.Thread(
        target=_run_scheduled_backups_worker,
        args=(list(cfg["services"]),),
        daemon=True,
    ).start()


def _restore_service_backup(service_id, backup_name=None):
    config_path = _find_config_mount(service_id)
    if backup_name:
        backup_file = _safe_backup_path(service_id, backup_name)
    else:
        existing = _list_service_backup_files(service_id)
        if not existing:
            raise LookupError(f"No backup found for {service_id}")
        backup_file = existing[0][2]
    if not os.path.isfile(backup_file):
        raise LookupError(f"No backup found for {service_id}")
    if not config_path or not os.path.isdir(config_path):
        raise RuntimeError(f"Config directory not found for {service_id}")

    config_real = os.path.realpath(config_path)
    parent_dir = os.path.dirname(config_real)
    _validate_tar_archive(backup_file, config_real)

    staging_dir = tempfile.mkdtemp(prefix=f".restore_stage_{service_id}_", dir=parent_dir)
    pre_restore_dir = os.path.join(parent_dir, f".pre_restore_{service_id}_{int(time.time())}")
    stopped = False
    try:
        rc, _, err = run_cmd(["tar", "-xzf", backup_file, "-C", staging_dir], timeout=180)
        if rc != 0:
            raise RuntimeError(err or "tar staging extract failed")

        rc_stop, _, err_stop = run_cmd(["docker", "stop", service_id], timeout=45)
        if rc_stop != 0:
            raise RuntimeError(err_stop or f"Failed to stop {service_id} before restore")
        stopped = True

        shutil.move(config_real, pre_restore_dir)
        try:
            shutil.move(staging_dir, config_real)
        except Exception:
            if os.path.exists(pre_restore_dir) and not os.path.exists(config_real):
                shutil.move(pre_restore_dir, config_real)
            raise

        shutil.rmtree(pre_restore_dir, ignore_errors=True)
        rc_start, _, err_start = run_cmd(["docker", "start", service_id], timeout=30)
        if rc_start != 0:
            raise RuntimeError(err_start or f"Restored files, but failed to start {service_id}")
    except Exception:
        shutil.rmtree(staging_dir, ignore_errors=True)
        if stopped:
            run_cmd(["docker", "start", service_id], timeout=30)
        raise


def _resolve_agent_env_path(env_file_path=None):
    if env_file_path:
        return env_file_path
    override = os.environ.get("AGENT_ENV_FILE", "").strip()
    if override:
        return override
    if os.path.isfile("/etc/nodevigil/agent.env"):
        return "/etc/nodevigil/agent.env"
    if os.path.isfile("/etc/server-monitor/agent.env"):
        return "/etc/server-monitor/agent.env"
    return "/etc/nodevigil/agent.env"


def _rotate_agent_token(env_file_path=None):
    global API_TOKEN
    target_env = _resolve_agent_env_path(env_file_path)
    if not os.path.isfile(target_env):
        raise FileNotFoundError(f"Agent env file not found: {target_env}")
    with open(target_env, "r", encoding="utf-8") as f:
        lines = f.read().splitlines()
    new_token = secrets.token_hex(16)
    updated_lines = []
    replaced = False
    for line in lines:
        if line.startswith("API_TOKEN="):
            updated_lines.append(f"API_TOKEN={new_token}")
            replaced = True
        else:
            updated_lines.append(line)
    if not replaced:
        updated_lines.append(f"API_TOKEN={new_token}")
    new_content = "\n".join(updated_lines) + "\n"
    tmp_env = f"{target_env}.tmp.{os.getpid()}"
    try:
        with open(tmp_env, "w", encoding="utf-8") as f:
            f.write(new_content)
        os.chmod(tmp_env, 0o600)
        os.replace(tmp_env, target_env)
    except Exception:
        if os.path.exists(tmp_env):
            os.remove(tmp_env)
        raise
    API_TOKEN = new_token
    return new_token


def _verify_agent_update_signature(code_bytes, sig_b64_bytes, pubkey_pem=AGENT_SIGNING_PUBKEY_PEM):
    openssl_bin = shutil.which("openssl")
    if not openssl_bin:
        raise RuntimeError("openssl binary is required to verify signed agent updates")
    try:
        sig_raw = base64.b64decode(sig_b64_bytes.strip(), validate=True)
    except Exception as e:
        raise ValueError("Invalid base64 signature format") from e
    if not sig_raw:
        raise ValueError("Empty agent update signature")
    with tempfile.TemporaryDirectory(prefix="agent_verify_") as tmpdir:
        code_path = os.path.join(tmpdir, "agent.py")
        sig_path = os.path.join(tmpdir, "agent.sig")
        pub_path = os.path.join(tmpdir, "pubkey.pem")
        with open(code_path, "wb") as f:
            f.write(code_bytes)
        with open(sig_path, "wb") as f:
            f.write(sig_raw)
        with open(pub_path, "w", encoding="utf-8") as f:
            f.write(pubkey_pem)
        res = subprocess.run(
            [openssl_bin, "dgst", "-sha256", "-verify", pub_path, "-signature", sig_path, code_path],
            capture_output=True,
            text=True,
            timeout=10,
        )
        if res.returncode != 0:
            raise ValueError(f"Signature verification failed: {(res.stderr or res.stdout).strip()}")


def _format_bytes(num_bytes):
    b = max(0, int(num_bytes or 0))
    if b >= 1024 ** 3:
        return f"{b / (1024 ** 3):.2f} GB"
    if b >= 1024 ** 2:
        return f"{b / (1024 ** 2):.1f} MB"
    if b >= 1024:
        return f"{b / 1024:.0f} KB"
    return f"{b} B"


def _parse_docker_size(size_str):
    s = (size_str or "").strip()
    m = re.match(r"^([\d.]+)\s*(B|kB|KB|MB|GB|TB|KiB|MiB|GiB|TiB)?", s, re.I)
    if not m:
        return 0
    val = float(m.group(1))
    unit = (m.group(2) or "B").lower()
    mult = {
        "b": 1,
        "kb": 1000,
        "kib": 1024,
        "mb": 1000 ** 2,
        "mib": 1024 ** 2,
        "gb": 1000 ** 3,
        "gib": 1024 ** 3,
        "tb": 1000 ** 4,
        "tib": 1024 ** 4,
    }.get(unit, 1)
    return int(val * mult)


def get_disk_cleanup_preview():
    items = []
    # 1. Inspect Docker images (unused vs in use)
    _, ps_img_out, _ = run_cmd(["docker", "ps", "-a", "--format", "{{.Image}}"], timeout=5)
    used_images = {line.strip() for line in ps_img_out.splitlines() if line.strip()}
    _, img_out, _ = run_cmd(["docker", "images", "--format", "{{.ID}}\t{{.Repository}}:{{.Tag}}\t{{.Size}}"], timeout=8)
    dangling_lines, unused_lines, in_use_lines = [], [], []
    dangling_bytes, unused_bytes, in_use_bytes = 0, 0, 0
    for line in img_out.splitlines():
        parts = line.split("\t")
        if len(parts) < 3:
            continue
        img_id, repo_tag, size_str = parts[0].strip(), parts[1].strip(), parts[2].strip()
        sz = _parse_docker_size(size_str)
        if repo_tag == "<none>:<none>":
            dangling_lines.append(f"• {img_id[:12]} ({size_str})")
            dangling_bytes += sz
        elif repo_tag in used_images or repo_tag.removesuffix(":latest") in used_images:
            in_use_lines.append(f"• {repo_tag} ({size_str})")
            in_use_bytes += sz
        else:
            unused_lines.append(f"• {repo_tag} ({size_str})")
            unused_bytes += sz

    if dangling_lines:
        items.append({
            "id": "dangling_images",
            "category": "docker_images",
            "title": f"Dangling Images ({len(dangling_lines)})",
            "detail": "\n".join(dangling_lines),
            "sizeBytes": dangling_bytes,
            "sizeFormatted": _format_bytes(dangling_bytes),
            "inUse": False,
            "canClean": True,
            "selectedByDefault": True,
        })
    if unused_lines:
        items.append({
            "id": "unused_images",
            "category": "docker_images",
            "title": f"Unused Tagged Images ({len(unused_lines)})",
            "detail": "\n".join(unused_lines),
            "sizeBytes": unused_bytes,
            "sizeFormatted": _format_bytes(unused_bytes),
            "inUse": False,
            "canClean": True,
            "selectedByDefault": False,
        })
    if in_use_lines:
        items.append({
            "id": "active_images_info",
            "category": "docker_images",
            "title": f"Active Images ({len(in_use_lines)})",
            "detail": "\n".join(in_use_lines),
            "sizeBytes": in_use_bytes,
            "sizeFormatted": _format_bytes(in_use_bytes),
            "inUse": True,
            "canClean": False,
            "selectedByDefault": False,
        })

    # 2. Stopped containers
    _, stopped_out, _ = run_cmd(
        ["docker", "ps", "-a", "--filter", "status=exited", "--filter", "status=created", "--format", "{{.Names}}\t{{.Status}}\t{{.Size}}"],
        timeout=5,
    )
    stopped_lines = []
    for line in stopped_out.splitlines():
        parts = line.split("\t")
        if parts and parts[0].strip():
            st = parts[1].strip() if len(parts) > 1 else "Exited"
            sz = parts[2].strip() if len(parts) > 2 else ""
            stopped_lines.append(f"• {parts[0].strip()} ({st}{', ' + sz if sz else ''})")
    if stopped_lines:
        items.append({
            "id": "stopped_containers",
            "category": "docker_containers",
            "title": f"Stopped Containers ({len(stopped_lines)})",
            "detail": "\n".join(stopped_lines),
            "sizeBytes": 0,
            "sizeFormatted": "Container RW layer",
            "inUse": False,
            "canClean": True,
            "selectedByDefault": False,
        })

    # 3. Unused Docker volumes
    _, unused_vol_out, _ = run_cmd(["docker", "volume", "ls", "-q", "-f", "dangling=true"], timeout=5)
    unused_vols = [v.strip() for v in unused_vol_out.splitlines() if v.strip()]
    if unused_vols:
        items.append({
            "id": "unused_volumes",
            "category": "docker_volumes",
            "title": f"Unused Volumes ({len(unused_vols)})",
            "detail": "\n".join(f"• {v}" for v in unused_vols[:40]),
            "sizeBytes": 0,
            "sizeFormatted": "Unreferenced volumes",
            "inUse": False,
            "canClean": True,
            "selectedByDefault": False,
        })

    # 4. Docker build cache
    _, df_out, _ = run_cmd(["docker", "system", "df", "--format", "{{.Type}}\t{{.Size}}\t{{.Reclaimable}}"], timeout=8)
    for line in df_out.splitlines():
        parts = line.split("\t")
        if len(parts) >= 3 and "build cache" in parts[0].lower():
            reclaim_str = parts[2].split("(")[0].strip()
            bc_bytes = _parse_docker_size(reclaim_str)
            if bc_bytes > 0:
                items.append({
                    "id": "build_cache",
                    "category": "docker_build_cache",
                    "title": "Docker Build Cache",
                    "detail": f"• Reclaimable build cache: {parts[2].strip()}",
                    "sizeBytes": bc_bytes,
                    "sizeFormatted": _format_bytes(bc_bytes),
                    "inUse": False,
                    "canClean": True,
                    "selectedByDefault": True,
                })

    # 5. Systemd journal logs
    rc_j, j_out, _ = run_cmd(["journalctl", "--disk-usage"], timeout=5)
    if rc_j == 0 and j_out:
        m_j = re.search(r"take up ([\d.]+\s*[KMGT]?i?B)", j_out, re.I)
        j_str = m_j.group(1) if m_j else "Logs"
        j_bytes = _parse_docker_size(j_str) if m_j else 0
        items.append({
            "id": "journal_logs",
            "category": "journal",
            "title": "Systemd Journal Logs (vacuum >7d)",
            "detail": f"• Current journal size: {j_str}\n• Will keep last 7 days and remove older entries",
            "sizeBytes": j_bytes,
            "sizeFormatted": j_str,
            "inUse": False,
            "canClean": True,
            "selectedByDefault": True,
        })

    # 6. Backup files (server_agent.py.bak + backups/*.tar.gz / *.bak)
    backup_lines = []
    backup_bytes = 0
    agent_bak = f"{os.path.abspath(__file__)}.bak"
    if os.path.isfile(agent_bak):
        sz = os.path.getsize(agent_bak)
        backup_bytes += sz
        backup_lines.append(f"• {os.path.basename(agent_bak)} ({_format_bytes(sz)})")
    if os.path.isdir(_BACKUP_DIR):
        for fname in sorted(os.listdir(_BACKUP_DIR)):
            fpath = os.path.join(_BACKUP_DIR, fname)
            if os.path.isfile(fpath) and (fname.endswith(".tar.gz") or fname.endswith(".bak")):
                sz = os.path.getsize(fpath)
                backup_bytes += sz
                backup_lines.append(f"• backups/{fname} ({_format_bytes(sz)})")
    if backup_lines:
        items.append({
            "id": "backup_files",
            "category": "backups",
            "title": f"Backup Files ({len(backup_lines)})",
            "detail": "\n".join(backup_lines),
            "sizeBytes": backup_bytes,
            "sizeFormatted": _format_bytes(backup_bytes),
            "inUse": False,
            "canClean": True,
            "selectedByDefault": False,
        })

    total_cleanable = sum(it["sizeBytes"] for it in items if it.get("canClean"))
    return {
        "items": items,
        "totalReclaimableBytes": total_cleanable,
        "totalReclaimableFormatted": _format_bytes(total_cleanable),
    }


def _summarize_cleanup_item(item_id, rc, out, err):
    label_map = {
        "dangling_images": "Dangling images",
        "unused_images": "Unused images",
        "stopped_containers": "Stopped containers",
        "unused_volumes": "Unused volumes",
        "build_cache": "Build cache",
        "journal_logs": "Journal logs",
    }
    label = label_map.get(item_id, item_id)
    combined = f"{out or ''}\n{err or ''}".strip()
    m_reclaimed = re.search(r"Total reclaimed space:\s*([0-9.]+\s*[kKmMgGtT]?B)", combined)
    if item_id == "journal_logs" and "Permission denied" in combined:
        return f"{label}: skipped (requires root/adm)"
    if rc != 0:
        return f"{label}: failed ({(err or out or 'error').splitlines()[0][:80]})"
    if m_reclaimed:
        return f"{label}: freed {m_reclaimed.group(1)}"
    deleted_count = sum(1 for line in combined.splitlines() if line.strip().startswith("deleted:"))
    if deleted_count > 0:
        return f"{label}: {deleted_count} item(s) removed"
    return f"{label}: cleaned"


def _execute_disk_cleanup_job(item_ids, progress_cb=None):
    summaries = []
    total = max(1, len(item_ids))
    for idx, item_id in enumerate(item_ids):
        step_idx = min(idx, 2)
        if progress_cb:
            progress_cb(step_idx, f"Cleaning {item_id.replace('_', ' ')}...")
        if item_id == "dangling_images":
            rc, out, err = run_cmd(["docker", "image", "prune", "-f"], timeout=60)
            summaries.append(_summarize_cleanup_item(item_id, rc, out, err))
        elif item_id == "unused_images":
            rc, out, err = run_cmd(["docker", "image", "prune", "-a", "-f"], timeout=120)
            summaries.append(_summarize_cleanup_item(item_id, rc, out, err))
        elif item_id == "stopped_containers":
            rc, out, err = run_cmd(["docker", "container", "prune", "-f"], timeout=60)
            summaries.append(_summarize_cleanup_item(item_id, rc, out, err))
        elif item_id == "unused_volumes":
            rc, out, err = run_cmd(["docker", "volume", "prune", "-f"], timeout=60)
            summaries.append(_summarize_cleanup_item(item_id, rc, out, err))
        elif item_id == "build_cache":
            rc, out, err = run_cmd(["docker", "builder", "prune", "-f"], timeout=60)
            summaries.append(_summarize_cleanup_item(item_id, rc, out, err))
        elif item_id == "journal_logs":
            rc, out, err = run_cmd(["journalctl", "--vacuum-time=7d"], timeout=30)
            summaries.append(_summarize_cleanup_item(item_id, rc, out, err))
        elif item_id == "backup_files":
            removed = 0
            freed = 0
            agent_bak = f"{os.path.abspath(__file__)}.bak"
            if os.path.isfile(agent_bak):
                freed += os.path.getsize(agent_bak)
                os.remove(agent_bak)
                removed += 1
            if os.path.isdir(_BACKUP_DIR):
                for fname in os.listdir(_BACKUP_DIR):
                    fpath = os.path.join(_BACKUP_DIR, fname)
                    if os.path.isfile(fpath) and (fname.endswith(".tar.gz") or fname.endswith(".bak")):
                        freed += os.path.getsize(fpath)
                        os.remove(fpath)
                        removed += 1
            summaries.append(f"Old backups: removed {removed} file(s), freed {freed / (1024 * 1024):.1f} MB")
    if progress_cb:
        progress_cb(3 if total >= 1 else 2, "Refreshing disk metrics...")
    refresh_snapshot_cache()
    return summaries


def execute_disk_cleanup(item_ids):
    results = []
    for item_id in item_ids:
        if item_id == "dangling_images":
            rc, out, err = run_cmd(["docker", "image", "prune", "-f"], timeout=60)
            results.append(f"Dangling images: {out or err or ('OK' if rc == 0 else 'Failed')}")
        elif item_id == "unused_images":
            rc, out, err = run_cmd(["docker", "image", "prune", "-a", "-f"], timeout=120)
            results.append(f"Unused images: {out or err or ('OK' if rc == 0 else 'Failed')}")
        elif item_id == "stopped_containers":
            rc, out, err = run_cmd(["docker", "container", "prune", "-f"], timeout=60)
            results.append(f"Stopped containers: {out or err or ('OK' if rc == 0 else 'Failed')}")
        elif item_id == "unused_volumes":
            rc, out, err = run_cmd(["docker", "volume", "prune", "-f"], timeout=60)
            results.append(f"Unused volumes: {out or err or ('OK' if rc == 0 else 'Failed')}")
        elif item_id == "build_cache":
            rc, out, err = run_cmd(["docker", "builder", "prune", "-f"], timeout=60)
            results.append(f"Build cache: {out or err or ('OK' if rc == 0 else 'Failed')}")
        elif item_id == "journal_logs":
            rc, out, err = run_cmd(["journalctl", "--vacuum-time=7d"], timeout=30)
            results.append(f"Journal logs: {out or err or ('OK' if rc == 0 else 'Failed')}")
        elif item_id == "backup_files":
            removed = 0
            freed = 0
            agent_bak = f"{os.path.abspath(__file__)}.bak"
            if os.path.isfile(agent_bak):
                freed += os.path.getsize(agent_bak)
                os.remove(agent_bak)
                removed += 1
            if os.path.isdir(_BACKUP_DIR):
                for fname in os.listdir(_BACKUP_DIR):
                    fpath = os.path.join(_BACKUP_DIR, fname)
                    if os.path.isfile(fpath) and (fname.endswith(".tar.gz") or fname.endswith(".bak")):
                        freed += os.path.getsize(fpath)
                        os.remove(fpath)
                        removed += 1
            results.append(f"Backup files: removed {removed} file(s), freed {_format_bytes(freed)}")
    return results


_DEFAULT_SYSTEMD_UNITS = [
    "docker",
    "tailscaled",
    "ssh",
    "smbd",
    "nfs-server",
    "cloudflared",
    "wg-quick@wg0",
    "casaos",
]


def send_wol_packet(mac_str, broadcast="255.255.255.255", port=9):
    clean = re.sub(r"[^0-9a-fA-F]", "", mac_str or "")
    if len(clean) != 12:
        raise ValueError("Invalid MAC address (expected 12 hex characters)")
    mac_bytes = bytes.fromhex(clean)
    packet = b"\xff" * 6 + mac_bytes * 16
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
        sock.sendto(packet, (broadcast or "255.255.255.255", int(port or 9)))


def _parse_ps_processes(out, limit=15):
    """Parse `ps -eo pid,%cpu,%mem,comm --sort=-%cpu` output safely, preserving spaces in comm."""
    procs = []
    for line in (out or "").splitlines()[1:]:
        parts = line.strip().split(None, 3)
        if len(parts) != 4:
            continue
        try:
            pid = int(parts[0])
            cpu_pct = float(parts[1])
            mem_pct = float(parts[2])
        except ValueError:
            continue
        procs.append({
            "pid": pid,
            "command": parts[3].strip(),
            "cpuPercent": cpu_pct,
            "memoryPercent": mem_pct,
        })
        if len(procs) >= limit:
            break
    return procs


def get_smart_health():
    rc, out, _ = run_cmd(["lsblk", "-dn", "-J", "-o", "NAME,TYPE,MODEL,SIZE"], timeout=5)
    drives = []
    if rc != 0 or not out:
        return {"drives": [], "note": "lsblk unavailable"}
    try:
        blockdevices = json.loads(out).get("blockdevices") or []
    except Exception:
        blockdevices = []

    smartctl_bin = shutil.which("smartctl") or next(
        (p for p in ("/usr/sbin/smartctl", "/sbin/smartctl") if os.path.isfile(p)),
        None,
    )
    for dev in blockdevices:
        if dev.get("type") != "disk":
            continue
        dev_name = (dev.get("name") or "").strip()
        if not dev_name or dev_name.startswith(("zram", "loop", "ram")) or "boot" in dev_name:
            continue
        model = (dev.get("model") or "").strip() or dev_name
        size = (dev.get("size") or "").strip()
        dev_path = f"/dev/{dev_name}"
        health = "NO SMARTCTL" if not smartctl_bin else "NO SMART"
        temp_c = None
        power_hours = None
        if dev_name.startswith("mmcblk"):
            health = "EMMC"
            eol_path = f"/sys/block/{dev_name}/device/pre_eol_info"
            life_path = f"/sys/block/{dev_name}/device/life_time"
            try:
                if os.path.isfile(eol_path):
                    eol_val = open(eol_path).read().strip().lower()
                    if eol_val in ("0x01", "1"):
                        health = "PASSED"
                    elif eol_val in ("0x02", "2"):
                        health = "WARNING"
                    elif eol_val in ("0x03", "3"):
                        health = "FAILED"
                if os.path.isfile(life_path):
                    life_parts = open(life_path).read().strip().split()
                    if life_parts:
                        pct_bucket = int(life_parts[0], 16) * 10
                        model = f"{model} (~{pct_bucket}% wear)"
            except Exception:
                pass
        elif smartctl_bin:
            rc_s, s_out, s_err = run_cmd([smartctl_bin, "-H", "-A", "-j", dev_path], timeout=6)
            if rc_s not in (0, 4) or not s_out.strip().startswith("{"):
                rc_s, s_out, s_err = run_cmd(["sudo", "-n", smartctl_bin, "-H", "-A", "-j", dev_path], timeout=6)
            if s_out.strip().startswith("{"):
                try:
                    data = json.loads(s_out)
                    passed = data.get("smart_status", {}).get("passed")
                    if passed is True:
                        health = "PASSED"
                    elif passed is False:
                        health = "FAILED"
                    elif "permission denied" in (s_out + s_err).lower():
                        health = "NO PERM"
                    temp_val = data.get("temperature", {}).get("current")
                    if isinstance(temp_val, (int, float)):
                        temp_c = float(temp_val)
                    poh = data.get("power_on_time", {}).get("hours")
                    if isinstance(poh, (int, float)):
                        power_hours = int(poh)
                except Exception:
                    pass
            elif "permission denied" in (s_err or "").lower():
                health = "NO PERM"
        drives.append({
            "device": dev_path,
            "model": model,
            "size": size,
            "health": health,
            "tempC": temp_c,
            "powerOnHours": power_hours,
        })
    return {"drives": drives}


def _configured_systemd_units():
    env_units = os.environ.get("SYSTEMD_UNITS", "").strip()
    if env_units:
        return [u.strip() for u in env_units.split(",") if u.strip()]
    return _DEFAULT_SYSTEMD_UNITS


def get_systemd_services():
    units = []
    for unit in _configured_systemd_units():
        if not re.match(r"^[a-zA-Z0-9@._-]+$", unit):
            continue
        rc_load, load_out, _ = run_cmd(["systemctl", "show", unit, "--property=LoadState,ActiveState,SubState,Description"], timeout=4)
        if rc_load != 0:
            continue
        props = {}
        for line in load_out.splitlines():
            if "=" in line:
                k, v = line.split("=", 1)
                props[k.strip()] = v.strip()
        load_state = props.get("LoadState", "not-found")
        if load_state == "not-found":
            continue
        active_state = props.get("ActiveState", "unknown")
        sub_state = props.get("SubState", "")
        desc = props.get("Description") or unit
        units.append({
            "unit": unit,
            "activeState": active_state,
            "subState": sub_state,
            "description": desc,
        })
    return {"units": units}


def get_systemd_logs(unit, tail=100):
    if not re.match(r"^[a-zA-Z0-9@._-]+$", unit):
        raise ValueError("Invalid systemd unit name")
    rc, out, err = run_cmd(["journalctl", "-u", unit, "-n", str(tail), "--no-pager"], timeout=8)
    if rc != 0:
        rc, out, err = run_cmd(["sudo", "-n", "journalctl", "-u", unit, "-n", str(tail), "--no-pager"], timeout=8)
    text = out or err or ""
    return [l for l in text.splitlines() if l.strip()]


def control_systemd_service(unit, action):
    if not re.match(r"^[a-zA-Z0-9@._-]+$", unit):
        raise ValueError("Invalid systemd unit name")
    if action not in ("start", "stop", "restart"):
        raise ValueError("Invalid systemd action")
    rc, out, err = run_cmd(["systemctl", action, unit], timeout=20)
    if rc != 0:
        rc, out, err = run_cmd(["sudo", "-n", "systemctl", action, unit], timeout=20)
    if rc != 0:
        raise RuntimeError(err or out or f"systemctl {action} {unit} failed")
    return f"{unit}: {action} OK"


def _resolve_compose_file(project):
    if not project or not re.match(r"^[a-zA-Z0-9._-]+$", project):
        raise ValueError("Invalid compose project name")
    rc, out, err = run_cmd(
        ["docker", "ps", "-a", "--filter", f"label=com.docker.compose.project={project}", "--format", "{{.Names}}"],
        timeout=8,
    )
    if rc != 0:
        raise RuntimeError(err or "Failed to list stack containers")
    names = [n.strip() for n in out.splitlines() if n.strip()]
    if not names:
        raise LookupError(f"No containers found for stack: {project}")
    rc_lbl, lbl_out, _ = run_cmd(["docker", "inspect", "-f", "{{json .Config.Labels}}", names[0]], timeout=5)
    labels = json.loads(lbl_out) if rc_lbl == 0 and lbl_out.strip().startswith("{") else {}
    working_dir = (labels.get("com.docker.compose.project.working_dir") or "").strip()
    config_files = (labels.get("com.docker.compose.project.config_files") or "").strip()
    compose_file = config_files.split(",")[0].strip() if config_files else ""
    if not compose_file and working_dir:
        for cand in ("compose.yaml", "compose.yml", "docker-compose.yml", "docker-compose.yaml"):
            p = os.path.join(working_dir, cand)
            if os.path.isfile(p):
                compose_file = p
                break
    if not compose_file or not os.path.isfile(compose_file):
        raise LookupError(f"Compose file not found for stack: {project}")
    compose_real = os.path.realpath(compose_file)
    if not working_dir:
        working_dir = os.path.dirname(compose_real)
    writable = os.access(compose_real, os.W_OK)
    return compose_real, working_dir, writable


def _get_compose_file(project):
    compose_file, _, writable = _resolve_compose_file(project)
    size = os.path.getsize(compose_file)
    if size > 512 * 1024:
        raise ValueError("Compose file exceeds 512 KB limit")
    with open(compose_file, "r", encoding="utf-8") as f:
        content = f.read()
    return {"project": project, "path": compose_file, "content": content, "writable": writable}


def _save_compose_file(project, content, apply_changes=False):
    if not isinstance(content, str) or not content.strip():
        raise ValueError("Compose content cannot be empty")
    if len(content.encode("utf-8")) > 512 * 1024:
        raise ValueError("Compose content exceeds 512 KB limit")
    compose_file, working_dir, writable = _resolve_compose_file(project)
    if not writable:
        raise PermissionError(f"Compose file is not writable by agent: {compose_file}")
    tmp_path = os.path.join(os.path.dirname(compose_file), f".compose.tmp.{os.getpid()}.yml")
    try:
        with open(tmp_path, "w", encoding="utf-8") as f:
            f.write(content)
        rc_cfg, _, err_cfg = run_cmd(["docker", "compose", "-f", tmp_path, "config", "-q"], timeout=15, cwd=working_dir)
        if rc_cfg != 0:
            raise ValueError(f"Compose validation failed: {err_cfg or 'invalid syntax'}")
        shutil.copy2(compose_file, f"{compose_file}.bak")
        os.replace(tmp_path, compose_file)
    except Exception:
        if os.path.exists(tmp_path):
            os.remove(tmp_path)
        raise
    if apply_changes:
        rc_up, _, err_up = run_cmd(["docker", "compose", "-f", compose_file, "up", "-d"], timeout=120, cwd=working_dir)
        if rc_up != 0:
            raise RuntimeError(err_up or "Saved compose file, but docker compose up -d failed")
        refresh_snapshot_cache()
        return f"Saved & applied {project}"
    return f"Saved {os.path.basename(compose_file)}"


def _get_compose_env_file(project):
    _, working_dir, _ = _resolve_compose_file(project)
    env_path = os.path.realpath(os.path.join(working_dir, ".env"))
    if os.path.commonpath([os.path.realpath(working_dir), env_path]) != os.path.realpath(working_dir):
        raise ValueError("Invalid .env path")
    exists = os.path.isfile(env_path)
    writable = os.access(env_path, os.W_OK) if exists else os.access(working_dir, os.W_OK)
    content = ""
    if exists:
        if os.path.getsize(env_path) > 512 * 1024:
            raise ValueError(".env file exceeds 512 KB limit")
        with open(env_path, "r", encoding="utf-8", errors="replace") as f:
            content = f.read()
    return {"project": project, "path": env_path, "content": content, "writable": writable, "exists": exists}


def _save_compose_env_file(project, content):
    if not isinstance(content, str):
        raise ValueError(".env content must be text")
    if len(content.encode("utf-8")) > 512 * 1024:
        raise ValueError(".env content exceeds 512 KB limit")
    _, working_dir, _ = _resolve_compose_file(project)
    env_path = os.path.realpath(os.path.join(working_dir, ".env"))
    if os.path.commonpath([os.path.realpath(working_dir), env_path]) != os.path.realpath(working_dir):
        raise ValueError("Invalid .env path")
    writable = os.access(env_path, os.W_OK) if os.path.exists(env_path) else os.access(working_dir, os.W_OK)
    if not writable:
        raise PermissionError(f".env file is not writable by agent: {env_path}")
    tmp_path = os.path.join(working_dir, f".env.tmp.{os.getpid()}")
    try:
        with open(tmp_path, "w", encoding="utf-8") as f:
            f.write(content)
        if os.path.isfile(env_path):
            shutil.copy2(env_path, f"{env_path}.bak")
        os.replace(tmp_path, env_path)
    except Exception:
        if os.path.exists(tmp_path):
            os.remove(tmp_path)
        raise
    return f"Saved .env for {project}"


_SENSITIVE_MOUNT_PREFIXES = (
    "/etc",
    "/root",
    "/var/run/docker.sock",
    "/run/docker.sock",
    "/proc",
    "/sys",
    "/dev",
    "/boot",
    "/usr",
    "/bin",
    "/sbin",
    "/lib",
    "/lib64",
)


def _resolve_stacks_dir():
    if STACKS_DIR:
        return os.path.realpath(os.path.expanduser(STACKS_DIR))
    if os.path.isdir("/opt/stacks") and os.access("/opt/stacks", os.W_OK):
        return os.path.realpath("/opt/stacks")
    return os.path.realpath(os.path.expanduser("~/stacks"))


def _is_sensitive_host_path(host_path):
    p = host_path.strip().strip("\"'")
    if not p.startswith("/"):
        return False
    norm = os.path.normpath(p)
    if norm == "/":
        return True
    for prefix in _SENSITIVE_MOUNT_PREFIXES:
        if norm == prefix or norm.startswith(prefix + "/"):
            return True
    return False


def _validate_compose_security_policy(content):
    if not isinstance(content, str) or not content.strip():
        raise ValueError("Compose content cannot be empty")
    if len(content.encode("utf-8")) > 512 * 1024:
        raise ValueError("Compose content exceeds 512 KB limit")

    lines = content.splitlines()
    in_cap_add = False
    cap_add_indent = 0
    in_volumes = False
    volumes_indent = 0

    for raw_line in lines:
        stripped = raw_line.split("#", 1)[0].rstrip()
        if not stripped.strip():
            continue
        indent = len(stripped) - len(stripped.lstrip(" "))
        text = stripped.strip()

        if in_cap_add and indent <= cap_add_indent and not text.startswith("-"):
            in_cap_add = False
        if in_volumes and indent <= volumes_indent and not text.startswith("-"):
            in_volumes = False

        if re.match(r"^privileged\s*:\s*[\"']?true[\"']?$", text, re.IGNORECASE):
            raise ValueError("Security policy blocked: privileged: true is not allowed")

        m_ns = re.match(r"^(network_mode|pid|ipc|uts|userns_mode)\s*:\s*[\"']?host[\"']?$", text, re.IGNORECASE)
        if m_ns:
            raise ValueError(f"Security policy blocked: {m_ns.group(1)}: host is not allowed")

        if re.match(r"^cap_add\s*:", text, re.IGNORECASE):
            in_cap_add = True
            cap_add_indent = indent
            after = text.split(":", 1)[1].strip()
            if re.search(r"\b(SYS_ADMIN|ALL)\b", after, re.IGNORECASE):
                raise ValueError("Security policy blocked: dangerous cap_add (SYS_ADMIN/ALL) is not allowed")
            continue

        if in_cap_add and text.startswith("-"):
            cap_val = text[1:].strip().strip("\"'")
            if cap_val.upper() in ("SYS_ADMIN", "ALL"):
                raise ValueError(f"Security policy blocked: cap_add {cap_val} is not allowed")

        if re.match(r"^volumes\s*:", text, re.IGNORECASE):
            in_volumes = True
            volumes_indent = indent
            continue

        if in_volumes and text.startswith("-"):
            item = text[1:].strip()
            if item.startswith("source:"):
                src = item.split(":", 1)[1].strip()
                if _is_sensitive_host_path(src):
                    raise ValueError(f"Security policy blocked: sensitive host mount '{src}' is not allowed")
            elif ":" in item:
                host_part = item.split(":", 1)[0].strip()
                if _is_sensitive_host_path(host_part):
                    raise ValueError(f"Security policy blocked: sensitive host mount '{host_part}' is not allowed")

        m_src = re.match(r"^source\s*:\s*(.+)$", text, re.IGNORECASE)
        if in_volumes and m_src:
            src = m_src.group(1).strip()
            if _is_sensitive_host_path(src):
                raise ValueError(f"Security policy blocked: sensitive host mount '{src}' is not allowed")


def _deploy_new_stack(project, content, progress_cb=None):
    if READ_ONLY:
        raise PermissionError("Agent is in read-only mode")
    if not ALLOW_STACK_DEPLOY:
        raise PermissionError("Stack deployment is disabled by default (set ALLOW_STACK_DEPLOY=true to enable)")
    if not project or project == "Standalone" or not re.match(r"^[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}$", project):
        raise ValueError("Invalid stack name (use 1-64 alphanumeric, dot, underscore, or hyphen characters)")

    if progress_cb:
        progress_cb(0, "Checking security policy & YAML syntax...")
    _validate_compose_security_policy(content)

    rc_ps, out_ps, _ = run_cmd(
        ["docker", "ps", "-a", "--filter", f"label=com.docker.compose.project={project}", "--format", "{{.Names}}"],
        timeout=8,
    )
    if rc_ps == 0 and any(line.strip() for line in out_ps.splitlines()):
        raise FileExistsError(f"Stack '{project}' already exists")

    base_dir = _resolve_stacks_dir()
    os.makedirs(base_dir, exist_ok=True)
    stack_dir = os.path.realpath(os.path.join(base_dir, project))
    if os.path.commonpath([base_dir, stack_dir]) != base_dir or stack_dir == base_dir:
        raise ValueError("Invalid stack path")
    if os.path.exists(stack_dir):
        raise FileExistsError(f"Stack directory already exists: {stack_dir}")

    os.makedirs(stack_dir, exist_ok=False)
    compose_file = os.path.join(stack_dir, "compose.yaml")
    tmp_path = os.path.join(stack_dir, f".compose.tmp.{os.getpid()}.yaml")
    try:
        with open(tmp_path, "w", encoding="utf-8") as f:
            f.write(content)
        rc_cfg, _, err_cfg = run_cmd(["docker", "compose", "-f", tmp_path, "config", "-q"], timeout=20, cwd=stack_dir)
        if rc_cfg != 0:
            raise ValueError(f"Compose validation failed: {err_cfg or 'invalid syntax'}")
        os.replace(tmp_path, compose_file)
        if progress_cb:
            progress_cb(1, f"Pulling images for {project}...")
            rc_pull, _, err_pull = run_cmd_streaming_idle(
                ["docker", "compose", "-f", compose_file, "pull"],
                idle_timeout=180,
                max_timeout=3600,
                cwd=stack_dir,
            )
            if rc_pull != 0:
                raise RuntimeError(err_pull or "docker compose pull failed")
            progress_cb(2, f"Starting stack {project} (docker compose up -d)...")
        rc_up, _, err_up = run_cmd(["docker", "compose", "-f", compose_file, "up", "-d"], timeout=300, cwd=stack_dir)
        if rc_up != 0:
            raise RuntimeError(err_up or "docker compose up -d failed")
    except Exception:
        shutil.rmtree(stack_dir, ignore_errors=True)
        raise

    if progress_cb:
        progress_cb(3, "Verifying stack containers...")
    refresh_snapshot_cache()
    return {"message": f"Deployed stack {project}", "project": project, "path": compose_file}


_ROLLBACK_STATE_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "rollback_state.json")
_ROLLBACK_LOCK = threading.Lock()


def _record_rollback_info(service_id, previous_image, previous_image_id, backup_filename=None):
    with _ROLLBACK_LOCK:
        data = {}
        if os.path.isfile(_ROLLBACK_STATE_PATH):
            try:
                with open(_ROLLBACK_STATE_PATH, "r", encoding="utf-8") as f:
                    data = json.load(f) or {}
            except Exception:
                data = {}
        data[service_id] = {
            "previousImage": previous_image or "",
            "previousImageId": previous_image_id or "",
            "backupFilename": backup_filename,
            "timestamp": time.time(),
        }
        with open(_ROLLBACK_STATE_PATH, "w", encoding="utf-8") as f:
            json.dump(data, f, indent=2)


def _get_rollback_info(service_id):
    with _ROLLBACK_LOCK:
        if os.path.isfile(_ROLLBACK_STATE_PATH):
            try:
                with open(_ROLLBACK_STATE_PATH, "r", encoding="utf-8") as f:
                    data = json.load(f) or {}
                if isinstance(data, dict):
                    return data.get(service_id)
            except Exception:
                pass
    return None


def _rollback_service(service_id):
    info = _get_rollback_info(service_id) or {}
    backup_name = info.get("backupFilename")
    restored_msg = []
    if backup_name or _find_config_mount(service_id):
        try:
            _restore_service_backup(service_id, backup_name=backup_name)
            restored_msg.append(f"restored backup {backup_name or 'latest'}")
        except FileNotFoundError:
            pass
    prev_img = (info.get("previousImage") or "").strip()
    prev_id = (info.get("previousImageId") or "").strip()
    if prev_img and prev_id:
        rc_chk, _, _ = run_cmd(["docker", "image", "inspect", prev_id], timeout=5)
        if rc_chk == 0:
            run_cmd(["docker", "tag", prev_id, prev_img], timeout=10)
            restored_msg.append(f"re-tagged {prev_img}")
    rc, _, err = run_cmd(["docker", "restart", service_id], timeout=60)
    if rc != 0:
        raise RuntimeError(err or f"Failed to restart {service_id} during rollback")
    return f"Rolled back {service_id}" + (f" ({', '.join(restored_msg)})" if restored_msg else "")


def _execute_service_update(service_id, create_backup=False, progress_cb=None):
    backup_filename = None
    if create_backup:
        if progress_cb:
            progress_cb(0, f"Backing up /config for {service_id}...")
        bk_info = _create_service_backup(service_id)
        if isinstance(bk_info, dict):
            backup_filename = bk_info.get("filename")
        elif isinstance(bk_info, str):
            backup_filename = os.path.basename(bk_info)
    elif progress_cb:
        progress_cb(0, f"Preparing update for {service_id}...")

    rc_id, prev_img_id, _ = run_cmd(["docker", "inspect", "-f", "{{.Image}}", service_id])
    prev_img_id = prev_img_id.strip() if rc_id == 0 else ""

    rc, labels_json, err = run_cmd(
        ["docker", "inspect", "-f", "{{json .Config.Labels}}", service_id]
    )
    if rc != 0:
        raise RuntimeError(err or "Inspect failed")

    labels = json.loads(labels_json or "{}") or {}
    compose_dir = labels.get("com.docker.compose.project.working_dir")
    compose_files = labels.get("com.docker.compose.project.config_files")
    compose_service = labels.get("com.docker.compose.service")

    rc_img, cur_img, _ = run_cmd(["docker", "inspect", "-f", "{{.Config.Image}}", service_id])
    cur_img = cur_img.strip() if rc_img == 0 else ""
    _record_rollback_info(service_id, cur_img, prev_img_id, backup_filename)
    cur_tag = cur_img.rsplit(":", 1)[-1] if ":" in cur_img else "latest"
    with _update_check_lock:
        cached_upd = _update_cache.get(cur_img)
    target_new_tag = cached_upd[1] if cached_upd else None

    compose_ok = False
    cfg_list = [c.strip() for c in (compose_files or "").split(",") if c.strip()]
    can_read_compose = bool(
        compose_dir
        and compose_service
        and os.access(compose_dir, os.R_OK | os.X_OK)
        and all(os.access(cfg, os.R_OK) for cfg in cfg_list)
    )

    if cur_tag != "latest" and target_new_tag and target_new_tag != "new-image":
        updated_cfg = False
        if can_read_compose:
            img_repo = cur_img.rsplit(":", 1)[0]
            for cfg in cfg_list:
                if os.access(cfg, os.W_OK):
                    with open(cfg, "r", encoding="utf-8") as f:
                        content = f.read()
                    new_content, count = re.subn(
                        rf"({re.escape(img_repo)}:){re.escape(cur_tag)}\b",
                        rf"\g<1>{target_new_tag}",
                        content,
                    )
                    if count > 0:
                        with open(cfg, "w", encoding="utf-8") as f:
                            f.write(new_content)
                        updated_cfg = True
        if not updated_cfg:
            raise FileExistsError(
                f"Pinned tag ({cur_tag} -> {target_new_tag}) is in a root/CasaOS-managed "
                f"compose file. Update it in CasaOS or switch the tag to :latest."
            )

    if progress_cb:
        progress_cb(1, f"Pulling latest image ({cur_img or service_id})...")
    if can_read_compose:
        base_cmd = ["docker", "compose"]
        for cfg in cfg_list:
            base_cmd.extend(["-f", cfg])
        rc1, _, _ = run_cmd_streaming_idle(base_cmd + ["pull", compose_service], idle_timeout=180, max_timeout=3600, cwd=compose_dir)
        if rc1 == 0:
            if progress_cb:
                progress_cb(2, f"Recreating & starting {service_id}...")
            rc2, _, _ = run_cmd(base_cmd + ["up", "-d", compose_service], timeout=300, cwd=compose_dir)
            compose_ok = (rc2 == 0)

    if not compose_ok:
        logger.info("Using Watchtower one-shot update for %s", service_id)
        rc_wt, _, _ = run_cmd(["docker", "image", "inspect", "containrrr/watchtower:latest"], timeout=5)
        if rc_wt != 0:
            if progress_cb:
                progress_cb(1, "Pulling Watchtower updater helper...")
            run_cmd_streaming_idle(["docker", "pull", "containrrr/watchtower:latest"], idle_timeout=180, max_timeout=1800)
        if progress_cb:
            progress_cb(2, f"Pulling & recreating {service_id} via Watchtower...")
        rc, _, err = run_cmd_streaming_idle(
            [
                "docker",
                "run",
                "--rm",
                "-v",
                "/var/run/docker.sock:/var/run/docker.sock",
                "containrrr/watchtower",
                "--run-once",
                "--cleanup",
                service_id,
            ],
            idle_timeout=180,
            max_timeout=3600,
        )
        if rc != 0:
            raise RuntimeError(err or "Watchtower update failed")

    if progress_cb:
        progress_cb(3, f"Verifying {service_id} health...")
    rc_img2, new_img, _ = run_cmd(["docker", "inspect", "-f", "{{.Config.Image}}", service_id])
    if rc_img2 == 0 and new_img:
        with _update_check_lock:
            _update_cache[new_img.strip()] = (time.time(), None)
    if cur_img:
        with _update_check_lock:
            _update_cache[cur_img] = (time.time(), None)


def _safe_rmtree_with_docker_fallback(target_dir):
    try:
        shutil.rmtree(target_dir)
    except PermissionError:
        # Root-owned container files (e.g., ./data) cannot be deleted by non-root agent;
        # clean contents via an ephemeral container, then remove the empty directory.
        rc, _, err = run_cmd(
            ["docker", "run", "--rm", "-v", f"{target_dir}:/cleanup", "alpine", "sh", "-c", "rm -rf /cleanup/* /cleanup/.[!.]* /cleanup/..?*"],
            timeout=30,
        )
        if rc != 0:
            raise PermissionError(f"Permission denied removing {target_dir} ({err or 'root-owned files'})")
        if os.path.isdir(target_dir):
            shutil.rmtree(target_dir)


def _remove_service_with_cleanup(service_id, backup_first=False, delete_data=False, progress_cb=None):
    if READ_ONLY:
        raise PermissionError("Agent is in read-only mode")

    if backup_first:
        if progress_cb:
            progress_cb(0, f"Backing up /config for {service_id}...")
        if _find_config_mount(service_id):
            _create_service_backup(service_id)
    elif progress_cb:
        progress_cb(0, f"Preparing to remove {service_id}...")

    rc_lbl, lbl_out, _ = run_cmd(["docker", "inspect", "-f", "{{json .Config.Labels}}", service_id], timeout=5)
    labels = json.loads(lbl_out) if rc_lbl == 0 and lbl_out.strip().startswith("{") else {}
    compose_project = (labels.get("com.docker.compose.project") or "").strip()
    compose_dir = (labels.get("com.docker.compose.project.working_dir") or "").strip()
    config_mount = _find_config_mount(service_id) if delete_data else None

    if progress_cb:
        progress_cb(1, f"Stopping & removing {service_id}...")
    rc, _, err = run_cmd(["docker", "rm", "-f", service_id], timeout=30)
    if rc != 0:
        raise RuntimeError(err or "Remove failed")

    deleted_paths = []
    if delete_data:
        if progress_cb:
            progress_cb(2, "Cleaning up app data...")
        base_dir = _resolve_stacks_dir()
        if compose_dir and os.path.isdir(compose_dir):
            real_compose = os.path.realpath(compose_dir)
            if os.path.commonpath([base_dir, real_compose]) == base_dir and real_compose != base_dir:
                rc_left, out_left, _ = run_cmd(
                    ["docker", "ps", "-a", "--filter", f"label=com.docker.compose.project={compose_project}", "--format", "{{.Names}}"],
                    timeout=6,
                )
                if rc_left == 0 and not any(x.strip() for x in out_left.splitlines()):
                    _safe_rmtree_with_docker_fallback(real_compose)
                    deleted_paths.append(real_compose)
        if config_mount and os.path.isdir(config_mount):
            real_cfg = os.path.realpath(config_mount)
            if os.path.commonpath([base_dir, real_cfg]) == base_dir and real_cfg != base_dir:
                _safe_rmtree_with_docker_fallback(real_cfg)
                deleted_paths.append(real_cfg)

    if progress_cb:
        progress_cb(3, "Refreshing server state...")
    refresh_snapshot_cache()
    if deleted_paths:
        return f"Removed {service_id} and cleaned up data"
    return f"Removed {service_id}"


def control_compose_stack(project, action):
    if not re.match(r"^[a-zA-Z0-9._-]+$", project):
        raise ValueError("Invalid compose project name")
    if action not in ("start", "stop", "restart", "update"):
        raise ValueError("Invalid stack action")
    rc, out, err = run_cmd(
        ["docker", "ps", "-a", "--filter", f"label=com.docker.compose.project={project}", "--format", "{{.Names}}"],
        timeout=8,
    )
    if rc != 0:
        raise RuntimeError(err or "Failed to list stack containers")
    names = [n.strip() for n in out.splitlines() if n.strip()]
    if not names:
        raise LookupError(f"No containers found for stack {project}")
    results = []
    if action in ("start", "stop", "restart"):
        rc_c, out_c, err_c = run_cmd(["docker", action] + names, timeout=60)
        if rc_c != 0:
            raise RuntimeError(err_c or f"Stack {action} failed")
        results.append(f"Stack {project} ({len(names)} containers): {action} OK")
    else:
        for name in names:
            compose_dir, _, _ = _find_compose_project(name)
            if compose_dir:
                rc_u, _, err_u = run_cmd(["docker", "compose", "pull"], cwd=compose_dir, timeout=180)
                if rc_u == 0:
                    rc_up, _, err_up = run_cmd(["docker", "compose", "up", "-d"], cwd=compose_dir, timeout=120)
                    if rc_up == 0:
                        results.append(f"Stack {project}: updated via docker compose")
                        break
                    raise RuntimeError(err_up or "docker compose up failed")
                raise RuntimeError(err_u or "docker compose pull failed")
        if not results:
            results.append(f"Stack {project}: no writable compose file found; update containers individually")
    return "\n".join(results)


def print_qr_onboarding():
    if not API_TOKEN:
        print("Error: API_TOKEN must be set before generating an onboarding URI.", file=sys.stderr)
        sys.exit(1)
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            lan_ip = s.getsockname()[0]
    except Exception:
        lan_ip = "127.0.0.1"
    scheme = "https" if (TLS_CERT and TLS_KEY) else "http"
    url = f"{scheme}://{lan_ip}:{PORT}"
    uri = f"servermonitor://connect?url={url}&token={API_TOKEN}"
    print(f"\nNodeVigil Onboarding URI:\n{uri}\n")
    rc, qr_out, _ = run_cmd(["qrencode", "-t", "ANSIUTF8", uri], timeout=5)
    if rc == 0 and qr_out:
        print(qr_out)
    else:
        print("(Install `qrencode` to render an ASCII QR in terminal, or paste the URI above in NodeVigil Settings -> Import QR/URI)")


def get_docker_resources():
    _, ps_img_out, _ = run_cmd(["docker", "ps", "-a", "--format", "{{.Image}}"], timeout=5)
    used_images = {line.strip() for line in ps_img_out.splitlines() if line.strip()}
    _, ps_id_out, _ = run_cmd(["docker", "ps", "-a", "--format", "{{.ImageID}}"], timeout=5)
    used_image_ids = {line.strip() for line in ps_id_out.splitlines() if line.strip()}

    _, img_out, _ = run_cmd(
        ["docker", "images", "--format", "{{.ID}}\t{{.Repository}}:{{.Tag}}\t{{.Size}}"],
        timeout=8,
    )
    images = []
    for line in img_out.splitlines():
        parts = line.split("\t")
        if len(parts) >= 3:
            img_id, repo_tag, size = parts[0].strip(), parts[1].strip(), parts[2].strip()
            in_use = (repo_tag in used_images) or any(uid.startswith(img_id) or img_id.startswith(uid) for uid in used_image_ids)
            images.append({"id": img_id, "repoTag": repo_tag, "size": size, "inUse": in_use})

    _, used_vol_out, _ = run_cmd(["docker", "ps", "-a", "--format", "{{.Mounts}}"], timeout=5)
    used_vols_raw = used_vol_out
    _, vol_out, _ = run_cmd(["docker", "volume", "ls", "--format", "{{.Name}}\t{{.Driver}}"], timeout=5)
    volumes = []
    for line in vol_out.splitlines():
        parts = line.split("\t")
        if len(parts) >= 2:
            vname, vdriver = parts[0].strip(), parts[1].strip()
            volumes.append({"name": vname, "driver": vdriver, "inUse": vname in used_vols_raw})

    _, net_out, _ = run_cmd(["docker", "network", "ls", "--format", "{{.ID}}\t{{.Name}}\t{{.Driver}}\t{{.Scope}}"], timeout=5)
    networks = []
    for line in net_out.splitlines():
        parts = line.split("\t")
        if len(parts) >= 4:
            nid, nname, ndriver, nscope = [p.strip() for p in parts[:4]]
            builtin = nname in ("bridge", "host", "none")
            networks.append({"id": nid, "name": nname, "driver": ndriver, "scope": nscope, "inUse": builtin})

    return {"images": images, "volumes": volumes, "networks": networks}


def _format_size_mb(size_bytes):
    mb = size_bytes / (1024.0 * 1024.0)
    if mb >= 1024.0:
        return f"{mb / 1024.0:.2f} GB"
    if mb >= 10.0:
        return f"{mb:.0f} MB"
    return f"{mb:.1f} MB"


def _compute_container_storage(container_obj):
    image_bytes = 0
    rw_bytes = int(container_obj.get("SizeRw") or 0)
    img_id = container_obj.get("Image") or ""
    if img_id:
        rc_img, out_img, _ = run_cmd(["docker", "image", "inspect", "-f", "{{.Size}}", img_id], timeout=3)
        if rc_img == 0 and out_img.strip().isdigit():
            image_bytes = int(out_img.strip())

    data_bytes = 0
    skip_dest_prefixes = ("/media", "/movies", "/tv", "/music", "/downloads", "/mnt", "/proc", "/sys", "/dev", "/var/run/docker.sock")
    checked = 0
    for m in (container_obj.get("Mounts") or []):
        if m.get("Type") != "bind":
            continue
        src = (m.get("Source") or "").strip()
        dst = (m.get("Destination") or "").strip().lower()
        if not src or not os.path.exists(src):
            continue
        if any(dst == p or dst.startswith(p + "/") for p in skip_dest_prefixes):
            continue
        if checked >= 3:
            break
        checked += 1
        try:
            rc_du, out_du, _ = run_cmd(["du", "-sb", src], timeout=2)
            if rc_du == 0 and out_du:
                first_tok = out_du.split()[0]
                if first_tok.isdigit():
                    data_bytes += int(first_tok)
        except Exception:
            pass

    parts = []
    if image_bytes > 0:
        parts.append(f"{_format_size_mb(image_bytes)} image")
    if rw_bytes > 1024 * 1024:
        parts.append(f"{_format_size_mb(rw_bytes)} layer")
    if data_bytes > 0:
        parts.append(f"{_format_size_mb(data_bytes)} data")
    summary = " • ".join(parts) if parts else "Unknown"
    return {
        "imageSizeMb": round(image_bytes / (1024.0 * 1024.0), 1),
        "containerRwMb": round(rw_bytes / (1024.0 * 1024.0), 1),
        "dataSizeMb": round(data_bytes / (1024.0 * 1024.0), 1),
        "storageSummary": summary,
    }


def get_container_inspect(service_id):
    rc, out, err = run_cmd(["docker", "inspect", "--size", service_id], timeout=6)
    if rc != 0 or not out:
        raise RuntimeError(err or "docker inspect failed")
    data = json.loads(out)
    if not data:
        raise LookupError(f"Container not found: {service_id}")
    c = data[0]

    mounts = [
        {
            "source": m.get("Source", ""),
            "destination": m.get("Destination", ""),
            "rw": bool(m.get("RW", True)),
        }
        for m in (c.get("Mounts") or [])
    ]

    nets_dict = (c.get("NetworkSettings") or {}).get("Networks") or {}
    networks = [
        {
            "name": net_name,
            "ip": net_info.get("IPAddress", "") or "",
        }
        for net_name, net_info in nets_dict.items()
    ]

    env_list = []
    for entry in (c.get("Config") or {}).get("Env") or []:
        if "=" in entry:
            k, v = entry.split("=", 1)
        else:
            k, v = entry, ""
        masked = "••••••" if _SENSITIVE_ENV_RE.search(k) else v
        env_list.append({"key": k, "value": masked})

    storage = _compute_container_storage(c)

    return {
        "mounts": mounts,
        "networks": networks,
        "env": env_list,
        "storageSummary": storage["storageSummary"],
        "imageSizeMb": storage["imageSizeMb"],
        "containerRwMb": storage["containerRwMb"],
        "dataSizeMb": storage["dataSizeMb"],
    }


_BOOKMARKS_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "bookmarks.json")
_BOOKMARKS_LOCK = threading.Lock()
_DATA_USAGE_CONFIG_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "data_usage_config.json")
_KUMA_CONFIG_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "kuma_config.json")
_NTOPNG_CONFIG_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "ntopng_config.json")
_NTOPNG_CACHE = (0.0, None)
_NTOPNG_PREV_IF_BYTES = None
_HOST_IPS_CACHE = (0.0, set())
_PIHOLE_LEASES_CACHE = (0.0, {})
_INFRA_IPS_CACHE = (0.0, set())
_LAN_DEV_PREV = {}
_LAN_DEV_LAST_TS = 0.0
_LAN_FWD_DELTA_PENDING = [0, 0]
_DATA_USAGE_LOCK = threading.Lock()


_GPU_CACHE = (0.0, None)
_GPU_SVC_CACHE = (0.0, [])
_DOCKER_ID_NAME_CACHE = (0.0, {})
_SVC_NET_PREV = {}
_SVC_NET_LAST_TS = 0.0


def _get_docker_id_to_name_map():
    global _DOCKER_ID_NAME_CACHE
    now = time.time()
    if now - _DOCKER_ID_NAME_CACHE[0] < 15.0:
        return _DOCKER_ID_NAME_CACHE[1]
    mapping = {}
    rc, out, _ = run_cmd(["docker", "ps", "--no-trunc", "--format", "{{.ID}}\t{{.Names}}"], timeout=4)
    if rc == 0 and out:
        for line in out.splitlines():
            parts = line.split("\t", 1)
            if len(parts) == 2 and parts[0].strip() and parts[1].strip():
                mapping[parts[0].strip()] = parts[1].strip()
    _DOCKER_ID_NAME_CACHE = (now, mapping)
    return mapping


def _pid_to_container_name(pid, id_map):
    try:
        with open(f"/proc/{pid}/cgroup", "r", encoding="utf-8", errors="ignore") as f:
            cg = f.read()
        for m in re.finditer(r"([0-9a-f]{64})", cg):
            cid = m.group(1)
            if cid in id_map:
                return id_map[cid]
    except Exception:
        pass
    return None


def _get_gpu_services(vendor):
    global _GPU_SVC_CACHE
    now = time.time()
    if now - _GPU_SVC_CACHE[0] < 3.0:
        return _GPU_SVC_CACHE[1]
    results = []
    seen = set()
    id_map = _get_docker_id_to_name_map()
    if vendor == "NVIDIA" and shutil.which("nvidia-smi"):
        rc, out, _ = run_cmd(
            ["nvidia-smi", "--query-compute-apps=pid,process_name,used_memory", "--format=csv,noheader,nounits"],
            timeout=3,
        )
        if rc == 0 and out.strip():
            for line in out.strip().splitlines():
                parts = [p.strip() for p in line.split(",")]
                if len(parts) < 3:
                    continue
                try:
                    pid = int(parts[0])
                except Exception:
                    continue
                cname = _pid_to_container_name(pid, id_map) or os.path.basename(parts[1] or f"pid-{pid}")
                try:
                    mem_mb = round(float(parts[2]), 1)
                except Exception:
                    mem_mb = None
                key = (cname, "active")
                if key in seen:
                    continue
                seen.add(key)
                results.append({"name": cname, "pid": pid, "memoryMb": mem_mb, "engine": "", "state": "active"})
    elif vendor in ("Intel", "AMD") and os.path.isdir("/proc"):
        had_fd_access = False
        try:
            for entry in os.listdir("/proc"):
                if not entry.isdigit():
                    continue
                pid = int(entry)
                fd_dir = f"/proc/{pid}/fd"
                try:
                    fds = os.listdir(fd_dir)
                    had_fd_access = True
                except Exception:
                    continue
                dri_fd = None
                for fd in fds:
                    try:
                        target = os.readlink(f"{fd_dir}/{fd}")
                    except Exception:
                        continue
                    if "/dev/dri/renderD" in target or "/dev/dri/card" in target:
                        dri_fd = fd
                        break
                if dri_fd is None:
                    continue
                cname = _pid_to_container_name(pid, id_map)
                if not cname:
                    continue
                engine = ""
                try:
                    with open(f"/proc/{pid}/fdinfo/{dri_fd}", "r", encoding="utf-8", errors="ignore") as f:
                        finfo = f.read()
                    for eng in ("video", "video-enhance", "render", "compute"):
                        m = re.search(rf"drm-engine-{eng}:\s*([0-9]+)", finfo)
                        if m and int(m.group(1)) > 0:
                            engine = eng
                            break
                except Exception:
                    pass
                key = (cname, "active")
                if key in seen:
                    continue
                seen.add(key)
                results.append({"name": cname, "pid": pid, "memoryMb": None, "engine": engine, "state": "active"})
        except Exception:
            pass
        # Non-root fallback: list running containers with /dev/dri passed through
        if not results and id_map:
            rc, out, _ = run_cmd(
                ["docker", "inspect", "--format", "{{.Name}}\t{{range .HostConfig.Devices}}{{.PathOnHost}} {{end}}"] + list(id_map.keys())[:40],
                timeout=4,
            )
            if rc == 0 and out:
                for line in out.splitlines():
                    parts = line.split("\t", 1)
                    if len(parts) == 2 and "/dev/dri" in parts[1]:
                        cname = parts[0].strip().lstrip("/")
                        if cname and (cname, "passthrough") not in seen:
                            seen.add((cname, "passthrough"))
                            results.append({"name": cname, "pid": None, "memoryMb": None, "engine": "", "state": "passthrough"})
    _GPU_SVC_CACHE = (now, results)
    return results


def get_gpu_status():
    global _GPU_CACHE
    now = time.time()
    if now - _GPU_CACHE[0] < 1.5:
        return _GPU_CACHE[1]
    gpu = None
    # 1. NVIDIA (nvidia-smi)
    if shutil.which("nvidia-smi"):
        rc, out, _ = run_cmd(
            [
                "nvidia-smi",
                "--query-gpu=name,utilization.gpu,memory.used,memory.total,temperature.gpu,power.draw",
                "--format=csv,noheader,nounits",
            ],
            timeout=3,
        )
        if rc == 0 and out.strip():
            parts = [p.strip() for p in out.strip().splitlines()[0].split(",")]
            if len(parts) >= 4:
                def _flt(idx):
                    try:
                        return float(parts[idx])
                    except Exception:
                        return None
                gpu = {
                    "vendor": "NVIDIA",
                    "name": parts[0] or "NVIDIA GPU",
                    "utilPercent": _flt(1),
                    "memoryUsedMb": _flt(2),
                    "memoryTotalMb": _flt(3),
                    "tempC": _flt(4) if len(parts) > 4 else None,
                    "powerW": _flt(5) if len(parts) > 5 else None,
                }
    # 2. AMD sysfs
    if gpu is None and os.path.isdir("/sys/class/drm"):
        try:
            for entry in sorted(os.listdir("/sys/class/drm")):
                if not re.match(r"^card\d+$", entry):
                    continue
                dev_dir = os.path.join("/sys/class/drm", entry, "device")
                busy_p = os.path.join(dev_dir, "gpu_busy_percent")
                if os.path.isfile(busy_p):
                    util = float(open(busy_p, "r").read().strip())
                    vram_u = os.path.join(dev_dir, "mem_info_vram_used")
                    vram_t = os.path.join(dev_dir, "mem_info_vram_total")
                    mu = round(int(open(vram_u).read().strip()) / (1024 * 1024), 1) if os.path.isfile(vram_u) else None
                    mt = round(int(open(vram_t).read().strip()) / (1024 * 1024), 1) if os.path.isfile(vram_t) else None
                    gpu = {
                        "vendor": "AMD",
                        "name": f"AMD GPU ({entry})",
                        "utilPercent": util,
                        "memoryUsedMb": mu,
                        "memoryTotalMb": mt,
                        "tempC": None,
                        "powerW": None,
                    }
                    break
        except Exception:
            pass
    # 3. Intel iGPU sysfs frequency ratio (prefer gt_act_freq_mhz for burst responsiveness)
    if gpu is None and os.path.isdir("/sys/class/drm"):
        try:
            for entry in sorted(os.listdir("/sys/class/drm")):
                if not re.match(r"^card\d+$", entry):
                    continue
                act_p = os.path.join("/sys/class/drm", entry, "gt_act_freq_mhz")
                cur_p = os.path.join("/sys/class/drm", entry, "gt_cur_freq_mhz")
                max_p = os.path.join("/sys/class/drm", entry, "gt_max_freq_mhz")
                freq_p = act_p if os.path.isfile(act_p) else cur_p
                if os.path.isfile(freq_p) and os.path.isfile(max_p):
                    cur_f = float(open(freq_p).read().strip())
                    max_f = max(1.0, float(open(max_p).read().strip()))
                    gpu = {
                        "vendor": "Intel",
                        "name": f"Intel iGPU ({int(cur_f)}/{int(max_f)} MHz)",
                        "utilPercent": round(min(100.0, (cur_f / max_f) * 100.0), 1),
                        "memoryUsedMb": None,
                        "memoryTotalMb": None,
                        "tempC": None,
                        "powerW": None,
                    }
                    break
        except Exception:
            pass
    if gpu is not None:
        gpu["services"] = _get_gpu_services(gpu.get("vendor", ""))
    _GPU_CACHE = (now, gpu)
    return gpu


def _parse_size_to_bytes(val_str):
    s = re.sub(r"[↓↑]", "", str(val_str or "")).strip()
    m = re.match(r"^([0-9]+(?:\.[0-9]+)?)\s*([KMGTP]?i?B)?$", s, re.I)
    if not m:
        return 0
    num = float(m.group(1))
    unit = (m.group(2) or "B").upper()
    mult = {
        "B": 1,
        "KB": 1000, "KIB": 1024,
        "MB": 1000 ** 2, "MIB": 1024 ** 2,
        "GB": 1000 ** 3, "GIB": 1024 ** 3,
        "TB": 1000 ** 4, "TIB": 1024 ** 4,
        "PB": 1000 ** 5, "PIB": 1024 ** 5,
    }.get(unit, 1)
    return int(num * mult)


def _record_service_data_usage(services):
    global _SVC_NET_LAST_TS
    now = time.time()
    if now - _SVC_NET_LAST_TS < 60.0:
        return
    _SVC_NET_LAST_TS = now
    day_str = time.strftime("%Y-%m-%d", time.localtime(now))
    deltas = []
    for svc in services or []:
        sid = str(svc.get("id") or "").strip()
        if not sid:
            continue
        raw = _prev_svc_net.get(sid)
        if raw is not None and len(raw) == 3:
            rx_b, tx_b = int(raw[1]), int(raw[2])
        else:
            net_sum = str(svc.get("netSummary") or "")
            if "/" not in net_sum:
                continue
            left, right = net_sum.split("/", 1)
            rx_b = _parse_size_to_bytes(left)
            tx_b = _parse_size_to_bytes(right)
        prev = _SVC_NET_PREV.get(sid)
        _SVC_NET_PREV[sid] = (rx_b, tx_b)
        if prev is None:
            continue
        rx_d = (rx_b - prev[0]) if rx_b >= prev[0] else rx_b
        tx_d = (tx_b - prev[1]) if tx_b >= prev[1] else tx_b
        if rx_d > 0 or tx_d > 0:
            deltas.append((day_str, sid, int(rx_d), int(tx_d)))
    if not deltas:
        return
    try:
        with _DATA_USAGE_LOCK:
            with sqlite3.connect(_HISTORY_DB_PATH) as conn:
                conn.executemany(
                    """
                    INSERT INTO service_data_usage_daily (day, service_id, rx_bytes, tx_bytes)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT(day, service_id) DO UPDATE SET
                        rx_bytes = rx_bytes + excluded.rx_bytes,
                        tx_bytes = tx_bytes + excluded.tx_bytes
                    """,
                    deltas,
                )
                cutoff_day = time.strftime("%Y-%m-%d", time.localtime(now - 90 * 86400))
                conn.execute("DELETE FROM service_data_usage_daily WHERE day < ?", (cutoff_day,))
                conn.commit()
    except Exception as e:
        logger.debug("service_data_usage_daily write failed: %s", e)


def _record_data_usage_delta(rx_delta, tx_delta, day=None):
    if rx_delta <= 0 and tx_delta <= 0:
        return
    day_str = day or time.strftime("%Y-%m-%d", time.localtime())
    try:
        with _DATA_USAGE_LOCK:
            with sqlite3.connect(_HISTORY_DB_PATH) as conn:
                conn.execute(
                    """
                    INSERT INTO data_usage_daily (day, rx_bytes, tx_bytes)
                    VALUES (?, ?, ?)
                    ON CONFLICT(day) DO UPDATE SET
                        rx_bytes = rx_bytes + excluded.rx_bytes,
                        tx_bytes = tx_bytes + excluded.tx_bytes
                    """,
                    (day_str, int(rx_delta), int(tx_delta)),
                )
                cutoff_day = time.strftime("%Y-%m-%d", time.localtime(time.time() - 90 * 86400))
                conn.execute("DELETE FROM data_usage_daily WHERE day < ?", (cutoff_day,))
                conn.commit()
    except Exception as e:
        logger.debug("data_usage_daily write failed: %s", e)


def _compute_billing_cycle(cycle_start_day=1, now_ts=None):
    import datetime as _dt
    ts = time.time() if now_ts is None else float(now_ts)
    lt = time.localtime(ts)
    today = _dt.date(lt.tm_year, lt.tm_mon, lt.tm_mday)
    csd = max(1, min(28, int(cycle_start_day or 1)))
    if today.day >= csd:
        start = _dt.date(today.year, today.month, csd)
        ny, nm = (today.year + 1, 1) if today.month == 12 else (today.year, today.month + 1)
        end = _dt.date(ny, nm, csd) - _dt.timedelta(days=1)
    else:
        py, pm = (today.year - 1, 12) if today.month == 1 else (today.year, today.month - 1)
        start = _dt.date(py, pm, csd)
        end = _dt.date(today.year, today.month, csd) - _dt.timedelta(days=1)
    return start.isoformat(), end.isoformat()


def _get_data_usage_config():
    if os.path.isfile(_DATA_USAGE_CONFIG_PATH):
        try:
            with open(_DATA_USAGE_CONFIG_PATH, "r", encoding="utf-8") as f:
                data = json.load(f)
            if isinstance(data, dict):
                return {
                    "capGb": max(0.0, float(data.get("capGb") or 0.0)),
                    "cycleStartDay": max(1, min(28, int(data.get("cycleStartDay") or 1))),
                }
        except Exception:
            pass
    return {"capGb": 0.0, "cycleStartDay": 1}


def _save_data_usage_cap(cap_gb, cycle_start_day=None):
    existing = _get_data_usage_config()
    val = max(0.0, float(cap_gb or 0.0))
    csd = existing["cycleStartDay"] if cycle_start_day is None else max(1, min(28, int(cycle_start_day or 1)))
    cfg = {"capGb": round(val, 2), "cycleStartDay": csd}
    with open(_DATA_USAGE_CONFIG_PATH, "w", encoding="utf-8") as f:
        json.dump(cfg, f, indent=2)
    return cfg


def _check_data_cap_alerts(cycle_start, cycle_total_gb, cap_gb, now_ts=None):
    if cap_gb <= 0.0 or cycle_total_gb <= 0.0:
        return
    pct = (cycle_total_gb / cap_gb) * 100.0
    ts_ms = int((time.time() if now_ts is None else float(now_ts)) * 1000)
    for thr in (80, 95):
        if pct < thr:
            continue
        akey = f"cap:{cycle_start}:{thr}"
        try:
            with sqlite3.connect(_HISTORY_DB_PATH) as conn:
                row = conn.execute("SELECT 1 FROM data_usage_alerts_sent WHERE alert_key = ?", (akey,)).fetchone()
                if row:
                    continue
                conn.execute(
                    "INSERT OR IGNORE INTO data_usage_alerts_sent (alert_key, sent_ms) VALUES (?, ?)",
                    (akey, ts_ms),
                )
                conn.commit()
            send_push_webhook(
                f"Data Cap Warning ({thr}%)",
                f"Billing cycle usage ({cycle_start}) reached {cycle_total_gb:.1f} GB / {cap_gb:.0f} GB ({pct:.0f}%).",
                severity="critical" if thr >= 95 else "warning",
            )
        except Exception as e:
            logger.debug("data cap alert failed: %s", e)


def get_network_usage_summary():
    now_t = time.time()
    cfg = _get_data_usage_config()
    cycle_start, cycle_end = _compute_billing_cycle(cfg["cycleStartDay"], now_t)
    today = time.strftime("%Y-%m-%d", time.localtime(now_t))
    d7 = time.strftime("%Y-%m-%d", time.localtime(now_t - 6 * 86400))
    d30 = time.strftime("%Y-%m-%d", time.localtime(now_t - 29 * 86400))
    rows = []
    try:
        with sqlite3.connect(_HISTORY_DB_PATH) as conn:
            rows = conn.execute(
                "SELECT day, rx_bytes, tx_bytes FROM data_usage_daily ORDER BY day DESC LIMIT 90"
            ).fetchall()
    except Exception:
        pass
    gb = lambda b: round(float(b or 0) / (1024.0 ** 3), 2)
    today_rx = today_tx = d7_rx = d7_tx = d30_rx = d30_tx = mon_rx = mon_tx = 0
    daily = []
    for day, rx_b, tx_b in rows:
        rx_b = int(rx_b or 0)
        tx_b = int(tx_b or 0)
        if day == today:
            today_rx += rx_b
            today_tx += tx_b
        if day >= d7:
            d7_rx += rx_b
            d7_tx += tx_b
        if day >= d30:
            d30_rx += rx_b
            d30_tx += tx_b
        if cycle_start <= day <= cycle_end:
            mon_rx += rx_b
            mon_tx += tx_b
        if len(daily) < 14:
            daily.append({"day": day, "rxGb": gb(rx_b), "txGb": gb(tx_b)})
    daily.reverse()
    svc_rows = []
    try:
        with sqlite3.connect(_HISTORY_DB_PATH) as conn:
            svc_rows = conn.execute(
                """
                SELECT service_id,
                       SUM(CASE WHEN day = ? THEN rx_bytes ELSE 0 END),
                       SUM(CASE WHEN day = ? THEN tx_bytes ELSE 0 END),
                       SUM(CASE WHEN day >= ? AND day <= ? THEN rx_bytes ELSE 0 END),
                       SUM(CASE WHEN day >= ? AND day <= ? THEN tx_bytes ELSE 0 END)
                FROM service_data_usage_daily
                GROUP BY service_id
                ORDER BY (SUM(CASE WHEN day >= ? AND day <= ? THEN rx_bytes + tx_bytes ELSE 0 END)) DESC
                LIMIT 20
                """,
                (today, today, cycle_start, cycle_end, cycle_start, cycle_end, cycle_start, cycle_end),
            ).fetchall()
    except Exception:
        pass
    svc_usage = [
        {
            "id": str(r[0]),
            "todayRxGb": gb(r[1]),
            "todayTxGb": gb(r[2]),
            "monthRxGb": gb(r[3]),
            "monthTxGb": gb(r[4]),
            "monthTotalGb": round(gb(r[3]) + gb(r[4]), 2),
        }
        for r in svc_rows
    ]
    mon_total_gb = round(gb(mon_rx) + gb(mon_tx), 2)
    _check_data_cap_alerts(cycle_start, mon_total_gb, cfg["capGb"], now_t)
    return {
        "todayRxGb": gb(today_rx),
        "todayTxGb": gb(today_tx),
        "days7RxGb": gb(d7_rx),
        "days7TxGb": gb(d7_tx),
        "days30RxGb": gb(d30_rx),
        "days30TxGb": gb(d30_tx),
        "monthRxGb": gb(mon_rx),
        "monthTxGb": gb(mon_tx),
        "monthTotalGb": mon_total_gb,
        "capGb": cfg["capGb"],
        "cycleStartDay": cfg["cycleStartDay"],
        "cycleStart": cycle_start,
        "cycleEnd": cycle_end,
        "daily": daily,
        "services": svc_usage,
    }


def _get_default_iface():
    rc, out, _ = run_cmd(["ip", "route", "show", "default"], timeout=3)
    if rc == 0 and out:
        m = re.search(r"\bdev\s+([a-zA-Z0-9._-]+)", out)
        if m:
            return m.group(1).strip()
    return "eth0"


def _check_kernel_lan_capabilities():
    ip_fwd = _is_ip_forward_enabled()
    rc, _, _ = run_cmd(["iptables", "-n", "-L", "FORWARD"], timeout=3)
    ipt_ok = (rc == 0)
    return {"ipForward": ip_fwd, "iptablesOk": ipt_ok, "defaultIface": _get_default_iface()}


def _get_ntopng_config(include_secret=False):
    caps = _check_kernel_lan_capabilities() if not include_secret else None
    if os.path.isfile(_NTOPNG_CONFIG_PATH):
        try:
            with open(_NTOPNG_CONFIG_PATH, "r", encoding="utf-8") as f:
                data = json.load(f)
            if isinstance(data, dict):
                tok = str(data.get("ntopngToken") or "").strip()
                pwd = str(data.get("ntopngPassword") or "").strip()
                url = str(data.get("ntopngUrl") or "").strip().rstrip("/")
                raw_src = str(data.get("lanSource") or "").strip().lower()
                if raw_src not in ("ntopng", "kernel", "off"):
                    raw_src = "ntopng" if url else "off"
                k_iface = str(data.get("kernelIface") or "").strip()
                out = {
                    "lanSource": raw_src,
                    "kernelIface": k_iface,
                    "ntopngUrl": url,
                    "ifid": int(data.get("ifid") or 0),
                    "ntopngUser": str(data.get("ntopngUser") or "").strip(),
                    "hasToken": bool(tok),
                    "hasPassword": bool(pwd),
                    "excludedIps": list(data.get("excludedIps") or []) if isinstance(data.get("excludedIps"), list) else [],
                }
                if caps is not None:
                    out["kernelIpForward"] = caps["ipForward"]
                    out["kernelIptablesOk"] = caps["iptablesOk"]
                    out["defaultIface"] = caps["defaultIface"]
                if include_secret:
                    out["ntopngToken"] = tok
                    out["ntopngPassword"] = pwd
                return out
        except Exception:
            pass
    out = {
        "lanSource": "off",
        "kernelIface": "",
        "ntopngUrl": "",
        "ifid": 0,
        "ntopngUser": "",
        "hasToken": False,
        "hasPassword": False,
        "excludedIps": [],
    }
    if caps is not None:
        out["kernelIpForward"] = caps["ipForward"]
        out["kernelIptablesOk"] = caps["iptablesOk"]
        out["defaultIface"] = caps["defaultIface"]
    if include_secret:
        out["ntopngToken"] = ""
        out["ntopngPassword"] = ""
    return out


def _save_ntopng_config(ntopng_url, ifid=0, ntopng_token=None, ntopng_user=None, ntopng_password=None, lan_source=None, kernel_iface=None):
    global _NTOPNG_CACHE
    url = str(ntopng_url or "").strip().rstrip("/")
    if url and not re.match(r"^https?://", url, re.I):
        raise ValueError("ntopng URL must start with http:// or https://")
    try:
        iface = max(0, int(ifid or 0))
    except Exception:
        iface = 0
    existing = _get_ntopng_config(include_secret=True)
    tok = existing["ntopngToken"] if ntopng_token is None else str(ntopng_token).strip()
    user = existing["ntopngUser"] if ntopng_user is None else str(ntopng_user).strip()
    pwd = existing["ntopngPassword"] if ntopng_password is None else str(ntopng_password).strip()
    k_iface = existing["kernelIface"] if kernel_iface is None else str(kernel_iface).strip()
    if k_iface and not re.match(r"^[a-zA-Z0-9._-]{1,24}$", k_iface):
        raise ValueError("Invalid network interface name")
    if lan_source is None:
        src_mode = "ntopng" if url else ("kernel" if existing["lanSource"] == "kernel" else "off")
    else:
        src_mode = str(lan_source or "").strip().lower()
        if src_mode not in ("ntopng", "kernel", "off"):
            raise ValueError("lanSource must be 'ntopng', 'kernel', or 'off'")
    if src_mode == "off" and not url:
        tok = ""
        pwd = ""
        user = ""
    if existing["lanSource"] == "kernel" and src_mode != "kernel":
        _cleanup_kernel_lan_chain()
    cfg = {
        "lanSource": src_mode,
        "kernelIface": k_iface,
        "ntopngUrl": url,
        "ifid": iface,
        "ntopngUser": user,
        "ntopngToken": tok,
        "ntopngPassword": pwd,
        "excludedIps": existing.get("excludedIps") or [],
    }
    with open(_NTOPNG_CONFIG_PATH, "w", encoding="utf-8") as f:
        json.dump(cfg, f, indent=2)
    _NTOPNG_CACHE = (0.0, None)
    caps = _check_kernel_lan_capabilities()
    return {
        "lanSource": src_mode,
        "kernelIface": k_iface,
        "ntopngUrl": url,
        "ifid": iface,
        "ntopngUser": user,
        "hasToken": bool(tok),
        "hasPassword": bool(pwd),
        "kernelIpForward": caps["ipForward"],
        "kernelIptablesOk": caps["iptablesOk"],
        "defaultIface": caps["defaultIface"],
    }


def _parse_pihole_leases_text(text):
    by_ip = {}
    by_mac = {}
    for line in (text or "").splitlines():
        parts = line.strip().split()
        if len(parts) < 4:
            continue
        mac = parts[1].strip().lower()
        ip = parts[2].strip()
        host = parts[3].strip()
        if host and host != "*":
            by_ip[ip] = host
            if mac and mac != "00:00:00:00:00:00":
                by_mac[mac] = host
    return {"byIp": by_ip, "byMac": by_mac}


def _get_pihole_leases():
    global _PIHOLE_LEASES_CACHE
    now = time.time()
    if now - _PIHOLE_LEASES_CACHE[0] < 30.0 and _PIHOLE_LEASES_CACHE[1]:
        return _PIHOLE_LEASES_CACHE[1]
    raw = ""
    if os.path.isfile("/etc/pihole/dhcp.leases"):
        try:
            with open("/etc/pihole/dhcp.leases", "r", encoding="utf-8", errors="ignore") as f:
                raw = f.read()
        except Exception:
            raw = ""
    if not raw:
        rc, out, _ = run_cmd(["docker", "exec", "pihole", "cat", "/etc/pihole/dhcp.leases"], timeout=3)
        if rc == 0 and out:
            raw = out
    parsed = _parse_pihole_leases_text(raw)
    _PIHOLE_LEASES_CACHE = (now, parsed)
    return parsed


def _ntopng_request_json(url, cfg, timeout=6):
    headers = {"Accept": "application/json", "User-Agent": f"NodeVigil/{AGENT_VERSION}"}
    if cfg.get("ntopngToken"):
        headers["Authorization"] = f"Token {cfg['ntopngToken']}"
    elif cfg.get("ntopngUser") and cfg.get("ntopngPassword"):
        creds = base64.b64encode(f"{cfg['ntopngUser']}:{cfg['ntopngPassword']}".encode("utf-8")).decode("ascii")
        headers["Authorization"] = f"Basic {creds}"
    req = urllib.request.Request(url, headers=headers)
    ctx = ssl._create_unverified_context() if url.lower().startswith("https://") else None
    with urllib.request.urlopen(req, timeout=timeout, context=ctx) as resp:
        return json.loads(resp.read().decode("utf-8", errors="replace") or "{}")


def _get_host_local_ips():
    global _HOST_IPS_CACHE
    now = time.time()
    if now - _HOST_IPS_CACHE[0] < 60.0 and _HOST_IPS_CACHE[1]:
        return _HOST_IPS_CACHE[1]
    ips = set()
    rc, out, _ = run_cmd(["hostname", "-I"], timeout=3)
    if rc == 0 and out:
        for tok in out.split():
            tok = tok.strip()
            if tok:
                ips.add(tok)
    _HOST_IPS_CACHE = (now, ips)
    return ips


def _get_infra_ips():
    """Return router/gateway IPs (and any configured excludedIps) to omit from LAN client lists."""
    global _INFRA_IPS_CACHE
    now = time.time()
    if now - _INFRA_IPS_CACHE[0] < 60.0 and _INFRA_IPS_CACHE[1]:
        return _INFRA_IPS_CACHE[1]
    ips = set()
    rc, out, _ = run_cmd(["ip", "route", "show", "default"], timeout=3)
    if rc == 0 and out:
        for m in re.finditer(r"\bvia\s+([0-9]+\.[0-9]+\.[0-9]+\.[0-9]+)\b", out):
            ips.add(m.group(1).strip())
    if os.path.isfile(_NTOPNG_CONFIG_PATH):
        try:
            with open(_NTOPNG_CONFIG_PATH, "r", encoding="utf-8") as f:
                data = json.load(f)
            if isinstance(data, dict) and isinstance(data.get("excludedIps"), list):
                for item in data["excludedIps"]:
                    s = str(item or "").strip()
                    if s:
                        ips.add(s)
        except Exception:
            pass
    _INFRA_IPS_CACHE = (now, ips)
    return ips


def _is_ip_forward_enabled():
    try:
        with open("/proc/sys/net/ipv4/ip_forward", "r", encoding="utf-8") as f:
            return f.read().strip() == "1"
    except Exception:
        return False


def _adjust_gateway_net_deltas(raw_rx_delta, raw_tx_delta):
    """Avoid double-counting forwarded LAN traffic when this host acts as a single-NIC gateway."""
    global _LAN_FWD_DELTA_PENDING
    with _DATA_USAGE_LOCK:
        fwd_rx, fwd_tx = _LAN_FWD_DELTA_PENDING[0], _LAN_FWD_DELTA_PENDING[1]
        _LAN_FWD_DELTA_PENDING = [0, 0]
    if (fwd_rx <= 0 and fwd_tx <= 0) or not _is_ip_forward_enabled():
        return int(raw_rx_delta), int(raw_tx_delta)
    # On a single-NIC gateway (e.g. eno1), forwarded client download crosses the NIC twice:
    # once inbound (RX from ISP) and once outbound (TX to LAN client), and vice versa for upload.
    fwd_total = int(fwd_rx) + int(fwd_tx)
    server_rx = max(0, int(raw_rx_delta) - fwd_total)
    server_tx = max(0, int(raw_tx_delta) - fwd_total)
    return server_rx + int(fwd_rx), server_tx + int(fwd_tx)


def _is_lan_client_ip(ip_str, host_ips=None, infra_ips=None):
    import ipaddress
    try:
        ip = ipaddress.ip_address(str(ip_str or "").strip())
    except Exception:
        return False
    if ip.is_loopback or ip.is_multicast or ip.is_unspecified or ip.is_link_local:
        return False
    # Exclude Tailscale / CGNAT (100.64.0.0/10)
    if ip.version == 4 and ip in ipaddress.ip_network("100.64.0.0/10"):
        return False
    if not ip.is_private:
        return False
    ip_s = str(ip)
    if host_ips and ip_s in host_ips:
        return False
    if infra_ips and ip_s in infra_ips:
        return False
    return True


def _parse_ntopng_hosts(raw_list, leases, host_ips=None, infra_ips=None):
    devices = []
    sum_bps = 0.0
    for h in raw_list or []:
        if not isinstance(h, dict):
            continue
        if h.get("is_broadcast") or h.get("is_multicast"):
            continue
        if h.get("is_localhost") is False:
            continue
        ip = str(h.get("ip") or h.get("ipaddress") or "").strip()
        if not _is_lan_client_ip(ip, host_ips=host_ips, infra_ips=infra_ips):
            continue
        mac = str(h.get("mac") or "").strip().lower()
        raw_name = str(h.get("name") or "").strip()
        # Clean noisy Cast/mDNS prefixes like "$b6804cc0-... [Google TV]" -> "Google TV"
        m_bracket = re.match(r"^\$[0-9a-f-]{8,}\s*\[([^\]]+)\]$", raw_name, re.I)
        if m_bracket:
            raw_name = m_bracket.group(1).strip()
        # Prefer explicit ntopng alias/name when it's a real custom name; otherwise enrich via Pi-hole DHCP
        is_generic = (not raw_name) or (raw_name == ip) or (raw_name.lower() == mac) or raw_name.startswith("$")
        pihole_name = leases["byIp"].get(ip) or leases["byMac"].get(mac)
        # Skip unnamed static AP/router nodes at .254 (e.g. TP-Link AX1800 in AP mode with no DHCP lease)
        if ip.endswith(".254") and is_generic and not pihole_name:
            continue
        friendly = pihole_name if (is_generic and pihole_name) else (raw_name or pihole_name or ip)
        b_obj = h.get("bytes") if isinstance(h.get("bytes"), dict) else {}
        # ntopng 7.0 uses "recvd" (not "rcvd")
        rx_b = int(round(float(
            b_obj.get("recvd") if b_obj.get("recvd") is not None
            else (b_obj.get("rcvd") if b_obj.get("rcvd") is not None else (h.get("bytes.recvd") or h.get("bytes.rcvd") or 0.0))
        )))
        tx_b = int(round(float(b_obj.get("sent") if b_obj.get("sent") is not None else (h.get("bytes.sent") or 0.0))))
        # ntopng 7.0 uses "thpt": {"bps": ..., "pps": ...}
        tp_obj = h.get("thpt") if isinstance(h.get("thpt"), dict) else (h.get("throughput") if isinstance(h.get("throughput"), dict) else {})
        d_bps = float(tp_obj.get("bps_rcvd") or h.get("throughput_bps_rcvd") or 0.0)
        u_bps = float(tp_obj.get("bps_sent") or h.get("throughput_bps_sent") or 0.0)
        if d_bps == 0.0 and u_bps == 0.0:
            tot_bps = float(tp_obj.get("bps") or h.get("throughput_bps") or 0.0)
            if tot_bps > 0:
                d_bps = tot_bps
        sum_bps += (d_bps + u_bps)
        rx_gb = round(rx_b / (1024.0 ** 3), 3)
        tx_gb = round(tx_b / (1024.0 ** 3), 3)
        devices.append({
            "ip": ip,
            "mac": mac,
            "hostname": friendly,
            "rxBytes": max(0, rx_b),
            "txBytes": max(0, tx_b),
            "totalBytes": max(0, rx_b + tx_b),
            "rxGb": rx_gb,
            "txGb": tx_gb,
            "totalGb": round(rx_gb + tx_gb, 3),
            "rxMbps": round(d_bps / 1_000_000.0, 2),
            "txMbps": round(u_bps / 1_000_000.0, 2),
            "active": (d_bps + u_bps) > 1000.0,
        })
    devices.sort(key=lambda d: (-d["totalBytes"], -(d["rxMbps"] + d["txMbps"])))
    return devices[:30], sum_bps


def _lan_device_key(dev):
    mac = str(dev.get("mac") or "").strip().lower()
    if mac and mac != "00:00:00:00:00:00":
        return mac
    return str(dev.get("ip") or "").strip()


_LAN_DEV_PREV_LOADED = False


def _load_lan_prev_counters_if_needed():
    global _LAN_DEV_PREV_LOADED
    if _LAN_DEV_PREV_LOADED:
        return
    _LAN_DEV_PREV_LOADED = True
    if _LAN_DEV_PREV:
        return
    try:
        with sqlite3.connect(_HISTORY_DB_PATH) as conn:
            rows = conn.execute("SELECT device_key, rx_bytes, tx_bytes FROM kernel_last_counters").fetchall()
            for r in rows:
                dk = str(r[0] or "")
                if dk:
                    _LAN_DEV_PREV[dk] = (max(0, int(r[1] or 0)), max(0, int(r[2] or 0)))
    except Exception:
        pass


def _record_lan_device_usage(devices, force=False, now=None):
    """Persist restart-safe LAN device byte deltas using the server's local timezone (e.g. IST)."""
    global _LAN_DEV_LAST_TS, _LAN_FWD_DELTA_PENDING
    ts = time.time() if now is None else float(now)
    if not force and (ts - _LAN_DEV_LAST_TS) < 60.0:
        return
    _LAN_DEV_LAST_TS = ts
    if not devices:
        return
    _load_lan_prev_counters_if_needed()
    day_str = time.strftime("%Y-%m-%d", time.localtime(ts))
    now_ms = int(ts * 1000)
    agg = {}
    prev_rows = []
    tot_rx_d = 0
    tot_tx_d = 0
    for d in devices:
        key = _lan_device_key(d)
        if not key:
            continue
        ip = str(d.get("ip") or "").strip()
        mac = str(d.get("mac") or "").lower().strip()
        hostname = str(d.get("hostname") or ip or key)
        rx_b = max(0, int(d.get("rxBytes") or 0))
        tx_b = max(0, int(d.get("txBytes") or 0))
        # Key baseline counters per-IP (mac|ip) so two DHCP IPs sharing one MAC
        # (e.g. old lease + new lease in iptables) never ping-pong each other's delta.
        counter_key = f"{key}|{ip}" if ip else key
        prev = _LAN_DEV_PREV.get(counter_key)
        _LAN_DEV_PREV[counter_key] = (rx_b, tx_b)
        prev_rows.append((counter_key, int(rx_b), int(tx_b), now_ms))
        if prev is None:
            rx_d = 0
            tx_d = 0
        else:
            rx_d = (rx_b - prev[0]) if rx_b >= prev[0] else rx_b
            tx_d = (tx_b - prev[1]) if tx_b >= prev[1] else tx_b
        tot_rx_d += rx_d
        tot_tx_d += tx_d
        cur = agg.get(key)
        if cur is None:
            agg[key] = [ip, mac, hostname, int(rx_d), int(tx_d), bool(d.get("active"))]
        else:
            cur[3] += int(rx_d)
            cur[4] += int(tx_d)
            # Prefer the active / non-empty IP & hostname
            if (bool(d.get("active")) and not cur[5]) or (ip and not cur[0]):
                cur[0] = ip or cur[0]
                cur[2] = hostname or cur[2]
                cur[5] = bool(d.get("active")) or cur[5]
            if mac and not cur[1]:
                cur[1] = mac
    rows = [
        (day_str, key, val[0], val[1], val[2], val[3], val[4], now_ms)
        for key, val in agg.items()
    ]
    if not rows:
        return
    try:
        with _DATA_USAGE_LOCK:
            _LAN_FWD_DELTA_PENDING[0] += tot_rx_d
            _LAN_FWD_DELTA_PENDING[1] += tot_tx_d
            with sqlite3.connect(_HISTORY_DB_PATH) as conn:
                conn.executemany(
                    """
                    INSERT INTO lan_device_data_usage_daily
                        (day, device_key, ip, mac, hostname, rx_bytes, tx_bytes, last_seen_ms)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(day, device_key) DO UPDATE SET
                        ip = CASE WHEN excluded.ip != '' THEN excluded.ip ELSE lan_device_data_usage_daily.ip END,
                        mac = CASE WHEN excluded.mac != '' THEN excluded.mac ELSE lan_device_data_usage_daily.mac END,
                        hostname = CASE WHEN excluded.hostname != '' THEN excluded.hostname ELSE lan_device_data_usage_daily.hostname END,
                        rx_bytes = lan_device_data_usage_daily.rx_bytes + excluded.rx_bytes,
                        tx_bytes = lan_device_data_usage_daily.tx_bytes + excluded.tx_bytes,
                        last_seen_ms = MAX(lan_device_data_usage_daily.last_seen_ms, excluded.last_seen_ms)
                    """,
                    rows,
                )
                conn.executemany(
                    """
                    INSERT INTO kernel_last_counters (device_key, rx_bytes, tx_bytes, updated_ms)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT(device_key) DO UPDATE SET
                        rx_bytes = excluded.rx_bytes,
                        tx_bytes = excluded.tx_bytes,
                        updated_ms = excluded.updated_ms
                    """,
                    prev_rows,
                )
                cutoff_day = time.strftime("%Y-%m-%d", time.localtime(ts - 90 * 86400))
                conn.execute("DELETE FROM lan_device_data_usage_daily WHERE day < ?", (cutoff_day,))
                conn.commit()
    except Exception as e:
        logger.debug("lan_device_data_usage_daily write failed: %s", e)


def _get_lan_usage_summary(live_devices=None, now=None, infra_ips=None):
    """Merge persisted SQLite LAN usage (Today / 7d / Billing Cycle) with live device state."""
    ts = time.time() if now is None else float(now)
    du_cfg = _get_data_usage_config()
    cycle_start, cycle_end = _compute_billing_cycle(du_cfg["cycleStartDay"], ts)
    today = time.strftime("%Y-%m-%d", time.localtime(ts))
    d7 = time.strftime("%Y-%m-%d", time.localtime(ts - 6 * 86400))
    aliases = _get_device_aliases()
    today_rx = today_tx = d7_rx = d7_tx = mon_rx = mon_tx = 0
    persisted = {}
    try:
        with sqlite3.connect(_HISTORY_DB_PATH) as conn:
            t_row = conn.execute(
                """
                SELECT
                    SUM(CASE WHEN day = ? THEN rx_bytes ELSE 0 END),
                    SUM(CASE WHEN day = ? THEN tx_bytes ELSE 0 END),
                    SUM(CASE WHEN day >= ? THEN rx_bytes ELSE 0 END),
                    SUM(CASE WHEN day >= ? THEN tx_bytes ELSE 0 END),
                    SUM(CASE WHEN day >= ? AND day <= ? THEN rx_bytes ELSE 0 END),
                    SUM(CASE WHEN day >= ? AND day <= ? THEN tx_bytes ELSE 0 END)
                FROM lan_device_data_usage_daily
                """,
                (today, today, d7, d7, cycle_start, cycle_end, cycle_start, cycle_end),
            ).fetchone()
            if t_row:
                today_rx = int(t_row[0] or 0)
                today_tx = int(t_row[1] or 0)
                d7_rx = int(t_row[2] or 0)
                d7_tx = int(t_row[3] or 0)
                mon_rx = int(t_row[4] or 0)
                mon_tx = int(t_row[5] or 0)
            dev_rows = conn.execute(
                """
                SELECT device_key,
                       MAX(ip),
                       MAX(mac),
                       MAX(hostname),
                       SUM(CASE WHEN day = ? THEN rx_bytes ELSE 0 END),
                       SUM(CASE WHEN day = ? THEN tx_bytes ELSE 0 END),
                       SUM(CASE WHEN day >= ? AND day <= ? THEN rx_bytes ELSE 0 END),
                       SUM(CASE WHEN day >= ? AND day <= ? THEN tx_bytes ELSE 0 END),
                       MAX(last_seen_ms)
                FROM lan_device_data_usage_daily
                WHERE (day >= ? AND day <= ?) OR day = ?
                GROUP BY device_key
                """,
                (today, today, cycle_start, cycle_end, cycle_start, cycle_end, cycle_start, cycle_end, today),
            ).fetchall()
            for r in dev_rows:
                dk = str(r[0] or "")
                ip = str(r[1] or "")
                if infra_ips and ip in infra_ips:
                    continue
                persisted[dk] = {
                    "ip": ip,
                    "mac": str(r[2] or "").lower(),
                    "hostname": str(r[3] or ip or dk),
                    "todayRxBytes": int(r[4] or 0),
                    "todayTxBytes": int(r[5] or 0),
                    "monthRxBytes": int(r[6] or 0),
                    "monthTxBytes": int(r[7] or 0),
                    "lastSeenMs": int(r[8] or 0),
                }
    except Exception as e:
        logger.debug("lan_device_data_usage_daily read failed: %s", e)

    merged = {}
    gb = lambda b: round(float(b or 0) / (1024.0 ** 3), 3)
    for dk, p in persisted.items():
        m_rx = p["monthRxBytes"]
        m_tx = p["monthTxBytes"]
        merged[dk] = {
            "ip": p["ip"],
            "mac": p["mac"],
            "hostname": p["hostname"],
            "rxBytes": m_rx,
            "txBytes": m_tx,
            "totalBytes": m_rx + m_tx,
            "todayRxBytes": p["todayRxBytes"],
            "todayTxBytes": p["todayTxBytes"],
            "monthRxBytes": m_rx,
            "monthTxBytes": m_tx,
            "rxGb": gb(m_rx),
            "txGb": gb(m_tx),
            "totalGb": gb(m_rx + m_tx),
            "rxMbps": 0.0,
            "txMbps": 0.0,
            "active": False,
            "lastSeenMs": p["lastSeenMs"],
        }

    for d in live_devices or []:
        dk = _lan_device_key(d)
        if not dk:
            continue
        live_rx = max(0, int(d.get("rxBytes") or 0))
        live_tx = max(0, int(d.get("txBytes") or 0))
        if dk in merged:
            item = merged[dk]
            item["ip"] = str(d.get("ip") or item["ip"])
            item["mac"] = str(d.get("mac") or item["mac"]).lower()
            item["hostname"] = str(d.get("hostname") or item["hostname"])
            item["rxMbps"] = float(d.get("rxMbps") or 0.0)
            item["txMbps"] = float(d.get("txMbps") or 0.0)
            item["active"] = bool(d.get("active"))
            item["lastSeenMs"] = max(item["lastSeenMs"], int(ts * 1000))
            prev = _LAN_DEV_PREV.get(f"{dk}|{str(d.get('ip') or '').strip()}" if str(d.get('ip') or '').strip() else dk)
            if prev is not None:
                pend_rx = (live_rx - prev[0]) if live_rx >= prev[0] else live_rx
                pend_tx = (live_tx - prev[1]) if live_tx >= prev[1] else live_tx
                if pend_rx > 0 or pend_tx > 0:
                    item["todayRxBytes"] += pend_rx
                    item["todayTxBytes"] += pend_tx
                    item["monthRxBytes"] += pend_rx
                    item["monthTxBytes"] += pend_tx
                    item["rxBytes"] += pend_rx
                    item["txBytes"] += pend_tx
                    item["totalBytes"] = item["rxBytes"] + item["txBytes"]
                    item["rxGb"] = gb(item["rxBytes"])
                    item["txGb"] = gb(item["txBytes"])
                    item["totalGb"] = gb(item["totalBytes"])
                    today_rx += pend_rx
                    today_tx += pend_tx
                    d7_rx += pend_rx
                    d7_tx += pend_tx
                    mon_rx += pend_rx
                    mon_tx += pend_tx
        else:
            prev = _LAN_DEV_PREV.get(f"{dk}|{str(d.get('ip') or '').strip()}" if str(d.get('ip') or '').strip() else dk)
            pend_rx = ((live_rx - prev[0]) if live_rx >= prev[0] else live_rx) if prev is not None else 0
            pend_tx = ((live_tx - prev[1]) if live_tx >= prev[1] else live_tx) if prev is not None else 0
            merged[dk] = {
                "ip": str(d.get("ip") or ""),
                "mac": str(d.get("mac") or "").lower(),
                "hostname": str(d.get("hostname") or d.get("ip") or dk),
                "rxBytes": pend_rx,
                "txBytes": pend_tx,
                "totalBytes": pend_rx + pend_tx,
                "todayRxBytes": pend_rx,
                "todayTxBytes": pend_tx,
                "monthRxBytes": pend_rx,
                "monthTxBytes": pend_tx,
                "rxGb": gb(pend_rx),
                "txGb": gb(pend_tx),
                "totalGb": gb(pend_rx + pend_tx),
                "rxMbps": float(d.get("rxMbps") or 0.0),
                "txMbps": float(d.get("txMbps") or 0.0),
                "active": bool(d.get("active")),
                "lastSeenMs": int(ts * 1000),
            }
            if pend_rx > 0 or pend_tx > 0:
                today_rx += pend_rx
                today_tx += pend_tx
                d7_rx += pend_rx
                d7_tx += pend_tx
                mon_rx += pend_rx
                mon_tx += pend_tx
            elif not persisted and (live_rx > 0 or live_tx > 0):
                merged[dk]["rxBytes"] = live_rx
                merged[dk]["txBytes"] = live_tx
                merged[dk]["totalBytes"] = live_rx + live_tx
                merged[dk]["rxGb"] = gb(live_rx)
                merged[dk]["txGb"] = gb(live_tx)
                merged[dk]["totalGb"] = gb(live_rx + live_tx)

    for dk, item in merged.items():
        custom = aliases.get(dk.lower()) or aliases.get(str(item.get("ip") or "").lower())
        if custom:
            item["hostname"] = custom
            item["alias"] = custom
        else:
            item["alias"] = ""
    devices_out = list(merged.values())
    devices_out.sort(key=lambda d: (-d["totalBytes"], -(d["rxMbps"] + d["txMbps"]), d["hostname"].lower()))
    return {
        "devices": devices_out[:30],
        "todayRxBytes": today_rx,
        "todayTxBytes": today_tx,
        "days7RxBytes": d7_rx,
        "days7TxBytes": d7_tx,
        "monthRxBytes": mon_rx,
        "monthTxBytes": mon_tx,
        "todayRxGb": round(today_rx / (1024.0 ** 3), 3),
        "todayTxGb": round(today_tx / (1024.0 ** 3), 3),
        "days7RxGb": round(d7_rx / (1024.0 ** 3), 3),
        "days7TxGb": round(d7_tx / (1024.0 ** 3), 3),
        "monthRxGb": round(mon_rx / (1024.0 ** 3), 3),
        "monthTxGb": round(mon_tx / (1024.0 ** 3), 3),
        "cycleStartDay": du_cfg["cycleStartDay"],
        "cycleStart": cycle_start,
        "cycleEnd": cycle_end,
    }


_KERNEL_CHAIN = "NODEVIGIL_LAN"
_KERNEL_PREV_BYTES = {}
_KERNEL_PREV_TS = 0.0
_KERNEL_SYNCED_IPS = set()


def _cleanup_kernel_lan_chain():
    global _KERNEL_SYNCED_IPS
    run_cmd(["iptables", "-D", "FORWARD", "-j", _KERNEL_CHAIN], timeout=3)
    run_cmd(["iptables", "-F", _KERNEL_CHAIN], timeout=3)
    run_cmd(["iptables", "-X", _KERNEL_CHAIN], timeout=3)
    _KERNEL_SYNCED_IPS = set()


def _ensure_kernel_lan_chain():
    rc, _, _ = run_cmd(["iptables", "-n", "-L", _KERNEL_CHAIN], timeout=3)
    if rc != 0:
        rc2, _, _ = run_cmd(["iptables", "-N", _KERNEL_CHAIN], timeout=3)
        if rc2 != 0:
            return False
    rc_ln, out_ln, _ = run_cmd(["iptables", "-n", "-L", "FORWARD", "--line-numbers"], timeout=3)
    if rc_ln == 0:
        pos = None
        for line in (out_ln or "").splitlines():
            p = line.strip().split()
            if len(p) >= 2 and p[0].isdigit() and p[1] == _KERNEL_CHAIN:
                pos = int(p[0])
                break
        if pos is None:
            run_cmd(["iptables", "-I", "FORWARD", "1", "-j", _KERNEL_CHAIN], timeout=3)
        elif pos != 1:
            run_cmd(["iptables", "-D", "FORWARD", "-j", _KERNEL_CHAIN], timeout=3)
            run_cmd(["iptables", "-I", "FORWARD", "1", "-j", _KERNEL_CHAIN], timeout=3)
    else:
        rc_chk, _, _ = run_cmd(["iptables", "-C", "FORWARD", "-j", _KERNEL_CHAIN], timeout=3)
        if rc_chk != 0:
            run_cmd(["iptables", "-I", "FORWARD", "1", "-j", _KERNEL_CHAIN], timeout=3)
    return True


def _parse_iptables_lan_counters(output_text):
    """Parse `iptables -nvx -L NODEVIGIL_LAN` output into {ip: (rx_bytes, tx_bytes)}.

    Handles both 8-column rules (no target column, e.g. `iptables -A NODEVIGIL_LAN -d ip`)
    and 9-column rules (with `-j RETURN`).
    """
    stats = {}
    for line in (output_text or "").splitlines():
        parts = line.strip().split()
        if len(parts) < 8 or not parts[0].isdigit() or not parts[1].isdigit():
            continue
        b_cnt = int(parts[1])
        src_ip = parts[-2].split("/", 1)[0]
        dst_ip = parts[-1].split("/", 1)[0]
        if parts[-2] == "0.0.0.0/0" and parts[-1] != "0.0.0.0/0":
            cur = stats.get(dst_ip, (0, 0))
            stats[dst_ip] = (cur[0] + b_cnt, cur[1])
        elif parts[-1] == "0.0.0.0/0" and parts[-2] != "0.0.0.0/0":
            cur = stats.get(src_ip, (0, 0))
            stats[src_ip] = (cur[0], cur[1] + b_cnt)
    return stats


def _parse_iptables_existing_rules(output_text):
    """Parse `iptables -n -S NODEVIGIL_LAN` output into (existing_dst_ips, existing_src_ips)."""
    existing_dst = set()
    existing_src = set()
    for line in (output_text or "").splitlines():
        parts = line.strip().split()
        if len(parts) < 4 or parts[0] != "-A" or parts[1] != _KERNEL_CHAIN:
            continue
        i = 2
        while i < len(parts) - 1:
            if parts[i] == "-d":
                ip = parts[i + 1].split("/", 1)[0].strip()
                if ip and ip != "0.0.0.0":
                    existing_dst.add(ip)
                i += 2
            elif parts[i] == "-s":
                ip = parts[i + 1].split("/", 1)[0].strip()
                if ip and ip != "0.0.0.0":
                    existing_src.add(ip)
                i += 2
            else:
                i += 1
    return existing_dst, existing_src


def _sync_kernel_lan_rules(ips):
    global _KERNEL_SYNCED_IPS
    if not _ensure_kernel_lan_chain():
        return False
    target_ips = set(ips or [])
    existing_dst, existing_src = set(), set()
    rc, out, _ = run_cmd(["iptables", "-n", "-S", _KERNEL_CHAIN], timeout=3)
    if rc == 0:
        existing_dst, existing_src = _parse_iptables_existing_rules(out)
        _KERNEL_SYNCED_IPS = _KERNEL_SYNCED_IPS | (existing_dst & existing_src)
    for ip in sorted(target_ips):
        if ip not in existing_dst:
            rc_c, _, _ = run_cmd(["iptables", "-C", _KERNEL_CHAIN, "-d", ip], timeout=3)
            if rc_c != 0:
                run_cmd(["iptables", "-A", _KERNEL_CHAIN, "-d", ip], timeout=3)
        if ip not in existing_src:
            rc_c, _, _ = run_cmd(["iptables", "-C", _KERNEL_CHAIN, "-s", ip], timeout=3)
            if rc_c != 0:
                run_cmd(["iptables", "-A", _KERNEL_CHAIN, "-s", ip], timeout=3)
    _KERNEL_SYNCED_IPS = _KERNEL_SYNCED_IPS | target_ips
    return True


def _discover_kernel_lan_hosts(iface, leases, host_ips=None, infra_ips=None):
    """Discover LAN clients from Pi-hole dhcp.leases + `ip neigh` ARP table."""
    found = {}
    by_ip = leases.get("byIp") or {}
    by_mac = leases.get("byMac") or {}
    rc, out, _ = run_cmd(["ip", "neigh", "show", "dev", iface], timeout=3)
    if rc == 0 and out:
        for line in out.splitlines():
            parts = line.strip().split()
            if not parts:
                continue
            ip = parts[0].strip()
            if not _is_lan_client_ip(ip, host_ips=host_ips, infra_ips=infra_ips):
                continue
            mac = ""
            if "lladdr" in parts:
                idx = parts.index("lladdr")
                if idx + 1 < len(parts):
                    mac = parts[idx + 1].strip().lower()
            state = parts[-1].upper() if parts else ""
            if state in ("FAILED", "INCOMPLETE"):
                continue
            pihole_name = by_ip.get(ip) or (by_mac.get(mac) if mac else None)
            if ip.endswith(".254") and not pihole_name:
                continue
            found[ip] = {"ip": ip, "mac": mac, "hostname": pihole_name or ip, "reachable": state in ("REACHABLE", "DELAY", "STALE", "PROBE")}
    for ip, host in by_ip.items():
        if not _is_lan_client_ip(ip, host_ips=host_ips, infra_ips=infra_ips):
            continue
        if ip not in found:
            mac = next((m for m, h in by_mac.items() if h == host), "")
            found[ip] = {"ip": ip, "mac": mac, "hostname": host, "reachable": False}
    return list(found.values())


def _collect_kernel_lan_devices(iface, leases, host_ips=None, infra_ips=None, now=None):
    global _KERNEL_PREV_BYTES, _KERNEL_PREV_TS
    ts = time.time() if now is None else float(now)
    hosts = _discover_kernel_lan_hosts(iface, leases, host_ips=host_ips, infra_ips=infra_ips)
    ips = [h["ip"] for h in hosts]
    if not _sync_kernel_lan_rules(ips):
        return [], 0.0, 0.0, "iptables permission denied — grant CAP_NET_ADMIN or sudoers access."
    rc, out, err = run_cmd(["iptables", "-nvx", "-L", _KERNEL_CHAIN], timeout=3)
    if rc != 0:
        return [], 0.0, 0.0, f"iptables read failed: {(err or '').strip()[:120]}"
    stats = _parse_iptables_lan_counters(out)
    aliases = _get_device_aliases()
    dt = (ts - _KERNEL_PREV_TS) if _KERNEL_PREV_TS > 0 else 0.0
    _KERNEL_PREV_TS = ts
    devices = []
    tot_rx_mbps = 0.0
    tot_tx_mbps = 0.0
    gb = lambda b: round(float(b or 0) / (1024.0 ** 3), 3)
    for h in hosts:
        ip = h["ip"]
        mac = h["mac"]
        rx_b, tx_b = stats.get(ip, (0, 0))
        prev = _KERNEL_PREV_BYTES.get(ip)
        _KERNEL_PREV_BYTES[ip] = (rx_b, tx_b)
        rx_mbps = tx_mbps = 0.0
        if prev is not None and dt >= 0.5:
            drx = max(0, rx_b - prev[0])
            dtx = max(0, tx_b - prev[1])
            rx_mbps = round((drx * 8.0) / (dt * 1_000_000.0), 2)
            tx_mbps = round((dtx * 8.0) / (dt * 1_000_000.0), 2)
        tot_rx_mbps += rx_mbps
        tot_tx_mbps += tx_mbps
        dk = _lan_device_key({"ip": ip, "mac": mac})
        friendly = aliases.get(dk) or aliases.get(ip) or h["hostname"]
        devices.append({
            "ip": ip,
            "mac": mac,
            "hostname": friendly,
            "rxBytes": int(rx_b),
            "txBytes": int(tx_b),
            "totalBytes": int(rx_b + tx_b),
            "rxGb": gb(rx_b),
            "txGb": gb(tx_b),
            "totalGb": gb(rx_b + tx_b),
            "rxMbps": rx_mbps,
            "txMbps": tx_mbps,
            "active": bool(h.get("reachable")) or (rx_mbps + tx_mbps) > 0.05,
        })
    return devices, round(tot_rx_mbps, 2), round(tot_tx_mbps, 2), ""


def _get_device_aliases():
    aliases = {}
    try:
        with sqlite3.connect(_HISTORY_DB_PATH) as conn:
            for k, v in conn.execute("SELECT device_key, alias FROM device_aliases").fetchall():
                if k and v:
                    aliases[str(k).strip().lower()] = str(v).strip()
    except Exception:
        pass
    return aliases


def _save_device_alias(device_key, alias):
    dk = str(device_key or "").strip().lower()
    if not dk or len(dk) > 64:
        raise ValueError("Invalid device key")
    clean = str(alias or "").strip()[:48]
    with _DATA_USAGE_LOCK:
        with sqlite3.connect(_HISTORY_DB_PATH) as conn:
            if clean:
                conn.execute(
                    "INSERT INTO device_aliases (device_key, alias) VALUES (?, ?) ON CONFLICT(device_key) DO UPDATE SET alias = excluded.alias",
                    (dk, clean),
                )
                conn.execute(
                    "UPDATE lan_device_data_usage_daily SET hostname = ? WHERE LOWER(device_key) = ?",
                    (clean, dk),
                )
            else:
                conn.execute("DELETE FROM device_aliases WHERE device_key = ?", (dk,))
            conn.commit()
    global _NTOPNG_CACHE
    _NTOPNG_CACHE = (0.0, None)
    return {"deviceKey": dk, "alias": clean}


def _get_lan_device_history(device_key, days=14, now=None):
    dk = str(device_key or "").strip().lower()
    n_days = max(1, min(90, int(days or 14)))
    ts = time.time() if now is None else float(now)
    cutoff = time.strftime("%Y-%m-%d", time.localtime(ts - (n_days - 1) * 86400))
    daily = []
    meta = {"deviceKey": dk, "ip": "", "mac": "", "hostname": dk, "alias": "", "firstSeenMs": 0, "lastSeenMs": 0}
    aliases = _get_device_aliases()
    if dk in aliases:
        meta["alias"] = aliases[dk]
    try:
        with sqlite3.connect(_HISTORY_DB_PATH) as conn:
            rows = conn.execute(
                "SELECT day, rx_bytes, tx_bytes, ip, mac, hostname, last_seen_ms FROM lan_device_data_usage_daily WHERE LOWER(device_key) = ? AND day >= ? ORDER BY day ASC",
                (dk, cutoff),
            ).fetchall()
            for r in rows:
                daily.append({"day": str(r[0]), "rxBytes": int(r[1] or 0), "txBytes": int(r[2] or 0)})
                if r[3]: meta["ip"] = str(r[3])
                if r[4]: meta["mac"] = str(r[4]).lower()
                if r[5]: meta["hostname"] = str(r[5])
                if r[6]: meta["lastSeenMs"] = max(meta["lastSeenMs"], int(r[6]))
            krow = conn.execute("SELECT first_seen_ms, last_seen_ms FROM known_lan_devices WHERE LOWER(mac) = ?", (dk,)).fetchone()
            if krow:
                meta["firstSeenMs"] = int(krow[0] or 0)
                meta["lastSeenMs"] = max(meta["lastSeenMs"], int(krow[1] or 0))
    except Exception:
        pass
    if meta["alias"]:
        meta["hostname"] = meta["alias"]
    meta["daily"] = daily
    return meta


def _check_new_lan_devices(devices, now_ms=None):
    """Seed silently on first poll; fire push webhook for never-seen-before MACs afterward."""
    ts_ms = int(time.time() * 1000) if now_ms is None else int(now_ms)
    valid = [d for d in (devices or []) if str(d.get("mac") or "").strip().lower() not in ("", "00:00:00:00:00:00")]
    if not valid:
        return
    new_devs = []
    try:
        with _DATA_USAGE_LOCK:
            with sqlite3.connect(_HISTORY_DB_PATH) as conn:
                existing_count = conn.execute("SELECT COUNT(*) FROM known_lan_devices").fetchone()[0]
                for d in valid:
                    mac = str(d.get("mac") or "").strip().lower()
                    ip = str(d.get("ip") or "").strip()
                    host = str(d.get("hostname") or ip or mac).strip()
                    row = conn.execute("SELECT 1 FROM known_lan_devices WHERE mac = ?", (mac,)).fetchone()
                    if row:
                        conn.execute(
                            "UPDATE known_lan_devices SET ip = ?, hostname = ?, last_seen_ms = ? WHERE mac = ?",
                            (ip, host, ts_ms, mac),
                        )
                    else:
                        conn.execute(
                            "INSERT INTO known_lan_devices (mac, ip, hostname, first_seen_ms, last_seen_ms) VALUES (?, ?, ?, ?, ?)",
                            (mac, ip, host, ts_ms, ts_ms),
                        )
                        if existing_count > 0:
                            new_devs.append({"mac": mac, "ip": ip, "hostname": host})
                conn.commit()
    except Exception as e:
        logger.debug("known_lan_devices update failed: %s", e)
        return
    if new_devs and _get_webhook_config().get("notifyNewDevice", True):
        for nd in new_devs[:5]:
            send_push_webhook(
                "New LAN Device Joined",
                f"{nd['hostname']} ({nd['ip']}) • MAC {nd['mac']}",
                severity="info",
            )


def _fetch_ntopng_devices():
    global _NTOPNG_CACHE, _NTOPNG_PREV_IF_BYTES
    cfg = _get_ntopng_config(include_secret=True)
    src_mode = cfg.get("lanSource") or "off"
    base = cfg["ntopngUrl"]
    caps = _check_kernel_lan_capabilities()
    k_iface = cfg.get("kernelIface") or caps["defaultIface"]
    if src_mode == "off" or (src_mode == "ntopng" and not base):
        return {
            "configured": False,
            "lanSource": "off" if src_mode == "off" else "ntopng",
            "kernelIface": cfg.get("kernelIface") or "",
            "defaultIface": caps["defaultIface"],
            "kernelIpForward": caps["ipForward"],
            "kernelIptablesOk": caps["iptablesOk"],
            "ntopngUrl": base,
            "ifid": cfg["ifid"],
            "ntopngUser": cfg["ntopngUser"],
            "hasToken": cfg["hasToken"],
            "hasPassword": cfg["hasPassword"],
            "rxMbps": 0.0,
            "txMbps": 0.0,
            "todayRxBytes": 0,
            "todayTxBytes": 0,
            "days7RxBytes": 0,
            "days7TxBytes": 0,
            "monthRxBytes": 0,
            "monthTxBytes": 0,
            "todayRxGb": 0.0,
            "todayTxGb": 0.0,
            "days7RxGb": 0.0,
            "days7TxGb": 0.0,
            "monthRxGb": 0.0,
            "monthTxGb": 0.0,
            "cycleStartDay": _get_data_usage_config()["cycleStartDay"],
            "cycleStart": "",
            "cycleEnd": "",
            "devices": [],
            "error": "",
        }
    now = time.time()
    if _NTOPNG_CACHE[1] is not None and (now - _NTOPNG_CACHE[0]) < 2.5:
        return _NTOPNG_CACHE[1]
    ifid = cfg["ifid"]
    err_msg = ""
    rx_mbps = 0.0
    tx_mbps = 0.0
    live_devices = []
    leases = _get_pihole_leases()
    host_ips = _get_host_local_ips()
    infra_ips = _get_infra_ips()
    if src_mode == "kernel":
        live_devices, rx_mbps, tx_mbps, err_msg = _collect_kernel_lan_devices(
            k_iface, leases, host_ips=host_ips, infra_ips=infra_ips, now=now
        )
        if not err_msg:
            _record_lan_device_usage(live_devices, now=now)
            _check_new_lan_devices(live_devices, now_ms=int(now * 1000))
    else:
        try:
            try:
                if_data = _ntopng_request_json(f"{base}/lua/rest/v2/get/interface/data.lua?ifid={ifid}", cfg)
                rsp = if_data.get("rsp") if isinstance(if_data.get("rsp"), dict) else if_data
                if isinstance(rsp, dict):
                    dl_b = rsp.get("bytes_download")
                    ul_b = rsp.get("bytes_upload")
                    if dl_b is not None and ul_b is not None:
                        dl_b = float(dl_b)
                        ul_b = float(ul_b)
                        if _NTOPNG_PREV_IF_BYTES is not None:
                            prev_ts, prev_dl, prev_ul = _NTOPNG_PREV_IF_BYTES
                            dt = now - prev_ts
                            if dt > 0.2 and dl_b >= prev_dl and ul_b >= prev_ul:
                                rx_mbps = round(((dl_b - prev_dl) * 8.0) / (dt * 1_000_000.0), 2)
                                tx_mbps = round(((ul_b - prev_ul) * 8.0) / (dt * 1_000_000.0), 2)
                        _NTOPNG_PREV_IF_BYTES = (now, dl_b, ul_b)
                    if rx_mbps == 0.0 and tx_mbps == 0.0:
                        tp_bps = float(rsp.get("throughput_bps") or 0.0)
                        if tp_bps > 0:
                            rx_mbps = round(tp_bps / 1_000_000.0, 2)
            except Exception:
                pass
            h_data = _ntopng_request_json(f"{base}/lua/rest/v2/get/host/active.lua?ifid={ifid}&perPage=100&sortColumn=bytes&sortOrder=desc", cfg)
            rsp = h_data.get("rsp") if isinstance(h_data.get("rsp"), dict) else h_data
            raw_list = rsp.get("data") if isinstance(rsp, dict) else (rsp if isinstance(rsp, list) else [])
            live_devices, sum_bps = _parse_ntopng_hosts(raw_list, leases, host_ips=host_ips, infra_ips=infra_ips)
            if rx_mbps == 0.0 and tx_mbps == 0.0 and sum_bps > 0:
                rx_mbps = round(sum_bps / 1_000_000.0, 2)
            _record_lan_device_usage(live_devices, now=now)
            _check_new_lan_devices(live_devices, now_ms=int(now * 1000))
        except urllib.error.HTTPError as he:
            if he.code in (401, 403):
                err_msg = f"ntopng auth failed (HTTP {he.code}) — check API Token or username/password."
            elif he.code == 404:
                err_msg = f"ntopng API not found (HTTP 404) — check URL & ifid={ifid}."
            else:
                err_msg = f"ntopng returned HTTP {he.code}."
        except Exception as e:
            err_msg = f"Unable to reach ntopng: {e}"
    summary = _get_lan_usage_summary(live_devices, now=now, infra_ips=infra_ips)
    res = {
        "configured": True,
        "lanSource": src_mode,
        "kernelIface": cfg.get("kernelIface") or "",
        "defaultIface": caps["defaultIface"],
        "kernelIpForward": caps["ipForward"],
        "kernelIptablesOk": caps["iptablesOk"],
        "ntopngUrl": base,
        "ifid": ifid,
        "ntopngUser": cfg["ntopngUser"],
        "hasToken": cfg["hasToken"],
        "hasPassword": cfg["hasPassword"],
        "rxMbps": rx_mbps,
        "txMbps": tx_mbps,
        "todayRxBytes": summary["todayRxBytes"],
        "todayTxBytes": summary["todayTxBytes"],
        "days7RxBytes": summary["days7RxBytes"],
        "days7TxBytes": summary["days7TxBytes"],
        "monthRxBytes": summary["monthRxBytes"],
        "monthTxBytes": summary["monthTxBytes"],
        "todayRxGb": summary["todayRxGb"],
        "todayTxGb": summary["todayTxGb"],
        "days7RxGb": summary["days7RxGb"],
        "days7TxGb": summary["days7TxGb"],
        "monthRxGb": summary["monthRxGb"],
        "monthTxGb": summary["monthTxGb"],
        "cycleStartDay": summary["cycleStartDay"],
        "cycleStart": summary["cycleStart"],
        "cycleEnd": summary["cycleEnd"],
        "devices": summary["devices"],
        "error": err_msg,
    }
    _NTOPNG_CACHE = (now, res)
    return res


def _get_kuma_config(include_secret=False):
    if os.path.isfile(_KUMA_CONFIG_PATH):
        try:
            with open(_KUMA_CONFIG_PATH, "r", encoding="utf-8") as f:
                data = json.load(f)
            if isinstance(data, dict):
                key = str(data.get("kumaApiKey") or "").strip()
                out = {
                    "kumaUrl": str(data.get("kumaUrl") or "").strip().rstrip("/"),
                    "kumaSlug": str(data.get("kumaSlug") or "default").strip(),
                    "hasApiKey": bool(key),
                }
                if include_secret:
                    out["kumaApiKey"] = key
                return out
        except Exception:
            pass
    out = {"kumaUrl": "", "kumaSlug": "default", "hasApiKey": False}
    if include_secret:
        out["kumaApiKey"] = ""
    return out


def _save_kuma_config(kuma_url, kuma_slug="default", kuma_api_key=None):
    url = str(kuma_url or "").strip().rstrip("/")
    slug = str(kuma_slug or "default").strip() or "default"
    if url and not re.match(r"^https?://", url, re.I):
        raise ValueError("Uptime Kuma URL must start with http:// or https://")
    if not re.match(r"^[a-zA-Z0-9._-]+$", slug):
        raise ValueError("Invalid status page slug")
    existing = _get_kuma_config(include_secret=True)
    if kuma_api_key is None:
        api_key = existing["kumaApiKey"]
    else:
        api_key = str(kuma_api_key).strip()
    if not url:
        api_key = ""
    cfg = {"kumaUrl": url, "kumaSlug": slug, "kumaApiKey": api_key}
    with open(_KUMA_CONFIG_PATH, "w", encoding="utf-8") as f:
        json.dump(cfg, f, indent=2)
    return {"kumaUrl": url, "kumaSlug": slug, "hasApiKey": bool(api_key)}


def _parse_kuma_metrics_text(text):
    monitors = {}
    status_re = re.compile(r'^monitor_status\{([^}]+)\}\s+([0-9.]+)\s*$', re.M)
    ping_re = re.compile(r'^monitor_response_time\{([^}]+)\}\s+([0-9.]+)\s*$', re.M)
    label_re = re.compile(r'(\w+)="((?:[^"\\]|\\.)*)"')

    def _parse_labels(raw):
        return {k: v.replace('\\"', '"') for k, v in label_re.findall(raw)}

    for raw_lbl, val in status_re.findall(text or ""):
        lbl = _parse_labels(raw_lbl)
        name = lbl.get("monitor_name") or lbl.get("monitor_id") or "Monitor"
        mid = lbl.get("monitor_id") or name
        code = int(float(val))
        st = "up" if code == 1 else ("down" if code == 0 else "pending")
        monitors[mid] = {"id": mid, "name": name, "status": st, "pingMs": None, "uptime24h": None}
    for raw_lbl, val in ping_re.findall(text or ""):
        lbl = _parse_labels(raw_lbl)
        name = lbl.get("monitor_name") or lbl.get("monitor_id") or "Monitor"
        mid = lbl.get("monitor_id") or name
        if mid in monitors:
            p = float(val)
            if p >= 0:
                monitors[mid]["pingMs"] = int(round(p))
    return list(monitors.values())


def _fetch_kuma_status():
    cfg = _get_kuma_config(include_secret=True)
    url = cfg["kumaUrl"]
    slug = cfg["kumaSlug"]
    api_key = cfg["kumaApiKey"]
    if not url:
        return {"configured": False, "hasApiKey": False, "monitors": [], "error": ""}
    if api_key:
        try:
            auth = base64.b64encode(f":{api_key}".encode("utf-8")).decode("ascii")
            req = urllib.request.Request(f"{url}/metrics", headers={"Authorization": f"Basic {auth}"})
            ctx = ssl.create_default_context()
            ctx.check_hostname = False
            ctx.verify_mode = ssl.CERT_NONE
            with urllib.request.urlopen(req, timeout=6, context=ctx) as resp:
                txt = resp.read().decode("utf-8", errors="replace")
            mons = _parse_kuma_metrics_text(txt)
            return {"configured": True, "hasApiKey": True, "monitors": mons, "error": "", "kumaUrl": url, "kumaSlug": slug}
        except urllib.error.HTTPError as e:
            if e.code == 401:
                msg = "HTTP 401 — invalid Uptime Kuma API key"
            else:
                msg = f"HTTP {e.code} from {url}/metrics"
            return {"configured": True, "hasApiKey": True, "monitors": [], "error": msg, "kumaUrl": url, "kumaSlug": slug}
        except Exception as e:
            return {"configured": True, "hasApiKey": True, "monitors": [], "error": f"Metrics error: {str(e)[:120]}", "kumaUrl": url, "kumaSlug": slug}
    try:
        ctx = ssl.create_default_context()
        ctx.check_hostname = False
        ctx.verify_mode = ssl.CERT_NONE
        def _get_json(full_url):
            req = urllib.request.Request(full_url, headers={"User-Agent": f"NodeVigil/{AGENT_VERSION}"})
            with urllib.request.urlopen(req, timeout=5, context=ctx) as r:
                return json.loads(r.read().decode("utf-8", errors="replace"))
        meta = _get_json(f"{url}/api/status-page/{slug}")
        hb = _get_json(f"{url}/api/status-page/heartbeat/{slug}")
        hb_map = (hb or {}).get("heartbeatList") or {}
        up_map = (hb or {}).get("uptimeList") or {}
        monitors = []
        for grp in (meta or {}).get("publicGroupList") or []:
            for m in grp.get("monitorList") or []:
                mid = str(m.get("id"))
                beats = hb_map.get(mid) or []
                latest = beats[-1] if beats else {}
                st_code = latest.get("status")
                status = "up" if st_code == 1 else ("down" if st_code == 0 else "pending")
                ping = latest.get("ping")
                up24 = up_map.get(f"{mid}_24")
                monitors.append({
                    "id": mid,
                    "name": str(m.get("name") or f"Monitor {mid}"),
                    "status": status,
                    "pingMs": int(ping) if isinstance(ping, (int, float)) else None,
                    "uptime24h": round(float(up24) * 100.0, 1) if isinstance(up24, (int, float)) else None,
                })
        return {"configured": True, "hasApiKey": False, "monitors": monitors, "error": "", "kumaUrl": url, "kumaSlug": slug}
    except urllib.error.HTTPError as e:
        if e.code == 404:
            msg = f"HTTP 404 — status page slug '{slug}' not found (create one in Kuma or add an API Key)"
        else:
            msg = f"HTTP {e.code} from {url}/api/status-page/{slug}"
        return {"configured": True, "hasApiKey": False, "monitors": [], "error": msg, "kumaUrl": url, "kumaSlug": slug}
    except Exception as e:
        return {"configured": True, "hasApiKey": False, "monitors": [], "error": f"Unable to reach {url}: {str(e)[:100]}", "kumaUrl": url, "kumaSlug": slug}


def _get_diagnostic_logs():
    header = [
        f"NodeVigil Agent Diagnostics — v{AGENT_VERSION}",
        f"Generated: {time.strftime('%Y-%m-%d %H:%M:%S %Z')}",
        f"Host: {socket.gethostname()} | OS: {platform.system()} {platform.release()} | Python: {platform.python_version()}",
        f"Flags: READ_ONLY={READ_ONLY} ALLOW_EXEC={ALLOW_EXEC} ALLOW_STACK_DEPLOY={STACK_DEPLOY_ENABLED} ALLOW_POWER={POWER_ENABLED} TLS={bool(TLS_CERT and TLS_KEY)}",
        f"Webhook Configured: {bool(_get_webhook_config().get('webhookUrl') or WEBHOOK_URL)}",
        f"Uptime Kuma Configured: {bool(_get_kuma_config().get('kumaUrl'))}",
        "-" * 60,
    ]
    lines = header + [_redact_secrets(line) for line in list(_DIAG_LOG_RING)]
    return "\n".join(lines) + "\n"


def _get_bookmarks():
    with _BOOKMARKS_LOCK:
        if not os.path.isfile(_BOOKMARKS_PATH):
            return []
        try:
            with open(_BOOKMARKS_PATH, "r", encoding="utf-8") as f:
                data = json.load(f)
            if isinstance(data, list):
                return data
        except Exception:
            pass
    return []


def _save_bookmarks(items):
    cleaned = []
    for idx, item in enumerate((items or [])[:50]):
        if not isinstance(item, dict):
            continue
        title = str(item.get("title") or "").strip()[:60]
        url = str(item.get("url") or "").strip()[:512]
        if not title or not re.match(r"^https?://", url, re.I):
            raise ValueError("Each bookmark requires a title and http(s):// URL")
        bid = str(item.get("id") or f"bm_{idx}_{int(time.time())}").strip()[:64]
        tag = str(item.get("tag") or "").strip()[:24]
        cleaned.append({"id": bid, "title": title, "url": url, "tag": tag})
    with _BOOKMARKS_LOCK:
        with open(_BOOKMARKS_PATH, "w", encoding="utf-8") as f:
            json.dump(cleaned, f, indent=2)
    return cleaned


_PROBE_LOCK = threading.Lock()
_PROBE_FAIL_COUNTS = {}
_PROBE_DOWN_ALERTED = set()
_PROBE_LAST_RESULTS = {}


def _probe_http_target(url, timeout=5):
    t0 = time.monotonic()
    ctx = ssl.create_default_context()
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    req = urllib.request.Request(url, method="GET", headers={"User-Agent": f"NodeVigil-Probe/{AGENT_VERSION}"})
    try:
        with urllib.request.urlopen(req, timeout=timeout, context=ctx) as resp:
            code = int(getattr(resp, "status", resp.getcode()) or 200)
            ms = int((time.monotonic() - t0) * 1000)
            ok = 200 <= code < 400 or code in (401, 403)
            return ok, ms, code, ""
    except urllib.error.HTTPError as e:
        ms = int((time.monotonic() - t0) * 1000)
        code = int(e.code or 0)
        ok = code in (401, 403)
        return ok, ms, code, ("" if ok else f"HTTP {code}")
    except Exception as e:
        ms = int((time.monotonic() - t0) * 1000)
        return False, ms, 0, str(e)[:120]


def _record_probe_result(bookmark_id, ok, latency_ms, status_code, ts_ms=None):
    now_ms = int(time.time() * 1000) if ts_ms is None else int(ts_ms)
    cutoff_ms = now_ms - (7 * 24 * 3600 * 1000)
    try:
        with sqlite3.connect(_HISTORY_DB_PATH) as conn:
            conn.execute(
                "INSERT INTO probe_history (bookmark_id, ts_ms, ok, latency_ms, status_code) VALUES (?, ?, ?, ?, ?)",
                (str(bookmark_id), now_ms, 1 if ok else 0, max(0, int(latency_ms)), int(status_code)),
            )
            conn.execute("DELETE FROM probe_history WHERE ts_ms < ?", (cutoff_ms,))
            conn.commit()
    except Exception as e:
        logger.debug("probe_history write failed: %s", e)


def _get_probes_summary():
    bookmarks = _get_bookmarks()
    since_24h = int(time.time() * 1000) - (24 * 3600 * 1000)
    stats = {}
    try:
        with sqlite3.connect(_HISTORY_DB_PATH) as conn:
            rows = conn.execute(
                "SELECT bookmark_id, COUNT(*), SUM(ok) FROM probe_history WHERE ts_ms >= ? GROUP BY bookmark_id",
                (since_24h,),
            ).fetchall()
            for bm_id, total, ok_sum in rows:
                if total and total > 0:
                    stats[bm_id] = round((float(ok_sum or 0) / float(total)) * 100.0, 1)
    except Exception:
        pass
    out = []
    with _PROBE_LOCK:
        for bm in bookmarks:
            bid = str(bm.get("id") or "")
            last = _PROBE_LAST_RESULTS.get(bid, {})
            out.append({
                "id": bid,
                "title": bm.get("title", ""),
                "url": bm.get("url", ""),
                "ok": bool(last.get("ok")) if last else None,
                "latencyMs": int(last.get("latencyMs", 0)) if last else 0,
                "statusCode": int(last.get("statusCode", 0)) if last else 0,
                "lastCheckMs": int(last.get("lastCheckMs", 0)) if last else 0,
                "error": str(last.get("error", "")) if last else "",
                "uptime24h": stats.get(bid),
            })
    return {"probes": out}


def _run_bookmark_probes_once():
    bookmarks = _get_bookmarks()
    if not bookmarks:
        return
    for bm in bookmarks:
        bid = str(bm.get("id") or "")
        url = str(bm.get("url") or "").strip()
        title = str(bm.get("title") or url)
        if not bid or not url:
            continue
        ok, ms, code, err = _probe_http_target(url, timeout=5)
        now_ms = int(time.time() * 1000)
        _record_probe_result(bid, ok, ms, code, ts_ms=now_ms)
        notify = None
        with _PROBE_LOCK:
            _PROBE_LAST_RESULTS[bid] = {
                "ok": ok,
                "latencyMs": ms,
                "statusCode": code,
                "lastCheckMs": now_ms,
                "error": err,
            }
            if ok:
                _PROBE_FAIL_COUNTS[bid] = 0
                if bid in _PROBE_DOWN_ALERTED:
                    _PROBE_DOWN_ALERTED.discard(bid)
                    notify = (f"NodeVigil: {title} Recovered", f"{url} is back UP ({ms}ms)")
            else:
                fails = _PROBE_FAIL_COUNTS.get(bid, 0) + 1
                _PROBE_FAIL_COUNTS[bid] = fails
                if fails >= 2 and bid not in _PROBE_DOWN_ALERTED:
                    _PROBE_DOWN_ALERTED.add(bid)
                    reason = err or (f"HTTP {code}" if code else "Unreachable")
                    notify = (f"NodeVigil: {title} Down", f"{url} failed {fails} checks ({reason})")
        if notify:
            try:
                send_push_webhook(notify[0], notify[1])
            except Exception:
                pass


def _background_probe_loop():
    time.sleep(8)
    while True:
        try:
            _run_bookmark_probes_once()
        except Exception as e:
            logger.debug("bookmark probe loop error: %s", e)
        time.sleep(60)


_WEB_ICON_SVG = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 192 192">
  <rect width="192" height="192" rx="44" fill="#07090F"/>
  <circle cx="96" cy="96" r="66" fill="none" stroke="#1E293B" stroke-width="12"/>
  <circle cx="96" cy="96" r="66" fill="none" stroke="#38BDF8" stroke-width="12" stroke-dasharray="310 110" stroke-linecap="round" transform="rotate(-90 96 96)"/>
  <polyline points="48,100 72,100 84,68 100,124 116,84 128,100 144,100" fill="none" stroke="#10B981" stroke-width="10" stroke-linecap="round" stroke-linejoin="round"/>
</svg>
"""

_WEB_MANIFEST_JSON = {
    "name": "NodeVigil — Homelab Cockpit",
    "short_name": "NodeVigil",
    "start_url": "/",
    "display": "standalone",
    "background_color": "#07090F",
    "theme_color": "#07090F",
    "icons": [
        {"src": "/icon.svg", "sizes": "any", "type": "image/svg+xml", "purpose": "any maskable"}
    ],
}

_WEB_DASHBOARD_HTML = r"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<meta name="theme-color" content="#07090F" />
<link rel="manifest" href="/manifest.json" />
<link rel="icon" type="image/svg+xml" href="/icon.svg" />
<title>NodeVigil — Obsidian Command Deck</title>
<style>
  :root {
    --bg:#06080E; --sidebar:#090D16; --card:rgba(15,21,34,.82); --card-solid:#0D1320;
    --subcard:rgba(9,13,22,.78); --hover:rgba(56,189,248,.08);
    --border:rgba(148,163,184,.12); --border-hi:rgba(56,189,248,.34);
    --text:#F8FAFC; --muted:#94A3B8; --dim:#64748B;
    --cyan:#38BDF8; --indigo:#818CF8; --green:#10B981; --amber:#F59E0B; --red:#EF4444;
  }
  * { box-sizing:border-box; margin:0; padding:0; }
  html, body { height:100%; }
  body {
    background:
      radial-gradient(ellipse 60% 45% at 15% 0%, rgba(56,189,248,.11), transparent 60%),
      radial-gradient(ellipse 50% 40% at 92% 100%, rgba(16,185,129,.09), transparent 60%),
      var(--bg);
    background-attachment:fixed;
    color:var(--text);
    font-family:Inter,system-ui,-apple-system,Segoe UI,Roboto,sans-serif;
    font-size:13.5px; line-height:1.45;
  }
  .hidden { display:none !important; }
  .shell { display:grid; grid-template-columns:236px minmax(0,1fr); min-height:100vh; }
  .sidebar {
    background:rgba(9,13,22,.92); backdrop-filter:blur(18px);
    border-right:1px solid var(--border); padding:18px 14px;
    display:flex; flex-direction:column; gap:6px; position:sticky; top:0; height:100vh;
  }
  .brand { display:flex; align-items:center; gap:10px; padding:4px 8px 16px; border-bottom:1px solid var(--border); margin-bottom:10px; }
  .brand-title { font-weight:700; font-size:16px; letter-spacing:-.01em; }
  .brand-sub { color:var(--muted); font-size:11px; white-space:nowrap; overflow:hidden; text-overflow:ellipsis; max-width:155px; }
  .nav-lbl { font-size:10px; font-weight:700; letter-spacing:.09em; color:var(--dim); text-transform:uppercase; padding:10px 10px 4px; }
  .nav-btn {
    display:flex; align-items:center; gap:10px; width:100%; text-align:left;
    background:transparent; border:1px solid transparent; color:var(--muted);
    padding:9px 11px; border-radius:11px; cursor:pointer; font-weight:600; font-size:13px; transition:.15s;
  }
  .nav-btn svg { width:16px; height:16px; flex-shrink:0; opacity:.85; }
  .nav-btn:hover { background:rgba(148,163,184,.07); color:var(--text); }
  .nav-btn.active { background:rgba(56,189,248,.13); border-color:rgba(56,189,248,.28); color:var(--cyan); }
  .nav-btn .badge { margin-left:auto; font-size:11px; padding:1px 7px; border-radius:999px; background:rgba(148,163,184,.12); color:var(--text); }
  .nav-foot { margin-top:auto; padding-top:12px; border-top:1px solid var(--border); display:flex; flex-direction:column; gap:6px; }
  .main { padding:20px 24px 44px; max-width:1280px; width:100%; margin:0 auto; }
  .topbar { display:flex; align-items:center; justify-content:space-between; gap:12px; margin-bottom:18px; flex-wrap:wrap; }
  .page-title { font-size:21px; font-weight:700; letter-spacing:-.02em; }
  .page-sub { color:var(--muted); font-size:12px; margin-top:2px; }
  .glass { background:var(--card); backdrop-filter:blur(16px); border:1px solid var(--border); border-radius:16px; }
  .card { padding:16px; }
  .subcard { background:var(--subcard); border:1px solid rgba(148,163,184,.09); border-radius:12px; padding:12px; }
  .bento-2 { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:12px; margin-bottom:12px; }
  .bento-4 { display:grid; grid-template-columns:repeat(4,minmax(0,1fr)); gap:12px; margin-bottom:12px; }
  .bento-auto { display:grid; grid-template-columns:repeat(auto-fit,minmax(250px,1fr)); gap:10px; }
  .row { display:flex; align-items:center; justify-content:space-between; gap:8px; }
  .row-l { display:flex; align-items:center; gap:8px; flex-wrap:wrap; }
  .label { color:var(--muted); font-size:11.5px; font-weight:600; letter-spacing:.03em; text-transform:uppercase; }
  .val { font-size:22px; font-weight:700; font-variant-numeric:tabular-nums; letter-spacing:-.02em; }
  .sub { color:var(--muted); font-size:12px; margin-top:2px; }
  .btn {
    background:rgba(56,189,248,.12); color:var(--cyan); border:1px solid rgba(56,189,248,.28);
    padding:7px 12px; border-radius:10px; cursor:pointer; font-weight:600; font-size:12px;
    text-decoration:none; display:inline-flex; align-items:center; gap:6px; transition:.15s;
  }
  .btn:hover { background:rgba(56,189,248,.22); }
  .btn.green { background:rgba(16,185,129,.12); color:var(--green); border-color:rgba(16,185,129,.30); }
  .btn.green:hover { background:rgba(16,185,129,.22); }
  .btn.red { background:rgba(239,68,68,.12); color:var(--red); border-color:rgba(239,68,68,.30); }
  .btn.red:hover { background:rgba(239,68,68,.22); }
  .btn.ghost { background:rgba(148,163,184,.07); color:var(--text); border-color:var(--border); }
  .btn.ghost:hover { background:rgba(148,163,184,.14); }
  input, select, textarea {
    background:#070B13; color:var(--text); border:1px solid var(--border);
    border-radius:10px; padding:8px 11px; font-size:12.5px; outline:none;
  }
  input:focus, select:focus, textarea:focus { border-color:var(--cyan); }
  .pill { font-size:11px; padding:2px 9px; border-radius:999px; font-weight:600; display:inline-flex; align-items:center; gap:4px; }
  .pill.run { background:rgba(16,185,129,.15); color:var(--green); }
  .pill.stop { background:rgba(239,68,68,.15); color:var(--red); }
  .pill.upd { background:rgba(56,189,248,.15); color:var(--cyan); cursor:pointer; }
  .pill.warn { background:rgba(245,158,11,.15); color:var(--amber); }
  .chip {
    background:var(--card); color:var(--muted); border:1px solid var(--border);
    padding:6px 12px; border-radius:999px; cursor:pointer; font-weight:600; font-size:12px;
  }
  .chip.active { background:rgba(56,189,248,.14); color:var(--cyan); border-color:var(--cyan); }
  .gauge-wrap { display:flex; align-items:center; gap:14px; margin-top:8px; }
  .gauge-ring { position:relative; width:82px; height:82px; flex-shrink:0; display:flex; align-items:center; justify-content:center; }
  .gauge-ring svg { position:absolute; inset:0; transform:rotate(-90deg); }
  .gauge-pct { font-size:19px; font-weight:700; font-variant-numeric:tabular-nums; }
  .spark { width:100%; height:40px; display:block; margin-top:8px; }
  .bar-track { width:100%; height:7px; background:rgba(148,163,184,.12); border-radius:999px; overflow:hidden; margin-top:6px; }
  .bar-fill { height:100%; border-radius:999px; transition:width .3s ease; }
  .stack-group { margin-bottom:14px; }
  .stack-hdr {
    display:flex; align-items:center; justify-content:space-between; gap:10px;
    padding:10px 14px; border-radius:12px; background:rgba(15,21,34,.92); border:1px solid var(--border);
    cursor:pointer; margin-bottom:8px; flex-wrap:wrap;
  }
  .stack-hdr:hover { border-color:var(--border-hi); }
  .svc-grid { display:grid; grid-template-columns:repeat(auto-fill,minmax(310px,1fr)); gap:10px; }
  .svc { padding:14px; display:flex; flex-direction:column; gap:10px; }
  .app-badge {
    width:38px; height:38px; border-radius:11px; display:flex; align-items:center; justify-content:center;
    font-weight:700; font-size:12.5px; flex-shrink:0; border:1px solid rgba(148,163,184,.18); background:rgba(15,23,42,.85);
    overflow:hidden; position:relative;
  }
  .app-badge img { width:26px; height:26px; object-fit:contain; display:block; }
  .app-badge.off { border-color:rgba(239,68,68,.4); background:rgba(239,68,68,.12); }
  .logs-box {
    background:#04060B; border:1px solid var(--border); border-radius:12px; padding:14px;
    font-family:ui-monospace,SFMono-Regular,Consolas,monospace; font-size:12px; line-height:1.55;
    max-height:560px; overflow:auto; white-space:pre-wrap;
  }
  .logs-box.nowrap { white-space:pre; }
  .err { color:#F87171; } .warn { color:#FBBF24; }
  .job-banner { padding:12px 16px; margin-bottom:14px; border-color:var(--border-hi); }
  .modal-backdrop {
    position:fixed; inset:0; z-index:45;
    background:rgba(4,6,11,.72); backdrop-filter:blur(6px);
  }
  .modal-card {
    position:fixed; left:50%; top:50%; transform:translate(-50%,-50%);
    width:min(94vw, 680px); max-width:94vw; max-height:88vh; height:auto;
    z-index:50; overflow:auto; box-shadow:0 28px 80px rgba(0,0,0,.88);
    display:flex; flex-direction:column; gap:14px; background:#0D1320;
    border:1px solid rgba(148,163,184,.16); border-radius:18px;
  }
  .modal-x {
    width:30px; height:30px; border-radius:50%; border:1px solid var(--border);
    background:rgba(148,163,184,.08); color:var(--muted); cursor:pointer;
    display:inline-flex; align-items:center; justify-content:center;
    font-size:16px; line-height:1; padding:0; transition:.15s;
  }
  .modal-x:hover { background:rgba(148,163,184,.18); color:var(--text); }
  .seg-bar {
    display:flex; gap:3px; padding:3px; border-radius:999px;
    background:#070B13; border:1px solid var(--border); width:100%;
  }
  .seg-btn {
    flex:1; border:none; background:transparent; color:var(--muted);
    padding:7px 12px; border-radius:999px; cursor:pointer;
    font-size:12px; font-weight:600; transition:.15s;
    display:inline-flex; align-items:center; justify-content:center; gap:6px;
  }
  .seg-btn.active { background:rgba(56,189,248,.18); color:var(--cyan); }
  .kpi-strip { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:8px; }
  .kpi-tile {
    background:#080C15; border:1px solid var(--border); border-radius:12px;
    padding:10px 12px; display:flex; flex-direction:column; gap:2px;
  }
  .kpi-lbl { font-size:10px; font-weight:700; letter-spacing:.07em; color:var(--dim); text-transform:uppercase; }
  .kpi-val { font-size:17px; font-weight:700; font-variant-numeric:tabular-nums; }
  .hair-list { background:#080C15; border:1px solid var(--border); border-radius:14px; overflow:hidden; }
  .hair-row { padding:10px 13px; border-bottom:1px solid rgba(148,163,184,.08); }
  .hair-row:last-child { border-bottom:none; }
  .svc-actions { display:flex; align-items:center; gap:5px; flex-wrap:wrap; }
  .svc-actions .btn { padding:4px 8px; font-size:11px; border-radius:8px; }
  .proc-row { display:grid; grid-template-columns:minmax(0,1.2fr) minmax(0,1fr); gap:10px; align-items:center; padding:8px 0; border-bottom:1px solid rgba(148,163,184,.08); }
  .proc-row:last-child { border-bottom:none; }
  .proc-bars { display:grid; grid-template-columns:1fr 1fr; gap:8px; }
  .dot { width:8px; height:8px; border-radius:50%; display:inline-block; flex-shrink:0; }
  .edit-mode .ov-tile { outline:1px dashed var(--cyan); cursor:grab; }
  .edit-mode .ov-tile:active { cursor:grabbing; opacity:.82; }
  .drv-card { background:var(--subcard); border:1px solid rgba(148,163,184,.10); border-radius:12px; padding:10px 12px; margin-top:8px; }
  .fs-pill { font-size:10px; padding:1px 7px; border-radius:6px; background:rgba(148,163,184,.14); color:var(--muted); text-transform:uppercase; font-weight:600; }
  .bar-chart { display:flex; align-items:flex-end; justify-content:space-between; gap:6px; height:52px; margin-top:8px; padding:4px 0 0; background-image:linear-gradient(to bottom,rgba(148,163,184,.08) 1px,transparent 1px); background-size:100% 33.3%; }
  .bar-col { flex:1; max-width:26px; display:flex; flex-direction:column; justify-content:flex-end; align-items:center; gap:2px; height:100%; min-width:4px; }
  .bar-rx { width:100%; max-width:18px; background:linear-gradient(180deg,#38BDF8,rgba(56,189,248,.48)); border-radius:4px 4px 2px 2px; min-height:2px; }
  .bar-tx { width:100%; max-width:18px; background:linear-gradient(180deg,#818CF8,rgba(129,140,248,.45)); border-radius:2px 2px 4px 4px; min-height:2px; }
  .bar-empty { width:100%; max-width:14px; height:2px; border-radius:2px; background:rgba(148,163,184,.18); }
  .gpu-svc-chip { display:inline-flex; align-items:center; gap:5px; font-size:11px; padding:3px 9px; border-radius:999px; background:rgba(56,189,248,.10); border:1px solid rgba(56,189,248,.22); color:var(--text); }
  .gpu-svc-chip.pass { background:rgba(148,163,184,.10); border-color:rgba(148,163,184,.22); color:var(--muted); }
  @media (max-width:980px) { .bento-4 { grid-template-columns:repeat(2,minmax(0,1fr)); } }
  @media (max-width:820px) {
    .shell { grid-template-columns:1fr; }
    .sidebar { position:relative; height:auto; border-right:none; border-bottom:1px solid var(--border); flex-direction:row; flex-wrap:wrap; align-items:center; padding:10px 12px; }
    .brand { border-bottom:none; margin-bottom:0; padding:0 8px 0 0; }
    .nav-lbl, .nav-foot { display:none; }
    .nav-btn { width:auto; padding:7px 10px; }
    .bento-2, .bento-4, .kpi-strip { grid-template-columns:1fr; }
    .main { padding:14px; }
    .modal-card { width:95vw; max-height:90vh; }
    .proc-row { grid-template-columns:1fr; }
  }
</style>
</head>
<body>
<div id="authCard" class="glass card" style="max-width:420px;margin:90px auto;text-align:center;">
  <svg width="48" height="48" viewBox="0 0 48 48" style="margin-bottom:10px;">
    <circle cx="24" cy="24" r="20" fill="none" stroke="#1E293B" stroke-width="3.5"/>
    <circle cx="24" cy="24" r="20" fill="none" stroke="#38BDF8" stroke-width="3.5" stroke-dasharray="95 35" stroke-linecap="round"/>
    <polyline points="12,25 18,25 21,17 25,31 29,21 32,25 36,25" fill="none" stroke="#10B981" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>
  </svg>
  <h2 style="margin-bottom:6px;letter-spacing:-.02em;">NodeVigil</h2>
  <p class="sub" style="margin-bottom:16px;">Obsidian Command Deck — enter your Bearer API Token.</p>
  <input id="tokIn" type="password" placeholder="Bearer API Token" style="width:100%;margin-bottom:10px;" onkeydown="if(event.key==='Enter')login()" />
  <button class="btn" style="width:100%;justify-content:center;padding:10px;" onclick="login()">Connect</button>
  <p id="authErr" class="sub" style="color:var(--red);margin-top:10px;"></p>
</div>

<div id="app" class="shell hidden">
  <aside class="sidebar">
    <div class="brand">
      <svg width="28" height="28" viewBox="0 0 48 48">
        <circle cx="24" cy="24" r="20" fill="none" stroke="#1E293B" stroke-width="4"/>
        <circle cx="24" cy="24" r="20" fill="none" stroke="#38BDF8" stroke-width="4" stroke-dasharray="95 35" stroke-linecap="round"/>
        <polyline points="12,25 18,25 21,17 25,31 29,21 32,25 36,25" fill="none" stroke="#10B981" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>
      </svg>
      <div style="min-width:0;">
        <div class="brand-title">NodeVigil</div>
        <div class="brand-sub" id="sideHost">Connecting...</div>
      </div>
    </div>

    <div class="nav-lbl">Monitor</div>
    <button class="nav-btn active" data-tab="overview" onclick="showTab('overview',this)">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/></svg>
      Overview
    </button>
    <button class="nav-btn" data-tab="services" onclick="showTab('services',this)">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="4" width="18" height="6" rx="1.5"/><rect x="3" y="14" width="18" height="6" rx="1.5"/><circle cx="7" cy="7" r="1"/><circle cx="7" cy="17" r="1"/></svg>
      Services <span class="badge" id="svcCount">0</span>
    </button>
    <button class="nav-btn" data-tab="logs" onclick="showTab('logs',this)">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="4 17 10 11 4 5"/><line x1="12" y1="19" x2="20" y2="19"/></svg>
      Multi-Logs
    </button>
    <button class="nav-btn" data-tab="host" onclick="showTab('host',this)">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="2" y="3" width="20" height="14" rx="2"/><line x1="8" y1="21" x2="16" y2="21"/><line x1="12" y1="17" x2="12" y2="21"/></svg>
      Host &amp; SMART
    </button>

    <div class="nav-lbl">Tools</div>
    <button class="nav-btn" onclick="openBackupsModal()">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>
      Backups
    </button>
    <button class="nav-btn" onclick="openWebhookModal()">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9"/><path d="M13.73 21a2 2 0 0 1-3.46 0"/></svg>
      Webhooks
    </button>
    <button class="nav-btn" onclick="openKumaModal()">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12"/></svg>
      Uptime Kuma
    </button>
    <button class="nav-btn" onclick="openNtopngModal()">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3a15 15 0 0 1 0 18M12 3a15 15 0 0 0 0 18"/></svg>
      LAN Devices
    </button>
    <button class="nav-btn" onclick="downloadDiagLogs()">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/></svg>
      Diagnostics .log
    </button>

    <div class="nav-foot">
      <div class="sub" id="sideMeta" style="padding:0 6px;">Agent —</div>
      <button class="nav-btn" style="color:var(--red);" onclick="logout()">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/></svg>
        Sign Out
      </button>
    </div>
  </aside>

  <main class="main">
    <div class="topbar">
      <div>
        <div class="page-title" id="pageTitle">Command Deck</div>
        <div class="page-sub" id="hostMeta">Connecting...</div>
      </div>
      <div class="row-l">
        <span class="pill run" id="healthPill">Online</span>
        <button class="btn ghost" id="editLayoutBtn" onclick="toggleEditLayout()">Edit Layout</button>
        <button class="btn ghost hidden" id="resetLayoutBtn" onclick="resetOverviewLayout()">Reset</button>
        <select id="pollSelect" onchange="setPollInterval(this.value)" title="Auto-refresh interval">
          <option value="2000">2s</option>
          <option value="5000" selected>5s</option>
          <option value="10000">10s</option>
          <option value="30000">30s</option>
          <option value="0">Off</option>
        </select>
        <button class="btn ghost" onclick="refreshAll()" title="Refresh (r)">Refresh</button>
      </div>
    </div>

    <div id="jobBanner" class="glass job-banner hidden">
      <div class="row">
        <div><strong id="jobTitle">Working...</strong><div id="jobDetail" class="sub">—</div></div>
        <div class="row-l">
          <span id="jobBadge" class="pill upd">Running</span>
          <button class="btn ghost" style="padding:3px 8px;" onclick="document.getElementById('jobBanner').classList.add('hidden')">✕</button>
        </div>
      </div>
      <div class="bar-track" style="height:5px;margin-top:8px;"><div id="jobBar" class="bar-fill" style="width:20%;background:var(--cyan);"></div></div>
    </div>

    <!-- OVERVIEW -->
    <section id="tab-overview">
      <div id="ovGrid" style="display:flex;flex-direction:column;gap:12px;">
      <div class="ov-tile" data-tile="metrics">
      <div class="bento-4" style="margin-bottom:0;">
        <div class="glass card">
          <div class="row"><span class="label">CPU</span><span class="sub" id="cpuTemp">—</span></div>
          <div class="gauge-wrap">
            <div class="gauge-ring">
              <svg width="82" height="82" viewBox="0 0 100 100">
                <circle cx="50" cy="50" r="42" fill="none" stroke="rgba(148,163,184,.14)" stroke-width="9"/>
                <circle id="cpuRing" cx="50" cy="50" r="42" fill="none" stroke="#38BDF8" stroke-width="9" stroke-linecap="round" stroke-dasharray="264" stroke-dashoffset="264"/>
              </svg>
              <span class="gauge-pct" id="cpuVal">—</span>
            </div>
            <div><div class="sub" id="cpuSub" style="color:var(--text);font-weight:600;">—</div><div class="sub" id="cpuModel">—</div></div>
          </div>
          <svg id="cpuSpark" class="spark" viewBox="0 0 240 40" preserveAspectRatio="none"></svg>
        </div>

        <div class="glass card">
          <div class="row"><span class="label">Memory</span><span class="sub" id="memSub">—</span></div>
          <div class="gauge-wrap">
            <div class="gauge-ring">
              <svg width="82" height="82" viewBox="0 0 100 100">
                <circle cx="50" cy="50" r="42" fill="none" stroke="rgba(148,163,184,.14)" stroke-width="9"/>
                <circle id="memRing" cx="50" cy="50" r="42" fill="none" stroke="#818CF8" stroke-width="9" stroke-linecap="round" stroke-dasharray="264" stroke-dashoffset="264"/>
              </svg>
              <span class="gauge-pct" id="memVal">—</span>
            </div>
            <div><div class="sub" id="memFoot" style="color:var(--text);font-weight:600;">—</div><div class="sub" id="osUpdBadge"></div></div>
          </div>
          <svg id="memSpark" class="spark" viewBox="0 0 240 40" preserveAspectRatio="none"></svg>
        </div>

        <div class="glass card">
          <div class="row"><span class="label">Containers</span><span class="sub" id="crashLoopStat"></span></div>
          <div class="val" id="cntSummary" style="margin-top:8px;">—</div>
          <div id="cntUpdates" style="margin-top:8px;"></div>
          <div class="sub" id="topMeta" style="margin-top:10px;">Top: —</div>
        </div>

        <div class="glass card" style="cursor:pointer;" onclick="openUsageModal()">
          <div class="row"><span class="label">Data Usage</span><button class="btn ghost" style="padding:2px 8px;font-size:11px;" onclick="event.stopPropagation();openCapModal()">Cap</button></div>
          <div class="val" id="usageMonth" style="margin-top:6px;">0.0 GB</div>
          <div class="sub" id="usageSub">↓ 0.0 • ↑ 0.0 GB this month</div>
          <div id="usageMiniBars" class="bar-chart" style="height:34px;"></div>
          <div class="bar-track" style="height:5px;margin-top:6px;"><div id="usageBar" class="bar-fill" style="width:0%;background:var(--cyan);"></div></div>
          <div class="sub" id="usageCapLbl" style="margin-top:4px;">Tap for daily &amp; per-service breakdown</div>
        </div>
      </div>
      </div>

      <div id="gpuCard" class="glass card ov-tile hidden" data-tile="gpu">
        <div class="row">
          <div><span class="label">GPU</span><div class="sub" id="gpuName">—</div></div>
          <div class="row-l"><span class="pill upd" id="gpuVendor">—</span><strong id="gpuUtil" style="font-size:20px;color:var(--cyan);">—</strong></div>
        </div>
        <div class="bar-track"><div id="gpuBar" class="bar-fill" style="width:0%;background:var(--cyan);"></div></div>
        <div class="sub" id="gpuMeta" style="margin-top:6px;"></div>
        <div id="gpuServices" class="row-l" style="margin-top:8px;flex-wrap:wrap;gap:6px;"></div>
      </div>

      <div class="glass card ov-tile" data-tile="network">
        <div class="row" style="margin-bottom:10px;flex-wrap:wrap;gap:8px;">
          <div class="row-l"><span class="label">Network Telemetry</span><span class="sub" id="netRangeLabel">Live</span></div>
          <div class="row-l">
            <span id="netSrcToggle" class="row-l hidden" style="margin-right:6px;">
              <button class="chip active" id="srcServerBtn" onclick="setNetSrc('server')">Server</button>
              <button class="chip" id="srcLanBtn" onclick="setNetSrc('lan')">LAN</button>
            </span>
            <button class="chip active" onclick="setRange('live',this)">Live</button>
            <button class="chip" onclick="setRange('1h',this)">1h</button>
            <button class="chip" onclick="setRange('24h',this)">24h</button>
            <button class="chip" onclick="setRange('7d',this)">7d</button>
          </div>
        </div>
        <div class="bento-2" style="margin-bottom:0;">
          <div class="subcard">
            <div style="font-weight:700;color:var(--cyan);" id="rxVal">RX 0.0 Mbps</div>
            <svg id="rxSpark" class="spark" viewBox="0 0 240 40" preserveAspectRatio="none"></svg>
            <div class="sub" id="rxFoot">Download • Peak 0.0</div>
          </div>
          <div class="subcard">
            <div style="font-weight:700;color:#818CF8;" id="txVal">TX 0.0 Mbps</div>
            <svg id="txSpark" class="spark" viewBox="0 0 240 40" preserveAspectRatio="none"></svg>
            <div class="sub" id="txFoot">Upload • Peak 0.0</div>
          </div>
        </div>
        <div id="lanTopLive" class="row-l hidden" style="margin-top:8px;flex-wrap:wrap;gap:6px;"></div>
      </div>

      <div class="glass card ov-tile" data-tile="storage">
        <div class="row"><span class="label" id="storageTitle">Storage</span><span class="sub" id="diskPctLabel" style="color:var(--cyan);font-weight:700;">—</span></div>
        <div id="storageBars" class="bento-auto" style="margin-top:4px;"></div>
      </div>

      <div class="glass card ov-tile" data-tile="kuma" id="kumaCard">
        <div class="row" style="margin-bottom:8px;">
          <span class="label">Uptime Kuma</span>
          <button class="btn ghost" style="padding:3px 9px;font-size:11px;" onclick="openKumaModal()">Configure</button>
        </div>
        <div id="kumaList" class="sub">Optional: connect your Uptime Kuma status page or API key.</div>
      </div>

      <div class="glass card ov-tile" data-tile="lan_devices" id="lanDevicesCard">
        <div class="row" style="margin-bottom:8px;">
          <div class="row-l" style="gap:8px;">
            <span class="label">Devices</span>
            <span id="lanLivePill" class="pill run hidden" style="font-size:10.5px;"></span>
          </div>
          <button class="btn ghost" style="padding:3px 10px;font-size:11px;" onclick="openNtopngModal()">Manage</button>
        </div>
        <div id="lanDevicesList" class="hair-list sub">Optional: enable Kernel Counters or ntopng in Manage for per-device LAN usage.</div>
      </div>

      <div class="glass card ov-tile" data-tile="bookmarks">
        <div class="row" style="margin-bottom:10px;">
          <div class="row-l" style="gap:8px;"><span class="label">Bookmarks</span><span class="sub" style="margin:0;font-size:11px;">Probed every 60s</span></div>
          <div class="row-l" style="gap:6px;">
            <button id="bmEditBtn" class="btn ghost" style="padding:4px 10px;font-size:11px;" onclick="toggleBmEdit()">Edit</button>
            <button class="btn" style="padding:4px 10px;font-size:11px;" onclick="toggleBmForm()">+ Add</button>
          </div>
        </div>
        <div id="bmForm" class="row-l hidden" style="margin-bottom:12px;">
          <input id="bmTitle" placeholder="Title (e.g. Proxmox)" style="flex:1;min-width:150px;" />
          <input id="bmUrl" placeholder="https://192.168.1.2:8006" style="flex:2;min-width:210px;" />
          <input id="bmTag" placeholder="Tag" style="width:100px;" />
          <button class="btn green" onclick="addBookmark()">Save</button>
        </div>
        <div id="bmList" class="bento-auto"></div>
      </div>
      </div>
    </section>

    <!-- SERVICES -->
    <section id="tab-services" class="hidden">
      <div class="row" style="margin-bottom:12px;flex-wrap:wrap;">
        <div class="row-l" style="flex:1;">
          <input id="svcSearch" placeholder="Search containers... (/)" oninput="renderServices()" style="flex:1;min-width:210px;max-width:340px;" />
          <button class="chip active" onclick="setSvcFilter('all',this)">All</button>
          <button class="chip" onclick="setSvcFilter('running',this)">Running</button>
          <button class="chip" onclick="setSvcFilter('stopped',this)">Stopped</button>
          <button class="chip" onclick="setSvcFilter('updates',this)">Updates</button>
        </div>
        <div class="row-l">
          <button class="btn green" onclick="openDeployModal()">+ Deploy Stack</button>
          <button class="btn" onclick="checkUpdates()">Check Updates</button>
        </div>
      </div>
      <div id="svcList"></div>
    </section>

    <!-- MULTI-LOGS -->
    <section id="tab-logs" class="hidden">
      <div class="glass card" style="margin-bottom:12px;">
        <div class="row-l" style="margin-bottom:10px;">
          <input id="logSearch" placeholder="Filter logs..." oninput="renderMultiLogs()" style="flex:1;min-width:200px;" />
          <select id="logLevel" onchange="renderMultiLogs()">
            <option value="all">All Levels</option>
            <option value="warn">WARN &amp; ERROR</option>
            <option value="err">ERROR Only</option>
          </select>
          <button class="btn green" id="logTailBtn" onclick="toggleLogTail()">Live</button>
          <button class="btn ghost" id="logWrapBtn" onclick="toggleLogWrap()">Wrap: On</button>
          <button class="btn ghost" onclick="downloadMultiLogs()">Download .txt</button>
          <button class="btn" onclick="fetchMultiLogs()">Refresh</button>
        </div>
        <div id="logChips" class="row-l"></div>
      </div>
      <div id="multiLogsBox" class="logs-box">Select one or more containers above to tail combined logs...</div>
    </section>

    <!-- HOST -->
    <section id="tab-host" class="hidden">
      <div class="bento-2">
        <div class="glass card"><div class="label" style="margin-bottom:8px;">S.M.A.R.T. Drive Health</div><div id="smartList" class="sub">Loading...</div></div>
        <div class="glass card"><div class="label" style="margin-bottom:8px;">Top Host Processes</div><div id="procList" class="sub">Loading...</div></div>
      </div>
      <div class="bento-2">
        <div class="glass card"><div class="label" style="margin-bottom:8px;">systemd Units</div><div id="systemdList" class="sub">Loading...</div></div>
        <div class="glass card"><div class="label" style="margin-bottom:8px;">Tailscale Mesh</div><div id="tsList" class="sub">Loading...</div></div>
      </div>
      <div class="glass card" style="margin-bottom:12px;">
        <div class="row" style="margin-bottom:8px;">
          <div class="label">Top Disk Consumers</div>
          <button class="btn" onclick="scanTopDisk()" id="diskScanBtn">Scan Folders</button>
        </div>
        <div id="diskUsageList" class="sub">Click "Scan Folders" to measure /var/lib/docker, /var/log, /opt, /home, /DATA, /mnt, and /tmp.</div>
      </div>
      <div class="glass card">
        <div class="row" style="flex-wrap:wrap;">
          <div>
            <div class="label">Server Power</div>
            <div class="sub" id="powerHint">Requires ALLOW_POWER=true in agent.env and narrow sudoers rule if non-root.</div>
          </div>
          <div class="row-l">
            <button class="btn ghost" onclick="hostPower('reboot')"><svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><path d="M21 12a9 9 0 1 1-2.64-6.36"/><polyline points="21 3 21 9 15 9"/></svg> Reboot</button>
            <button class="btn red" onclick="hostPower('shutdown')"><svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><path d="M12 2v10"/><path d="M18.4 6.6a9 9 0 1 1-12.77.04"/></svg> Shutdown</button>
          </div>
        </div>
      </div>
    </section>
  </main>
</div>

<!-- MODALS -->
<div id="modalBackdrop" class="modal-backdrop hidden" onclick="closeAllModals()"></div>

<div id="yamlModal" class="glass card modal-card hidden" style="width:min(94vw,920px);">
  <div class="row"><strong id="yamlTitle">compose.yaml</strong>
    <div class="row-l">
      <button class="btn" onclick="switchComposeMode('yaml')">compose.yaml</button>
      <button class="btn ghost" onclick="switchComposeMode('env')">.env</button>
      <button class="modal-x" onclick="closeAllModals()" aria-label="Close">×</button>
    </div>
  </div>
  <textarea id="yamlEditor" style="flex:1;min-height:360px;font-family:monospace;font-size:12px;"></textarea>
  <div class="row">
    <span id="yamlMsg" class="sub"></span>
    <div class="row-l">
      <button class="btn ghost" onclick="saveComposeEdit(false)">Save</button>
      <button class="btn green" id="yamlApplyBtn" onclick="saveComposeEdit(true)">Save &amp; Apply (up -d)</button>
    </div>
  </div>
</div>

<div id="deployModal" class="glass card modal-card hidden" style="width:min(94vw,860px);">
  <div class="row"><strong>Deploy New Compose Stack</strong><button class="modal-x" onclick="closeAllModals()" aria-label="Close">×</button></div>
  <input id="deployProj" placeholder="Stack name (e.g. uptime-kuma)" />
  <textarea id="deployYaml" style="flex:1;min-height:320px;font-family:monospace;font-size:12px;"></textarea>
  <div class="row"><span id="deployMsg" class="sub">Requires ALLOW_STACK_DEPLOY=true</span><button class="btn green" onclick="submitDeployStack()">Validate &amp; Deploy</button></div>
</div>

<div id="backupsModal" class="glass card modal-card hidden" style="width:min(94vw,620px);">
  <div class="row"><strong>Central Backup Manager</strong>
    <div class="row-l"><button class="btn green" onclick="runPinnedBackups()">Backup All Pinned</button><button class="modal-x" onclick="closeAllModals()" aria-label="Close">×</button></div>
  </div>
  <div id="backupsMeta" class="sub">Loading...</div>
  <div id="backupsList" style="display:flex;flex-direction:column;gap:8px;"></div>
</div>

<div id="webhookModal" class="glass card modal-card hidden" style="width:min(94vw,540px);">
  <div class="row"><strong>Agent Push Webhooks</strong><button class="modal-x" onclick="closeAllModals()" aria-label="Close">×</button></div>
  <div class="sub">Supports ntfy, Gotify, Discord, and Telegram (no &lt; &gt; brackets).</div>
  <input id="whUrl" placeholder="Webhook URL" style="width:100%;" />
  <div class="bento-2" style="margin-bottom:0;">
    <div><div class="sub" style="margin-bottom:4px;">CPU Alert %</div><input id="whCpu" type="number" min="50" max="100" style="width:100%;" /></div>
    <div><div class="sub" style="margin-bottom:4px;">Memory Alert %</div><input id="whMem" type="number" min="50" max="100" style="width:100%;" /></div>
  </div>
  <div class="bento-2" style="margin-bottom:0;">
    <div><div class="sub" style="margin-bottom:4px;">Disk Alert %</div><input id="whDisk" type="number" min="50" max="100" style="width:100%;" /></div>
    <div style="display:flex;flex-direction:column;justify-content:center;gap:6px;">
      <label class="sub" style="color:var(--text);display:flex;align-items:center;gap:6px;"><input id="whUpd" type="checkbox" /> Notify on updates</label>
      <label class="sub" style="color:var(--text);display:flex;align-items:center;gap:6px;"><input id="whBak" type="checkbox" /> Notify on backup failure</label>
    </div>
  </div>
  <div class="row"><span id="whMsg" class="sub"></span><div class="row-l"><button class="btn ghost" onclick="testWebhookCfg()">Send Test</button><button class="btn green" onclick="saveWebhookCfg()">Save</button></div></div>
</div>

<div id="limitsModal" class="glass card modal-card hidden" style="width:min(94vw,460px);">
  <div class="row"><strong id="limTitle">Resource Limits</strong><button class="modal-x" onclick="closeAllModals()" aria-label="Close">×</button></div>
  <div class="sub">Apply memory limit and restart policy via <code>docker update</code>.</div>
  <div><div class="sub" style="margin-bottom:4px;">Memory Limit (MB, blank/0 = unlimited)</div><input id="limMem" type="number" min="0" style="width:100%;" /></div>
  <div><div class="sub" style="margin-bottom:4px;">Restart Policy</div>
    <select id="limRestart" style="width:100%;"><option value="unless-stopped">unless-stopped</option><option value="always">always</option><option value="on-failure">on-failure</option><option value="no">no</option></select>
  </div>
  <div class="row"><span id="limMsg" class="sub"></span><button class="btn green" onclick="saveLimits()">Apply</button></div>
</div>

<div id="kumaModal" class="glass card modal-card hidden" style="width:min(94vw,480px);">
  <div class="row"><strong>Uptime Kuma Integration</strong><button class="modal-x" onclick="closeAllModals()" aria-label="Close">×</button></div>
  <div class="sub">Use a Status Page slug (no API key) <strong>or</strong> an API Key (reads <code>/metrics</code> directly).</div>
  <div><div class="sub" style="margin-bottom:4px;">Uptime Kuma URL</div><input id="kumaUrl" placeholder="http://192.168.1.7:3001" style="width:100%;" /></div>
  <div><div class="sub" style="margin-bottom:4px;">Status Page Slug (if no API key)</div><input id="kumaSlug" placeholder="default" style="width:100%;" /></div>
  <div><div class="sub" style="margin-bottom:4px;">API Key (optional — leave blank to keep existing)</div><input id="kumaApiKey" type="password" placeholder="uk1_..." style="width:100%;" /></div>
  <div class="row"><span id="kumaMsg" class="sub"></span><div class="row-l"><button class="btn red" onclick="clearKumaCfg()">Clear</button><button class="btn green" onclick="saveKumaCfg()">Save</button></div></div>
</div>

<div id="ntopngModal" class="glass card modal-card hidden" style="width:min(94vw,480px);">
  <div class="row"><strong>LAN Monitor</strong><button class="modal-x" onclick="closeAllModals()" aria-label="Close">×</button></div>
  <div class="seg-bar">
    <button id="lanSrcNtopBtn" class="seg-btn" onclick="selectLanSource('ntopng')">ntopng</button>
    <button id="lanSrcKernelBtn" class="seg-btn" onclick="selectLanSource('kernel')">Kernel</button>
    <button id="lanSrcOffBtn" class="seg-btn" onclick="selectLanSource('off')">Off</button>
  </div>
  <div id="lanNtopFields" style="display:flex;flex-direction:column;gap:8px;">
    <div class="sub">Connect <strong>ntopng</strong> for per-device usage &amp; L7 app visibility (Pi-hole DHCP hostnames included).</div>
    <div><div class="sub" style="margin-bottom:4px;">ntopng URL</div><input id="ntopUrl" placeholder="http://127.0.0.1:3000" style="width:100%;" /></div>
    <div><div class="sub" style="margin-bottom:4px;">Interface ID (ifid)</div><input id="ntopIfid" type="number" min="0" value="0" style="width:100%;" /></div>
    <div><div class="sub" style="margin-bottom:4px;">API Token (recommended — leave blank to keep existing)</div><input id="ntopToken" type="password" placeholder="ntopng API token" style="width:100%;" /></div>
    <div class="bento-2" style="margin:0;">
      <div><div class="sub" style="margin-bottom:4px;">Username (optional)</div><input id="ntopUser" placeholder="admin" style="width:100%;" /></div>
      <div><div class="sub" style="margin-bottom:4px;">Password (optional)</div><input id="ntopPass" type="password" placeholder="leave blank to keep" style="width:100%;" /></div>
    </div>
  </div>
  <div id="lanKernelFields" class="hidden" style="display:flex;flex-direction:column;gap:8px;">
    <div class="sub">Zero extra RAM. Counts exact per-IP bytes via Linux <code>FORWARD</code> chain (<code>NODEVIGIL_LAN</code>) + Pi-hole DHCP names.</div>
    <div id="kernelCapPills" class="row-l"></div>
    <div><div class="sub" style="margin-bottom:4px;">Interface override (blank = auto-detect)</div><input id="kernelIfaceIn" placeholder="eno1" style="width:100%;" /></div>
  </div>
  <div id="lanOffFields" class="hidden"><div class="sub">LAN monitoring is disabled. Existing SQLite history is preserved.</div></div>
  <div class="row"><span id="ntopMsg" class="sub"></span><div class="row-l"><button class="btn red" onclick="clearNtopngCfg()">Clear</button><button class="btn green" onclick="saveNtopngCfg()">Save</button></div></div>
</div>

<div id="deviceModal" class="glass card modal-card hidden" style="width:min(94vw,480px);">
  <div class="row">
    <div class="row-l" style="gap:8px;min-width:0;flex-wrap:nowrap;">
      <span id="devStatusDot" class="dot" style="width:8px;height:8px;background:var(--green);"></span>
      <strong id="devModalTitle" style="font-size:17px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">Device Details</strong>
    </div>
    <button class="modal-x" onclick="closeAllModals()" aria-label="Close">×</button>
  </div>
  <div id="devModalMeta" class="row-l" style="gap:6px;flex-wrap:wrap;"></div>
  <div class="row" style="gap:8px;align-items:center;">
    <input id="devAliasIn" placeholder="Custom nickname (blank = auto)" style="flex:1;" />
    <button class="btn green" style="padding:8px 14px;" onclick="saveDeviceAlias()">Save</button>
  </div>
  <div id="devKpiStrip" class="kpi-strip"></div>
  <div class="subcard" style="padding:12px;">
    <div class="row" style="margin-bottom:6px;">
      <span class="label" style="font-size:10.5px;">14-Day Usage</span>
      <span class="sub" style="font-size:11px;margin:0;"><span style="color:#38BDF8;">● Down</span> &nbsp;<span style="color:#818CF8;">● Up</span></span>
    </div>
    <div id="devHistBars" class="bar-chart" style="height:112px;"></div>
    <div id="devDayLabels" class="row" style="font-size:10px;color:var(--dim);font-family:ui-monospace,monospace;margin-top:5px;"></div>
  </div>
  <div id="devHistMsg" class="sub" style="margin:0;"></div>
</div>

<div id="usageModal" class="glass card modal-card hidden" style="width:min(94vw,660px);">
  <div class="row">
    <strong style="font-size:17px;">Data Usage</strong>
    <div class="row-l">
      <button class="btn ghost" style="padding:5px 11px;font-size:11.5px;" onclick="openCapModal()">Set Cap</button>
      <button class="modal-x" onclick="closeAllModals()" aria-label="Close">×</button>
    </div>
  </div>
  <div class="seg-bar">
    <button id="usageTabSvcBtn" class="seg-btn active" onclick="switchUsageTab('svc')">Services</button>
    <button id="usageTabLanBtn" class="seg-btn" onclick="switchUsageTab('lan')">Devices</button>
  </div>
  <div id="usageCycleWrap" class="hidden">
    <div class="row" style="font-size:11.5px;color:var(--muted);margin-bottom:5px;"><span id="usageCycleText"></span><span id="usageCyclePct" style="color:var(--text);font-weight:600;"></span></div>
    <div class="bar-track" style="height:6px;margin-top:0;"><div id="usageCycleFill" class="bar-fill" style="width:0%;background:linear-gradient(90deg,#38BDF8,#818CF8);"></div></div>
  </div>
  <div id="usageSummaryPills" class="kpi-strip"></div>
  <div>
    <div class="row" style="margin-bottom:6px;"><span class="label" style="font-size:10.5px;">14-Day Daily Usage</span><span class="sub" style="font-size:11px;margin:0;"><span style="color:#38BDF8;">● Download</span> &nbsp;<span style="color:#818CF8;">● Upload</span></span></div>
    <div id="usageFullBars" class="bar-chart" style="height:124px;"></div>
    <div id="usageDayLabels" class="row" style="font-size:10px;color:var(--dim);margin-top:4px;"></div>
  </div>
  <div id="usageSvcSection">
    <div class="label" style="margin-bottom:6px;font-size:10.5px;">Services</div>
    <div id="usageSvcList" class="hair-list sub">No per-service usage recorded yet (updates every 60s).</div>
  </div>
  <div id="usageLanSection" class="hidden">
    <div class="label" style="margin-bottom:6px;font-size:10.5px;">LAN Devices</div>
    <div id="usageLanList" class="hair-list sub"></div>
  </div>
</div>

<div id="capModal" class="glass card modal-card hidden" style="width:min(94vw,420px);">
  <div class="row"><strong>ISP Data Cap &amp; Billing Cycle</strong><button class="modal-x" onclick="closeAllModals()" aria-label="Close">×</button></div>
  <div class="sub">Set a monthly GB target (0 to disable; alerts fire at 80% &amp; 95%).</div>
  <input id="capGbIn" type="number" min="0" step="1" placeholder="e.g. 1000" style="width:100%;" />
  <div class="sub" style="margin-top:4px;">Billing cycle start day (1–28)</div>
  <input id="cycleDayIn" type="number" min="1" max="28" step="1" value="1" style="width:100%;" />
  <div class="row"><span id="capMsg" class="sub"></span><button class="btn green" onclick="saveCapGb()">Save</button></div>
</div>

<script>
const LS_KEY = 'nodevigil_api_token';
let token = localStorage.getItem(LS_KEY) || '';
let snap = null, bookmarks = [], probesById = {}, selectedLogSvcs = new Set(), logLines = [], pollTimer = null;
let histRange = 'live', cpuHist = [], memHist = [], rxHist = [], txHist = [];
let curComposeProj = '', curComposeMode = 'yaml';
let svcFilter = 'all', logTailOn = true, logTailTimer = null, logWrapOn = true, lastFilteredLogs = [];
let curLimitsSvcId = '', jobPollTimer = null, collapsedStacks = new Set(), sseAbort = null;
const TITLES = { overview:'Command Deck', services:'Services & Stacks', logs:'Multi-Container Logs', host:'Host & S.M.A.R.T.' };

async function api(path, opts={}) {
  const res = await fetch(path, { ...opts, headers:{ 'Authorization':'Bearer '+token, 'Content-Type':'application/json', ...(opts.headers||{}) } });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || ('HTTP '+res.status));
  return data;
}
function login() {
  token = document.getElementById('tokIn').value.trim();
  if (!token) return;
  localStorage.setItem(LS_KEY, token);
  boot();
}
function logout() { localStorage.removeItem(LS_KEY); token = ''; location.reload(); }
function closeAllModals() {
  ['yamlModal','deployModal','backupsModal','webhookModal','limitsModal','kumaModal','ntopngModal','deviceModal','capModal','usageModal'].forEach(id => {
    const el = document.getElementById(id);
    if (el) el.classList.add('hidden');
  });
  const bd = document.getElementById('modalBackdrop');
  if (bd) bd.classList.add('hidden');
}
function openModal(id) {
  closeAllModals();
  const bd = document.getElementById('modalBackdrop');
  if (bd) bd.classList.remove('hidden');
  const el = document.getElementById(id);
  if (el) el.classList.remove('hidden');
}
let lastUsage = null, lastLanDevices = null, netSrc = 'server', lanRxHist = [], lanTxHist = [], ovEditMode = false, dragTile = null;
function setNetSrc(src) {
  netSrc = src;
  document.getElementById('srcServerBtn').classList.toggle('active', src === 'server');
  document.getElementById('srcLanBtn').classList.toggle('active', src === 'lan');
  document.getElementById('lanTopLive').classList.toggle('hidden', src !== 'lan' || !lastLanDevices || !lastLanDevices.configured);
  if (lastLanDevices) renderLanDevices(lastLanDevices);
}
const OV_LAYOUT_KEY = 'nodevigil_ov_layout';
function applyOverviewOrder() {
  const saved = JSON.parse(localStorage.getItem(OV_LAYOUT_KEY) || '[]');
  const grid = document.getElementById('ovGrid');
  if (!grid || !Array.isArray(saved) || !saved.length) return;
  saved.forEach(key => { const el = grid.querySelector(`.ov-tile[data-tile="${key}"]`); if (el) grid.appendChild(el); });
}
function saveOverviewOrder() {
  const order = Array.from(document.querySelectorAll('#ovGrid .ov-tile')).map(el => el.dataset.tile);
  localStorage.setItem(OV_LAYOUT_KEY, JSON.stringify(order));
}
function toggleEditLayout() {
  ovEditMode = !ovEditMode;
  document.getElementById('ovGrid').classList.toggle('edit-mode', ovEditMode);
  document.getElementById('editLayoutBtn').textContent = ovEditMode ? 'Done' : 'Edit Layout';
  document.getElementById('resetLayoutBtn').classList.toggle('hidden', !ovEditMode);
  document.querySelectorAll('#ovGrid .ov-tile').forEach(el => { el.draggable = ovEditMode; });
}
function resetOverviewLayout() { localStorage.removeItem(OV_LAYOUT_KEY); location.reload(); }
document.addEventListener('dragstart', e => { if (!ovEditMode) return; const t = e.target.closest('.ov-tile'); if (t) dragTile = t; });
document.addEventListener('dragover', e => { if (ovEditMode && dragTile) e.preventDefault(); });
document.addEventListener('drop', e => {
  if (!ovEditMode || !dragTile) return;
  const target = e.target.closest('.ov-tile');
  const grid = document.getElementById('ovGrid');
  if (target && target !== dragTile && grid.contains(target)) {
    const kids = Array.from(grid.children);
    if (kids.indexOf(dragTile) < kids.indexOf(target)) target.after(dragTile);
    else target.before(dragTile);
    saveOverviewOrder();
  }
  dragTile = null;
});
function showTab(name, el) {
  document.querySelectorAll('.nav-btn[data-tab]').forEach(b => b.classList.toggle('active', b.dataset.tab === name));
  ['overview','services','logs','host'].forEach(t => document.getElementById('tab-'+t).classList.toggle('hidden', t !== name));
  document.getElementById('pageTitle').textContent = TITLES[name] || 'Command Deck';
  if (name === 'logs') { fetchMultiLogs(); syncLogTail(); } else if (logTailTimer) { clearInterval(logTailTimer); logTailTimer = null; }
  if (name === 'host') fetchHost();
}
document.addEventListener('keydown', e => {
  if (e.key === 'Escape') { closeAllModals(); return; }
  const tag = (e.target && e.target.tagName || '').toLowerCase();
  if (tag === 'input' || tag === 'textarea' || tag === 'select' || !token) return;
  if (e.key === '1') showTab('overview');
  else if (e.key === '2') showTab('services');
  else if (e.key === '3') showTab('logs');
  else if (e.key === '4') showTab('host');
  else if (e.key === 'r' || e.key === 'R') refreshAll();
  else if (e.key === '/') { e.preventDefault(); showTab('services'); document.getElementById('svcSearch').focus(); }
});
function stripAnsi(s) { return (s||'').replace(/\u001b\[[0-9;]*[A-Za-z]/g,''); }
async function startSseStream() {
  if (sseAbort) sseAbort.abort();
  sseAbort = new AbortController();
  try {
    const res = await fetch('/api/events', { headers:{ 'Authorization':'Bearer '+token, 'Accept':'text/event-stream' }, signal:sseAbort.signal });
    if (!res.ok || !res.body) throw new Error('SSE unavailable');
    if (histRange === 'live') document.getElementById('netRangeLabel').textContent = 'Live (SSE)';
    const reader = res.body.getReader(), dec = new TextDecoder();
    let buf = '';
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buf += dec.decode(value, { stream:true });
      const parts = buf.split('\n\n');
      buf = parts.pop() || '';
      for (const chunk of parts) {
        const line = chunk.split('\n').find(l => l.startsWith('data:'));
        if (line) try { applySnapshot(JSON.parse(line.slice(5).trim())); } catch (_) {}
      }
    }
  } catch (_) {
    if (sseAbort && !sseAbort.signal.aborted) setTimeout(startSseStream, 4000);
  }
}
async function boot() {
  try {
    await refreshAll();
    document.getElementById('authCard').classList.add('hidden');
    document.getElementById('app').classList.remove('hidden');
    setPollInterval(document.getElementById('pollSelect').value);
    startSseStream();
  } catch (e) {
    document.getElementById('authErr').textContent = e.message;
  }
}
function setPollInterval(msStr) {
  if (pollTimer) { clearInterval(pollTimer); pollTimer = null; }
  const ms = parseInt(msStr || '5000', 10);
  if (ms > 0) pollTimer = setInterval(refreshAll, ms);
}
function setRing(id, pct, color) {
  const el = document.getElementById(id), c = 264;
  el.style.strokeDashoffset = c - (c * Math.max(0, Math.min(100, pct)) / 100);
  if (color) el.style.stroke = color;
}
function drawSpark(id, arr, color) {
  const svg = document.getElementById(id);
  if (!arr.length) { svg.innerHTML = ''; return; }
  const pts = arr.length === 1 ? [arr[0], arr[0]] : arr;
  const max = Math.max(1, ...pts), step = 240 / (pts.length - 1);
  const coords = pts.map((v, i) => `${(i*step).toFixed(1)},${(36-(v/max)*31).toFixed(1)}`);
  svg.innerHTML = `<polygon points="0,40 ${coords.join(' ')} 240,40" fill="${color}" fill-opacity="0.14"/><polyline points="${coords.join(' ')}" fill="none" stroke="${color}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>`;
}
async function setRange(range, el) {
  histRange = range;
  document.querySelectorAll('#tab-overview .chip').forEach(p => p.classList.remove('active'));
  if (el) el.classList.add('active');
  if (range === 'live') {
    document.getElementById('netRangeLabel').textContent = 'Live';
    drawSpark('cpuSpark', cpuHist, '#38BDF8'); drawSpark('memSpark', memHist, '#818CF8');
    drawSpark('rxSpark', rxHist, '#38BDF8'); drawSpark('txSpark', txHist, '#10B981');
    return;
  }
  document.getElementById('netRangeLabel').textContent = `${range} history`;
  const h = await api(`/api/history?range=${encodeURIComponent(range)}`).catch(() => ({samples:[]}));
  const samples = h.samples || [];
  if (samples.length) {
    drawSpark('cpuSpark', samples.map(x => Number(x.cpu||0)), '#38BDF8');
    drawSpark('memSpark', samples.map(x => Number(x.mem||0)), '#818CF8');
    drawSpark('rxSpark', samples.map(x => Number(x.netIn||0)), '#38BDF8');
    drawSpark('txSpark', samples.map(x => Number(x.netOut||0)), '#10B981');
    const pkRx = Math.max(0, ...samples.map(x => Number(x.netInPeak||x.netIn||0)));
    const pkTx = Math.max(0, ...samples.map(x => Number(x.netOutPeak||x.netOut||0)));
    document.getElementById('rxFoot').textContent = `Download (${range}) • Peak ${pkRx.toFixed(1)}`;
    document.getElementById('txFoot').textContent = `Upload (${range}) • Peak ${pkTx.toFixed(1)}`;
  }
}
async function refreshAll() {
  const data = await api('/api/status');
  applySnapshot(data);
  const [bm, pr, usg, km, lan] = await Promise.all([
    api('/api/bookmarks').catch(() => ({bookmarks:[]})),
    api('/api/probes').catch(() => ({probes:[]})),
    api('/api/network/usage').catch(() => null),
    api('/api/kuma/status').catch(() => null),
    api('/api/network/devices').catch(() => null)
  ]);
  bookmarks = bm.bookmarks || [];
  probesById = {};
  (pr.probes || []).forEach(p => { probesById[p.id] = p; });
  renderBookmarks();
  if (usg) renderDataUsage(usg);
  if (km) renderKuma(km);
  if (lan) renderLanDevices(lan);
  checkLatestJob();
}
function pad14Days(daily) {
  const map = {};
  (daily || []).forEach(d => { if (d && d.day) map[d.day] = d; });
  const out = [];
  const now = new Date();
  for (let i = 13; i >= 0; i--) {
    const dt = new Date(now.getTime() - i * 86400000);
    const key = dt.toISOString().slice(0, 10);
    out.push(map[key] || { day: key, rxGb: 0, txGb: 0 });
  }
  return out;
}
function renderBarHtml(daily) {
  const slots = pad14Days(daily);
  const maxTot = Math.max(0.01, ...slots.map(d => Number(d.rxGb||0) + Number(d.txGb||0)));
  return slots.map(d => {
    const rx = Number(d.rxGb||0), tx = Number(d.txGb||0);
    if (rx <= 0 && tx <= 0) {
      return `<div class="bar-col" title="${esc(d.day)}: 0.00 GB"><div class="bar-empty"></div></div>`;
    }
    const rxH = rx > 0 ? Math.max(3, Math.round((rx / maxTot) * 96)) : 0;
    const txH = tx > 0 ? Math.max(3, Math.round((tx / maxTot) * 96)) : 0;
    return `<div class="bar-col" title="${esc(d.day)}: ↓ ${rx.toFixed(2)} GB • ↑ ${tx.toFixed(2)} GB">${rxH?`<div class="bar-rx" style="height:${rxH}%;"></div>`:''}${txH?`<div class="bar-tx" style="height:${txH}%;"></div>`:''}</div>`;
  }).join('');
}
function renderDataUsage(u) {
  lastUsage = u;
  const tot = Number(u.monthTotalGb || 0), cap = Number(u.capGb || 0);
  document.getElementById('usageMonth').textContent = `${tot.toFixed(1)} GB`;
  document.getElementById('usageSub').textContent = `↓ ${Number(u.monthRxGb||0).toFixed(1)} • ↑ ${Number(u.monthTxGb||0).toFixed(1)} GB`;
  document.getElementById('usageMiniBars').innerHTML = renderBarHtml((u.daily||[]).slice(-14));
  if (cap > 0) {
    const pct = Math.min(100, Math.round((tot / cap) * 100));
    const bar = document.getElementById('usageBar');
    bar.style.width = pct + '%';
    bar.style.background = pct >= 90 ? 'var(--red)' : (pct >= 75 ? 'var(--amber)' : 'var(--cyan)');
    document.getElementById('usageCapLbl').textContent = `${pct}% of ${cap} GB cap • Tap for details`;
  } else {
    document.getElementById('usageBar').style.width = '0%';
    document.getElementById('usageCapLbl').textContent = 'Tap for daily & per-service breakdown';
  }
}
function fmtDevBytes(val, isBytes) {
  const b = isBytes ? Number(val || 0) : (Number(val || 0) * 1073741824);
  if (b >= 1073741824) return `${(b / 1073741824).toFixed(2)} GB`;
  if (b >= 1048576) return `${(b / 1048576).toFixed(b >= 10485760 ? 0 : 1)} MB`;
  if (b >= 1024) return `${Math.round(b / 1024)} KB`;
  return b > 0 ? `${Math.round(b)} B` : '0 KB';
}
function renderLanDevices(lan) {
  lastLanDevices = lan;
  const toggle = document.getElementById('netSrcToggle');
  const el = document.getElementById('lanDevicesList');
  if (toggle) toggle.classList.toggle('hidden', !lan.configured);
  const livePill = document.getElementById('lanLivePill');
  if (!lan.configured) {
    if (livePill) livePill.classList.add('hidden');
    if (el) el.innerHTML = '<div class="hair-row">Optional: click Manage to enable Kernel Counters or ntopng.</div>';
    if (netSrc === 'lan') { netSrc = 'server'; }
    return;
  }
  if (lan.error) {
    if (livePill) livePill.classList.add('hidden');
    if (el) el.innerHTML = `<div class="hair-row" style="color:var(--red);">${esc(lan.error)}</div>`;
    return;
  }
  const devs = lan.devices || [];
  const liveCount = devs.filter(d => d.active || (Number(d.rxMbps||0) + Number(d.txMbps||0)) > 0.05).length;
  if (livePill) {
    livePill.classList.toggle('hidden', !devs.length);
    livePill.textContent = `● ${liveCount} live`;
  }
  const maxTot = Math.max(1, ...devs.map(d => Number(d.totalBytes != null ? d.totalBytes : (d.totalGb || 0) * 1073741824)));
  if (el) {
    const activeDevs = devs.filter(d => d.active || (Number(d.rxMbps||0) + Number(d.txMbps||0)) > 0.05);
    const idleCount = Math.max(0, devs.length - activeDevs.length);
    const aMax = Math.max(1, ...activeDevs.map(d => Number(d.totalBytes != null ? d.totalBytes : (d.totalGb || 0) * 1073741824)));
    let rowsHtml = activeDevs.slice(0, 10).map(d => {
      const rxB = Number(d.rxBytes != null ? d.rxBytes : (d.rxGb||0) * 1073741824);
      const txB = Number(d.txBytes != null ? d.txBytes : (d.txGb||0) * 1073741824);
      const totB = Number(d.totalBytes != null ? d.totalBytes : (rxB + txB));
      const rxP = Math.round((rxB / aMax) * 100);
      const txP = Math.round((txB / aMax) * 100);
      const speed = (d.rxMbps + d.txMbps) > 0.05 ? ` • ${(d.rxMbps+d.txMbps).toFixed(1)} Mbps` : '';
      const dk = encodeURIComponent(d.mac || d.ip || '');
      return `<div class="hair-row" style="cursor:pointer;" onclick="openDeviceModal(decodeURIComponent('${dk}'))"><div class="row"><div class="row-l" style="min-width:0;flex-wrap:nowrap;gap:7px;"><span class="dot" style="width:6px;height:6px;background:var(--green);"></span><strong style="color:var(--text);font-size:12.5px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(d.hostname || d.ip)}</strong>${d.ip && d.hostname ? `<span class="sub" style="margin:0;font-family:ui-monospace,monospace;font-size:10.5px;">${esc(d.ip)}</span>` : ''}</div><span style="font-family:ui-monospace,monospace;font-size:11.5px;color:var(--text);white-space:nowrap;">${fmtDevBytes(totB, true)}${speed ? `<span style="color:var(--cyan);font-size:10.5px;">${speed}</span>` : ''}</span></div><div style="display:flex;height:4px;border-radius:4px;overflow:hidden;background:rgba(148,163,184,.12);margin-top:6px;gap:1px;"><div style="width:${rxP}%;background:#38BDF8;"></div><div style="width:${txP}%;background:#818CF8;"></div></div></div>`;
    }).join('') || '<div class="hair-row">No active devices right now.</div>';
    if (idleCount > 0) {
      rowsHtml += `<div class="hair-row" style="text-align:center;cursor:pointer;color:var(--cyan);font-size:11.5px;" onclick="usageTab='lan';openUsageModal();">${idleCount} idle hidden • View all in Data Usage ›</div>`;
    }
    el.innerHTML = rowsHtml;
  }
  if (netSrc === 'lan' && histRange === 'live') {
    const rx = Number(lan.rxMbps || 0), tx = Number(lan.txMbps || 0);
    lanRxHist = [...lanRxHist, rx].slice(-30); lanTxHist = [...lanTxHist, tx].slice(-30);
    document.getElementById('rxVal').textContent = `RX ${rx.toFixed(1)} Mbps`;
    document.getElementById('txVal').textContent = `TX ${tx.toFixed(1)} Mbps`;
    drawSpark('rxSpark', lanRxHist, '#38BDF8'); drawSpark('txSpark', lanTxHist, '#818CF8');
    document.getElementById('rxFoot').textContent = `LAN Download • Peak ${Math.max(...lanRxHist).toFixed(1)}`;
    document.getElementById('txFoot').textContent = `LAN Upload • Peak ${Math.max(...lanTxHist).toFixed(1)}`;
    const topEl = document.getElementById('lanTopLive');
    if (topEl) {
      topEl.classList.remove('hidden');
      const liveTop = devs.filter(d => (d.rxMbps + d.txMbps) > 0.05).slice(0, 4);
      topEl.innerHTML = liveTop.map(d => `<span class="gpu-svc-chip"><span class="dot" style="width:6px;height:6px;background:#38BDF8;"></span><strong>${esc(d.hostname||d.ip)}</strong><span>• ${(d.rxMbps+d.txMbps).toFixed(1)} Mbps</span></span>`).join('');
    }
  }
}
let usageTab = 'svc';
function switchUsageTab(tab) {
  usageTab = tab;
  document.getElementById('usageTabSvcBtn').classList.toggle('active', tab === 'svc');
  document.getElementById('usageTabLanBtn').classList.toggle('active', tab === 'lan');
  document.getElementById('usageSvcSection').classList.toggle('hidden', tab !== 'svc');
  document.getElementById('usageLanSection').classList.toggle('hidden', tab !== 'lan');
  if (lastUsage) renderUsageModalBody();
}
function renderUsageModalBody() {
  if (!lastUsage) return;
  const u = lastUsage;
  const lDevs = (lastLanDevices && lastLanDevices.configured) ? (lastLanDevices.devices || []) : [];
  const liveCount = lDevs.filter(x => x.active || (Number(x.rxMbps||0) + Number(x.txMbps||0)) > 0.05).length;
  const lanBtn = document.getElementById('usageTabLanBtn');
  if (lanBtn) {
    lanBtn.innerHTML = lDevs.length ? `Devices <span style="color:var(--green);font-size:11px;">• ${liveCount} live</span>` : 'Devices';
  }
  const todayGb = usageTab === 'lan' && lastLanDevices && lastLanDevices.todayTotalBytes != null
    ? Number(lastLanDevices.todayTotalBytes) / 1073741824
    : (Number(u.todayRxGb||0) + Number(u.todayTxGb||0));
  const d7Gb = usageTab === 'lan' && lastLanDevices && lastLanDevices.days7TotalBytes != null
    ? Number(lastLanDevices.days7TotalBytes) / 1073741824
    : (Number(u.days7RxGb||0) + Number(u.days7TxGb||0));
  const cycGb = usageTab === 'lan' && lastLanDevices && lastLanDevices.monthTotalBytes != null
    ? Number(lastLanDevices.monthTotalBytes) / 1073741824
    : Number(u.monthTotalGb||0);
  const cap = Number(u.capGb || 0);
  const cycWrap = document.getElementById('usageCycleWrap');
  if (cap > 0 && usageTab === 'svc') {
    const pct = Math.min(100, Math.round((cycGb / cap) * 100));
    cycWrap.classList.remove('hidden');
    document.getElementById('usageCycleText').textContent = u.cycleLabel ? `Cycle ${u.cycleLabel}` : 'Current billing cycle';
    document.getElementById('usageCyclePct').textContent = `${pct}% of ${cap} GB cap`;
    const fill = document.getElementById('usageCycleFill');
    fill.style.width = pct + '%';
    fill.style.background = pct >= 90 ? 'var(--red)' : (pct >= 75 ? 'var(--amber)' : 'linear-gradient(90deg,#38BDF8,#818CF8)');
  } else {
    cycWrap.classList.add('hidden');
  }
  document.getElementById('usageSummaryPills').innerHTML =
    `<div class="kpi-tile"><span class="kpi-lbl">Today</span><span class="kpi-val" style="color:var(--cyan);">${fmtDevBytes(todayGb, false)}</span></div>` +
    `<div class="kpi-tile"><span class="kpi-lbl">7 Days</span><span class="kpi-val">${fmtDevBytes(d7Gb, false)}</span></div>` +
    `<div class="kpi-tile"><span class="kpi-lbl">Cycle</span><span class="kpi-val">${fmtDevBytes(cycGb, false)}</span></div>`;
  const daily = (usageTab === 'lan' && lastLanDevices && (lastLanDevices.daily||[]).length)
    ? lastLanDevices.daily.slice(-14)
    : (u.daily||[]).slice(-14);
  const slots = pad14Days(daily);
  document.getElementById('usageFullBars').innerHTML = renderBarHtml(daily);
  document.getElementById('usageDayLabels').innerHTML = `<span>${esc(slots[0].day.slice(5))}</span><span>${esc(slots[slots.length-1].day.slice(5))}</span>`;
  const svcs = u.services || [];
  const maxS = Math.max(0.01, ...svcs.map(x => Number(x.monthTotalGb||0)));
  document.getElementById('usageSvcList').innerHTML = svcs.map(x => {
    const pct = Math.round((Number(x.monthTotalGb||0) / maxS) * 100);
    return `<div class="hair-row"><div class="row"><strong style="color:var(--text);font-size:12.5px;">${esc(x.id)}</strong><span style="font-family:ui-monospace,monospace;font-size:11.5px;color:var(--muted);">↓ ${fmtDevBytes(x.monthRxGb||0, false)} &nbsp;↑ ${fmtDevBytes(x.monthTxGb||0, false)}</span></div><div class="bar-track" style="height:4px;margin-top:6px;"><div class="bar-fill" style="width:${pct}%;background:linear-gradient(90deg,#38BDF8,#818CF8);"></div></div></div>`;
  }).join('') || '<div class="hair-row">No per-service usage recorded yet (updates every 60s).</div>';
  const lanList = document.getElementById('usageLanList');
  if (lDevs.length) {
    const maxD = Math.max(1, ...lDevs.map(x => Number(x.totalBytes || (x.totalGb||0)*1073741824)));
    lanList.innerHTML = lDevs.slice(0, 12).map(x => {
      const rxB = Number(x.rxBytes != null ? x.rxBytes : (x.rxGb||0)*1073741824);
      const txB = Number(x.txBytes != null ? x.txBytes : (x.txGb||0)*1073741824);
      const rxP = Math.round((rxB/maxD)*100), txP = Math.round((txB/maxD)*100);
      const sp = Number(x.rxMbps||0) + Number(x.txMbps||0);
      const spBadge = sp >= 0.1 ? ` <span style="color:#38BDF8;font-weight:500;font-size:11px;">• ${sp.toFixed(1)} Mbps</span>` : '';
      const dotCol = x.active ? 'var(--green)' : 'var(--dim)';
      const dk = encodeURIComponent(x.mac || x.ip || '');
      return `<div class="hair-row" style="cursor:pointer;" onclick="openDeviceModal(decodeURIComponent('${dk}'))"><div class="row"><div class="row-l" style="min-width:0;flex-wrap:nowrap;"><span class="dot" style="width:6px;height:6px;background:${dotCol};"></span><strong style="color:var(--text);font-size:12.5px;">${esc(x.hostname||x.ip)}</strong>${spBadge}</div><span style="font-family:ui-monospace,monospace;font-size:11.5px;color:var(--muted);">↓ ${fmtDevBytes(rxB, true)} &nbsp;↑ ${fmtDevBytes(txB, true)}</span></div><div style="display:flex;height:4px;border-radius:4px;overflow:hidden;background:rgba(148,163,184,.12);gap:1px;margin-top:6px;"><div style="width:${rxP}%;background:#38BDF8;"></div><div style="width:${txP}%;background:#818CF8;"></div></div></div>`;
    }).join('');
  } else {
    lanList.innerHTML = '<div class="hair-row">No LAN device data yet. Configure Kernel Counters or ntopng in LAN Monitor.</div>';
  }
}
function openUsageModal() {
  if (!lastUsage) return;
  renderUsageModalBody();
  document.getElementById('usageSvcSection').classList.toggle('hidden', usageTab !== 'svc');
  document.getElementById('usageLanSection').classList.toggle('hidden', usageTab !== 'lan');
  openModal('usageModal');
}
function renderKuma(km) {
  const el = document.getElementById('kumaList');
  if (!km.configured) { el.innerHTML = 'Optional: click Configure to connect your Uptime Kuma status page.'; return; }
  if (km.error) { el.innerHTML = `<span style="color:var(--red);">${esc(km.error)}</span>`; return; }
  const list = km.monitors || [];
  el.innerHTML = list.map(m => {
    const col = m.status === 'up' ? 'var(--green)' : (m.status === 'down' ? 'var(--red)' : 'var(--amber)');
    const right = [m.pingMs != null ? m.pingMs+'ms' : '', m.uptime24h != null ? m.uptime24h.toFixed(1)+'%' : ''].filter(Boolean).join(' • ');
    return `<div class="row" style="margin:6px 0;"><div class="row-l"><span class="dot" style="background:${col};"></span><strong style="color:var(--text);font-size:13px;">${esc(m.name)}</strong></div><span class="sub" style="color:${col};">${esc(right || m.status)}</span></div>`;
  }).join('') || 'No monitors on that status page.';
}
async function checkLatestJob() {
  const j = await api('/api/jobs/latest').catch(() => null);
  const banner = document.getElementById('jobBanner');
  if (!j || !j.jobId) { banner.classList.add('hidden'); return; }
  const st = (j.status || '').toLowerCase();
  const active = st === 'running' || st === 'queued' || st === 'pending';
  if (!active && !jobPollTimer) return;
  banner.classList.remove('hidden');
  document.getElementById('jobTitle').textContent = j.title || j.serviceId || 'Job';
  document.getElementById('jobDetail').textContent = j.message || j.step || j.status || '';
  const badge = document.getElementById('jobBadge');
  badge.textContent = j.status || 'Running';
  badge.className = 'pill ' + (st === 'completed' || st === 'done' || st === 'success' ? 'run' : (st === 'failed' || st === 'error' ? 'stop' : 'upd'));
  const pct = typeof j.progress === 'number' ? Math.max(8, Math.min(100, j.progress)) : (active ? 45 : 100);
  const bar = document.getElementById('jobBar');
  bar.style.width = pct + '%';
  bar.style.background = st === 'failed' || st === 'error' ? 'var(--red)' : (st === 'completed' || st === 'done' || st === 'success' ? 'var(--green)' : 'var(--cyan)');
  if (active && !jobPollTimer) jobPollTimer = setInterval(checkLatestJob, 2500);
  else if (!active && jobPollTimer) { clearInterval(jobPollTimer); jobPollTimer = null; }
}
function applySnapshot(data) {
  snap = data;
  const s = snap.server;
  const running = snap.services.filter(x => x.status === 'RUNNING').length;
  const updCount = snap.services.filter(x => x.availableUpdateVersion).length;
  const crashCount = snap.services.filter(x => x.crashLoop).length;

  document.getElementById('sideHost').textContent = s.name;
  document.getElementById('sideMeta').textContent = `Agent v${s.agentVersion || '?'} • ${s.uptime}`;
  document.getElementById('hostMeta').textContent = `${s.name} • ${s.osInfo} • Uptime ${s.uptime}`;
  let osHtml = '';
  if (s.rebootRequired) osHtml += `<span class="pill warn" style="margin-right:4px;">Reboot Req</span>`;
  if (s.osUpdatesCount > 0) osHtml += `<span class="pill upd">${s.osUpdatesCount} OS upd</span>`;
  document.getElementById('osUpdBadge').innerHTML = osHtml;

  const hp = document.getElementById('healthPill');
  hp.textContent = s.health === 'DEGRADED' ? 'Degraded' : (s.health === 'OFFLINE' ? 'Offline' : 'Online');
  hp.className = 'pill ' + (s.health === 'ONLINE' ? 'run' : (s.health === 'DEGRADED' ? 'warn' : 'stop'));

  const cpuPct = Number(s.cpuUsagePercent || 0);
  const memPct = s.memoryTotalGb > 0 ? Math.round((s.memoryUsedGb / s.memoryTotalGb) * 100) : 0;
  document.getElementById('cpuVal').textContent = Math.round(cpuPct) + '%';
  document.getElementById('cpuSub').textContent = `${s.cpuCores} cores`;
  document.getElementById('cpuModel').textContent = s.cpuArch || '';
  document.getElementById('cpuTemp').textContent = s.cpuTempC ? `${s.cpuTempC.toFixed(0)}°C` : '';
  setRing('cpuRing', cpuPct, cpuPct > 85 ? '#EF4444' : '#38BDF8');

  document.getElementById('memVal').textContent = memPct + '%';
  document.getElementById('memSub').textContent = `${s.memoryUsedGb.toFixed(1)}/${s.memoryTotalGb.toFixed(1)} GB`;
  document.getElementById('memFoot').textContent = memPct >= 85 ? 'High pressure' : 'Healthy';
  setRing('memRing', memPct, memPct >= 85 ? '#EF4444' : (memPct >= 70 ? '#F59E0B' : '#818CF8'));

  cpuHist = [...cpuHist, cpuPct].slice(-30); memHist = [...memHist, memPct].slice(-30);
  rxHist = [...rxHist, Number(s.networkInMbps||0)].slice(-30); txHist = [...txHist, Number(s.networkOutMbps||0)].slice(-30);
  if (histRange === 'live') {
    drawSpark('cpuSpark', cpuHist, '#38BDF8'); drawSpark('memSpark', memHist, '#818CF8');
    if (netSrc === 'server') {
      document.getElementById('rxVal').textContent = `RX ${Number(s.networkInMbps||0).toFixed(1)} Mbps`;
      document.getElementById('txVal').textContent = `TX ${Number(s.networkOutMbps||0).toFixed(1)} Mbps`;
      drawSpark('rxSpark', rxHist, '#38BDF8'); drawSpark('txSpark', txHist, '#818CF8');
      document.getElementById('rxFoot').textContent = `Download • Peak ${Math.max(...rxHist).toFixed(1)}`;
      document.getElementById('txFoot').textContent = `Upload • Peak ${Math.max(...txHist).toFixed(1)}`;
    }
  }

  document.getElementById('cntSummary').textContent = `${running} / ${snap.services.length} up`;
  document.getElementById('crashLoopStat').innerHTML = crashCount ? `<span class="pill stop">${crashCount} crash loop</span>` : '';
  document.getElementById('cntUpdates').innerHTML = updCount
    ? `<span class="pill upd" onclick="showTab('services')">${updCount} update${updCount>1?'s':''} ready →</span>`
    : `<span class="sub">All images up to date</span>`;
  const top = [...snap.services].sort((a,b) => (b.cpuPercent + b.memoryMb/500) - (a.cpuPercent + a.memoryMb/500))[0];
  document.getElementById('topMeta').textContent = top ? `Top: ${top.name} (${top.memoryMb} MB)` : '—';

  const gpuCard = document.getElementById('gpuCard');
  if (s.gpu && s.gpu.name) {
    gpuCard.classList.remove('hidden');
    const g = s.gpu, u = Number(g.utilPercent || 0);
    document.getElementById('gpuName').textContent = g.name;
    document.getElementById('gpuVendor').textContent = g.vendor || 'GPU';
    document.getElementById('gpuUtil').textContent = `${Math.round(u)}%`;
    document.getElementById('gpuBar').style.width = `${Math.min(100, Math.round(u))}%`;
    document.getElementById('gpuMeta').textContent = [
      g.memoryTotalMb ? `VRAM ${Math.round(g.memoryUsedMb||0)}/${Math.round(g.memoryTotalMb)} MB` : '',
      g.tempC != null ? `${Math.round(g.tempC)}°C` : '',
      g.powerW != null ? `${g.powerW.toFixed(0)}W` : ''
    ].filter(Boolean).join(' • ');
    const gSvcs = g.services || [];
    const gSvcsEl = document.getElementById('gpuServices');
    if (gSvcsEl) {
      gSvcsEl.innerHTML = gSvcs.map(x => {
        const isAct = x.state === 'active';
        const dotCol = isAct ? '#38BDF8' : '#64748B';
        const tag = x.memoryMb != null ? `${Math.round(x.memoryMb)} MB` : (x.engine || (isAct ? 'active' : 'passthrough'));
        return `<span class="gpu-svc-chip ${isAct?'':'pass'}"><span class="dot" style="width:6px;height:6px;background:${dotCol};"></span><strong>${esc(x.name)}</strong><span>• ${esc(tag)}</span></span>`;
      }).join('');
    }
  } else { gpuCard.classList.add('hidden'); }

  const disks = (s.disks && s.disks.length) ? s.disks : [{ mountPoint:'/', filesystem:'', usedGb:s.diskUsedGb, totalGb:s.diskTotalGb, freeGb:Math.max(0, s.diskTotalGb - s.diskUsedGb) }];
  const rootPct = s.diskTotalGb > 0 ? Math.round((s.diskUsedGb / s.diskTotalGb) * 100) : 0;
  document.getElementById('storageTitle').textContent = `Storage (${disks.length} drive${disks.length>1?'s':''})`;
  document.getElementById('diskPctLabel').textContent = `${rootPct}% used`;
  document.getElementById('storageBars').innerHTML = disks.map(d => {
    const pct = d.totalGb > 0 ? Math.round((d.usedGb / d.totalGb) * 100) : 0;
    const free = d.freeGb != null ? Number(d.freeGb) : Math.max(0, Number(d.totalGb) - Number(d.usedGb));
    const col = pct >= 88 ? '#EF4444' : (pct >= 75 ? '#F59E0B' : '#38BDF8');
    return `<div class="drv-card"><div class="row"><div class="row-l" style="min-width:0;flex-wrap:nowrap;"><strong style="font-size:13px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;max-width:170px;">${esc(d.mountPoint)}</strong>${d.filesystem?`<span class="fs-pill">${esc(d.filesystem)}</span>`:''}</div><span class="sub" style="color:${col};font-weight:700;">${pct}%</span></div><div class="bar-track" style="height:6px;"><div class="bar-fill" style="width:${pct}%;background:${col};"></div></div><div class="row" style="margin-top:5px;"><span class="sub">${Number(d.usedGb).toFixed(0)} / ${Number(d.totalGb).toFixed(0)} GB</span><span class="sub">${free.toFixed(0)} GB free</span></div></div>`;
  }).join('');

  document.getElementById('svcCount').textContent = snap.services.length;
  renderServices();
  renderLogChips();
}
let bmEditMode = false;
function toggleBmEdit() {
  bmEditMode = !bmEditMode;
  const btn = document.getElementById('bmEditBtn');
  if (btn) btn.textContent = bmEditMode ? 'Done' : 'Edit';
  renderBookmarks();
}
function renderBookmarks() {
  const el = document.getElementById('bmList');
  if (!bookmarks.length) { el.innerHTML = '<div class="sub">No bookmarks yet. Click "+ Add" to pin your Router, Proxmox, NAS, or CasaOS.</div>'; return; }
  el.innerHTML = bookmarks.map(b => {
    const p = probesById[b.id];
    const dot = !p || p.ok === null ? '' : `<span class="dot" style="width:7px;height:7px;background:${p.ok?'var(--green)':'var(--red)'};"></span>`;
    const meta = !p || p.ok === null ? '' : `<span class="sub" style="margin:0;color:${p.ok?'var(--green)':'var(--red)'};">${p.ok ? p.latencyMs+'ms' : (esc(p.error)||'Down')}${p.uptime24h!=null ? ' • '+p.uptime24h.toFixed(1)+'%' : ''}</span>`;
    const delBtn = bmEditMode ? `<button class="btn red" style="padding:4px 8px;font-size:11px;" onclick="delBookmark('${esc(b.id)}')">✕</button>` : '';
    return `<div class="subcard row" style="gap:10px;"><div style="min-width:0;flex:1;"><div class="row-l" style="flex-wrap:nowrap;gap:6px;">${dot}<strong style="font-size:13px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(b.title)}</strong>${b.tag?`<span class="pill upd" style="font-size:10px;">${esc(b.tag)}</span>`:''}</div><div class="sub" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-family:ui-monospace,monospace;font-size:11px;">${esc(b.url)}</div>${meta?meta:''}</div><div class="row-l" style="flex-wrap:nowrap;gap:5px;flex-shrink:0;"><a class="btn" style="padding:5px 10px;font-size:11.5px;white-space:nowrap;" href="${esc(b.url)}" target="_blank" rel="noopener">Open ↗</a>${delBtn}</div></div>`;
  }).join('');
}
function toggleBmForm() { document.getElementById('bmForm').classList.toggle('hidden'); }
async function addBookmark() {
  const title = document.getElementById('bmTitle').value.trim(), url = document.getElementById('bmUrl').value.trim(), tag = document.getElementById('bmTag').value.trim();
  if (!title || !url) return;
  const res = await api('/api/bookmarks', { method:'POST', body:JSON.stringify({ bookmarks:[...bookmarks, { id:'bm_'+Date.now(), title, url, tag }] }) });
  bookmarks = res.bookmarks || bookmarks;
  document.getElementById('bmTitle').value=''; document.getElementById('bmUrl').value=''; document.getElementById('bmTag').value='';
  document.getElementById('bmForm').classList.add('hidden');
  renderBookmarks();
}
async function delBookmark(id) {
  const res = await api('/api/bookmarks', { method:'POST', body:JSON.stringify({ bookmarks:bookmarks.filter(b => b.id !== id) }) });
  bookmarks = res.bookmarks || [];
  renderBookmarks();
}
function setSvcFilter(f, el) {
  svcFilter = f;
  document.querySelectorAll('#tab-services .chip').forEach(c => c.classList.remove('active'));
  if (el) el.classList.add('active');
  renderServices();
}
function toggleStack(proj) {
  if (collapsedStacks.has(proj)) collapsedStacks.delete(proj); else collapsedStacks.add(proj);
  renderServices();
}
async function stackAct(proj, act) {
  if (!snap) return;
  const members = snap.services.filter(s => s.composeProject === proj);
  if (act === 'update') {
    for (const m of members.filter(x => x.availableUpdateVersion)) await api(`/api/services/${encodeURIComponent(m.id)}/update/start`, { method:'POST' }).catch(()=>{});
  } else {
    await Promise.all(members.map(m => api(`/api/services/${encodeURIComponent(m.id)}/${act}`, { method:'POST' }).catch(()=>{})));
  }
  await refreshAll();
}
const SVC_ICON_SLUGS = [
  ['jellyseerr','jellyseerr'],['overseerr','overseerr'],['jellyfin','jellyfin'],
  ['qbittorrent','qbittorrent'],['prowlarr','prowlarr'],['sonarr','sonarr'],
  ['radarr','radarr'],['bazarr','bazarr'],['lidarr','lidarr'],['tautulli','tautulli'],
  ['pi-hole','pi-hole'],['pihole','pi-hole'],['adguard','adguard-home'],
  ['nginx-proxy','nginx-proxy-manager'],['npm','nginx-proxy-manager'],['nginx','nginx'],
  ['mariadb','mariadb'],['mysql','mysql'],['postgres','postgresql'],['redis','redis'],
  ['mongodb','mongodb'],['uptime-kuma','uptime-kuma'],['kuma','uptime-kuma'],
  ['portainer','portainer'],['grafana','grafana'],['prometheus','prometheus'],
  ['nextcloud','nextcloud'],['immich','immich'],['homeassistant','home-assistant'],
  ['home-assistant','home-assistant'],['vaultwarden','vaultwarden'],['syncthing','syncthing'],
  ['plex','plex'],['emby','emby'],['navidrome','navidrome'],['caddy','caddy'],
  ['traefik','traefik'],['wireguard','wireguard'],['tailscale','tailscale'],
  ['cloudflared','cloudflare'],['homepage','homepage'],['watchtower','watchtower'],
  ['dozzle','dozzle'],['freshrss','freshrss']
];
const SVC_BRAND_COLORS = {
  jellyfin:'#8B5CF6',sonarr:'#0EA5E9',radarr:'#F59E0B',prowlarr:'#F97316',
  'pi-hole':'#EF4444',qbittorrent:'#3B82F6',nginx:'#10B981','nginx-proxy-manager':'#06B6D4',
  mariadb:'#F59E0B',redis:'#DC2626','uptime-kuma':'#10B981',plex:'#EAB308'
};
function svcBadgeHtml(s) {
  const key = ((s.name||'') + ' ' + (s.image||'')).toLowerCase();
  const initials = esc((s.name||'??').slice(0,2).toUpperCase());
  const hit = SVC_ICON_SLUGS.find(([k]) => key.includes(k));
  const slug = hit ? hit[1] : '';
  const tint = SVC_BRAND_COLORS[slug] || (s.status === 'RUNNING' ? '#10B981' : '#EF4444');
  const style = `border-color:${tint}55;background:${tint}1A;color:${tint};`;
  if (!slug) return `<div class="app-badge" style="${style}">${initials}</div>`;
  const url = `https://cdn.jsdelivr.net/gh/homarr-labs/dashboard-icons/svg/${slug}.svg`;
  return `<div class="app-badge" style="${style}"><img src="${url}" alt="" loading="lazy" onerror="this.remove();this.parentNode.textContent='${initials}';" /></div>`;
}
function renderSvcCard(s, host) {
  const run = s.status === 'RUNNING';
  const webUrl = (run && s.port) ? `http://${host}:${s.port}` : '';
  const initials = esc((s.name || '?').slice(0,2).toUpperCase());
  const cpuBar = Math.min(100, Math.round(s.cpuPercent * 2));
  const memLimit = Number(s.memoryLimitMb || 0);
  return `<div class="glass svc">
    <div class="row">
      <div class="row-l" style="min-width:0;flex-wrap:nowrap;">
        ${svcBadgeHtml(s)}
        <div style="min-width:0;"><strong style="font-size:14.5px;">${esc(s.name)}</strong><div class="sub" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;max-width:190px;">${esc(s.currentVersion||'latest')} • ${esc(s.uptime)}${s.composeProject?` • <span style="color:var(--dim);">${esc(s.composeProject)}</span>`:''}</div></div>
      </div>
      <span class="pill ${run?'run':'stop'}">${s.status}</span>
    </div>
    <div>
      <div class="row"><span class="sub">CPU ${s.cpuPercent.toFixed(1)}%</span><span class="sub">${s.memoryMb} MB${memLimit>0?' / '+memLimit+' MB':''}</span></div>
      <div class="bar-track" style="height:5px;"><div class="bar-fill" style="width:${cpuBar}%;background:${run?'#10B981':'#EF4444'};"></div></div>
    </div>
    <div class="row-l">
      ${s.availableUpdateVersion ? `<span class="pill upd">↑ ${esc(s.availableUpdateVersion)}</span>` : ''}
      ${s.crashLoop ? `<span class="pill stop">Crash Loop (${s.restartCount||0}×)</span>` : ''}
      ${s.oomKilled ? `<span class="pill stop">OOMKilled</span>` : ''}
      ${run && memLimit === 0 ? `<span class="pill warn">Unlimited RAM</span>` : ''}
    </div>
    <div class="svc-actions">
      ${run ? `<button class="btn ghost" onclick="svcAct('${esc(s.id)}','pause')">Pause</button><button class="btn red" onclick="svcAct('${esc(s.id)}','stop')">Stop</button>` : `<button class="btn green" onclick="svcAct('${esc(s.id)}','start')">Start</button>`}
      <button class="btn ghost" title="Restart" onclick="svcAct('${esc(s.id)}','restart')">↻</button>
      <button class="btn ghost" onclick="openLimitsModal('${esc(s.id)}','${esc(s.name)}',${memLimit},'${esc(s.restartPolicy||'unless-stopped')}')">Limits</button>
      ${!run || s.crashLoop ? `<button class="btn" onclick="svcAct('${esc(s.id)}','rollback')">Rollback</button>` : ''}
      ${s.availableUpdateVersion ? `<button class="btn green" onclick="svcAct('${esc(s.id)}','update/start')">Update</button>` : ''}
      ${s.composeProject ? `<button class="btn" onclick="viewYaml('${esc(s.composeProject)}')">YAML</button>` : ''}
      ${webUrl ? `<a class="btn green" href="${esc(webUrl)}" target="_blank" rel="noopener">UI ↗</a>` : ''}
    </div>
  </div>`;
}
function renderServices() {
  if (!snap) return;
  const q = (document.getElementById('svcSearch').value || '').toLowerCase();
  const host = window.location.hostname;
  const svcs = snap.services.filter(s => {
    if (q && !(s.name.toLowerCase().includes(q) || s.image.toLowerCase().includes(q) || (s.composeProject||'').toLowerCase().includes(q))) return false;
    if (svcFilter === 'running') return s.status === 'RUNNING';
    if (svcFilter === 'stopped') return s.status !== 'RUNNING';
    if (svcFilter === 'updates') return Boolean(s.availableUpdateVersion);
    return true;
  });
  if (!svcs.length) { document.getElementById('svcList').innerHTML = '<div class="sub">No matching containers.</div>'; return; }
  // Single flat unified grid — no grouping/splitting stack banners
  const sorted = [...svcs].sort((a, b) => {
    const ua = a.availableUpdateVersion ? 0 : 1, ub = b.availableUpdateVersion ? 0 : 1;
    if (ua !== ub) return ua - ub;
    const ra = a.status === 'RUNNING' ? 0 : 1, rb = b.status === 'RUNNING' ? 0 : 1;
    if (ra !== rb) return ra - rb;
    return (a.name || '').localeCompare(b.name || '');
  });
  document.getElementById('svcList').innerHTML = `<div class="svc-grid">${sorted.map(s => renderSvcCard(s, host)).join('')}</div>`;
}
async function svcAct(id, act) { await api(`/api/services/${encodeURIComponent(id)}/${act}`, { method:'POST' }); await refreshAll(); }
async function checkUpdates() { await api('/api/docker/check-updates', { method:'POST' }); await refreshAll(); }
function renderLogChips() {
  if (!snap) return;
  if (selectedLogSvcs.size === 0 && snap.services.length) snap.services.filter(s=>s.status==='RUNNING').slice(0,2).forEach(s=>selectedLogSvcs.add(s.id));
  document.getElementById('logChips').innerHTML = snap.services.map(s => `<button class="chip ${selectedLogSvcs.has(s.id)?'active':''}" onclick="toggleLogSvc('${esc(s.id)}')">${esc(s.name)}</button>`).join('');
}
function toggleLogSvc(id) { if (selectedLogSvcs.has(id)) selectedLogSvcs.delete(id); else selectedLogSvcs.add(id); renderLogChips(); fetchMultiLogs(); }
async function fetchMultiLogs() {
  const ids = Array.from(selectedLogSvcs);
  if (!ids.length) { logLines = []; renderMultiLogs(); return; }
  const results = await Promise.all(ids.map(id => api(`/api/services/${encodeURIComponent(id)}/logs?tail=80`).then(r => ({id, lines:r.logs||r.lines||[]})).catch(()=>({id,lines:[]}))));
  logLines = [];
  results.forEach(r => r.lines.forEach(l => logLines.push(`[${r.id}] ${stripAnsi(l)}`)));
  renderMultiLogs();
}
function syncLogTail() {
  if (logTailTimer) { clearInterval(logTailTimer); logTailTimer = null; }
  const btn = document.getElementById('logTailBtn');
  if (logTailOn) { btn.textContent = 'Live'; btn.className = 'btn green'; if (!document.getElementById('tab-logs').classList.contains('hidden')) logTailTimer = setInterval(fetchMultiLogs, 3500); }
  else { btn.textContent = 'Paused'; btn.className = 'btn ghost'; }
}
function toggleLogTail() { logTailOn = !logTailOn; syncLogTail(); }
function toggleLogWrap() { logWrapOn = !logWrapOn; document.getElementById('logWrapBtn').textContent = logWrapOn ? 'Wrap: On' : 'Wrap: Off'; document.getElementById('multiLogsBox').classList.toggle('nowrap', !logWrapOn); }
function downloadMultiLogs() {
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([(lastFilteredLogs||[]).join('\n')], { type:'text/plain;charset=utf-8' }));
  a.download = `nodevigil-logs-${new Date().toISOString().slice(0,19).replace(/[:T]/g,'-')}.txt`;
  a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 1500);
}
function renderMultiLogs() {
  const q = (document.getElementById('logSearch').value || '').toLowerCase(), lvl = document.getElementById('logLevel').value;
  const filtered = logLines.filter(l => {
    const low = l.toLowerCase();
    if (q && !low.includes(q)) return false;
    if (lvl === 'err') return low.includes('err') || low.includes('fail') || low.includes('fatal');
    if (lvl === 'warn') return low.includes('warn') || low.includes('err') || low.includes('fail');
    return true;
  });
  lastFilteredLogs = filtered;
  document.getElementById('multiLogsBox').innerHTML = filtered.map(l => {
    const low = l.toLowerCase();
    return `<div class="${(low.includes('err')||low.includes('fail'))?'err':(low.includes('warn')?'warn':'')}">${esc(l)}</div>`;
  }).join('') || 'No matching log lines.';
}
async function viewYaml(proj) { curComposeProj = proj; await switchComposeMode('yaml'); openModal('yamlModal'); }
async function switchComposeMode(mode) {
  curComposeMode = mode; document.getElementById('yamlMsg').textContent = 'Loading...';
  document.getElementById('yamlApplyBtn').style.display = mode === 'yaml' ? '' : 'none';
  const ep = mode === 'yaml' ? `/api/stacks/${encodeURIComponent(curComposeProj)}/compose` : `/api/stacks/${encodeURIComponent(curComposeProj)}/env`;
  const res = await api(ep).catch(e => ({error:e.message}));
  document.getElementById('yamlTitle').textContent = `${curComposeProj} • ${mode==='yaml'?'compose.yaml':'.env'}`;
  document.getElementById('yamlEditor').value = res.content || res.yaml || '';
  document.getElementById('yamlMsg').textContent = res.error || res.path || '';
}
async function saveComposeEdit(apply) {
  document.getElementById('yamlMsg').textContent = 'Saving...';
  try {
    const ep = curComposeMode === 'yaml' ? `/api/stacks/${encodeURIComponent(curComposeProj)}/compose` : `/api/stacks/${encodeURIComponent(curComposeProj)}/env`;
    const body = curComposeMode === 'yaml' ? { content:document.getElementById('yamlEditor').value, apply } : { content:document.getElementById('yamlEditor').value };
    const res = await api(ep, { method:'POST', body:JSON.stringify(body) });
    document.getElementById('yamlMsg').textContent = res.message || 'Saved!';
    if (apply) await refreshAll();
  } catch (e) { document.getElementById('yamlMsg').textContent = 'Error: '+e.message; }
}
function openDeployModal() {
  document.getElementById('deployProj').value = '';
  document.getElementById('deployYaml').value = "services:\n  app:\n    image: louislam/uptime-kuma:2\n    restart: unless-stopped\n    ports:\n      - \"3001:3001\"\n    volumes:\n      - \"./data:/app/data\"\n";
  document.getElementById('deployMsg').textContent = 'Requires ALLOW_STACK_DEPLOY=true';
  openModal('deployModal');
}
async function submitDeployStack() {
  const project = document.getElementById('deployProj').value.trim(), content = document.getElementById('deployYaml').value;
  if (!project) return;
  document.getElementById('deployMsg').textContent = 'Deploying...';
  try {
    const res = await api('/api/stacks/deploy', { method:'POST', body:JSON.stringify({ project, content }) });
    document.getElementById('deployMsg').textContent = res.message || 'Deployed!';
    await refreshAll();
  } catch (e) { document.getElementById('deployMsg').textContent = 'Error: '+e.message; }
}
async function fetchHost() {
  const [sm, pr, sysd, ts] = await Promise.all([
    api('/api/host/smart').catch(()=>({drives:[]})),
    api('/api/host/processes').catch(()=>({processes:[]})),
    api('/api/host/systemd').catch(()=>({units:[]})),
    api('/api/tailscale').catch(()=>({installed:false,peers:[]}))
  ]);
  document.getElementById('smartList').innerHTML = (sm.drives||[]).map(d => {
    const ok = String(d.health||'').toUpperCase() === 'PASSED';
    const meta = [d.size, d.model, d.tempC!=null ? Math.round(d.tempC)+'°C' : '', d.powerOnHours!=null ? Number(d.powerOnHours).toLocaleString()+'h' : ''].filter(Boolean).join(' • ');
    return `<div class="hair-row row" style="padding:9px 0;border-bottom:1px solid rgba(148,163,184,.08);"><div style="min-width:0;"><strong style="font-size:13px;">${esc(d.device)}</strong><div class="sub">${esc(meta)}</div></div><span class="pill ${ok?'run':'warn'}">${esc(d.health)}</span></div>`;
  }).join('') || 'No SMART drives reported.';
  document.getElementById('procList').innerHTML = (pr.processes||[]).slice(0,10).map(p => {
    const name = p.command || p.name || 'unknown';
    const cpu = Number(p.cpuPercent||0), mem = Number(p.memoryPercent||0);
    return `<div class="proc-row"><div style="min-width:0;"><strong style="font-size:12.5px;display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(name)}</strong><span class="sub" style="font-family:ui-monospace,monospace;font-size:11px;">PID ${p.pid}</span></div><div class="proc-bars"><div><div class="row" style="font-size:10.5px;"><span class="sub">CPU</span><span style="color:var(--cyan);font-weight:600;">${cpu.toFixed(1)}%</span></div><div class="bar-track" style="height:4px;margin-top:3px;"><div class="bar-fill" style="width:${Math.min(100,cpu)}%;background:var(--cyan);"></div></div></div><div><div class="row" style="font-size:10.5px;"><span class="sub">MEM</span><span style="color:var(--indigo);font-weight:600;">${mem.toFixed(1)}%</span></div><div class="bar-track" style="height:4px;margin-top:3px;"><div class="bar-fill" style="width:${Math.min(100,mem)}%;background:var(--indigo);"></div></div></div></div></div>`;
  }).join('') || 'No processes.';
  document.getElementById('systemdList').innerHTML = (sysd.units||[]).slice(0,14).map(u => {
    const isUp = u.activeState === 'active';
    return `<div class="row" style="padding:7px 0;border-bottom:1px solid rgba(148,163,184,.08);"><div class="row-l"><span class="dot" style="width:7px;height:7px;background:${isUp?'var(--green)':'var(--red)'};"></span><strong>${esc(u.unit)}</strong><span class="sub">${esc(u.activeState)}</span></div><button class="btn ghost" style="padding:3px 9px;font-size:11px;" onclick="api('/api/host/systemd/${encodeURIComponent(u.unit)}/restart',{method:'POST'}).then(fetchHost)">↻ Restart</button></div>`;
  }).join('') || 'No systemd units.';
  document.getElementById('tsList').innerHTML = ts.installed
    ? (`<div class="sub" style="margin-bottom:8px;">This node: <strong style="color:var(--text);font-family:ui-monospace,monospace;">${esc(ts.selfIp||'?')}</strong> ${ts.selfDns?`• ${esc(ts.selfDns)}`:''}</div>` + ((ts.peers||[]).map(p => `<div class="row" style="padding:6px 0;border-bottom:1px solid rgba(148,163,184,.08);"><div class="row-l" style="min-width:0;flex-wrap:nowrap;"><span class="dot" style="width:7px;height:7px;background:${p.online?'var(--green)':'var(--dim)'};"></span><strong>${esc(p.name)}</strong><span class="sub" style="font-family:ui-monospace,monospace;font-size:11px;">${esc(p.ip)}</span></div><span class="sub" style="color:${p.relay?'var(--muted)':'var(--green)'};">${p.relay?'DERP '+esc(p.relay):'Direct'}</span></div>`).join('') || 'No peers.'))
    : 'Tailscale not installed or not running.';
}
async function scanTopDisk() {
  const btn = document.getElementById('diskScanBtn'); btn.textContent = 'Scanning...'; btn.disabled = true;
  try {
    const res = await api('/api/host/disk-usage'); const folders = res.folders || [];
    const maxMb = Math.max(1, ...folders.map(f => Number(f.sizeMb||0)));
    document.getElementById('diskUsageList').innerHTML = folders.map(f => {
      const mb = Number(f.sizeMb||0), label = mb >= 1024 ? (mb/1024).toFixed(1)+' GB' : mb+' MB';
      return `<div style="margin:7px 0;"><div class="row"><strong style="color:var(--text);">${esc(f.path)}</strong><span>${label}</span></div><div class="bar-track" style="height:6px;"><div class="bar-fill" style="width:${Math.round((mb/maxMb)*100)}%;background:var(--cyan);"></div></div></div>`;
    }).join('') || 'No readable folders found.';
  } catch (e) { document.getElementById('diskUsageList').textContent = 'Error: '+e.message; }
  finally { btn.textContent = 'Scan Folders'; btn.disabled = false; }
}
async function openBackupsModal() {
  openModal('backupsModal'); document.getElementById('backupsMeta').textContent = 'Loading...';
  try {
    const res = await api('/api/backups'); const list = res.backups || [];
    document.getElementById('backupsMeta').textContent = `${list.length} snapshot(s) • Total ${Number(res.totalSizeMb||0).toFixed(2)} MB`;
    document.getElementById('backupsList').innerHTML = list.map(b => `<div class="subcard row"><div style="min-width:0;"><strong>${esc(b.serviceId)}</strong><div class="sub">${esc(b.filename)} • ${Number(b.sizeMb||0).toFixed(2)} MB</div></div><button class="btn red" onclick="deleteBackupFile('${esc(b.filename)}')">Delete</button></div>`).join('') || '<div class="sub">No backups yet.</div>';
  } catch (e) { document.getElementById('backupsMeta').textContent = 'Error: '+e.message; }
}
async function runPinnedBackups() {
  try { const res = await api('/api/backups/run-pinned', { method:'POST' }); document.getElementById('backupsMeta').textContent = res.message || 'Started.'; setTimeout(openBackupsModal, 2500); }
  catch (e) { document.getElementById('backupsMeta').textContent = 'Error: '+e.message; }
}
async function deleteBackupFile(filename) {
  if (!confirm(`Delete backup ${filename}?`)) return;
  try { await api('/api/backups/delete', { method:'POST', body:JSON.stringify({ filename }) }); openBackupsModal(); }
  catch (e) { document.getElementById('backupsMeta').textContent = 'Error: '+e.message; }
}
async function openWebhookModal() {
  openModal('webhookModal'); document.getElementById('whMsg').textContent = 'Loading...';
  try {
    const cfg = await api('/api/webhooks/config');
    document.getElementById('whUrl').value = cfg.webhookUrl || '';
    document.getElementById('whCpu').value = cfg.cpuThreshold ?? 92;
    document.getElementById('whMem').value = cfg.memThreshold ?? 92;
    document.getElementById('whDisk').value = cfg.diskThreshold ?? 90;
    document.getElementById('whUpd').checked = Boolean(cfg.notifyUpdates);
    document.getElementById('whBak').checked = cfg.notifyBackupFailure !== false;
    document.getElementById('whMsg').textContent = '';
  } catch (e) { document.getElementById('whMsg').textContent = 'Error: '+e.message; }
}
async function saveWebhookCfg() {
  document.getElementById('whMsg').textContent = 'Saving...';
  try {
    await api('/api/webhooks/config', { method:'POST', body:JSON.stringify({
      webhookUrl:document.getElementById('whUrl').value.trim(),
      cpuThreshold:parseInt(document.getElementById('whCpu').value||'92',10),
      memThreshold:parseInt(document.getElementById('whMem').value||'92',10),
      diskThreshold:parseInt(document.getElementById('whDisk').value||'90',10),
      notifyUpdates:document.getElementById('whUpd').checked,
      notifyBackupFailure:document.getElementById('whBak').checked
    })});
    document.getElementById('whMsg').textContent = 'Saved!';
  } catch (e) { document.getElementById('whMsg').textContent = 'Error: '+e.message; }
}
async function testWebhookCfg() {
  document.getElementById('whMsg').textContent = 'Sending test...';
  try { const res = await api('/api/webhooks/test', { method:'POST', body:JSON.stringify({ webhookUrl:document.getElementById('whUrl').value.trim() }) }); document.getElementById('whMsg').textContent = res.message || 'Test sent!'; }
  catch (e) { document.getElementById('whMsg').textContent = 'Error: '+e.message; }
}
function openLimitsModal(id, name, memMb, rp) {
  curLimitsSvcId = id; document.getElementById('limTitle').textContent = `Limits • ${name}`;
  document.getElementById('limMem').value = memMb > 0 ? memMb : '';
  document.getElementById('limRestart').value = rp || 'unless-stopped';
  document.getElementById('limMsg').textContent = '';
  openModal('limitsModal');
}
async function saveLimits() {
  document.getElementById('limMsg').textContent = 'Applying...';
  const raw = document.getElementById('limMem').value.trim(), memMb = raw === '' ? null : parseInt(raw, 10);
  try { const res = await api(`/api/services/${encodeURIComponent(curLimitsSvcId)}/limits`, { method:'POST', body:JSON.stringify({ memoryLimitMb:memMb, restartPolicy:document.getElementById('limRestart').value }) }); document.getElementById('limMsg').textContent = res.message || 'Updated!'; await refreshAll(); }
  catch (e) { document.getElementById('limMsg').textContent = 'Error: '+e.message; }
}
async function openKumaModal() {
  openModal('kumaModal'); document.getElementById('kumaMsg').textContent = 'Loading...';
  try {
    const cfg = await api('/api/kuma/config');
    document.getElementById('kumaUrl').value = cfg.kumaUrl||'';
    document.getElementById('kumaSlug').value = cfg.kumaSlug||'default';
    document.getElementById('kumaApiKey').value = '';
    document.getElementById('kumaMsg').textContent = cfg.hasApiKey ? 'API key saved (leave blank to keep)' : '';
  } catch (e) { document.getElementById('kumaMsg').textContent = 'Error: '+e.message; }
}
async function saveKumaCfg() {
  document.getElementById('kumaMsg').textContent = 'Saving...';
  const body = { kumaUrl:document.getElementById('kumaUrl').value.trim(), kumaSlug:document.getElementById('kumaSlug').value.trim()||'default' };
  const key = document.getElementById('kumaApiKey').value.trim();
  if (key) body.kumaApiKey = key;
  try { await api('/api/kuma/config', { method:'POST', body:JSON.stringify(body) }); document.getElementById('kumaMsg').textContent = 'Saved!'; await refreshAll(); }
  catch (e) { document.getElementById('kumaMsg').textContent = 'Error: '+e.message; }
}
async function clearKumaCfg() {
  try { await api('/api/kuma/config', { method:'POST', body:JSON.stringify({ kumaUrl:'', kumaSlug:'default', kumaApiKey:'' }) }); document.getElementById('kumaMsg').textContent = 'Cleared'; await refreshAll(); }
  catch (e) { document.getElementById('kumaMsg').textContent = 'Error: '+e.message; }
}
let curLanSource = 'off', curDeviceKey = '';
function selectLanSource(src) {
  curLanSource = src;
  document.getElementById('lanSrcNtopBtn').classList.toggle('active', src==='ntopng');
  document.getElementById('lanSrcKernelBtn').classList.toggle('active', src==='kernel');
  document.getElementById('lanSrcOffBtn').classList.toggle('active', src==='off');
  document.getElementById('lanNtopFields').classList.toggle('hidden', src!=='ntopng');
  document.getElementById('lanKernelFields').classList.toggle('hidden', src!=='kernel');
  document.getElementById('lanOffFields').classList.toggle('hidden', src!=='off');
}
async function openNtopngModal() {
  openModal('ntopngModal'); document.getElementById('ntopMsg').textContent = 'Loading...';
  try {
    const cfg = await api('/api/ntopng/config');
    selectLanSource(cfg.lanSource || (cfg.ntopngUrl ? 'ntopng' : 'off'));
    document.getElementById('ntopUrl').value = cfg.ntopngUrl||'';
    document.getElementById('ntopIfid').value = cfg.ifid != null ? cfg.ifid : 0;
    document.getElementById('ntopToken').value = '';
    document.getElementById('ntopUser').value = cfg.ntopngUser||'';
    document.getElementById('ntopPass').value = '';
    document.getElementById('kernelIfaceIn').value = cfg.kernelIface||'';
    document.getElementById('kernelIfaceIn').placeholder = cfg.defaultIface || 'eno1';
    document.getElementById('kernelCapPills').innerHTML =
      `<span class="pill ${cfg.kernelIpForward?'run':'stop'}">ip_forward ${cfg.kernelIpForward?'On':'Off'}</span>` +
      `<span class="pill ${cfg.kernelIptablesOk?'run':'stop'}">iptables ${cfg.kernelIptablesOk?'Ready':'Needs CAP_NET_ADMIN'}</span>`;
    document.getElementById('ntopMsg').textContent = cfg.lanSource==='ntopng' && cfg.hasToken ? 'API token saved (leave blank to keep)' : '';
  } catch (e) { document.getElementById('ntopMsg').textContent = 'Error: '+e.message; }
}
async function saveNtopngCfg() {
  document.getElementById('ntopMsg').textContent = 'Saving...';
  const body = {
    lanSource: curLanSource,
    kernelIface: document.getElementById('kernelIfaceIn').value.trim(),
    ntopngUrl: document.getElementById('ntopUrl').value.trim(),
    ifid: parseInt(document.getElementById('ntopIfid').value||'0',10)||0,
    ntopngUser: document.getElementById('ntopUser').value.trim()
  };
  const tok = document.getElementById('ntopToken').value.trim();
  const pwd = document.getElementById('ntopPass').value.trim();
  if (tok) body.ntopngToken = tok;
  if (pwd) body.ntopngPassword = pwd;
  try { await api('/api/ntopng/config', { method:'POST', body:JSON.stringify(body) }); document.getElementById('ntopMsg').textContent = 'Saved!'; await refreshAll(); }
  catch (e) { document.getElementById('ntopMsg').textContent = 'Error: '+e.message; }
}
async function clearNtopngCfg() {
  try { await api('/api/ntopng/config', { method:'POST', body:JSON.stringify({ lanSource:'off', kernelIface:'', ntopngUrl:'', ifid:0, ntopngToken:'', ntopngUser:'', ntopngPassword:'' }) }); selectLanSource('off'); document.getElementById('ntopMsg').textContent = 'Disabled'; await refreshAll(); }
  catch (e) { document.getElementById('ntopMsg').textContent = 'Error: '+e.message; }
}
async function openDeviceModal(key) {
  curDeviceKey = key;
  openModal('deviceModal');
  document.getElementById('devHistMsg').textContent = 'Loading...';
  try {
    const h = await api('/api/network/devices/' + encodeURIComponent(key) + '/history?days=14');
    document.getElementById('devModalTitle').textContent = h.alias || h.hostname || h.ip || key;
    document.getElementById('devAliasIn').value = h.alias || '';
    const ls = h.lastSeenMs ? new Date(h.lastSeenMs).toLocaleTimeString([], { hour:'2-digit', minute:'2-digit', hour12:false }) : '—';
    const metaPill = 'display:inline-flex;align-items:center;font-family:ui-monospace,monospace;font-size:11px;line-height:1;padding:5px 9px;border-radius:8px;border:1px solid rgba(148,163,184,.16);background:rgba(15,23,42,.85);color:#CBD5E1;font-weight:500;';
    const seenPill = 'display:inline-flex;align-items:center;font-family:ui-monospace,monospace;font-size:11px;line-height:1;padding:5px 9px;border-radius:8px;border:1px solid rgba(16,185,129,.28);background:rgba(16,185,129,.12);color:#34D399;font-weight:500;';
    document.getElementById('devModalMeta').innerHTML =
      `<span style="${metaPill}">${esc(h.ip||'—')}</span>` +
      `<span style="${metaPill}">${esc(h.mac||'—')}</span>` +
      `<span style="${seenPill}">Seen ${esc(ls)}</span>`;
    const dailyGb = (h.daily||[]).map(d => ({ day:d.day, rxGb:Number(d.rxBytes||0)/1073741824, txGb:Number(d.txBytes||0)/1073741824 }));
    const slots = pad14Days(dailyGb);
    const todayB = (h.daily||[]).length ? (Number((h.daily[h.daily.length-1]||{}).rxBytes||0) + Number((h.daily[h.daily.length-1]||{}).txBytes||0)) : 0;
    const d7B = (h.daily||[]).slice(-7).reduce((s, d) => s + Number(d.rxBytes||0) + Number(d.txBytes||0), 0);
    const d14B = (h.daily||[]).slice(-14).reduce((s, d) => s + Number(d.rxBytes||0) + Number(d.txBytes||0), 0);
    document.getElementById('devKpiStrip').innerHTML =
      `<div class="kpi-tile"><span class="kpi-lbl">Today</span><span class="kpi-val" style="color:var(--cyan);font-size:15px;">${fmtDevBytes(todayB, true)}</span></div>` +
      `<div class="kpi-tile"><span class="kpi-lbl">7 Days</span><span class="kpi-val" style="font-size:15px;">${fmtDevBytes(d7B, true)}</span></div>` +
      `<div class="kpi-tile"><span class="kpi-lbl">14 Days</span><span class="kpi-val" style="font-size:15px;">${fmtDevBytes(d14B, true)}</span></div>`;
    document.getElementById('devHistBars').innerHTML = renderBarHtml(dailyGb);
    document.getElementById('devDayLabels').innerHTML = `<span>${esc(slots[0].day.slice(5))}</span><span>${esc(slots[slots.length-1].day.slice(5))}</span>`;
    document.getElementById('devHistMsg').textContent = (h.daily||[]).length ? '' : 'No daily history recorded yet.';
  } catch (e) { document.getElementById('devHistMsg').textContent = 'Error: '+e.message; }
}
async function saveDeviceAlias() {
  try {
    await api('/api/network/devices/' + encodeURIComponent(curDeviceKey) + '/alias', { method:'POST', body:JSON.stringify({ alias: document.getElementById('devAliasIn').value.trim() }) });
    await refreshAll();
    closeAllModals();
  } catch (e) { document.getElementById('devHistMsg').textContent = 'Error: '+e.message; }
}
async function openCapModal() {
  openModal('capModal'); document.getElementById('capMsg').textContent = '';
  const u = await api('/api/network/usage').catch(()=>({capGb:0,cycleStartDay:1}));
  document.getElementById('capGbIn').value = u.capGb > 0 ? u.capGb : '';
  document.getElementById('cycleDayIn').value = u.cycleStartDay || 1;
}
async function saveCapGb() {
  try {
    const cap = parseFloat(document.getElementById('capGbIn').value || '0') || 0;
    const csd = Math.max(1, Math.min(28, parseInt(document.getElementById('cycleDayIn').value || '1', 10) || 1));
    await api('/api/network/usage/config', { method:'POST', body:JSON.stringify({ capGb:cap, cycleStartDay:csd }) });
    document.getElementById('capMsg').textContent = 'Saved!';
    await refreshAll();
  }
  catch (e) { document.getElementById('capMsg').textContent = 'Error: '+e.message; }
}
async function downloadDiagLogs() {
  try {
    const res = await fetch('/api/diagnostics/logs', { headers:{ 'Authorization':'Bearer '+token } });
    if (!res.ok) throw new Error('HTTP '+res.status);
    const txt = await res.text();
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([txt], { type:'text/plain;charset=utf-8' }));
    a.download = `nodevigil-diagnostics-${new Date().toISOString().slice(0,10)}.log`;
    a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 1500);
  } catch (e) { alert('Failed to download diagnostics: ' + e.message); }
}
async function hostPower(action) {
  const warn = action === 'shutdown'
    ? 'Are you sure you want to SHUT DOWN the server? You will need Wake-on-LAN or physical power to turn it back on.'
    : 'Are you sure you want to REBOOT the server? Services will be briefly unavailable.';
  if (!confirm(warn)) return;
  try { const res = await api('/api/host/power', { method:'POST', body:JSON.stringify({ action }) }); document.getElementById('powerHint').textContent = res.message || `${action} scheduled.`; }
  catch (e) { document.getElementById('powerHint').textContent = 'Error: '+e.message; }
}
function esc(s) { return String(s||'').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])); }
applyOverviewOrder();
if (token) boot();
</script>
</body>
</html>
"""


class AgentHandler(BaseHTTPRequestHandler):
    def _send_json(self, code, payload):
        body = json.dumps(payload).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _send_html(self, code, html_text):
        body = html_text.encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def _authorized(self):
        if not API_TOKEN:
            if ALLOW_INSECURE_NO_AUTH and self.client_address and self.client_address[0] in ("127.0.0.1", "::1"):
                return True
            return False
        auth = self.headers.get("Authorization", "")
        return hmac.compare_digest(auth, f"Bearer {API_TOKEN}")

    def _require_auth(self):
        client_ip = self.client_address[0] if self.client_address else "unknown"
        allowed, retry_after = _check_auth_rate_limit(client_ip)
        if not allowed:
            self._audit("auth_rate_limited", f"retry_after={retry_after}s")
            body = json.dumps({"error": "Too many failed authentication attempts", "retryAfter": retry_after}).encode("utf-8")
            self.send_response(429)
            self.send_header("Content-Type", "application/json")
            self.send_header("Retry-After", str(retry_after))
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return False
        if not self._authorized():
            _record_auth_failure(client_ip)
            self._audit("auth_failed", self.path.split("?", 1)[0])
            self._send_json(401, {"error": "Unauthorized"})
            return False
        _clear_auth_failures(client_ip)
        return True

    def _audit(self, action, target="-"):
        client_ip = self.client_address[0] if self.client_address else "unknown"
        logger.info("AUDIT client=%s action=%s target=%s", client_ip, action, _redact_secrets(target))

    def do_GET(self):
        parsed = urlparse(self.path)
        path = parsed.path
        if path in ("/", "/web"):
            return self._send_html(200, _WEB_DASHBOARD_HTML)
        if path == "/manifest.json":
            return self._send_json(200, _WEB_MANIFEST_JSON)
        if path == "/icon.svg":
            body = _WEB_ICON_SVG.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "image/svg+xml")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "public, max-age=86400")
            self.end_headers()
            self.wfile.write(body)
            return
        if path == "/api/health":
            return self._send_json(200, {"ok": True, "agentVersion": AGENT_VERSION})
        if not self._require_auth():
            return

        if path == "/api/bookmarks":
            return self._send_json(200, {"bookmarks": _get_bookmarks()})

        if path == "/api/probes":
            return self._send_json(200, _get_probes_summary())

        if path == "/api/network/usage":
            return self._send_json(200, get_network_usage_summary())

        if path == "/api/kuma/config":
            return self._send_json(200, _get_kuma_config())

        if path == "/api/kuma/status":
            return self._send_json(200, _fetch_kuma_status())

        if path == "/api/ntopng/config":
            return self._send_json(200, _get_ntopng_config())

        if path == "/api/network/devices":
            return self._send_json(200, _fetch_ntopng_devices())

        m_dev_hist = re.match(r"^/api/network/devices/([^/]+)/history$", path)
        if m_dev_hist:
            from urllib.parse import unquote
            dk = unquote(m_dev_hist.group(1))
            try:
                days = int((qs.get("days") or ["14"])[0] or "14")
            except Exception:
                days = 14
            return self._send_json(200, _get_lan_device_history(dk, days=days))

        if path == "/api/diagnostics/logs":
            text = _get_diagnostic_logs().encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Disposition", 'attachment; filename="nodevigil-diagnostics.log"')
            self.send_header("Content-Length", str(len(text)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(text)
            return

        if path == "/api/backups":
            return self._send_json(200, _list_all_backups())

        if path == "/api/webhooks/config":
            return self._send_json(200, _get_webhook_config())

        if path == "/api/tailscale":
            return self._send_json(200, get_tailscale_status())

        if path == "/api/host/disk-usage":
            return self._send_json(200, get_top_disk_consumers())

        if path == "/api/host/gpu":
            return self._send_json(200, {"gpu": get_gpu_status()})

        if path == "/api/status":
            try:
                return self._send_json(200, get_cached_snapshot())
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/history":
            qs = parse_qs(parsed.query)
            range_key = qs.get("range", ["1h"])[0]
            try:
                return self._send_json(200, {
                    "range": range_key,
                    "samples": get_history_samples(range_key),
                })
            except Exception as e:
                logger.exception("Failed to fetch history")
                return self._send_json(500, {"error": str(e)})

        if path == "/api/events":
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.send_header("Cache-Control", "no-cache")
            self.send_header("Connection", "keep-alive")
            self.end_headers()
            last_seq = -1
            try:
                while True:
                    with _snapshot_cond:
                        if _snapshot_seq == last_seq or _cached_snapshot is None:
                            _snapshot_cond.wait(timeout=5.0)
                        seq = _snapshot_seq
                        snap = _cached_snapshot
                    if snap is not None and seq != last_seq:
                        last_seq = seq
                        payload = json.dumps(snap).encode("utf-8")
                        self.wfile.write(b"event: snapshot\ndata: " + payload + b"\n\n")
                        self.wfile.flush()
                    else:
                        self.wfile.write(b": keepalive\n\n")
                        self.wfile.flush()
            except (BrokenPipeError, ConnectionResetError, OSError):
                return
            return

        if path == "/api/host/processes":
            try:
                rc, out, err = run_cmd(
                    ["ps", "-eo", "pid,%cpu,%mem,comm", "--sort=-%cpu"],
                    timeout=5,
                )
                if rc != 0:
                    return self._send_json(500, {"error": err or "ps failed"})
                procs = _parse_ps_processes(out)
                return self._send_json(200, {"processes": procs})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/host/tools":
            try:
                _, df_out, _ = run_cmd(["df", "-h", "--output=source,size,used,avail,pcent,target"], timeout=5)
                _, free_out, _ = run_cmd(["free", "-h"], timeout=5)
                ts_rc, ts_out, ts_err = run_cmd(["tailscale", "status"], timeout=5)

                mem_used_mb, mem_total_mb, swap_used_mb, swap_total_mb = 0, 0, 0, 0
                try:
                    info = {}
                    with open("/proc/meminfo", "r", encoding="utf-8") as f:
                        for line in f:
                            k, v = line.split(":", 1)
                            info[k.strip()] = int(v.strip().split()[0])
                    mt = info.get("MemTotal", 0)
                    ma = info.get("MemAvailable", info.get("MemFree", 0))
                    st = info.get("SwapTotal", 0)
                    sf = info.get("SwapFree", 0)
                    mem_total_mb = mt // 1024
                    mem_used_mb = max(0, mt - ma) // 1024
                    swap_total_mb = st // 1024
                    swap_used_mb = max(0, st - sf) // 1024
                except Exception:
                    pass

                ts_online = ts_rc == 0
                ts_ip = ""
                ts_peers = []
                if ts_online and ts_out:
                    for idx, tline in enumerate(ts_out.splitlines()):
                        tparts = tline.split()
                        if len(tparts) >= 2 and re.match(r"^\d+\.\d+\.\d+\.\d+$", tparts[0]):
                            if idx == 0:
                                ts_ip = tparts[0]
                            else:
                                ts_peers.append(f"{tparts[1]} ({tparts[0]})")

                return self._send_json(200, {
                    "diskDf": df_out,
                    "memoryFree": free_out,
                    "tailscaleStatus": ts_out if ts_rc == 0 else (ts_err or "tailscale not available"),
                    "memUsedMb": mem_used_mb,
                    "memTotalMb": mem_total_mb,
                    "swapUsedMb": swap_used_mb,
                    "swapTotalMb": swap_total_mb,
                    "tailscaleOnline": ts_online,
                    "tailscaleIp": ts_ip,
                    "tailscalePeers": ts_peers[:8],
                })
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/docker/resources":
            try:
                return self._send_json(200, get_docker_resources())
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/disk-cleanup/preview":
            try:
                return self._send_json(200, get_disk_cleanup_preview())
            except Exception as e:
                logger.exception("Failed to build disk cleanup preview")
                return self._send_json(500, {"error": str(e)})

        if path == "/api/host/smart":
            try:
                return self._send_json(200, get_smart_health())
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/systemd":
            try:
                return self._send_json(200, get_systemd_services())
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_sys_logs = re.match(r"^/api/systemd/([^/]+)/logs$", path)
        if m_sys_logs:
            unit = m_sys_logs.group(1)
            qs = parse_qs(parsed.query)
            tail = min(300, max(10, int(qs.get("tail", ["100"])[0])))
            try:
                return self._send_json(200, {"logs": get_systemd_logs(unit, tail=tail)})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})


        m_stack_compose_get = re.match(r"^/api/stacks/([^/]+)/compose$", path)
        if m_stack_compose_get:
            project = m_stack_compose_get.group(1)
            try:
                return self._send_json(200, _get_compose_file(project))
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_stack_env_get = re.match(r"^/api/stacks/([^/]+)/env$", path)
        if m_stack_env_get:
            project = m_stack_env_get.group(1)
            try:
                return self._send_json(200, _get_compose_env_file(project))
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/jobs/latest":
            job = _get_latest_job()
            return self._send_json(200, {"job": job})

        if path == "/api/backups/schedule":
            return self._send_json(200, _get_backup_schedule())

        if path == "/api/ports/used":
            try:
                return self._send_json(200, {"ports": get_used_host_ports()})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_job_stream = re.match(r"^/api/jobs/([a-fA-F0-9]+)/stream$", path)
        if m_job_stream:
            job_id = m_job_stream.group(1)
            if not _get_job(job_id):
                return self._send_json(404, {"error": "Job not found"})
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.send_header("Cache-Control", "no-cache")
            self.send_header("Connection", "close")
            self.end_headers()
            last_ts = -1.0
            try:
                while True:
                    with _JOBS_COND:
                        job = _JOBS.get(job_id)
                        if not job:
                            break
                        if job["updatedAt"] == last_ts and job["status"] == "running":
                            _JOBS_COND.wait(timeout=15.0)
                            job = _JOBS.get(job_id)
                        snap = dict(job) if job else None
                    if not snap:
                        break
                    if snap["updatedAt"] != last_ts:
                        last_ts = snap["updatedAt"]
                        self.wfile.write(f"data: {json.dumps(snap)}\n\n".encode("utf-8"))
                        self.wfile.flush()
                    else:
                        self.wfile.write(b": keepalive\n\n")
                        self.wfile.flush()
                    if snap["status"] in ("done", "failed"):
                        break
            except (BrokenPipeError, ConnectionResetError, OSError):
                pass
            return

        m_job_get = re.match(r"^/api/jobs/([a-fA-F0-9]+)$", path)
        if m_job_get:
            job = _get_job(m_job_get.group(1))
            if not job:
                return self._send_json(404, {"error": "Job not found"})
            return self._send_json(200, job)

        m_backup_info = re.match(r"^/api/services/([^/]+)/backup-info$", path)
        if m_backup_info:
            service_id = m_backup_info.group(1)
            try:
                validate_service_id(service_id)
                return self._send_json(200, _get_service_backup_info(service_id))
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_backup_verify = re.match(r"^/api/services/([^/]+)/backup-verify$", path)
        if m_backup_verify:
            service_id = m_backup_verify.group(1)
            try:
                validate_service_id(service_id)
                backup_file = _safe_backup_path(service_id)
                ok, count, msg = _verify_service_backup_archive(backup_file)
                return self._send_json(200, {"verified": ok, "fileCount": count, "message": msg})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})


        m_inspect = re.match(r"^/api/services/([^/]+)/inspect$", path)
        if m_inspect:
            service_id = m_inspect.group(1)
            try:
                validate_service_id(service_id)
                return self._send_json(200, get_container_inspect(service_id))
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                logger.exception("Failed to inspect %s", service_id)
                return self._send_json(500, {"error": str(e)})

        m_log_stream = re.match(r"^/api/services/([^/]+)/logs/stream$", path)
        if m_log_stream:
            service_id = m_log_stream.group(1)
            qs = parse_qs(parsed.query)
            try:
                tail = min(200, max(10, int(qs.get("tail", ["80"])[0])))
            except ValueError:
                return self._send_json(400, {"error": "Invalid tail parameter"})
            try:
                validate_service_id(service_id)
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.send_header("Cache-Control", "no-cache")
            self.send_header("Connection", "keep-alive")
            self.end_headers()
            proc = None
            try:
                proc = subprocess.Popen(
                    ["docker", "logs", "-f", "--tail", str(tail), service_id],
                    stdout=subprocess.PIPE,
                    stderr=subprocess.STDOUT,
                    text=True,
                    encoding="utf-8",
                    errors="replace",
                    bufsize=1,
                )
                assert proc.stdout is not None
                for line in proc.stdout:
                    payload = json.dumps(_redact_secrets(line.rstrip("\r\n"))).encode("utf-8")
                    self.wfile.write(b"event: log\ndata: " + payload + b"\n\n")
                    self.wfile.flush()
            except (BrokenPipeError, ConnectionResetError, OSError):
                return
            finally:
                if proc is not None:
                    try:
                        proc.terminate()
                        proc.wait(timeout=2)
                    except Exception:
                        try:
                            proc.kill()
                        except Exception:
                            pass
            return

        m = re.match(r"^/api/services/([^/]+)/logs$", path)
        if m:
            service_id = m.group(1)
            qs = parse_qs(parsed.query)
            tail = min(500, max(10, int(qs.get("tail", ["150"])[0])))
            try:
                validate_service_id(service_id)
                return self._send_json(200, {"logs": get_logs(service_id, tail=tail)})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                logger.exception("Failed to read logs for %s", service_id)
                return self._send_json(500, {"error": str(e)})

        return self._send_json(404, {"error": "Not found"})

    def do_POST(self):
        if not self._require_auth():
            return
        parsed = urlparse(self.path)
        path = parsed.path
        qs = parse_qs(parsed.query)

        if READ_ONLY:
            self._audit("blocked_read_only", path)
            return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})

        if path == "/api/agent/rotate-token":
            try:
                self._audit("agent_rotate_token", "API_TOKEN")
                new_token = _rotate_agent_token()
                return self._send_json(200, {"token": new_token, "message": "Bearer token rotated"})
            except PermissionError:
                return self._send_json(403, {"error": "Permission denied writing agent.env. Rotate manually or grant write permission."})
            except FileNotFoundError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": f"Token rotation failed: {e}"})

        if path == "/api/agent/self-update":
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                raw_body = self.rfile.read(min(length, 4096)).decode("utf-8", errors="replace") if length > 0 else "{}"
                try:
                    req_data = json.loads(raw_body) if raw_body.strip() else {}
                except Exception:
                    req_data = {}
                env_channel = os.environ.get("AGENT_UPDATE_CHANNEL", "main").strip().lower()
                if env_channel not in ("main", "beta"):
                    env_channel = "main"
                req_channel = str(req_data.get("channel") or "").strip().lower() if isinstance(req_data, dict) else ""
                if req_channel and req_channel not in ("main", "beta"):
                    return self._send_json(400, {"error": "Invalid update channel; must be 'main' or 'beta'"})
                channel = req_channel or env_channel
                self._audit("agent_self_update", f"server_agent.py ({channel})")
                base_raw = f"https://raw.githubusercontent.com/MGS1994/nodevigil/{channel}/server-agent"
                raw_url = f"{base_raw}/server_agent.py"
                req = urllib.request.Request(raw_url, headers={"User-Agent": "server-monitor-agent", "Cache-Control": "no-cache", "Pragma": "no-cache"})
                with urllib.request.urlopen(req, timeout=20) as resp:
                    if resp.status != 200:
                        return self._send_json(502, {"error": f"GitHub download returned HTTP {resp.status}"})
                    new_code = resp.read()
                if len(new_code) < 1000:
                    return self._send_json(502, {"error": "Downloaded agent file is unexpectedly small"})
                if not ALLOW_UNSIGNED_AGENT_UPDATE:
                    sig_url = f"{base_raw}/server_agent.py.sig"
                    sig_req = urllib.request.Request(sig_url, headers={"User-Agent": "server-monitor-agent", "Cache-Control": "no-cache", "Pragma": "no-cache"})
                    with urllib.request.urlopen(sig_req, timeout=15) as sresp:
                        if sresp.status != 200:
                            return self._send_json(502, {"error": f"Signature download returned HTTP {sresp.status}"})
                        sig_b64 = sresp.read()
                    _verify_agent_update_signature(new_code, sig_b64)
                else:
                    logger.warning("ALLOW_UNSIGNED_AGENT_UPDATE=true: skipping signature verification")
                self_path = os.path.abspath(__file__)
                tmp_path = f"{self_path}.tmp"
                with open(tmp_path, "wb") as f:
                    f.write(new_code)
                py_compile.compile(tmp_path, doraise=True)
                bak_path = f"{self_path}.bak"
                if os.path.isfile(self_path):
                    shutil.copy2(self_path, bak_path)
                os.replace(tmp_path, self_path)
                os.chmod(self_path, 0o755)
                self._send_json(200, {"message": "Agent updated. Restarting..."})

                def _restart_self():
                    time.sleep(0.6)
                    if os.environ.get("INVOCATION_ID"):
                        os._exit(0)
                    os.execv(sys.executable, [sys.executable, self_path] + sys.argv[1:])

                threading.Thread(target=_restart_self, daemon=True).start()
                return
            except Exception as e:
                return self._send_json(500, {"error": f"Agent self-update failed: {e}"})

        if path == "/api/docker/prune":
            try:
                self._audit("docker_prune", "all_unused_images")
                rc, out, err = run_cmd(["docker", "image", "prune", "-a", "-f"], timeout=120)
                if rc != 0:
                    return self._send_json(500, {"error": err or "Prune failed"})
                snap = refresh_snapshot_cache()
                return self._send_json(200, {
                    "message": out or "Unused images pruned",
                    "dockerDiskSummary": snap["server"].get("dockerDiskSummary"),
                })
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/docker/check-updates":
            try:
                self._audit("docker_check_updates", "manual")
                with _update_check_lock:
                    _update_cache.clear()
                snap = refresh_snapshot_cache()
                updates = [
                    s["name"] for s in snap.get("services", [])
                    if s.get("availableUpdateVersion") and s.get("availableUpdateVersion") != s.get("currentVersion")
                ]
                msg = (
                    f"{len(updates)} update(s) found: {', '.join(updates)}"
                    if updates
                    else "All container images are up to date"
                )
                return self._send_json(200, {"message": msg, "updatesAvailable": len(updates)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/host/wake":
            try:
                length = int(self.headers.get("Content-Length", "0") or 0)
                raw_body = self.rfile.read(min(length, 8192)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                mac = (payload.get("mac") or "").strip()
                broadcast = (payload.get("broadcast") or "255.255.255.255").strip()
                port = int(payload.get("port") or 9)
                self._audit("host_wake", mac)
                send_wol_packet(mac, broadcast, port)
                return self._send_json(200, {"message": f"Wake-on-LAN magic packet sent to {mac}"})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/host/power":
            if READ_ONLY:
                return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})
            if not ALLOW_POWER:
                return self._send_json(403, {
                    "error": "Server power controls are disabled (set ALLOW_POWER=true in agent.env and restart nodevigil-agent)."
                })
            try:
                length = int(self.headers.get("Content-Length", "0") or 0)
                raw_body = self.rfile.read(min(length, 4096)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                action = str((payload or {}).get("action", "")).strip().lower()
                if action not in ("reboot", "shutdown"):
                    raise ValueError("Action must be 'reboot' or 'shutdown'")
                self._audit(f"host_{action}", socket.gethostname())
                try:
                    send_push_webhook(
                        f"NodeVigil: Server {action.title()}",
                        f"{socket.gethostname()} is executing {action} via NodeVigil."
                    )
                except Exception:
                    pass
                threading.Timer(1.5, _execute_host_power, args=(action,)).start()
                return self._send_json(202, {"message": f"Server {action} scheduled in ~2 seconds."})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})


        if path == "/api/host/quick-command":
            if DISABLE_EXEC:
                return self._send_json(403, {"error": "Command execution disabled by DISABLE_EXEC=true"})
            try:
                length = int(self.headers.get("Content-Length", "0") or 0)
                raw_body = self.rfile.read(min(length, 8192)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                cmd = (payload.get("command") or "").strip()
                if not cmd:
                    return self._send_json(400, {"error": "Empty command"})
                allow_shell = os.environ.get("ALLOW_HOST_SHELL", "false").lower() in ("1", "true", "yes")
                safe_presets = {
                    "uptime -p": ["uptime", "-p"],
                    "apt list --upgradable 2>/dev/null | head -n 25": ["apt", "list", "--upgradable"],
                    "tailscale status": ["tailscale", "status"],
                    "ss -tulpn | head -n 20": ["ss", "-tulpn"],
                    "df -hT": ["df", "-hT"],
                }
                self._audit("host_quick_command", cmd[:80])
                if cmd in safe_presets:
                    rc, out, err = run_cmd(safe_presets[cmd], timeout=25)
                    lines = (out or err or "(no output)").splitlines()[:25]
                    return self._send_json(200, {"exitCode": rc, "output": "\n".join(lines)})
                if not allow_shell:
                    return self._send_json(
                        403,
                        {"error": "Custom host shell commands require ALLOW_HOST_SHELL=true on the agent; only preset read-only actions are enabled."}
                    )
                proc = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=30)
                combined = ((proc.stdout or "") + ("\n" + proc.stderr if proc.stderr else "")).strip()
                return self._send_json(200, {"exitCode": proc.returncode, "output": combined or "(no output)"})
            except subprocess.TimeoutExpired:
                return self._send_json(504, {"error": "Command timed out (30s)"})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_sys_act = re.match(r"^/api/systemd/([^/]+)/(start|stop|restart)$", path)
        if m_sys_act:
            unit, action = m_sys_act.group(1), m_sys_act.group(2)
            try:
                self._audit(f"systemd_{action}", unit)
                msg = control_systemd_service(unit, action)
                return self._send_json(200, {"message": msg})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})


        if path == "/api/stacks/deploy/start":
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                if length <= 0 or length > 600_000:
                    return self._send_json(400, {"error": "Invalid compose payload size"})
                raw_body = self.rfile.read(length).decode("utf-8")
                payload = json.loads(raw_body)
                if not isinstance(payload, dict):
                    return self._send_json(400, {"error": "JSON object required"})
                project = str(payload.get("project", "") or "").strip()
                content = payload.get("content", "")
                if READ_ONLY:
                    return self._send_json(403, {"error": "Agent is in read-only mode"})
                if not ALLOW_STACK_DEPLOY:
                    return self._send_json(403, {"error": "Stack deployment is disabled by default (set ALLOW_STACK_DEPLOY=true to enable)"})
                if not project or project == "Standalone" or not re.match(r"^[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}$", project):
                    return self._send_json(400, {"error": "Invalid stack name (use 1-64 alphanumeric, dot, underscore, or hyphen characters)"})
                _validate_compose_security_policy(content)
                self._audit("stack_deploy_start", project)
                steps = ["Validate policy & YAML", "Pull images", "Start stack", "Verify containers"]
                job_id = _create_job("deploy", project, steps)

                def _run_deploy():
                    try:
                        res = _deploy_new_stack(
                            project,
                            content,
                            progress_cb=lambda st, det: _update_job(job_id, step=st, detail=det),
                        )
                        _update_job(job_id, step=3, status="done", detail=res.get("message", "Deployed"), message=res.get("message", "Deployed"))
                    except Exception as ex:
                        logger.exception("Async job %s failed", job_id)
                        _update_job(job_id, status="failed", detail=str(ex), error=str(ex))

                threading.Thread(target=_run_deploy, daemon=True).start()
                return self._send_json(202, {"jobId": job_id})
            except PermissionError as e:
                return self._send_json(403, {"error": str(e)})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})


        if path == "/api/stacks/deploy":
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                if length <= 0 or length > 600_000:
                    return self._send_json(400, {"error": "Invalid compose payload size"})
                raw_body = self.rfile.read(length).decode("utf-8")
                payload = json.loads(raw_body)
                if not isinstance(payload, dict):
                    return self._send_json(400, {"error": "JSON object required"})
                project = str(payload.get("project", "") or "").strip()
                content = payload.get("content", "")
                self._audit("stack_deploy", project)
                res = _deploy_new_stack(project, content)
                return self._send_json(200, res)
            except PermissionError as e:
                return self._send_json(403, {"error": str(e)})
            except FileExistsError as e:
                return self._send_json(409, {"error": str(e)})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})


        if path == "/api/backups/delete":
            if READ_ONLY:
                return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                raw_body = self.rfile.read(min(length, 8192)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                fname = _delete_backup_file(payload.get("filename", ""))
                self._audit("backup_delete", fname)
                return self._send_json(200, {"message": f"Deleted {fname}", **_list_all_backups()})
            except FileNotFoundError as e:
                return self._send_json(404, {"error": str(e)})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/backups/run-pinned":
            if READ_ONLY:
                return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})
            cfg = _get_backup_schedule()
            svcs = list(cfg.get("services") or [])
            if not svcs:
                return self._send_json(400, {"error": "No pinned services configured for backup"})
            threading.Thread(target=_run_scheduled_backups_worker, args=(svcs,), daemon=True).start()
            return self._send_json(202, {"message": f"Started backup for {len(svcs)} pinned service(s)"})

        if path == "/api/webhooks/config":
            if READ_ONLY:
                return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                raw_body = self.rfile.read(min(length, 16384)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                if not isinstance(payload, dict):
                    raise ValueError("Invalid JSON body")
                saved = _save_webhook_config(
                    webhook_url=payload.get("webhookUrl", ""),
                    cpu_thr=payload.get("cpuThreshold", 92),
                    mem_thr=payload.get("memThreshold", 92),
                    disk_thr=payload.get("diskThreshold", 90),
                    notify_updates=payload.get("notifyUpdates", False),
                    notify_backup_failure=payload.get("notifyBackupFailure", True),
                    notify_new_device=payload.get("notifyNewDevice", True),
                )
                self._audit("webhook_config_save", "manual")
                return self._send_json(200, saved)
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/webhooks/test":
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                payload = {}
                if length > 0:
                    raw_body = self.rfile.read(min(length, 16384)).decode("utf-8", errors="replace")
                    parsed = json.loads(raw_body or "{}")
                    if isinstance(parsed, dict):
                        payload = parsed
                custom_url = (payload.get("url") or "").strip() or None
                custom_type = (payload.get("type") or "").strip() or None
                self._audit("webhook_test", "manual")
                code = send_push_webhook(
                    f"NodeVigil ({socket.gethostname()})",
                    "Test webhook alert delivered successfully.",
                    priority="default",
                    webhook_url=custom_url,
                    webhook_type=custom_type,
                )
                return self._send_json(200, {"message": f"Webhook delivered (HTTP {code})"})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/backups/schedule":
            if READ_ONLY:
                return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                raw_body = self.rfile.read(min(length, 32768)).decode("utf-8", errors="replace") if length > 0 else "{}"
                parsed = json.loads(raw_body or "{}")
                if not isinstance(parsed, dict):
                    return self._send_json(400, {"error": "Invalid JSON payload"})
                saved = _save_backup_schedule(
                    enabled=bool(parsed.get("enabled", False)),
                    interval_hours=int(parsed.get("intervalHours", 24)),
                    services=parsed.get("services") or [],
                )
                self._audit("backup_schedule_update", f"enabled={saved['enabled']} count={len(saved['services'])}")
                return self._send_json(200, saved)
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/bookmarks":
            if READ_ONLY:
                return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                raw_body = self.rfile.read(min(length, 65536)).decode("utf-8", errors="replace") if length > 0 else "{}"
                parsed = json.loads(raw_body or "{}")
                items = parsed.get("bookmarks") if isinstance(parsed, dict) else None
                if not isinstance(items, list):
                    return self._send_json(400, {"error": "bookmarks list is required"})
                saved = _save_bookmarks(items)
                self._audit("bookmarks_update", f"count={len(saved)}")
                return self._send_json(200, {"bookmarks": saved})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/network/usage/config":
            if READ_ONLY:
                return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                raw_body = self.rfile.read(min(length, 4096)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                saved = _save_data_usage_cap(
                    payload.get("capGb", 0),
                    cycle_start_day=payload.get("cycleStartDay") if "cycleStartDay" in payload else None,
                )
                return self._send_json(200, saved)
            except Exception as e:
                return self._send_json(400, {"error": str(e)})

        if path == "/api/kuma/config":
            if READ_ONLY:
                return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                raw_body = self.rfile.read(min(length, 4096)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                saved = _save_kuma_config(
                    payload.get("kumaUrl", ""),
                    payload.get("kumaSlug", "default"),
                    kuma_api_key=payload.get("kumaApiKey") if "kumaApiKey" in payload else None,
                )
                return self._send_json(200, saved)
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_dev_alias = re.match(r"^/api/network/devices/([^/]+)/alias$", path)
        if m_dev_alias:
            if READ_ONLY:
                return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})
            try:
                from urllib.parse import unquote
                dk = unquote(m_dev_alias.group(1))
                length = int(self.headers.get("Content-Length", "0") or "0")
                raw_body = self.rfile.read(min(length, 2048)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                return self._send_json(200, _save_device_alias(dk, payload.get("alias", "")))
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/ntopng/config":
            if READ_ONLY:
                return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                raw_body = self.rfile.read(min(length, 4096)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                saved = _save_ntopng_config(
                    payload.get("ntopngUrl", ""),
                    ifid=payload.get("ifid", 0),
                    ntopng_token=payload.get("ntopngToken") if "ntopngToken" in payload else None,
                    ntopng_user=payload.get("ntopngUser") if "ntopngUser" in payload else None,
                    ntopng_password=payload.get("ntopngPassword") if "ntopngPassword" in payload else None,
                    lan_source=payload.get("lanSource") if "lanSource" in payload else None,
                    kernel_iface=payload.get("kernelIface") if "kernelIface" in payload else None,
                )
                return self._send_json(200, saved)
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_stack_env_post = re.match(r"^/api/stacks/([^/]+)/env$", path)
        if m_stack_env_post:
            project = m_stack_env_post.group(1)
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                if length <= 0 or length > 600_000:
                    return self._send_json(400, {"error": "Invalid .env payload size"})
                raw_body = self.rfile.read(length).decode("utf-8")
                payload = json.loads(raw_body)
                if not isinstance(payload, dict):
                    return self._send_json(400, {"error": "JSON object required"})
                content = payload.get("content", "")
                self._audit("stack_env_save", project)
                msg = _save_compose_env_file(project, content)
                return self._send_json(200, {"message": msg})
            except PermissionError as e:
                return self._send_json(403, {"error": str(e)})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_stack_compose_post = re.match(r"^/api/stacks/([^/]+)/compose$", path)
        if m_stack_compose_post:
            project = m_stack_compose_post.group(1)
            try:
                length = int(self.headers.get("Content-Length", "0") or "0")
                if length <= 0 or length > 600_000:
                    return self._send_json(400, {"error": "Invalid compose payload size"})
                raw_body = self.rfile.read(length).decode("utf-8")
                payload = json.loads(raw_body)
                if not isinstance(payload, dict):
                    return self._send_json(400, {"error": "JSON object required"})
                content = payload.get("content", "")
                apply_changes = bool(payload.get("apply", False))
                self._audit("stack_compose_save", f"{project} apply={apply_changes}")
                msg = _save_compose_file(project, content, apply_changes=apply_changes)
                return self._send_json(200, {"message": msg})
            except PermissionError as e:
                return self._send_json(403, {"error": str(e)})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_stack = re.match(r"^/api/stacks/([^/]+)/(start|stop|restart|update)$", path)
        if m_stack:
            project, action = m_stack.group(1), m_stack.group(2)
            try:
                self._audit(f"stack_{action}", project)
                msg = control_compose_stack(project, action)
                refresh_snapshot_cache()
                return self._send_json(200, {"message": msg})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        if path == "/api/disk-cleanup/execute/start":
            try:
                length = int(self.headers.get("Content-Length", "0") or 0)
                raw_body = self.rfile.read(min(length, 65536)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                item_ids = payload.get("itemIds") or []
                if not isinstance(item_ids, list) or not item_ids:
                    return self._send_json(400, {"error": "No cleanup items selected"})
                clean_ids = [str(x) for x in item_ids]
                self._audit("disk_cleanup_start", ",".join(clean_ids))
                steps = ["Prepare cleanup", "Prune selected items", "Vacuum logs/backups", "Refresh disk metrics"]
                job_id = _create_job("cleanup", "Disk Cleanup", steps)

                def _run_cleanup():
                    try:
                        summaries = _execute_disk_cleanup_job(
                            clean_ids,
                            progress_cb=lambda st, det: _update_job(job_id, step=st, detail=det),
                        )
                        summary_msg = "\n".join(summaries) if summaries else "Cleanup complete"
                        _update_job(job_id, step=3, status="done", detail=summary_msg, message=summary_msg)
                    except Exception as ex:
                        logger.exception("Async job %s failed", job_id)
                        _update_job(job_id, status="failed", detail=str(ex), error=str(ex))

                threading.Thread(target=_run_cleanup, daemon=True).start()
                return self._send_json(202, {"jobId": job_id})
            except Exception as e:
                logger.exception("Disk cleanup start failed")
                return self._send_json(500, {"error": str(e)})

        if path == "/api/disk-cleanup/execute":
            try:
                length = int(self.headers.get("Content-Length", "0") or 0)
                raw_body = self.rfile.read(min(length, 65536)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                item_ids = payload.get("itemIds") or []
                if not isinstance(item_ids, list) or not item_ids:
                    return self._send_json(400, {"error": "No cleanup items selected"})
                self._audit("disk_cleanup", ",".join(str(x) for x in item_ids))
                results = execute_disk_cleanup([str(x) for x in item_ids])
                snap = refresh_snapshot_cache()
                return self._send_json(200, {
                    "message": "\n".join(results) if results else "Cleanup complete",
                    "results": results,
                    "dockerDiskSummary": snap["server"].get("dockerDiskSummary"),
                })
            except Exception as e:
                logger.exception("Disk cleanup failed")
                return self._send_json(500, {"error": str(e)})

        if path == "/api/docker/images/delete":
            img_id = (qs.get("id", [""])[0]).strip()
            if not img_id:
                return self._send_json(400, {"error": "Missing image id"})
            self._audit("docker_image_delete", img_id)
            rc, out, err = run_cmd(["docker", "rmi", img_id], timeout=30)
            if rc != 0:
                return self._send_json(500, {"error": err or "Failed to remove image"})
            refresh_snapshot_cache()
            return self._send_json(200, {"message": out or f"Removed image {img_id}"})

        if path == "/api/docker/volumes/delete":
            vname = (qs.get("name", [""])[0]).strip()
            if not vname:
                return self._send_json(400, {"error": "Missing volume name"})
            self._audit("docker_volume_delete", vname)
            rc, out, err = run_cmd(["docker", "volume", "rm", vname], timeout=30)
            if rc != 0:
                return self._send_json(500, {"error": err or "Failed to remove volume"})
            return self._send_json(200, {"message": out or f"Removed volume {vname}"})

        if path == "/api/docker/networks/delete":
            nid = (qs.get("id", [""])[0]).strip()
            if not nid:
                return self._send_json(400, {"error": "Missing network id"})
            self._audit("docker_network_delete", nid)
            rc, out, err = run_cmd(["docker", "network", "rm", nid], timeout=30)
            if rc != 0:
                return self._send_json(500, {"error": err or "Failed to remove network"})
            return self._send_json(200, {"message": out or f"Removed network {nid}"})

        m_exec = re.match(r"^/api/services/([^/]+)/exec$", path)
        if m_exec:
            service_id = m_exec.group(1)
            if not EXEC_ENABLED:
                self._audit("blocked_exec_disabled", service_id)
                return self._send_json(403, {"error": "Container shell (exec) is disabled by default (set ALLOW_EXEC=true to enable)"})
            try:
                validate_service_id(service_id)
                try:
                    length = int(self.headers.get("Content-Length", "0") or "0")
                except ValueError:
                    return self._send_json(400, {"error": "Invalid Content-Length"})
                if length < 0 or length > 8192:
                    return self._send_json(400, {"error": "Request body size out of range"})
                raw_body = self.rfile.read(length).decode("utf-8") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                if not isinstance(payload, dict):
                    return self._send_json(400, {"error": "JSON object body required"})
                cmd_str = str(payload.get("cmd") or "").strip()
                if not cmd_str:
                    return self._send_json(400, {"error": "Command cannot be empty"})
                self._audit("docker_exec", f"{service_id}:{cmd_str[:120]}")
                res = subprocess.run(
                    ["docker", "exec", service_id, "sh", "-c", cmd_str],
                    capture_output=True,
                    text=True,
                    timeout=15,
                )
                combined = ((res.stdout or "") + (res.stderr or "")).strip()
                if len(combined) > 12000:
                    combined = combined[:12000] + "\n... (truncated)"
                return self._send_json(200, {"exitCode": res.returncode, "output": combined or "(no output)"})
            except subprocess.TimeoutExpired:
                return self._send_json(504, {"error": "Command timed out after 15s"})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_major = re.match(r"^/api/services/([^/]+)/major-upgrade$", path)
        if m_major:
            service_id = m_major.group(1)
            try:
                validate_service_id(service_id)
                length = int(self.headers.get("Content-Length", "0") or "0")
                raw_body = self.rfile.read(min(max(0, length), 4096)).decode("utf-8") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                target_tag = str(payload.get("targetTag") or "").strip()
                if not target_tag or not re.match(r"^[a-zA-Z0-9._-]+$", target_tag):
                    return self._send_json(400, {"error": "Invalid targetTag"})
                self._audit("service_major_upgrade", f"{service_id}:{target_tag}")
                rc_lbl, lbl_out, _ = run_cmd(["docker", "inspect", "-f", "{{json .Config.Labels}}", service_id], timeout=5)
                labels = json.loads(lbl_out) if rc_lbl == 0 and lbl_out.strip().startswith("{") else {}
                compose_project = (labels.get("com.docker.compose.project") or "").strip()
                compose_service = (labels.get("com.docker.compose.service") or "").strip()
                if not compose_project or not compose_service:
                    return self._send_json(400, {"error": "Major tag switching requires a Docker Compose service"})
                compose_file, working_dir, writable = _resolve_compose_file(compose_project)
                if not writable:
                    return self._send_json(403, {"error": f"Compose file is not writable: {compose_file}"})
                # Backup /config first if present
                if _find_config_mount(service_id):
                    _create_service_backup(service_id)
                rc_img, img_out, _ = run_cmd(["docker", "inspect", "-f", "{{.Config.Image}}", service_id], timeout=5)
                cur_img = img_out.strip() if rc_img == 0 else ""
                img_no_tag = cur_img.rsplit(":", 1)[0] if ":" in cur_img else cur_img
                if not img_no_tag:
                    return self._send_json(400, {"error": "Unable to determine container image"})
                with open(compose_file, "r", encoding="utf-8") as f:
                    yml = f.read()
                new_yml, n_subs = re.subn(
                    rf"(image:\s*['\"]?{re.escape(img_no_tag)}:)([^\s'\"#]+)",
                    rf"\g<1>{target_tag}",
                    yml,
                    count=1,
                )
                if n_subs == 0:
                    return self._send_json(400, {"error": f"Could not locate `image: {img_no_tag}:...` in {os.path.basename(compose_file)}"})
                _save_compose_file(compose_project, new_yml, apply_changes=False)
                base_cmd = ["docker", "compose", "-f", compose_file]
                rc_pull, _, err_pull = run_cmd(base_cmd + ["pull", compose_service], timeout=240, cwd=working_dir)
                if rc_pull != 0:
                    return self._send_json(500, {"error": err_pull or "docker compose pull failed"})
                rc_up, _, err_up = run_cmd(base_cmd + ["up", "-d", compose_service], timeout=120, cwd=working_dir)
                if rc_up != 0:
                    return self._send_json(500, {"error": err_up or "docker compose up -d failed"})
                snapshot = refresh_snapshot_cache()
                match = next((s for s in snapshot["services"] if s["id"] == service_id), None)
                return self._send_json(200, match or {"message": f"Upgraded {service_id} to :{target_tag}"})
            except PermissionError as e:
                return self._send_json(403, {"error": str(e)})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_limits = re.match(r"^/api/services/([^/]+)/limits$", path)
        if m_limits:
            if READ_ONLY:
                return self._send_json(403, {"error": "Agent is running in READ_ONLY mode"})
            service_id = m_limits.group(1)
            try:
                validate_service_id(service_id)
                length = int(self.headers.get("Content-Length", "0") or "0")
                raw_body = self.rfile.read(min(length, 8192)).decode("utf-8", errors="replace") if length > 0 else "{}"
                payload = json.loads(raw_body or "{}")
                if not isinstance(payload, dict):
                    raise ValueError("Invalid JSON body")
                msg = _update_container_limits(
                    service_id,
                    memory_limit_mb=payload.get("memoryLimitMb"),
                    restart_policy=payload.get("restartPolicy"),
                )
                self._audit("service_limits_update", f"{service_id} {msg}")
                refresh_snapshot_cache()
                return self._send_json(200, {"message": msg})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_upd_start = re.match(r"^/api/services/([^/]+)/update/start$", path)
        if m_upd_start:
            service_id = m_upd_start.group(1)
            try:
                validate_service_id(service_id)
                create_backup = qs.get("backup", ["false"])[0].lower() in ("1", "true", "yes")
                self._audit("service_update_start", service_id)
                steps = [
                    "Backup /config" if create_backup else "Prepare update",
                    "Pull latest image",
                    "Recreate & start",
                    "Verify health",
                ]
                job_id = _create_job("update", service_id, steps)

                def _run_upd():
                    try:
                        _execute_service_update(
                            service_id,
                            create_backup=create_backup,
                            progress_cb=lambda st, det: _update_job(job_id, step=st, detail=det),
                        )
                        time.sleep(0.2)
                        refresh_snapshot_cache()
                        _update_job(job_id, step=3, status="done", detail=f"Updated {service_id}", message=f"Updated {service_id}")
                    except Exception as ex:
                        logger.exception("Async job %s failed", job_id)
                        _update_job(job_id, status="failed", detail=str(ex), error=str(ex))

                threading.Thread(target=_run_upd, daemon=True).start()
                return self._send_json(202, {"jobId": job_id})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m_rem_start = re.match(r"^/api/services/([^/]+)/remove/start$", path)
        if m_rem_start:
            service_id = m_rem_start.group(1)
            try:
                validate_service_id(service_id)
                length = int(self.headers.get("Content-Length", "0") or "0")
                payload = {}
                if length > 0:
                    raw_body = self.rfile.read(min(length, 16384)).decode("utf-8", errors="replace")
                    parsed = json.loads(raw_body or "{}")
                    if isinstance(parsed, dict):
                        payload = parsed
                backup_first = bool(payload.get("backupFirst", False))
                delete_data = bool(payload.get("deleteData", False))
                self._audit("service_remove_start", f"{service_id} backup={backup_first} deleteData={delete_data}")
                steps = [
                    "Backup /config" if backup_first else "Prepare removal",
                    "Stop & remove container",
                    "Delete app data" if delete_data else "Preserve app data",
                    "Refresh server state",
                ]
                job_id = _create_job("remove", service_id, steps)

                def _run_rem():
                    try:
                        msg = _remove_service_with_cleanup(
                            service_id,
                            backup_first=backup_first,
                            delete_data=delete_data,
                            progress_cb=lambda st, det: _update_job(job_id, step=st, detail=det),
                        )
                        _update_job(job_id, step=3, status="done", detail=msg, message=msg)
                    except Exception as ex:
                        logger.exception("Async job %s failed", job_id)
                        _update_job(job_id, status="failed", detail=str(ex), error=str(ex))

                threading.Thread(target=_run_rem, daemon=True).start()
                return self._send_json(202, {"jobId": job_id})
            except ValueError as e:
                return self._send_json(400, {"error": str(e)})
            except LookupError as e:
                return self._send_json(404, {"error": str(e)})
            except Exception as e:
                return self._send_json(500, {"error": str(e)})

        m = re.match(r"^/api/services/([^/]+)/(start|pause|stop|restart|update|restore|rollback|remove)$", path)
        if not m:
            return self._send_json(404, {"error": "Not found"})

        service_id, action = m.group(1), m.group(2)
        try:
            validate_service_id(service_id)
        except ValueError as e:
            return self._send_json(400, {"error": str(e)})
        except LookupError as e:
            return self._send_json(404, {"error": str(e)})
        except Exception as e:
            return self._send_json(500, {"error": str(e)})

        try:
            self._audit(f"service_{action}", service_id)
            logger.info("Action %s requested for container %s", action, service_id)
            if action == "start":
                _, status_out, _ = run_cmd(["docker", "inspect", "-f", "{{.State.Paused}}", service_id])
                cmd = ["docker", "unpause", service_id] if status_out == "true" else ["docker", "start", service_id]
                rc, _, err = run_cmd(cmd, timeout=30)
                if rc != 0:
                    return self._send_json(500, {"error": err or "Start failed"})
            elif action == "pause":
                rc, _, err = run_cmd(["docker", "pause", service_id], timeout=30)
                if rc != 0:
                    return self._send_json(500, {"error": err or "Pause failed"})
            elif action == "stop":
                rc, _, err = run_cmd(["docker", "stop", service_id], timeout=45)
                if rc != 0:
                    return self._send_json(500, {"error": err or "Stop failed"})
            elif action == "restart":
                rc, _, err = run_cmd(["docker", "restart", service_id], timeout=45)
                if rc != 0:
                    return self._send_json(500, {"error": err or "Restart failed"})
            elif action == "restore":
                backup_name = (qs.get("backup", [""])[0] or "").strip() or None
                _restore_service_backup(service_id, backup_name=backup_name)
            elif action == "rollback":
                msg = _rollback_service(service_id)
                refresh_snapshot_cache()
                return self._send_json(200, {"message": msg})
            elif action == "remove":
                rc, _, err = run_cmd(["docker", "rm", "-f", service_id], timeout=30)
                if rc != 0:
                    return self._send_json(500, {"error": err or "Remove failed"})
                refresh_snapshot_cache()
                return self._send_json(200, {"message": f"Removed {service_id}"})
            elif action == "update":
                create_backup = qs.get("backup", ["false"])[0].lower() in ("1", "true", "yes")
                try:
                    _execute_service_update(service_id, create_backup=create_backup)
                except FileExistsError as e:
                    return self._send_json(409, {"error": str(e)})

            time.sleep(0.2)
            snapshot = refresh_snapshot_cache()
            services = snapshot["services"]
            match = next((s for s in services if s["id"] == service_id), None)
            if not match:
                return self._send_json(404, {"error": "Service not found"})
            return self._send_json(200, match)
        except Exception as e:
            return self._send_json(500, {"error": str(e)})


def _validate_startup_config():
    global HOST
    if not API_TOKEN:
        if ALLOW_INSECURE_NO_AUTH:
            logger.warning("ALLOW_INSECURE_NO_AUTH=true with empty API_TOKEN: forcing HOST=127.0.0.1 (localhost-only).")
            HOST = "127.0.0.1"
        else:
            logger.error("API_TOKEN is empty. Refusing to start without authentication. Set API_TOKEN or use install.sh.")
            sys.exit(1)
    if bool(TLS_CERT) != bool(TLS_KEY):
        logger.error("Both TLS_CERT and TLS_KEY must be set together.")
        sys.exit(1)
    if TLS_CERT and (not os.path.isfile(TLS_CERT) or not os.path.isfile(TLS_KEY)):
        logger.error("TLS_CERT or TLS_KEY file does not exist.")
        sys.exit(1)
    if HOST in ("0.0.0.0", "::") and not (TLS_CERT and TLS_KEY):
        logger.warning("Agent is binding to %s without TLS. Prefer Tailscale/LAN IP or configure TLS_CERT/TLS_KEY.", HOST)


if __name__ == "__main__":
    if "--qr" in sys.argv:
        print_qr_onboarding()
        sys.exit(0)
    _validate_startup_config()
    _init_history_db()
    threading.Thread(target=_background_collector, daemon=True).start()
    threading.Thread(target=_background_probe_loop, daemon=True).start()
    server = ThreadingHTTPServer((HOST, PORT), AgentHandler)
    scheme = "http"
    if TLS_CERT and TLS_KEY:
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        ctx.minimum_version = ssl.TLSVersion.TLSv1_2
        ctx.load_cert_chain(certfile=TLS_CERT, keyfile=TLS_KEY)
        server.socket = ctx.wrap_socket(server.socket, server_side=True)
        scheme = "https"
    logger.info("NodeVigil Agent v%s listening on %s://%s:%d", AGENT_VERSION, scheme, HOST, PORT)
    server.serve_forever()

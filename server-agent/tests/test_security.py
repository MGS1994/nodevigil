import base64
import io
import os
import subprocess
import sys
import tarfile
import tempfile
import unittest
from unittest import mock

AGENT_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
if AGENT_DIR not in sys.path:
    sys.path.insert(0, AGENT_DIR)

import server_agent  # noqa: E402


class _FakeHandler:
    """Minimal stand-in to test AgentHandler._authorized without opening a socket."""

    def __init__(self, auth_header="", client_ip="192.168.1.50"):
        self.headers = {"Authorization": auth_header} if auth_header is not None else {}
        self.client_address = (client_ip, 54321)

    _authorized = server_agent.AgentHandler._authorized


class SecurityRegressionTests(unittest.TestCase):
    def test_empty_token_never_authorizes_remote(self):
        with mock.patch.object(server_agent, "API_TOKEN", ""), \
             mock.patch.object(server_agent, "ALLOW_INSECURE_NO_AUTH", False):
            self.assertFalse(_FakeHandler("")._authorized())
            self.assertFalse(_FakeHandler("Bearer ")._authorized())
            self.assertFalse(_FakeHandler("", client_ip="127.0.0.1")._authorized())

    def test_bearer_token_validation(self):
        with mock.patch.object(server_agent, "API_TOKEN", "super-secret-token"):
            self.assertFalse(_FakeHandler("")._authorized())
            self.assertFalse(_FakeHandler("Bearer wrong")._authorized())
            self.assertFalse(_FakeHandler("super-secret-token")._authorized())
            self.assertTrue(_FakeHandler("Bearer super-secret-token")._authorized())

    def test_startup_refuses_empty_token(self):
        env = os.environ.copy()
        env["API_TOKEN"] = ""
        env.pop("ALLOW_INSECURE_NO_AUTH", None)
        proc = subprocess.run(
            [sys.executable, os.path.join(AGENT_DIR, "server_agent.py")],
            env=env,
            capture_output=True,
            text=True,
            timeout=5,
        )
        self.assertNotEqual(proc.returncode, 0)
        self.assertIn("API_TOKEN", proc.stderr + proc.stdout)

    def test_default_host_is_localhost(self):
        env = os.environ.copy()
        env.pop("HOST", None)
        env["API_TOKEN"] = "test-token"
        out = subprocess.check_output(
            [sys.executable, "-c", "import server_agent; print(server_agent.HOST)"],
            cwd=AGENT_DIR,
            env=env,
            text=True,
            timeout=5,
        )
        self.assertEqual(out.strip(), "127.0.0.1")

    def test_mismatched_tls_env_exits(self):
        with mock.patch.object(server_agent, "API_TOKEN", "tok"), \
             mock.patch.object(server_agent, "TLS_CERT", "/tmp/only_cert.pem"), \
             mock.patch.object(server_agent, "TLS_KEY", ""):
            with self.assertRaises(SystemExit):
                server_agent._validate_startup_config()

    def test_safe_backup_path_rejects_traversal(self):
        with self.assertRaises(ValueError):
            server_agent._safe_backup_path("../etc/passwd")
        with self.assertRaises(ValueError):
            server_agent._safe_backup_path("foo/bar")
        path = server_agent._safe_backup_path("mariadb_server")
        self.assertTrue(path.endswith("mariadb_server-latest.tar.gz"))

    def test_tar_validation_rejects_traversal_and_symlink_escape(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            bad_tar = os.path.join(tmpdir, "traversal.tar.gz")
            with tarfile.open(bad_tar, "w:gz") as tf:
                info = tarfile.TarInfo("../evil.txt")
                data = b"pwn"
                info.size = len(data)
                tf.addfile(info, io.BytesIO(data))
            with self.assertRaises(ValueError):
                server_agent._validate_tar_archive(bad_tar, os.path.join(tmpdir, "dest"))

            sym_tar = os.path.join(tmpdir, "symlink.tar.gz")
            with tarfile.open(sym_tar, "w:gz") as tf:
                info = tarfile.TarInfo("link")
                info.type = tarfile.SYMTYPE
                info.linkname = "../../etc/shadow"
                tf.addfile(info)
            with self.assertRaises(ValueError):
                server_agent._validate_tar_archive(sym_tar, os.path.join(tmpdir, "dest"))

    def test_transactional_restore_rolls_back_on_swap_failure(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            backup_dir = os.path.join(tmpdir, "backups")
            os.makedirs(backup_dir, exist_ok=True)
            cfg_dir = os.path.join(tmpdir, "app_cfg")
            os.makedirs(cfg_dir, exist_ok=True)
            original_file = os.path.join(cfg_dir, "config.yml")
            with open(original_file, "w", encoding="utf-8") as f:
                f.write("original: true\n")

            backup_file = os.path.join(backup_dir, "svc-latest.tar.gz")
            with tarfile.open(backup_file, "w:gz") as tf:
                info = tarfile.TarInfo("config.yml")
                data = b"restored: true\n"
                info.size = len(data)
                tf.addfile(info, io.BytesIO(data))

            real_move = server_agent.shutil.move
            call_count = {"n": 0}

            def failing_second_move(src, dst):
                call_count["n"] += 1
                if call_count["n"] == 2:
                    raise OSError("Simulated disk failure during atomic swap")
                return real_move(src, dst)

            with mock.patch.object(server_agent, "_BACKUP_DIR", backup_dir), \
                 mock.patch.object(server_agent, "_find_config_mount", return_value=cfg_dir), \
                 mock.patch.object(server_agent, "run_cmd", side_effect=[
                     (0, "", ""),  # tar -xzf into staging
                     (0, "", ""),  # docker stop
                     (0, "", ""),  # docker start in finally/except
                 ]), \
                 mock.patch.object(server_agent.shutil, "move", side_effect=failing_second_move):
                with self.assertRaises(OSError):
                    server_agent._restore_service_backup("svc")

            self.assertTrue(os.path.isfile(original_file))
            with open(original_file, "r", encoding="utf-8") as f:
                self.assertEqual(f.read(), "original: true\n")

    def test_signed_agent_update_verification(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            priv_pem = os.path.join(tmpdir, "priv.pem")
            pub_pem = os.path.join(tmpdir, "pub.pem")
            payload_path = os.path.join(tmpdir, "agent.py")
            sig_path = os.path.join(tmpdir, "agent.sig")

            subprocess.run(["openssl", "ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", priv_pem], check=True)
            subprocess.run(["openssl", "ec", "-in", priv_pem, "-pubout", "-out", pub_pem], check=True, stderr=subprocess.DEVNULL)
            payload = b"print('valid agent')\n" * 100
            with open(payload_path, "wb") as f:
                f.write(payload)
            subprocess.run(["openssl", "dgst", "-sha256", "-sign", priv_pem, "-out", sig_path, payload_path], check=True)

            with open(pub_pem, "r", encoding="utf-8") as f:
                pub_text = f.read()
            with open(sig_path, "rb") as f:
                sig_b64 = base64.b64encode(f.read())

            server_agent._verify_agent_update_signature(payload, sig_b64, pubkey_pem=pub_text)
            with self.assertRaises(ValueError):
                server_agent._verify_agent_update_signature(payload + b"# tampered", sig_b64, pubkey_pem=pub_text)

    def test_exec_is_opt_in_by_default(self):
        self.assertFalse(server_agent.ALLOW_EXEC)
        self.assertFalse(server_agent.EXEC_ENABLED)

    def test_auth_rate_limiting_locks_out_and_resets(self):
        ip = "192.168.1.99"
        other_ip = "192.168.1.100"
        server_agent._clear_auth_failures(ip)
        server_agent._clear_auth_failures(other_ip)
        for _ in range(server_agent._AUTH_MAX_FAILURES):
            allowed, _ = server_agent._check_auth_rate_limit(ip)
            self.assertTrue(allowed)
            server_agent._record_auth_failure(ip)
        allowed, retry_after = server_agent._check_auth_rate_limit(ip)
        self.assertFalse(allowed)
        self.assertGreaterEqual(retry_after, 1)
        other_allowed, _ = server_agent._check_auth_rate_limit(other_ip)
        self.assertTrue(other_allowed)
        server_agent._clear_auth_failures(ip)
        self.assertTrue(server_agent._check_auth_rate_limit(ip)[0])

    def test_redact_secrets_masks_tokens_and_passwords(self):
        with mock.patch.object(server_agent, "API_TOKEN", "topsecret123"):
            redacted = server_agent._redact_secrets("Bearer topsecret123 PASSWORD=hunter2 API_TOKEN=topsecret123")
            self.assertNotIn("topsecret123", redacted)
            self.assertNotIn("hunter2", redacted)
            self.assertIn("[REDACTED]", redacted)

    def test_network_history_24h_7d_bucket_aggregation(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "history.db")
            with mock.patch.object(server_agent, "_HISTORY_DB_PATH", db_path):
                server_agent._init_history_db()
                now_ms = int(server_agent.time.time() * 1000)
                with server_agent.sqlite3.connect(db_path) as conn:
                    # Insert 8 minutes of samples in the same 7d bucket (~56m bucket)
                    # where one minute has a 100 Mbps burst and others are 0 Mbps
                    for i in range(8):
                        ts = now_ms - ((10 - i) * 60_000)
                        net_in = 100.0 if i == 3 else 0.0
                        net_out = 40.0 if i == 3 else 0.0
                        conn.execute(
                            "INSERT INTO metrics_history (ts_ms, cpu, mem, disk, net_in, net_out) VALUES (?, ?, ?, ?, ?, ?)",
                            (ts, 20.0, 50.0, 40.0, net_in, net_out),
                        )
                    conn.commit()
                samples_7d = server_agent.get_history_samples("7d")
                self.assertGreaterEqual(len(samples_7d), 1)
                self.assertTrue(any(s["netIn"] > 0.0 for s in samples_7d))
                self.assertTrue(any(s["netInPeak"] == 100.0 for s in samples_7d))
                self.assertTrue(any(s["netOutPeak"] == 40.0 for s in samples_7d))

    def test_rotate_agent_token_updates_env_and_memory(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            env_path = os.path.join(tmpdir, "agent.env")
            with open(env_path, "w", encoding="utf-8") as f:
                f.write("HOST=127.0.0.1\nPORT=8085\nAPI_TOKEN=oldtoken123\n")
            with mock.patch.object(server_agent, "API_TOKEN", "oldtoken123"):
                new_tok = server_agent._rotate_agent_token(env_file_path=env_path)
                self.assertEqual(len(new_tok), 32)
                self.assertNotEqual(new_tok, "oldtoken123")
                self.assertEqual(server_agent.API_TOKEN, new_tok)
                with open(env_path, "r", encoding="utf-8") as f:
                    content = f.read()
                self.assertIn(f"API_TOKEN={new_tok}", content)
                self.assertNotIn("oldtoken123", content)

    def test_versioned_backup_retention_and_safe_filename(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            with mock.patch.object(server_agent, "_BACKUP_DIR", tmpdir), \
                 mock.patch.object(server_agent, "BACKUP_RETENTION_COUNT", 2):
                with self.assertRaises(ValueError):
                    server_agent._safe_backup_path("svc", "../evil.tar.gz")
                with self.assertRaises(ValueError):
                    server_agent._safe_backup_path("svc", "other-20260101.tar.gz")
                cfg_dir = os.path.join(tmpdir, "cfg")
                os.makedirs(cfg_dir, exist_ok=True)
                with open(os.path.join(cfg_dir, "app.db"), "w", encoding="utf-8") as f:
                    f.write("ok")
                # Create 3 older dummy archives + 1 new backup
                for idx in range(3):
                    p = os.path.join(tmpdir, f"svc-2026120{idx}-000000.tar.gz")
                    with tarfile.open(p, "w:gz") as tf:
                        info = tarfile.TarInfo("app.db")
                        info.size = 2
                        tf.addfile(info, io.BytesIO(b"ok"))
                    os.utime(p, (1000 + idx, 1000 + idx))
                with mock.patch.object(server_agent, "_find_config_mount", return_value=cfg_dir):
                    server_agent._create_service_backup("svc")
                kept = server_agent._list_service_backup_files("svc")
                self.assertEqual(len(kept), 2)

    def test_save_compose_file_validation_failure_preserves_original(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            compose_path = os.path.join(tmpdir, "docker-compose.yml")
            original = "services:\n  app:\n    image: nginx:latest\n"
            with open(compose_path, "w", encoding="utf-8") as f:
                f.write(original)
            with mock.patch.object(server_agent, "_resolve_compose_file", return_value=(compose_path, tmpdir, True)), \
                 mock.patch.object(server_agent, "run_cmd", return_value=(1, "", "yaml syntax error")):
                with self.assertRaises(ValueError):
                    server_agent._save_compose_file("demo", "invalid: [yaml", apply_changes=False)
            with open(compose_path, "r", encoding="utf-8") as f:
                self.assertEqual(f.read(), original)

    def test_major_tag_detection_finds_newer_major(self):
        fake_hub = {"results": [{"name": "latest"}, {"name": "1.23.17"}, {"name": "2"}, {"name": "2.1.53"}]}
        with mock.patch.object(server_agent, "fetch_json_quick", return_value=fake_hub):
            tag, ver = server_agent._check_dockerhub_major_tag("louislam/uptime-kuma", "1.23.17")
            self.assertEqual(tag, "2")
            self.assertEqual(ver, "2.1.53")

    def test_stack_deploy_disabled_by_default(self):
        self.assertFalse(server_agent.ALLOW_STACK_DEPLOY)
        with self.assertRaises(PermissionError):
            server_agent._deploy_new_stack("demo", "services:\n  app:\n    image: nginx:alpine\n")

    def test_stack_deploy_security_policy_blocks_dangerous_directives(self):
        bad_yamls = [
            "services:\n  a:\n    image: alpine\n    privileged: true\n",
            "services:\n  a:\n    image: alpine\n    network_mode: host\n",
            "services:\n  a:\n    image: alpine\n    pid: host\n",
            "services:\n  a:\n    image: alpine\n    cap_add:\n      - SYS_ADMIN\n",
            "services:\n  a:\n    image: alpine\n    volumes:\n      - /var/run/docker.sock:/var/run/docker.sock\n",
            "services:\n  a:\n    image: alpine\n    volumes:\n      - /etc:/host-etc:ro\n",
        ]
        for yml in bad_yamls:
            with self.assertRaises(ValueError):
                server_agent._validate_compose_security_policy(yml)

        # Safe YAML passes
        server_agent._validate_compose_security_policy(
            "services:\n  app:\n    image: nginx:alpine\n    ports:\n      - \"8088:80\"\n    volumes:\n      - ./data:/data\n"
        )

    def test_stack_deploy_writes_compose_and_blocks_overwrite(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            with mock.patch.object(server_agent, "ALLOW_STACK_DEPLOY", True), \
                 mock.patch.object(server_agent, "READ_ONLY", False), \
                 mock.patch.object(server_agent, "STACKS_DIR", tmpdir), \
                 mock.patch.object(server_agent, "refresh_snapshot_cache"), \
                 mock.patch.object(server_agent, "run_cmd") as mock_cmd:
                mock_cmd.side_effect = [
                    (0, "", ""),  # docker ps -a
                    (0, "", ""),  # docker compose config -q
                    (0, "", ""),  # docker compose up -d
                ]
                res = server_agent._deploy_new_stack(
                    "nginx-demo",
                    "services:\n  web:\n    image: nginx:alpine\n    ports:\n      - \"8088:80\"\n",
                )
                self.assertEqual(res["project"], "nginx-demo")
                self.assertTrue(os.path.isfile(os.path.join(tmpdir, "nginx-demo", "compose.yaml")))

                mock_cmd.side_effect = None
                mock_cmd.return_value = (0, "", "")
                with self.assertRaises(FileExistsError):
                    server_agent._deploy_new_stack(
                        "nginx-demo",
                        "services:\n  web:\n    image: nginx:alpine\n",
                    )

    def test_job_tracking_and_used_host_ports(self):
        job_id = server_agent._create_job("deploy", "uptime-kuma", ["Validate", "Pull", "Start", "Verify"])
        job = server_agent._get_job(job_id)
        self.assertIsNotNone(job)
        self.assertEqual(job["status"], "running")
        server_agent._update_job(job_id, step=2, status="done", message="Deployed")
        done_job = server_agent._get_job(job_id)
        self.assertEqual(done_job["status"], "done")
        self.assertEqual(done_job["step"], 2)

        with mock.patch.object(server_agent, "run_cmd", return_value=(0, "0.0.0.0:3001->3001/tcp, :::8085->8085/tcp", "")):
            ports = server_agent.get_used_host_ports()
            self.assertIn(3001, ports)
            self.assertIn(8085, ports)

    def test_remove_service_with_cleanup_respects_stacks_dir(self):
        import json
        with tempfile.TemporaryDirectory() as tmpdir:
            stacks_dir = os.path.join(tmpdir, "stacks")
            stack_sub = os.path.join(stacks_dir, "demo")
            outside_dir = os.path.join(tmpdir, "outside")
            os.makedirs(stack_sub, exist_ok=True)
            os.makedirs(outside_dir, exist_ok=True)
            with mock.patch.object(server_agent, "READ_ONLY", False), \
                 mock.patch.object(server_agent, "STACKS_DIR", stacks_dir), \
                 mock.patch.object(server_agent, "_find_config_mount", return_value=None), \
                 mock.patch.object(server_agent, "refresh_snapshot_cache"), \
                 mock.patch.object(server_agent, "run_cmd") as mock_cmd:
                # 1. Inside STACKS_DIR -> deleted when delete_data=True
                lbl_inside = json.dumps({"com.docker.compose.project": "demo", "com.docker.compose.project.working_dir": stack_sub})
                mock_cmd.side_effect = [
                    (0, lbl_inside, ""),  # inspect labels
                    (0, "", ""),          # docker rm -f
                    (0, "", ""),          # docker ps remaining
                ]
                server_agent._remove_service_with_cleanup("demo", backup_first=False, delete_data=True)
                self.assertFalse(os.path.exists(stack_sub))

                # 2. Outside STACKS_DIR -> never deleted even if delete_data=True
                lbl_outside = json.dumps({"com.docker.compose.project": "ext", "com.docker.compose.project.working_dir": outside_dir})
                mock_cmd.side_effect = [
                    (0, lbl_outside, ""),
                    (0, "", ""),
                ]
                server_agent._remove_service_with_cleanup("ext", backup_first=False, delete_data=True)
                self.assertTrue(os.path.exists(outside_dir))

    def test_cleanup_summary_and_broader_config_mount(self):
        import json
        self.assertEqual(
            server_agent._summarize_cleanup_item("unused_images", 0, "deleted: sha256:abc\nTotal reclaimed space: 83.71MB\n", ""),
            "Unused images: freed 83.71MB",
        )
        self.assertEqual(
            server_agent._summarize_cleanup_item("journal_logs", 0, "", "Failed to delete archived journal: Permission denied"),
            "Journal logs: skipped (requires root/adm)",
        )
        fake_inspect = json.dumps([{
            "Mounts": [{"Type": "bind", "Source": "/DATA/AppData/nginx/html", "Destination": "/usr/share/nginx/html", "RW": False}],
            "Config": {"Labels": {}},
        }])
        with mock.patch.object(server_agent, "run_cmd", return_value=(0, fake_inspect, "")):
            self.assertEqual(server_agent._find_config_mount("nginx"), "/DATA/AppData/nginx/html")

    def test_compose_env_file_read_and_save(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            compose_path = os.path.join(tmpdir, "compose.yaml")
            with open(compose_path, "w", encoding="utf-8") as f:
                f.write("services:\n  app:\n    image: nginx:alpine\n")
            with mock.patch.object(server_agent, "_resolve_compose_file", return_value=(compose_path, tmpdir, "compose.yaml")):
                initial = server_agent._get_compose_env_file("nginx")
                self.assertFalse(initial["exists"])
                self.assertTrue(initial["writable"])
                self.assertEqual(initial["content"], "")

                msg = server_agent._save_compose_env_file("nginx", "PORT=8080\nTZ=UTC\n")
                self.assertIn("Saved .env", msg)

                updated = server_agent._get_compose_env_file("nginx")
                self.assertTrue(updated["exists"])
                self.assertIn("PORT=8080", updated["content"])

                # Updating again creates .env.bak
                server_agent._save_compose_env_file("nginx", "PORT=9090\n")
                self.assertTrue(os.path.isfile(os.path.join(tmpdir, ".env.bak")))

    def test_latest_job_and_webhook_payload_formatting(self):
        with server_agent._JOBS_LOCK:
            server_agent._JOBS["job_test_1"] = {
                "jobId": "job_test_1",
                "type": "service_update",
                "target": "jellyfin",
                "status": "succeeded",
                "progress": 100,
                "step": "Complete",
                "detail": "Updated",
                "logs": [],
            }
            server_agent._JOBS_ORDER.append("job_test_1")
        try:
            latest = server_agent._get_latest_job()
            self.assertIsNotNone(latest)
            self.assertEqual(latest["jobId"], "job_test_1")
            self.assertEqual(latest["target"], "jellyfin")
        finally:
            with server_agent._JOBS_LOCK:
                server_agent._JOBS.pop("job_test_1", None)
                if "job_test_1" in server_agent._JOBS_ORDER:
                    server_agent._JOBS_ORDER.remove("job_test_1")

        captured = {}

        class _FakeResp:
            status = 200
            def __enter__(self):
                return self
            def __exit__(self, *args):
                return False

        def fake_urlopen(req, timeout=8):
            captured["url"] = req.full_url
            captured["data"] = req.data.decode("utf-8")
            captured["headers"] = dict(req.header_items())
            return _FakeResp()

        with mock.patch("urllib.request.urlopen", side_effect=fake_urlopen):
            status = server_agent.send_push_webhook(
                "Disk Alert",
                "Root at 95%",
                priority="high",
                webhook_url="https://discord.com/api/webhooks/123/abc",
            )
        self.assertEqual(status, 200)
        self.assertIn("Disk Alert", captured["data"])
        self.assertIn("Root at 95%", captured["data"])

    def test_streaming_idle_and_container_storage_summary(self):
        rc, out, err = server_agent.run_cmd_streaming_idle(
            ["python3", "-c", "print('line1'); print('line2')"],
            idle_timeout=5,
            max_timeout=10,
        )
        self.assertEqual(rc, 0)
        self.assertIn("line1", out)
        self.assertIn("line2", out)
        self.assertEqual(err, "")

        with tempfile.TemporaryDirectory() as tmpdir:
            with open(os.path.join(tmpdir, "db.sqlite"), "wb") as f:
                f.write(b"x" * (2 * 1024 * 1024))
            fake_container = {
                "Image": "sha256:abc",
                "SizeRw": 5 * 1024 * 1024,
                "Mounts": [
                    {"Type": "bind", "Source": tmpdir, "Destination": "/config"},
                    {"Type": "bind", "Source": "/media", "Destination": "/media"},
                ],
            }
            with mock.patch.object(
                server_agent,
                "run_cmd",
                side_effect=[
                    (0, str(200 * 1024 * 1024), ""),
                    (0, f"{2 * 1024 * 1024}\t{tmpdir}", ""),
                ],
            ):
                storage = server_agent._compute_container_storage(fake_container)
                self.assertEqual(storage["imageSizeMb"], 200.0)
                self.assertEqual(storage["containerRwMb"], 5.0)
                self.assertEqual(storage["dataSizeMb"], 2.0)
                self.assertIn("200 MB image", storage["storageSummary"])
                self.assertIn("5.0 MB layer", storage["storageSummary"])
                self.assertIn("2.0 MB data", storage["storageSummary"])

    def test_env_path_fallback_and_backup_schedule(self):
        with mock.patch("os.path.isfile", side_effect=lambda p: p == "/etc/server-monitor/agent.env"):
            self.assertEqual(server_agent._resolve_agent_env_path(), "/etc/server-monitor/agent.env")
        with mock.patch("os.path.isfile", side_effect=lambda p: p == "/etc/nodevigil/agent.env"):
            self.assertEqual(server_agent._resolve_agent_env_path(), "/etc/nodevigil/agent.env")

        with tempfile.TemporaryDirectory() as tmpdir:
            sched_path = os.path.join(tmpdir, "backup_schedule.json")
            with mock.patch.object(server_agent, "_BACKUP_SCHEDULE_PATH", sched_path):
                saved = server_agent._save_backup_schedule(True, 24, ["jellyfin", "../bad", "sonarr"])
                self.assertTrue(saved["enabled"])
                self.assertEqual(saved["intervalHours"], 24)
                self.assertEqual(saved["services"], ["jellyfin", "sonarr"])
                loaded = server_agent._get_backup_schedule()
                self.assertTrue(loaded["enabled"])
                self.assertEqual(loaded["services"], ["jellyfin", "sonarr"])

    def test_bookmarks_save_load_and_sanitize(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            bm_path = os.path.join(tmpdir, "bookmarks.json")
            with mock.patch.object(server_agent, "_BOOKMARKS_PATH", bm_path):
                with self.assertRaises(ValueError):
                    server_agent._save_bookmarks([
                        {"id": "2", "title": "Bad", "url": "javascript:alert(1)", "tag": "XSS"},
                    ])
                saved = server_agent._save_bookmarks([
                    {"id": "1", "title": "Router", "url": "http://192.168.1.1", "tag": "Net"},
                    {"id": "3", "title": "Proxmox", "url": "https://pve.local:8006", "tag": "Host"},
                ])
                self.assertEqual(len(saved), 2)
                self.assertEqual(saved[0]["title"], "Router")
                self.assertEqual(saved[1]["url"], "https://pve.local:8006")
                loaded = server_agent._get_bookmarks()
                self.assertEqual(loaded, saved)

    def test_check_image_update_matches_local_config_digest_for_oci_index(self):
        import json
        img = "ghcr.io/advplyr/audiobookshelf:latest"
        cfg_digest = "sha256:" + ("a" * 64)
        idx_digest = "sha256:" + ("b" * 64)
        platform_digest = "sha256:" + ("c" * 64)
        manifest_json = json.dumps([
            {
                "Descriptor": {"digest": platform_digest},
                "OCIManifest": {"config": {"digest": cfg_digest}},
            }
        ])
        with mock.patch.dict(server_agent._update_cache, {}, clear=True):
            with mock.patch.object(
                server_agent,
                "run_cmd",
                side_effect=[
                    (0, json.dumps([f"ghcr.io/advplyr/audiobookshelf@{idx_digest}"]), ""),
                    (0, manifest_json, ""),
                ],
            ):
                self.assertIsNone(server_agent.check_image_update(img, "latest", cfg_digest))

    def test_telegram_webhook_formatting_and_config_save(self):
        import json
        with self.assertRaises(ValueError):
            server_agent.send_push_webhook(
                "Title",
                "Body",
                webhook_url="https://api.telegram.org/bot123:ABC/sendMessage",
            )

        captured = {}

        class FakeResp:
            status = 200
            def __enter__(self):
                return self
            def __exit__(self, *args):
                return False

        def fake_urlopen(req, timeout=8):
            captured["url"] = req.full_url
            captured["body"] = json.loads(req.data.decode("utf-8"))
            return FakeResp()

        with mock.patch("urllib.request.urlopen", side_effect=fake_urlopen):
            status = server_agent.send_push_webhook(
                "NodeVigil",
                "Backup failed",
                webhook_url="https://api.telegram.org/bot123:ABC/sendMessage?chat_id=-100999",
            )
        self.assertEqual(status, 200)
        self.assertEqual(captured["url"], "https://api.telegram.org/bot123:ABC/sendMessage")
        self.assertEqual(captured["body"]["chat_id"], "-100999")
        self.assertIn("Backup failed", captured["body"]["text"])

        with tempfile.TemporaryDirectory() as tmpdir:
            cfg_path = os.path.join(tmpdir, "webhook_config.json")
            with mock.patch.object(server_agent, "_WEBHOOK_CONFIG_PATH", cfg_path):
                saved = server_agent._save_webhook_config(
                    "https://ntfy.sh/test-topic",
                    cpu_thr=88,
                    mem_thr=90,
                    disk_thr=85,
                    notify_updates=True,
                    notify_backup_failure=True,
                )
                self.assertEqual(saved["cpuThreshold"], 88)
                self.assertTrue(saved["notifyUpdates"])
                loaded = server_agent._get_webhook_config()
                self.assertEqual(loaded["cpuThreshold"], 88)

    def test_rollback_record_and_os_update_status(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            rb_path = os.path.join(tmpdir, "rollback_state.json")
            with mock.patch.object(server_agent, "_ROLLBACK_STATE_PATH", rb_path):
                server_agent._record_rollback_info("jellyfin", "linuxserver/jellyfin:latest", "sha256:abc123", "jellyfin-1.tar.gz")
                info = server_agent._get_rollback_info("jellyfin")
                self.assertEqual(info["previousImage"], "linuxserver/jellyfin:latest")
                self.assertEqual(info["previousImageId"], "sha256:abc123")
                self.assertEqual(info["backupFilename"], "jellyfin-1.tar.gz")

        with mock.patch.object(server_agent, "_OS_UPD_CACHE", (0.0, {"osUpdatesCount": 0, "rebootRequired": False})):
            with mock.patch("os.path.exists", return_value=True):
                with mock.patch("shutil.which", return_value="/usr/bin/apt-get"):
                    with mock.patch.object(
                        server_agent,
                        "run_cmd",
                        return_value=(0, "Reading package lists...\nInst libssl3 [3.0]\nInst curl [8.0]\n", ""),
                    ):
                        res = server_agent.get_os_update_status()
                        self.assertTrue(res["rebootRequired"])
                        self.assertEqual(res["osUpdatesCount"], 2)

    def test_update_container_limits_and_top_disk_consumers(self):
        with self.assertRaises(ValueError):
            server_agent._update_container_limits("my-svc", restart_policy="invalid-policy")
        with self.assertRaises(ValueError):
            server_agent._update_container_limits("my-svc", memory_limit_mb=None, restart_policy=None)

        captured_cmd = []

        def fake_run(cmd, timeout=15):
            captured_cmd.append(cmd)
            return (0, "", "")

        with mock.patch.object(server_agent, "run_cmd", side_effect=fake_run):
            server_agent._update_container_limits("jellyfin", memory_limit_mb=512, restart_policy="unless-stopped")
        self.assertEqual(
            captured_cmd[0],
            ["docker", "update", "--restart=unless-stopped", "--memory=512m", "--memory-swap=512m", "jellyfin"],
        )

        def fake_du(cmd, timeout=6):
            target = cmd[-1]
            if target == "/var/lib/docker":
                return (0, "4500\t/var/lib/docker\n", "")
            if target == "/var/log":
                return (0, "120\t/var/log\n", "")
            return (1, "", "")

        with mock.patch("os.path.isdir", side_effect=lambda p: p in ("/var/lib/docker", "/var/log")), \
             mock.patch.object(server_agent, "run_cmd", side_effect=fake_du):
            res = server_agent.get_top_disk_consumers()
        folders = res["folders"]
        self.assertEqual(folders[0]["path"], "/var/lib/docker")
        self.assertEqual(folders[0]["sizeMb"], 4500)
        self.assertEqual(folders[1]["path"], "/var/log")
        self.assertEqual(folders[1]["sizeMb"], 120)

    def test_web_ui_pwa_manifest_and_parity_features(self):
        self.assertEqual(server_agent._WEB_MANIFEST_JSON["short_name"], "NodeVigil")
        self.assertEqual(server_agent._WEB_MANIFEST_JSON["display"], "standalone")
        self.assertIn("<svg", server_agent._WEB_ICON_SVG)
        html = server_agent._WEB_DASHBOARD_HTML
        for marker in (
            "/manifest.json",
            "openBackupsModal()",
            "openWebhookModal()",
            "openLimitsModal(",
            "scanTopDisk()",
            "downloadMultiLogs()",
            "toggleLogTail()",
            "checkLatestJob()",
        ):
            self.assertIn(marker, html)

    def test_builtin_bookmark_probes_and_alerts(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "history.db")
            bms = [{"id": "bm_router", "title": "Router", "url": "http://192.168.1.1", "tag": "net"}]
            sent = []
            with mock.patch.object(server_agent, "_HISTORY_DB_PATH", db_path), \
                 mock.patch.object(server_agent, "_get_bookmarks", return_value=bms), \
                 mock.patch.object(server_agent, "send_push_webhook", side_effect=lambda t, m: sent.append((t, m))):
                server_agent._init_history_db()
                server_agent._PROBE_FAIL_COUNTS.clear()
                server_agent._PROBE_DOWN_ALERTED.clear()
                server_agent._PROBE_LAST_RESULTS.clear()

                with mock.patch.object(server_agent, "_probe_http_target", return_value=(False, 250, 0, "timed out")):
                    server_agent._run_bookmark_probes_once()
                    self.assertEqual(len(sent), 0)  # waits for 2 consecutive failures
                    server_agent._run_bookmark_probes_once()
                    self.assertEqual(len(sent), 1)
                    self.assertIn("Down", sent[0][0])

                with mock.patch.object(server_agent, "_probe_http_target", return_value=(True, 12, 200, "")):
                    server_agent._run_bookmark_probes_once()
                    self.assertEqual(len(sent), 2)
                    self.assertIn("Recovered", sent[1][0])

                summary = server_agent._get_probes_summary()["probes"]
                self.assertEqual(len(summary), 1)
                self.assertTrue(summary[0]["ok"])
                self.assertEqual(summary[0]["latencyMs"], 12)
                self.assertEqual(summary[0]["uptime24h"], 33.3)

    def test_host_power_is_opt_in_and_validates_action(self):
        self.assertFalse(server_agent.ALLOW_POWER)
        with self.assertRaises(ValueError):
            server_agent._execute_host_power("hibernate")
        with mock.patch.object(server_agent, "run_cmd", return_value=(0, "", "")) as m_run:
            used = server_agent._execute_host_power("reboot")
            self.assertEqual(used, ["systemctl", "reboot"])
            m_run.assert_called_once()

    def test_lscr_and_four_part_linuxserver_tag_updates(self):
        self.assertEqual(
            server_agent._resolve_dockerhub_repo("lscr.io/linuxserver/prowlarr"),
            "linuxserver/prowlarr",
        )
        self.assertIsNone(server_agent._resolve_dockerhub_repo("ghcr.io/advplyr/audiobookshelf"))
        self.assertEqual(server_agent._parse_semver_tuple("3.1.0.5799-ls170"), (3, 1, 0, 5799))
        self.assertEqual(server_agent._parse_semver_tuple("v3.2.1.5871"), (3, 2, 1, 5871))

        fake_tags = {
            "results": [
                {"name": "3.1.0.5799-ls170"},
                {"name": "3.2.1.5871-ls172"},
            ]
        }
        with mock.patch.object(server_agent, "fetch_json_quick", return_value=fake_tags) as m_fetch:
            upd = server_agent._check_dockerhub_newer_tag("lscr.io/linuxserver/prowlarr", "3.1.0.5799-ls170")
            self.assertEqual(upd, "3.2.1.5871-ls172")
            self.assertIn("linuxserver/prowlarr", m_fetch.call_args[0][0])

    def test_failed_manifest_inspect_does_not_long_cache_none(self):
        img = "linuxserver/prowlarr:latest"
        server_agent._update_cache.pop(img, None)
        t_now = server_agent.time.time()
        with mock.patch.object(server_agent.time, "time", return_value=t_now), \
             mock.patch.object(server_agent, "run_cmd", side_effect=[
                 (0, '["linuxserver/prowlarr@sha256:' + 'a' * 64 + '"]', ""),
                 (1, "", "timeout"),
             ]):
            res = server_agent.check_image_update(img, "latest", "sha256:" + "b" * 64)
            self.assertIsNone(res)
            cached_ts, cached_val = server_agent._update_cache[img]
            self.assertIsNone(cached_val)
            # Should expire in ~60s instead of 900s
            self.assertLess(t_now - cached_ts, server_agent._UPDATE_CHECK_INTERVAL_SEC)
            self.assertGreater(t_now - cached_ts, server_agent._UPDATE_CHECK_INTERVAL_SEC - 65.0)
        server_agent._update_cache.pop(img, None)

    def test_emit_webhook_uses_saved_config_url_without_env_var(self):
        sent = []
        server_agent._WEBHOOK_LAST_SENT.pop("high_cpu_test", None)
        with mock.patch.object(server_agent, "WEBHOOK_URL", ""), \
             mock.patch.object(server_agent, "_get_webhook_config", return_value={"webhookUrl": "https://ntfy.sh/saved-only"}), \
             mock.patch.object(server_agent, "send_push_webhook", side_effect=lambda t, b, priority="default", webhook_url=None: sent.append((t, b, webhook_url))):
            server_agent._emit_webhook_with_cooldown("high_cpu_test", "High CPU", "CPU 95%", "high")
        self.assertEqual(len(sent), 1)
        self.assertEqual(sent[0][2], "https://ntfy.sh/saved-only")
        server_agent._WEBHOOK_LAST_SENT.pop("high_cpu_test", None)

    def test_v430_data_usage_kuma_and_diagnostics_redaction(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "history.db")
            cap_path = os.path.join(tmpdir, "cap.json")
            kuma_path = os.path.join(tmpdir, "kuma.json")
            today = server_agent.time.strftime("%Y-%m-%d", server_agent.time.localtime())
            with mock.patch.object(server_agent, "_HISTORY_DB_PATH", db_path), \
                 mock.patch.object(server_agent, "_DATA_USAGE_CONFIG_PATH", cap_path), \
                 mock.patch.object(server_agent, "_KUMA_CONFIG_PATH", kuma_path):
                server_agent._init_history_db()
                server_agent._record_data_usage_delta(2 * 1024 ** 3, 1024 ** 3, day=today)
                server_agent._save_data_usage_cap(500)
                usage = server_agent.get_network_usage_summary()
                self.assertAlmostEqual(usage["todayRxGb"], 2.0, places=1)
                self.assertAlmostEqual(usage["todayTxGb"], 1.0, places=1)
                self.assertEqual(usage["capGb"], 500.0)

                server_agent._save_kuma_config("http://192.168.1.7:3001/", "homelab")
                cfg = server_agent._get_kuma_config()
                self.assertEqual(cfg["kumaUrl"], "http://192.168.1.7:3001")
                self.assertEqual(cfg["kumaSlug"], "homelab")

                with mock.patch.object(server_agent, "API_TOKEN", "super-secret-xyz"):
                    server_agent.logger.info("Test token Bearer super-secret-xyz")
                    diag = server_agent._get_diagnostic_logs()
                    self.assertNotIn("super-secret-xyz", diag)
                    self.assertIn("[REDACTED]", diag)

    def test_v431_kuma_metrics_service_usage_and_gpu(self):
        self.assertEqual(server_agent._parse_size_to_bytes("1.5GiB"), int(1.5 * 1024 ** 3))
        self.assertEqual(server_agent._parse_size_to_bytes("250MB"), 250 * 1000 ** 2)

        sample_metrics = (
            'monitor_status{monitor_id="1",monitor_name="Router",monitor_type="ping"} 1\n'
            'monitor_response_time{monitor_id="1",monitor_name="Router",monitor_type="ping"} 14.2\n'
            'monitor_status{monitor_id="2",monitor_name="NAS",monitor_type="http"} 0\n'
        )
        mons = server_agent._parse_kuma_metrics_text(sample_metrics)
        self.assertEqual(len(mons), 2)
        self.assertEqual(mons[0]["status"], "up")
        self.assertEqual(mons[0]["pingMs"], 14)
        self.assertEqual(mons[1]["status"], "down")

        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "history.db")
            cap_path = os.path.join(tmpdir, "cap.json")
            with mock.patch.object(server_agent, "_HISTORY_DB_PATH", db_path), \
                 mock.patch.object(server_agent, "_DATA_USAGE_CONFIG_PATH", cap_path):
                server_agent._init_history_db()
                server_agent._SVC_NET_PREV.clear()
                server_agent._SVC_NET_LAST_TS = 0.0
                server_agent._record_service_data_usage([{"id": "jellyfin", "netSummary": "100MB / 20MB"}])
                server_agent._SVC_NET_LAST_TS = 0.0
                server_agent._record_service_data_usage([{"id": "jellyfin", "netSummary": "250MB / 70MB"}])
                summary = server_agent.get_network_usage_summary()
                self.assertEqual(len(summary["services"]), 1)
                self.assertEqual(summary["services"][0]["id"], "jellyfin")

    def test_v432_arrow_net_summary_and_raw_counters(self):
        self.assertEqual(server_agent._parse_size_to_bytes("250MB ↓"), 250 * 1000 ** 2)
        self.assertEqual(server_agent._parse_size_to_bytes("70MiB ↑"), 70 * 1024 ** 2)
        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "history.db")
            cap_path = os.path.join(tmpdir, "cap.json")
            with mock.patch.object(server_agent, "_HISTORY_DB_PATH", db_path), \
                 mock.patch.object(server_agent, "_DATA_USAGE_CONFIG_PATH", cap_path):
                server_agent._init_history_db()
                server_agent._SVC_NET_PREV.clear()
                server_agent._prev_svc_net.clear()
                server_agent._SVC_NET_LAST_TS = 0.0
                server_agent._record_service_data_usage([{"id": "qbittorrent", "netSummary": "1.0GiB ↓ / 500MiB ↑"}])
                server_agent._SVC_NET_LAST_TS = 0.0
                server_agent._record_service_data_usage([{"id": "qbittorrent", "netSummary": "2.5GiB ↓ / 1.0GiB ↑"}])
                # Raw counter path from get_stats_map()
                server_agent._prev_svc_net["sonarr"] = (1.0, 100_000_000, 20_000_000)
                server_agent._SVC_NET_LAST_TS = 0.0
                server_agent._record_service_data_usage([{"id": "sonarr", "netSummary": ""}])
                server_agent._prev_svc_net["sonarr"] = (3.0, 600_000_000, 120_000_000)
                server_agent._SVC_NET_LAST_TS = 0.0
                server_agent._record_service_data_usage([{"id": "sonarr", "netSummary": ""}])
                summary = server_agent.get_network_usage_summary()
                ids = {s["id"] for s in summary["services"]}
                self.assertIn("qbittorrent", ids)
                self.assertIn("sonarr", ids)

    def test_v440_ntopng_config_pihole_leases_and_redaction(self):
        leases_txt = (
            "1735300000 aa:bb:cc:dd:ee:01 192.168.1.42 Pixel-9 01:aa:bb:cc:dd:ee:01\n"
            "1735300000 aa:bb:cc:dd:ee:02 192.168.1.50 Living-Room-TV *\n"
        )
        parsed = server_agent._parse_pihole_leases_text(leases_txt)
        self.assertEqual(parsed["byIp"]["192.168.1.42"], "Pixel-9")
        self.assertEqual(parsed["byMac"]["aa:bb:cc:dd:ee:02"], "Living-Room-TV")

        redacted = server_agent._redact_secrets("Authorization: Token super-ntop-token-123")
        self.assertNotIn("super-ntop-token-123", redacted)
        self.assertIn("[REDACTED]", redacted)

        with tempfile.TemporaryDirectory() as tmpdir:
            cfg_path = os.path.join(tmpdir, "ntopng_config.json")
            with mock.patch.object(server_agent, "_NTOPNG_CONFIG_PATH", cfg_path):
                saved = server_agent._save_ntopng_config("http://127.0.0.1:3000", ifid=1, ntopng_token="tok-abc")
                self.assertTrue(saved["hasToken"])
                self.assertEqual(saved["ifid"], 1)
                self.assertNotIn("tok-abc", str(saved))
                public_cfg = server_agent._get_ntopng_config()
                self.assertTrue(public_cfg["hasToken"])
                self.assertNotIn("ntopngToken", public_cfg)
                cleared = server_agent._save_ntopng_config("", ifid=0, ntopng_token="")
                self.assertFalse(cleared["hasToken"])

    def test_v441_ntopng7_recvd_thpt_and_lan_filter(self):
        raw_hosts = [
            {
                "ip": "8.8.8.8", "mac": "aa:00:00:00:00:01", "name": "dns.google",
                "is_localhost": False, "bytes": {"total": 5104, "sent": 3228, "recvd": 1876},
                "thpt": {"bps": 1000.0, "pps": 1.0},
            },
            {
                "ip": "100.87.178.84", "mac": "aa:00:00:00:00:02", "name": "tailscale",
                "is_localhost": True, "bytes": {"total": 9999999, "sent": 5000000, "recvd": 4999999},
                "thpt": {"bps": 0.0, "pps": 0.0},
            },
            {
                "ip": "192.168.1.7", "mac": "aa:00:00:00:00:03", "name": "server",
                "is_localhost": True, "bytes": {"total": 9999999, "sent": 5000000, "recvd": 4999999},
                "thpt": {"bps": 0.0, "pps": 0.0},
            },
            {
                "ip": "192.168.1.42", "mac": "aa:00:00:00:00:04", "name": "I2405",
                "is_localhost": True, "is_broadcast_domain": True,
                "bytes": {"total": 2_200_000_000, "sent": 180_000_000, "recvd": 2_020_000_000},
                "thpt": {"bps": 12_500_000.0, "pps": 1200.0},
            },
            {
                "ip": "192.168.1.33", "mac": "aa:00:00:00:00:05", "name": "$b6804cc0-1bb3-318b-d344-58d0071702e2 [Google TV]",
                "is_localhost": True, "is_broadcast_domain": True,
                "bytes": {"total": 16_908_493, "sent": 1_281_580, "recvd": 15_626_913},
                "thpt": {"bps": 0.0, "pps": 0.0},
            },
        ]
        devs, sum_bps = server_agent._parse_ntopng_hosts(raw_hosts, {"byIp": {}, "byMac": {}}, host_ips={"192.168.1.7"})
        self.assertEqual(len(devs), 2)
        self.assertEqual(devs[0]["hostname"], "I2405")
        self.assertEqual(devs[1]["hostname"], "Google TV")
        self.assertGreater(devs[0]["rxGb"], 1.8)
        self.assertGreater(devs[0]["txGb"], 0.1)
        self.assertEqual(devs[0]["rxMbps"], 12.5)
        self.assertTrue(devs[0]["active"])
        self.assertEqual(sum_bps, 12_500_000.0)

        # Custom ntopng alias overrides Pi-hole DHCP hardware hostname
        alias_hosts = [
            {
                "ip": "192.168.1.35", "mac": "aa:00:00:00:00:04", "name": "iQOO neo 10",
                "is_localhost": True, "is_broadcast_domain": True,
                "bytes": {"total": 1000, "sent": 400, "recvd": 600},
                "thpt": {"bps": 0.0, "pps": 0.0},
            }
        ]
        devs_alias, _ = server_agent._parse_ntopng_hosts(
            alias_hosts,
            {"byIp": {"192.168.1.35": "I2405"}, "byMac": {}},
            host_ips={"192.168.1.7"},
        )
        self.assertEqual(devs_alias[0]["hostname"], "iQOO neo 10")



    def test_v520_lan_persistence_infra_filter_bytes_and_gateway_adjust(self):
        # 1. Infra IPs (default gateway & unnamed .254 AP) are excluded; real named .254 stays;
        #    small byte counts are preserved exactly; sorted by totalBytes descending.
        raw_hosts = [
            {
                "ip": "192.168.1.1", "mac": "aa:00:00:00:00:01", "name": "192.168.1.1",
                "is_localhost": True, "bytes": {"sent": 500_000, "recvd": 500_000}, "thpt": {"bps": 0.0},
            },
            {
                "ip": "192.168.1.254", "mac": "aa:00:00:00:00:fe", "name": "192.168.1.254",
                "is_localhost": True, "bytes": {"sent": 100_000, "recvd": 200_000}, "thpt": {"bps": 0.0},
            },
            {
                "ip": "192.168.1.40", "mac": "aa:00:00:00:00:40", "name": "SmallPhone",
                "is_localhost": True, "bytes": {"sent": 120_000, "recvd": 310_000}, "thpt": {"bps": 20_000_000.0},
            },
            {
                "ip": "192.168.1.50", "mac": "aa:00:00:00:00:50", "name": "BigTV",
                "is_localhost": True, "bytes": {"sent": 5_000_000, "recvd": 250_000_000}, "thpt": {"bps": 0.0},
            },
        ]
        devs, _ = server_agent._parse_ntopng_hosts(
            raw_hosts, {"byIp": {}, "byMac": {}},
            host_ips={"192.168.1.7"}, infra_ips={"192.168.1.1"}
        )
        self.assertEqual([d["hostname"] for d in devs], ["BigTV", "SmallPhone"])
        self.assertEqual(devs[1]["rxBytes"], 310_000)
        self.assertEqual(devs[1]["txBytes"], 120_000)
        self.assertEqual(devs[1]["totalBytes"], 430_000)

        # Named .254 client via Pi-hole DHCP must NOT be dropped
        named_254 = [
            {
                "ip": "192.168.1.254", "mac": "aa:00:00:00:00:99", "name": "192.168.1.254",
                "is_localhost": True, "bytes": {"sent": 1000, "recvd": 2000}, "thpt": {"bps": 0.0},
            }
        ]
        kept, _ = server_agent._parse_ntopng_hosts(
            named_254, {"byIp": {"192.168.1.254": "GuestPhone"}, "byMac": {}},
            host_ips={"192.168.1.7"}, infra_ips={"192.168.1.1"}
        )
        self.assertEqual(len(kept), 1)
        self.assertEqual(kept[0]["hostname"], "GuestPhone")

        # 2. SQLite restart-safe delta persistence & idle device visibility
        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "history.db")
            with mock.patch.object(server_agent, "_HISTORY_DB_PATH", db_path),                  mock.patch.object(server_agent, "_LAN_DEV_PREV", {}),                  mock.patch.object(server_agent, "_LAN_DEV_LAST_TS", 0.0),                  mock.patch.object(server_agent, "_LAN_FWD_DELTA_PENDING", [0, 0]):
                server_agent._init_history_db()
                import time as _t
                now_ts = _t.time()
                # First poll establishes baseline (0 delta)
                server_agent._record_lan_device_usage([
                    {"ip": "192.168.1.35", "mac": "aa:bb:cc:dd:ee:35", "hostname": "I2405", "rxBytes": 1_000_000, "txBytes": 200_000}
                ], force=True, now=now_ts)
                # Second poll records positive delta
                server_agent._record_lan_device_usage([
                    {"ip": "192.168.1.35", "mac": "aa:bb:cc:dd:ee:35", "hostname": "I2405", "rxBytes": 3_000_000, "txBytes": 700_000}
                ], force=True, now=now_ts + 60)
                # Third poll simulates ntopng restart (counter drops) -> new counter counted as delta
                server_agent._record_lan_device_usage([
                    {"ip": "192.168.1.35", "mac": "aa:bb:cc:dd:ee:35", "hostname": "I2405", "rxBytes": 500_000, "txBytes": 100_000}
                ], force=True, now=now_ts + 120)

                # Verify summary retains idle device when live_devices is empty
                summary = server_agent._get_lan_usage_summary(live_devices=[], now=now_ts + 180)
                self.assertEqual(summary["todayRxBytes"], 2_500_000)
                self.assertEqual(summary["todayTxBytes"], 600_000)
                self.assertEqual(len(summary["devices"]), 1)
                self.assertEqual(summary["devices"][0]["hostname"], "I2405")
                self.assertEqual(summary["devices"][0]["totalBytes"], 3_100_000)
                self.assertFalse(summary["devices"][0]["active"])

                # 3. Single-NIC gateway double-count adjustment
                with mock.patch.object(server_agent, "_is_ip_forward_enabled", return_value=True):
                    # Raw eno1 sees 2.5MB fwd_rx + 0.6MB fwd_tx in BOTH directions + 1MB server DL
                    adj_rx, adj_tx = server_agent._adjust_gateway_net_deltas(
                        raw_rx_delta=2_500_000 + 600_000 + 1_000_000,
                        raw_tx_delta=2_500_000 + 600_000,
                    )
                    self.assertEqual(adj_rx, 3_500_000)
                    self.assertEqual(adj_tx, 600_000)

    def test_v513_kernel_counters_billing_cycle_aliases_and_alerts(self):
        # 1. Billing cycle boundary calculation (day >= startDay vs day < startDay)
        import datetime as _dt
        d_after = _dt.datetime(2026, 12, 20, 12, 0).timestamp()
        self.assertEqual(server_agent._compute_billing_cycle(15, d_after), ("2026-12-15", "2027-01-14"))
        d_before = _dt.datetime(2026, 12, 10, 12, 0).timestamp()
        self.assertEqual(server_agent._compute_billing_cycle(15, d_before), ("2026-11-15", "2026-12-14"))
        self.assertEqual(server_agent._compute_billing_cycle(1, d_before), ("2026-12-01", "2026-12-31"))
        # Clamped to 1..28
        self.assertEqual(server_agent._compute_billing_cycle(31, d_after), ("2026-11-28", "2026-12-27"))

        # 2. iptables -nvx -L NODEVIGIL_LAN parser
        sample_ipt = "\n".join([
            "Chain NODEVIGIL_LAN (1 references)",
            "    pkts      bytes target     prot opt in     out     source               destination",
            "     120   15000000 RETURN     0    --  *      *       0.0.0.0/0            192.168.1.35",
            "      40    2000000 RETURN     0    --  *      *       192.168.1.35         0.0.0.0/0",
            "       5     500000 RETURN     0    --  *      *       0.0.0.0/0            192.168.1.50",
        ])
        parsed = server_agent._parse_iptables_lan_counters(sample_ipt)
        self.assertEqual(parsed["192.168.1.35"], (15_000_000, 2_000_000))
        self.assertEqual(parsed["192.168.1.50"], (500_000, 0))

        # 3. Data-cap alerts (80% & 95% fire once per cycle), aliases, history, and new-device alerts
        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "history.db")
            sent = []
            def _fake_webhook(title, body, severity="info"):
                sent.append((title, body, severity))

            with mock.patch.object(server_agent, "_HISTORY_DB_PATH", db_path), \
                 mock.patch.object(server_agent, "_LAN_DEV_PREV", {}), \
                 mock.patch.object(server_agent, "_LAN_DEV_LAST_TS", 0.0), \
                 mock.patch.object(server_agent, "_LAN_FWD_DELTA_PENDING", [0, 0]), \
                 mock.patch.object(server_agent, "send_push_webhook", side_effect=_fake_webhook), \
                 mock.patch.object(server_agent, "_get_webhook_config", return_value={"notifyNewDevice": True}):
                server_agent._init_history_db()

                # Data-cap alerts: 75% -> none; 82% -> 80% warning; repeat 85% -> none; 96% -> 95% critical
                server_agent._check_data_cap_alerts("2026-12-15", 75.0, 100.0, now_ts=d_after)
                self.assertEqual(len(sent), 0)
                server_agent._check_data_cap_alerts("2026-12-15", 82.0, 100.0, now_ts=d_after)
                self.assertEqual(len(sent), 1)
                self.assertIn("80%", sent[0][0])
                server_agent._check_data_cap_alerts("2026-12-15", 85.0, 100.0, now_ts=d_after)
                self.assertEqual(len(sent), 1)
                server_agent._check_data_cap_alerts("2026-12-15", 96.0, 100.0, now_ts=d_after)
                self.assertEqual(len(sent), 2)
                self.assertEqual(sent[1][2], "critical")

                # New-device alerts: first poll seeds silently; second poll alerts only new MAC
                sent.clear()
                server_agent._check_new_lan_devices([
                    {"mac": "aa:bb:cc:dd:ee:01", "ip": "192.168.1.10", "hostname": "PhoneA"},
                    {"mac": "aa:bb:cc:dd:ee:02", "ip": "192.168.1.11", "hostname": "TV"},
                ], now_ms=1000)
                self.assertEqual(len(sent), 0)
                server_agent._check_new_lan_devices([
                    {"mac": "aa:bb:cc:dd:ee:01", "ip": "192.168.1.10", "hostname": "PhoneA"},
                    {"mac": "aa:bb:cc:dd:ee:03", "ip": "192.168.1.12", "hostname": "LaptopNew"},
                ], now_ms=2000)
                self.assertEqual(len(sent), 1)
                self.assertIn("LaptopNew", sent[0][1])

                # Device alias overrides DHCP / existing hostname & appears in 14-day history
                server_agent._record_lan_device_usage([
                    {"ip": "192.168.1.10", "mac": "aa:bb:cc:dd:ee:01", "hostname": "PhoneA", "rxBytes": 1000, "txBytes": 500}
                ], force=True, now=d_after)
                server_agent._record_lan_device_usage([
                    {"ip": "192.168.1.10", "mac": "aa:bb:cc:dd:ee:01", "hostname": "PhoneA", "rxBytes": 6000, "txBytes": 2500}
                ], force=True, now=d_after + 60)
                server_agent._save_device_alias("aa:bb:cc:dd:ee:01", "My iQOO")
                hist = server_agent._get_lan_device_history("aa:bb:cc:dd:ee:01", days=14, now=d_after + 120)
                self.assertEqual(hist["alias"], "My iQOO")
                self.assertEqual(hist["hostname"], "My iQOO")
                self.assertEqual(len(hist["daily"]), 1)
                self.assertEqual(hist["daily"][0]["rxBytes"], 5000)
                self.assertEqual(hist["daily"][0]["txBytes"], 2000)

    def test_v514_kernel_rule_dedup_across_restarts(self):
        sample_rules = "\n".join([
            "-N NODEVIGIL_LAN",
            "-A NODEVIGIL_LAN -d 192.168.1.35/32",
            "-A NODEVIGIL_LAN -s 192.168.1.35/32",
            "-A NODEVIGIL_LAN -d 192.168.1.50/32",
        ])
        dst, src = server_agent._parse_iptables_existing_rules(sample_rules)
        self.assertEqual(dst, {"192.168.1.35", "192.168.1.50"})
        self.assertEqual(src, {"192.168.1.35"})

        cmds = []
        def _fake_run(cmd, timeout=3):
            cmds.append(cmd)
            if cmd[:4] == ["iptables", "-n", "-S", "NODEVIGIL_LAN"]:
                return 0, sample_rules, ""
            if cmd[:3] == ["iptables", "-C", "NODEVIGIL_LAN"]:
                # Simulate missing rule
                return 1, "", ""
            return 0, "", ""

        with mock.patch.object(server_agent, "_KERNEL_SYNCED_IPS", set()), \
             mock.patch.object(server_agent, "_ensure_kernel_lan_chain", return_value=True), \
             mock.patch.object(server_agent, "run_cmd", side_effect=_fake_run):
            ok = server_agent._sync_kernel_lan_rules(["192.168.1.35", "192.168.1.50"])
            self.assertTrue(ok)
            appended = [c for c in cmds if c[:3] == ["iptables", "-A", "NODEVIGIL_LAN"]]
            # 192.168.1.35 already has both -d and -s; 192.168.1.50 only lacks -s
            self.assertEqual(appended, [["iptables", "-A", "NODEVIGIL_LAN", "-s", "192.168.1.50"]])

    def test_v515_iptables_8col_parser_live_delta_and_persist_prev(self):
        # 1. Real 8-column target-less output from user's server
        real_out = "\n".join([
            "Chain NODEVIGIL_LAN (1 references)",
            "    pkts      bytes target     prot opt in     out     source               destination",
            "      43    15499            0    --  *      *       0.0.0.0/0            192.168.1.227",
            "      39    16604            0    --  *      *       192.168.1.227        0.0.0.0/0",
            " 5121637 6639234198            0    --  *      *       0.0.0.0/0            192.168.1.35",
            "  729210 76784715            0    --  *      *       192.168.1.35         0.0.0.0/0",
        ])
        parsed = server_agent._parse_iptables_lan_counters(real_out)
        self.assertEqual(parsed["192.168.1.35"], (6_639_234_198, 76_784_715))
        self.assertEqual(parsed["192.168.1.227"], (15_499, 16_604))

        # 2. Live pending delta before 60s flush + restart-safe kernel_last_counters reload
        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "history.db")
            with mock.patch.object(server_agent, "_HISTORY_DB_PATH", db_path), \
                 mock.patch.object(server_agent, "_LAN_DEV_PREV", {}), \
                 mock.patch.object(server_agent, "_LAN_DEV_PREV_LOADED", False), \
                 mock.patch.object(server_agent, "_LAN_DEV_LAST_TS", 0.0), \
                 mock.patch.object(server_agent, "_LAN_FWD_DELTA_PENDING", [0, 0]):
                server_agent._init_history_db()
                import time as _t
                t0 = _t.time()
                # First flush seeds prev = (1000, 200)
                server_agent._record_lan_device_usage([
                    {"ip": "192.168.1.35", "mac": "aa:bb:cc:dd:ee:35", "hostname": "iQOO Neo 10", "rxBytes": 1000, "txBytes": 200}
                ], force=True, now=t0)
                # Second flush records (+4000, +800) and saves prev = (5000, 1000) in SQLite
                server_agent._record_lan_device_usage([
                    {"ip": "192.168.1.35", "mac": "aa:bb:cc:dd:ee:35", "hostname": "iQOO Neo 10", "rxBytes": 5000, "txBytes": 1000}
                ], force=True, now=t0 + 60)

                # Before next 60s flush, live summary immediately includes pending delta (+3000, +500)
                summary = server_agent._get_lan_usage_summary([
                    {"ip": "192.168.1.35", "mac": "aa:bb:cc:dd:ee:35", "hostname": "iQOO Neo 10", "rxBytes": 8000, "txBytes": 1500}
                ], now=t0 + 70)
                self.assertEqual(summary["todayRxBytes"], 7000)
                self.assertEqual(summary["todayTxBytes"], 1300)
                self.assertEqual(summary["devices"][0]["totalBytes"], 8300)

                # Simulate agent restart: clear in-memory prev & flag, reload from SQLite
                server_agent._LAN_DEV_PREV.clear()
                server_agent._LAN_DEV_PREV_LOADED = False
                server_agent._record_lan_device_usage([
                    {"ip": "192.168.1.35", "mac": "aa:bb:cc:dd:ee:35", "hostname": "iQOO Neo 10", "rxBytes": 8000, "txBytes": 1500}
                ], force=True, now=t0 + 120)
                after_restart = server_agent._get_lan_usage_summary([], now=t0 + 125)
                self.assertEqual(after_restart["todayRxBytes"], 7000)
                self.assertEqual(after_restart["todayTxBytes"], 1300)


    def test_v518_parse_ps_processes_with_spaces(self):
        sample = "\n".join([
            "    PID %CPU %MEM COMMAND",
            "   1234  4.2  1.5 Isolated Web Co",
            "   2345  1.0  0.3 Web Content",
            "    bad line here",
            "   3456  0.5  0.2 python3",
        ])
        procs = server_agent._parse_ps_processes(sample)
        self.assertEqual(len(procs), 3)
        self.assertEqual(procs[0], {
            "pid": 1234,
            "command": "Isolated Web Co",
            "cpuPercent": 4.2,
            "memoryPercent": 1.5,
        })
        self.assertEqual(procs[1]["command"], "Web Content")
        self.assertEqual(procs[2]["command"], "python3")

    def test_v5116_lan_dual_ip_same_mac_no_ping_pong(self):
        import tempfile
        with tempfile.TemporaryDirectory() as tmp:
            db_path = os.path.join(tmp, "hist.db")
            with mock.patch.object(server_agent, "_HISTORY_DB_PATH", db_path), \
                 mock.patch.object(server_agent, "_LAN_DEV_PREV", {}), \
                 mock.patch.object(server_agent, "_LAN_DEV_PREV_LOADED", True), \
                 mock.patch.object(server_agent, "_LAN_DEV_LAST_TS", 0.0), \
                 mock.patch.object(server_agent, "_LAN_FWD_DELTA_PENDING", [0, 0]):
                server_agent._init_history_db()
                t0 = 1798761600.0  # deterministic timestamp
                mac = "aa:bb:cc:dd:ee:35"
                # Tick 1: baseline both old IP (.35, 19 GB) and new IP (.146, 1 GB) sharing the same MAC
                server_agent._record_lan_device_usage([
                    {"ip": "192.168.1.35", "mac": mac, "hostname": "Iqoo neo 10", "rxBytes": 19_000_000_000, "txBytes": 500_000_000, "active": False},
                    {"ip": "192.168.1.146", "mac": mac, "hostname": "Iqoo neo 10", "rxBytes": 1_000_000_000, "txBytes": 100_000_000, "active": True},
                ], force=True, now=t0)
                s1 = server_agent._get_lan_usage_summary([], now=t0 + 1)
                self.assertEqual(s1["todayRxBytes"], 0)
                self.assertEqual(s1["todayTxBytes"], 0)

                # Tick 2: only .146 gains +50 MB rx / +10 MB tx (no ping-pong!)
                server_agent._record_lan_device_usage([
                    {"ip": "192.168.1.35", "mac": mac, "hostname": "Iqoo neo 10", "rxBytes": 19_000_000_000, "txBytes": 500_000_000, "active": False},
                    {"ip": "192.168.1.146", "mac": mac, "hostname": "Iqoo neo 10", "rxBytes": 1_050_000_000, "txBytes": 110_000_000, "active": True},
                ], force=True, now=t0 + 60)
                s2 = server_agent._get_lan_usage_summary([], now=t0 + 61)
                self.assertEqual(s2["todayRxBytes"], 50_000_000)
                self.assertEqual(s2["todayTxBytes"], 10_000_000)
                self.assertEqual(s2["devices"][0]["ip"], "192.168.1.146")

                # Tick 3: steady counters -> 0 additional bytes
                server_agent._record_lan_device_usage([
                    {"ip": "192.168.1.35", "mac": mac, "hostname": "Iqoo neo 10", "rxBytes": 19_000_000_000, "txBytes": 500_000_000, "active": False},
                    {"ip": "192.168.1.146", "mac": mac, "hostname": "Iqoo neo 10", "rxBytes": 1_050_000_000, "txBytes": 110_000_000, "active": True},
                ], force=True, now=t0 + 120)
                s3 = server_agent._get_lan_usage_summary([], now=t0 + 121)
                self.assertEqual(s3["todayRxBytes"], 50_000_000)
                self.assertEqual(s3["todayTxBytes"], 10_000_000)


if __name__ == "__main__":
    unittest.main()

from __future__ import annotations

import argparse
import base64
import io
import json
import os
import platform
import re
import secrets
import shutil
import socket
import ssl
import subprocess
import sys
import tarfile
import threading
import time
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any
from urllib.parse import parse_qs, quote, unquote, urlparse

from . import VERSION
from .accounts import (
    check_acp_supported,
    check_agy_login,
    fetch_agy_models,
    fetch_agy_usage,
    get_agy_env,
    invalidate_usage_cache,
    load_accounts_state,
    resolve_agy_binary,
    save_accounts_state,
    start_interactive_agy_login,
    submit_interactive_agy_login_code,
    warmup_agy_caches,
)
from .chat_runner import prepare_and_launch_chat_run
from .config import (
    get_cert_sha256_fingerprint,
    get_config,
    get_disk_stats,
    get_memory_stats,
    init_self_signed_tls,
    load_config,
    read_json_file,
    spawn_process_group_kwargs,
    terminate_process_tree,
)
from .conversations import (
    add_hidden_ids,
    build_merge_prompt,
    delete_conversations_from_history,
    fork_conversation_record,
    load_all_conversations,
    load_branches_index,
    load_conversation_messages,
    load_history,
    save_branches_index,
    search_conversations,
)
from .runs import (
    ACTIVE_RUNS,
    ACTIVE_RUNS_LOCK,
    CHAT_RUNS,
    CHAT_RUNS_LOCK,
    MAX_PERSISTED_RUN_LOGS,
    cancel_active_run,
    list_recent_runs,
    load_persisted_run,
    prune_old_chat_runs,
    register_active_run,
    resolve_elicitation,
    resolve_permission,
    unregister_active_run,
)
from .workspace import (
    MAX_RAW_DOWNLOAD_BYTES,
    cleanup_server_cache,
    git_branches_info,
    git_diff_text,
    git_push_selective,
    git_status_info,
    guess_mime_type,
    inspect_project,
    inspect_server_cache,
    list_directory_entries,
    list_git_changes,
    list_project_files,
    parse_vcd_file,
    resolve_downloadable_file,
    resolve_project_file_smart,
    restore_git_checkpoint,
    run_git,
    safe_project_path,
)

DEPLOY_FILES = {
    "/deploy/termux.sh": "deploy-termux.sh",
    "/deploy/server.py": "server.py",
}

_AUTH_FAIL_LOCK = threading.Lock()
_AUTH_FAIL_TRACKER: dict[str, dict[str, Any]] = {}
_AUTH_FAIL_WINDOW = 60.0
_AUTH_FAIL_THRESHOLD = 8


def _server_root_dir() -> Path:
    return Path(__file__).resolve().parent.parent


def _build_gateway_bundle_tar_gz() -> bytes:
    """Pack server.py + agy_gateway/*.py into an in-memory tar.gz for 1-click Termux updates."""
    root = _server_root_dir()
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w:gz") as tar:
        entry = root / "server.py"
        if entry.is_file():
            tar.add(entry, arcname="server.py")
        pkg = root / "agy_gateway"
        if pkg.is_dir():
            for py_f in sorted(pkg.glob("*.py")):
                tar.add(py_f, arcname=f"agy_gateway/{py_f.name}")
    return buf.getvalue()


class GatewayHandler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt: str, *args: Any) -> None:
        sys.stdout.write(f"[{time.strftime('%H:%M:%S')}] {self.address_string()} - {fmt % args}\n")
        sys.stdout.flush()

    def _send_cors_headers(self) -> None:
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Headers", "Authorization, Content-Type")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")

    def _send_json(self, payload: Any, status: int = 200) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self._send_cors_headers()
        self.end_headers()
        self.wfile.write(body)

    def _send_sse_headers(self) -> None:
        self.close_connection = True
        self.send_response(HTTPStatus.OK)
        self.send_header("Content-Type", "text/event-stream; charset=utf-8")
        self.send_header("Cache-Control", "no-cache")
        self.send_header("X-Accel-Buffering", "no")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Connection", "close")
        self.end_headers()

    def _send_sse(self, event_name: str, data: Any, event_id: int | None = None) -> bool:
        try:
            payload = json.dumps(data, ensure_ascii=False)
            id_prefix = f"id: {event_id}\n" if event_id is not None else ""
            self.wfile.write(f"{id_prefix}event: {event_name}\ndata: {payload}\n\n".encode("utf-8"))
            self.wfile.flush()
            return True
        except Exception:
            return False

    def _send_sse_ping(self) -> bool:
        try:
            self.wfile.write(b": ping\n\n")
            self.wfile.flush()
            return True
        except Exception:
            return False

    def _send_raw_file(self, target: Path, rel_path: str = "") -> None:
        st = target.stat()
        size = st.st_size
        if size > MAX_RAW_DOWNLOAD_BYTES:
            self._send_json({"error": f"文件超过 {MAX_RAW_DOWNLOAD_BYTES // (1024 * 1024)}MB 限制"}, status=413)
            return
        etag = f'"{st.st_mtime_ns:x}-{size:x}"'
        inm = (self.headers.get("If-None-Match") or "").strip()
        if inm and (inm == etag or inm.strip('"') == etag.strip('"')):
            self.send_response(HTTPStatus.NOT_MODIFIED)
            self.send_header("ETag", etag)
            self.send_header("Cache-Control", "no-cache")
            self._send_cors_headers()
            self.end_headers()
            return
        encoded = quote(target.name)
        self.send_response(HTTPStatus.OK)
        self.send_header("Content-Type", guess_mime_type(target))
        self.send_header("Content-Length", str(size))
        self.send_header("ETag", etag)
        self.send_header("X-File-Mtime", str(int(st.st_mtime)))
        self.send_header("Cache-Control", "no-cache")
        self.send_header("Content-Disposition", f"inline; filename*=UTF-8''{encoded}")
        self.send_header("X-File-Name", encoded)
        if rel_path:
            self.send_header("X-File-Path", quote(rel_path))
        self._send_cors_headers()
        self.end_headers()
        with target.open("rb") as fh:
            while chunk := fh.read(65536):
                self.wfile.write(chunk)

    def _send_deploy_asset(self, path: str) -> None:
        cfg = get_config()
        if path == "/deploy/bundle.tar.gz":
            blob = _build_gateway_bundle_tar_gz()
            self.send_response(HTTPStatus.OK)
            self.send_header("Content-Type", "application/gzip")
            self.send_header("Content-Length", str(len(blob)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(blob)
            return

        src = _server_root_dir() / DEPLOY_FILES[path]
        if not src.is_file():
            self._send_json({"error": f"服务器上缺少 {src.name}"}, status=HTTPStatus.NOT_FOUND)
            return
        text = src.read_text(encoding="utf-8").replace("\r\n", "\n")
        if path.endswith(".sh"):
            default_proto = "https" if (cfg.tls_enabled or isinstance(self.connection, ssl.SSLSocket)) else "http"
            proto = (self.headers.get("X-Forwarded-Proto") or default_proto).split(",")[0].strip()
            host = self.headers.get("X-Forwarded-Host") or self.headers.get("Host") or ""
            if re.fullmatch(r"[A-Za-z0-9.\-\[\]:]+", host) and proto in ("http", "https"):
                text = text.replace(
                    'AGY_POCKET_BASE="${AGY_POCKET_BASE:-}"',
                    f'AGY_POCKET_BASE="${{AGY_POCKET_BASE:-{proto}://{host}}}"',
                    1,
                )
        body = text.encode("utf-8")
        self.send_response(HTTPStatus.OK)
        self.send_header("Content-Type", "text/plain; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def _read_json_body(self) -> dict[str, Any]:
        length = int(self.headers.get("Content-Length", "0") or "0")
        if length <= 0:
            return {}
        if length > 18 * 1024 * 1024:
            raise ValueError("请求体过大")
        return json.loads(self.rfile.read(length).decode("utf-8"))

    def _check_auth(self, qs: dict[str, list[str]]) -> bool:
        cfg = get_config()
        if not cfg.token:
            return True
        ip = (self.client_address[0] if self.client_address else "") or "unknown"
        now = time.time()
        with _AUTH_FAIL_LOCK:
            rec = _AUTH_FAIL_TRACKER.get(ip)
            if rec and float(rec.get("blocked_until") or 0.0) > now:
                retry = max(1, int(float(rec["blocked_until"]) - now))
                self._send_json({"error": f"鉴权失败次数过多，请在 {retry} 秒后重试"}, status=HTTPStatus.TOO_MANY_REQUESTS)
                return False

        auth = self.headers.get("Authorization", "")
        cand = auth[7:].strip() if auth.startswith("Bearer ") else ""
        if cand and secrets.compare_digest(cand, cfg.token):
            with _AUTH_FAIL_LOCK:
                _AUTH_FAIL_TRACKER.pop(ip, None)
            return True
        if cfg.allow_query_token and (qt := (qs.get("token") or [""])[0]) and secrets.compare_digest(qt, cfg.token):
            with _AUTH_FAIL_LOCK:
                _AUTH_FAIL_TRACKER.pop(ip, None)
            return True

        with _AUTH_FAIL_LOCK:
            rec = _AUTH_FAIL_TRACKER.get(ip)
            if not rec or (now - float(rec.get("first_ts") or 0.0) > _AUTH_FAIL_WINDOW):
                rec = {"count": 1, "first_ts": now, "blocked_until": 0.0, "strikes": int(rec.get("strikes", 0)) if rec else 0}
            else:
                rec["count"] = int(rec.get("count", 0)) + 1
            if rec["count"] >= _AUTH_FAIL_THRESHOLD:
                rec["strikes"] = int(rec.get("strikes", 0)) + 1
                rec.update(blocked_until=now + min(120.0, 30.0 * (2 ** (rec["strikes"] - 1))), count=0, first_ts=now)
            _AUTH_FAIL_TRACKER[ip] = rec
            if len(_AUTH_FAIL_TRACKER) > 500:
                for stale_ip in [k for k, r in _AUTH_FAIL_TRACKER.items() if now - float(r.get("first_ts") or 0.0) > 600][:250]:
                    _AUTH_FAIL_TRACKER.pop(stale_ip, None)

        self._send_json({"error": "未授权：请检查访问密钥 (Token)"}, status=HTTPStatus.UNAUTHORIZED)
        return False

    def _resolve_existing_project(self, project_name: str) -> Path | None:
        try:
            pdir = safe_project_path(project_name)
        except ValueError as e:
            self._send_json({"error": str(e)}, status=400)
            return None
        if not pdir.exists():
            self._send_json({"error": f"项目不存在: {project_name}"}, status=404)
            return None
        return pdir

    def _tail_chat_run(self, run_rec: dict[str, Any], after_seq: int = 0) -> None:
        cond: threading.Condition = run_rec["cond"]
        last_sent = after_seq
        while True:
            with cond:
                batch = [ev for ev in run_rec["events"] if ev[0] > last_sent]
                is_done = bool(run_rec.get("done"))
                if not batch and not is_done:
                    cond.wait(timeout=15.0)
                    batch = [ev for ev in run_rec["events"] if ev[0] > last_sent]
                    is_done = bool(run_rec.get("done"))
            if not batch:
                if is_done or not self._send_sse_ping():
                    break
                continue
            for seq, ev_name, payload in batch:
                if not self._send_sse(ev_name, payload, event_id=seq):
                    return
                last_sent = seq
            if is_done:
                break

    def _handle_exec_stream(self, pdir: Path, cmd: str) -> None:
        run_id = f"term_{secrets.token_hex(6)}"
        self._send_sse_headers()
        self._send_sse("run_started", {"run_id": run_id, "command": cmd, "cwd": str(pdir)})
        proc: subprocess.Popen[str] | None = None
        try:
            proc = subprocess.Popen(
                cmd, shell=True, cwd=str(pdir), stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                text=True, encoding="utf-8", errors="replace", bufsize=1, **spawn_process_group_kwargs(),
            )
            register_active_run(run_id, proc=proc)
            assert proc.stdout is not None
            for line in proc.stdout:
                if not self._send_sse("log", {"text": line.rstrip("\r\n")}):
                    break
            self._send_sse("done", {"run_id": run_id, "exit_code": proc.wait()})
        except Exception as e:
            self._send_sse("error", {"message": str(e)})
        finally:
            unregister_active_run(run_id)
            terminate_process_tree(proc, timeout=2.0)

    def do_OPTIONS(self) -> None:
        self.send_response(HTTPStatus.NO_CONTENT)
        self._send_cors_headers()
        self.end_headers()

    def do_GET(self) -> None:
        cfg = get_config()
        parsed = urlparse(self.path)
        path, qs = (parsed.path.rstrip("/") or "/"), parse_qs(parsed.query)

        if path == "/health":
            agy = resolve_agy_binary()
            self._send_json({"ok": True, "service": "agy-pocket-gateway", "version": VERSION, "hostname": socket.gethostname(), "os": platform.system(), "agy_installed": agy is not None})
            return
        if path in DEPLOY_FILES or path == "/deploy/bundle.tar.gz":
            self._send_deploy_asset(path)
            return
        if not self._check_auth(qs):
            return

        if path == "/api/info":
            agy = resolve_agy_binary()
            logged_in, email = check_agy_login(agy)
            self._send_json({
                "ok": True, "version": VERSION, "hostname": socket.gethostname(),
                "os": f"{platform.system()} {platform.release()}", "arch": platform.machine(),
                "workspace_root": str(cfg.workspace_root), "agy_installed": agy is not None,
                "agy_path": agy or "", "agy_logged_in": logged_in, "account": email,
                "acp_supported": bool(cfg.prefer_acp and check_acp_supported(agy)),
                "git_installed": shutil.which("git") is not None,
                "iverilog_installed": shutil.which("iverilog") is not None,
                "verilator_installed": shutil.which("verilator") is not None,
                "tls_enabled": cfg.tls_enabled,
                "tls_fingerprint": get_cert_sha256_fingerprint(cfg.tls_cert) if cfg.tls_enabled else "",
                "allow_git_push": cfg.allow_git_push,
                **get_memory_stats(), **get_disk_stats(),
            })
            return

        if path == "/api/runs":
            self._send_json({"ok": True, "runs": list_recent_runs(MAX_PERSISTED_RUN_LOGS)})
            return

        if m_run := re.match(r"^/api/runs/([^/]+)/stream$", path):
            run_id = unquote(m_run.group(1))
            try:
                after_seq = int((qs.get("after") or ["0"])[0] or "0")
            except ValueError:
                after_seq = 0
            prune_old_chat_runs()
            with CHAT_RUNS_LOCK:
                run_rec = CHAT_RUNS.get(run_id)
            run_rec = run_rec or load_persisted_run(run_id)
            if not run_rec:
                self._send_json({"error": "未找到该任务或任务缓存已过期"}, status=404)
                return
            self._send_sse_headers()
            self._tail_chat_run(run_rec, after_seq=after_seq)
            return

        if path == "/api/usage":
            force = (qs.get("refresh") or ["0"])[0] in ("1", "true", "yes")
            self._send_json(fetch_agy_usage(resolve_agy_binary(), force_refresh=force))
            return

        if path == "/api/accounts":
            agy = resolve_agy_binary()
            st = load_accounts_state()
            profiles, active_id = st.get("profiles", []), st.get("active", "default")
            logged_in, cur_email = check_agy_login(agy)
            changed = False
            for p in profiles:
                if p.get("id") == active_id and logged_in and cur_email and p.get("email") != cur_email:
                    p["email"], changed = cur_email, True
                elif platform.system() != "Windows" and p.get("id") != active_id and not p.get("email") and agy:
                    ok_o, mail_o = check_agy_login(agy, env_override=get_agy_env(p.get("id")))
                    if ok_o and mail_o:
                        p["email"], changed = mail_o, True
            if changed:
                save_accounts_state(st)
            self._send_json({
                "ok": True, "active": active_id, "current_email": cur_email, "logged_in": logged_in,
                "multi_profile_supported": platform.system() != "Windows",
                "profiles": [{"id": p.get("id", ""), "label": p.get("label", ""), "email": p.get("email", ""), "is_default": p.get("id") == "default"} for p in profiles],
            })
            return

        if path == "/api/file/raw":
            req_path, req_proj = (qs.get("path") or [""])[0], (qs.get("project") or [""])[0]
            if not req_path:
                self._send_json({"error": "缺少 path 参数"}, status=400)
                return
            target, rel = resolve_downloadable_file(req_path, req_proj)
            if target is None:
                if ".agy-sync/uploads/" in req_path.replace("\\", "/"):
                    msg = "该附件已不在服务器上（可能已被手动清理）"
                else:
                    msg = f"文件不存在或无访问权限: {req_path}"
                self._send_json({"error": msg}, status=404)
                return
            try:
                self._send_raw_file(target, rel)
            except BrokenPipeError:
                pass
            except Exception as e:
                self._send_json({"error": f"读取文件失败: {e}"}, status=500)
            return

        if path == "/api/search":
            q = (qs.get("q") or [""])[0]
            self._send_json({"ok": True, "query": q, "results": search_conversations(q, limit=25)})
            return

        if path == "/api/cache/stats":
            with ACTIVE_RUNS_LOCK:
                active_ids = set(ACTIVE_RUNS.keys())
            self._send_json(inspect_server_cache(active_ids))
            return

        if path == "/api/sync/status":
            mirror_meta = read_json_file(cfg.desktop_mirror_dir / ".export_state.json", {})
            notes_cnt = sum(1 for _ in cfg.cloud_notes_dir.rglob("*.md")) if cfg.cloud_notes_dir.exists() else 0
            st_active = False
            if platform.system() != "Windows":
                try:
                    st_active = subprocess.run(["systemctl", "is-active", "syncthing-agy"], capture_output=True, text=True, timeout=3).stdout.strip() == "active"
                except Exception:
                    pass
            else:
                st_active = shutil.which("syncthing") is not None or (cfg.workspace_root / ".tools/syncthing").exists()
            self._send_json({
                "ok": True, "sync_dir": str(cfg.sync_dir), "cloud_notes_dir": str(cfg.cloud_notes_dir),
                "cloud_notes_count": notes_cnt, "desktop_mirror_convs": mirror_meta.get("conversation_count", 0),
                "desktop_mirror_updated_at": mirror_meta.get("exported_at", 0), "syncthing_active": st_active,
            })
            return

        if path == "/api/projects":
            projs = [inspect_project(e) for e in sorted(cfg.workspace_root.iterdir(), key=lambda p: p.stat().st_mtime, reverse=True) if e.is_dir() and not e.name.startswith(".")]
            self._send_json({"projects": projs, "workspace_root": str(cfg.workspace_root)})
            return

        if path == "/api/conversations":
            self._send_json({"conversations": load_all_conversations((qs.get("project") or [""])[0])})
            return

        if m_conv := re.match(r"^/api/conversations/([^/]+)/messages$", path):
            cid = unquote(m_conv.group(1))
            src, msgs = load_conversation_messages(cid)
            self._send_json({"conversation_id": cid, "source": src, "messages": msgs})
            return

        if path == "/api/models":
            force = (qs.get("refresh") or ["0"])[0] in ("1", "true", "yes")
            models, raw = fetch_agy_models(resolve_agy_binary(), force_refresh=force)
            self._send_json({"models": models, "raw": raw})
            return

        if m := re.match(r"^/api/projects/([^/]+)/(files|file|vcd|git/status|git/diff|git/branches|git/changes)$", path):
            project_name, action = unquote(m.group(1)), m.group(2)
            pdir = self._resolve_existing_project(project_name)
            if pdir is None:
                return
            self._handle_project_get(project_name, pdir, action, qs)
            return

        self._send_json({"error": f"未知路径: {path}"}, status=404)

    def _handle_project_get(self, project_name: str, pdir: Path, action: str, qs: dict[str, list[str]]) -> None:
        if action == "files":
            rel_dir = (qs.get("dir") or [""])[0]
            try:
                norm_dir, entries = list_directory_entries(pdir, rel_dir if ("dir" in qs or (qs.get("tree") or [""])[0] == "1") else "")
            except FileNotFoundError as e:
                self._send_json({"error": str(e)}, status=404)
                return
            except ValueError as e:
                self._send_json({"error": str(e)}, status=400)
                return
            payload: dict[str, Any] = {"project": project_name, "dir": norm_dir, "entries": entries}
            if "dir" not in qs and (qs.get("tree") or [""])[0] != "1":
                payload["files"] = list_project_files(pdir)
            self._send_json(payload)
        elif action == "file":
            rel = (qs.get("path") or [""])[0]
            if not rel:
                self._send_json({"error": "缺少 path 参数"}, status=400)
                return
            target, resolved = resolve_project_file_smart(pdir, rel)
            if target is None:
                self._send_json({"error": f"文件不存在: {rel}"}, status=404)
                return
            if target.stat().st_size > 512 * 1024:
                self._send_json({"error": "文件超过 512KB，暂不支持直接预览"}, status=413)
                return
            self._send_json({"path": resolved, "content": target.read_text(encoding="utf-8", errors="replace")})
        elif action == "vcd":
            rel = (qs.get("path") or [""])[0]
            target, resolved = resolve_project_file_smart(pdir, rel) if rel else (None, "")
            if rel and target is None:
                target, resolved = resolve_downloadable_file(rel, project_name)
            if not rel or target is None:
                self._send_json({"ok": False, "error": f"波形文件不存在: {rel}"}, status=400 if not rel else 404)
                return
            try:
                parsed = parse_vcd_file(target)
                parsed["path"] = resolved
                self._send_json(parsed)
            except Exception as e:
                self._send_json({"ok": False, "error": f"解析 VCD 波形失败: {e}"}, status=500)
        elif action == "git/status":
            self._send_json(git_status_info(pdir))
        elif action == "git/diff":
            self._send_json(git_diff_text(pdir))
        elif action == "git/branches":
            self._send_json(git_branches_info(pdir))
        elif action == "git/changes":
            if not (pdir / ".git").exists():
                self._send_json({"ok": False, "is_git": False, "allow_git_push": get_config().allow_git_push, "files": []})
                return
            _, cur, _ = run_git(pdir, ["rev-parse", "--abbrev-ref", "HEAD"])
            self._send_json({"ok": True, "is_git": True, "branch": cur.strip(), "allow_git_push": get_config().allow_git_push, "files": list_git_changes(pdir)})

    def do_POST(self) -> None:
        cfg = get_config()
        parsed = urlparse(self.path)
        path, qs = (parsed.path.rstrip("/") or "/"), parse_qs(parsed.query)
        if not self._check_auth(qs):
            return
        try:
            body = self._read_json_body()
        except Exception as e:
            self._send_json({"error": f"JSON 解析失败: {e}"}, status=400)
            return

        if path == "/api/chat/stream":
            status, err_json, run_rec = prepare_and_launch_chat_run(body)
            if err_json is not None or run_rec is None:
                self._send_json(err_json or {"error": "启动失败"}, status=status)
                return
            self._send_sse_headers()
            self._tail_chat_run(run_rec, after_seq=0)
            return

        if path == "/api/chat/permission":
            req_id = (body.get("request_id") or "").strip()
            option_id = (body.get("option_id") or "").strip()
            cancelled = bool(body.get("cancelled", False))
            if not req_id:
                self._send_json({"ok": False, "error": "缺少 request_id"}, status=400)
                return
            ok, msg = resolve_permission(req_id, option_id=option_id, cancelled=cancelled)
            self._send_json({"ok": ok, "message": msg}, status=200 if ok else 404)
            return

        if path == "/api/chat/elicitation":
            req_id = (body.get("request_id") or "").strip()
            action = (body.get("action") or "accept").strip().lower()
            content = body.get("content")
            if not req_id:
                self._send_json({"ok": False, "error": "缺少 request_id"}, status=400)
                return
            ok, msg = resolve_elicitation(
                req_id,
                action=action,
                content=content if isinstance(content, dict) else None,
            )
            self._send_json({"ok": ok, "message": msg}, status=200 if ok else 404)
            return

        if path == "/api/chat/cancel":
            run_id = (body.get("run_id") or "").strip()
            if not cancel_active_run(run_id):
                self._send_json({"ok": False, "message": "未找到正在运行的任务"}, status=404)
                return
            self._send_json({"ok": True, "message": "已发送终止信号"})
            return

        if path == "/api/upload":
            filename = re.sub(r"[^a-zA-Z0-9._-]", "_", (body.get("filename") or "image.jpg").strip())
            b64 = (body.get("data_base64") or "").strip()
            if not b64:
                self._send_json({"ok": False, "error": "缺少上传文件数据"}, status=400)
                return
            try:
                raw_bytes = base64.b64decode(b64)
            except Exception as e:
                self._send_json({"ok": False, "error": f"Base64 解码失败: {e}"}, status=400)
                return
            if len(raw_bytes) > 12 * 1024 * 1024:
                self._send_json({"ok": False, "error": "单个附件不能超过 12MB"}, status=413)
                return
            ts_name = f"{int(time.time())}_{secrets.token_hex(3)}_{filename[-40:]}"
            dest = cfg.uploads_dir / ts_name
            dest.write_bytes(raw_bytes)
            self._send_json({"ok": True, "path": str(dest), "rel_path": f".agy-sync/uploads/{ts_name}", "filename": filename, "size": len(raw_bytes)})
            return

        if path == "/api/projects/create":
            name = (body.get("name") or "").strip()
            try:
                pdir = safe_project_path(name)
            except ValueError as e:
                self._send_json({"error": str(e)}, status=400)
                return
            if pdir.exists():
                self._send_json({"error": f"项目已存在: {name}"}, status=409)
                return
            pdir.mkdir(parents=True, exist_ok=False)
            (pdir / "PROGRESS.md").write_text(f"# {name} 开发进度交接记录\n\n- 创建方式：AGY Pocket 手机端\n- 当前状态：初始化完成\n", encoding="utf-8")
            if bool(body.get("init_git", True)):
                run_git(pdir, ["init"])
            self._send_json({"ok": True, "project": inspect_project(pdir)}, status=201)
            return

        if path == "/api/projects/clone":
            repo_url = (body.get("url") or "").strip()
            folder = (body.get("name") or "").strip() or repo_url.rstrip("/").split("/")[-1].removesuffix(".git")
            if not repo_url:
                self._send_json({"error": "请填写 GitHub 仓库地址"}, status=400)
                return
            try:
                pdir = safe_project_path(folder)
            except ValueError as e:
                self._send_json({"error": str(e)}, status=400)
                return
            if pdir.exists():
                self._send_json({"error": f"目标文件夹已存在: {folder}"}, status=409)
                return
            rc, out, err = run_git(cfg.workspace_root, ["clone", repo_url, str(pdir)], timeout=120)
            if rc != 0:
                self._send_json({"error": err or out or "git clone 失败"}, status=500)
                return
            self._send_json({"ok": True, "project": inspect_project(pdir), "output": out + err}, status=201)
            return

        if path == "/api/accounts/switch":
            if platform.system() == "Windows":
                self._send_json({"ok": False, "error": "Windows 端仅支持单个系统凭据账号"}, status=400)
                return
            tid = (body.get("account_id") or "").strip()
            st = load_accounts_state()
            if not any(p.get("id") == tid for p in st.get("profiles", [])):
                self._send_json({"ok": False, "error": "未找到目标账号配置"}, status=404)
                return
            st["active"] = tid
            save_accounts_state(st)
            invalidate_usage_cache()
            ok, email = check_agy_login(resolve_agy_binary())
            if ok and email:
                for p in st.get("profiles", []):
                    if p.get("id") == tid:
                        p["email"] = email
                save_accounts_state(st)
            self._send_json({"ok": True, "active": tid, "email": email, "logged_in": ok})
            return

        if path == "/api/accounts/login/start":
            agy = resolve_agy_binary()
            if not agy:
                self._send_json({"ok": False, "error": "服务器未安装 agy CLI"}, status=500)
                return
            res = start_interactive_agy_login(agy, mode=(body.get("mode") or "new_profile").strip(), label=(body.get("label") or "").strip())
            self._send_json(res, status=200 if res.get("ok") else 500)
            return

        if path == "/api/accounts/login/submit":
            agy = resolve_agy_binary()
            sid, code = (body.get("session_id") or "").strip(), (body.get("code") or "").strip()
            if not agy or not sid or not code:
                self._send_json({"ok": False, "error": "缺少 agy CLI、会话 ID 或授权码"}, status=400 if agy else 500)
                return
            res = submit_interactive_agy_login_code(agy, sid, code)
            self._send_json(res, status=200 if res.get("ok") else 400)
            return

        if path == "/api/accounts/delete":
            tid = (body.get("account_id") or "").strip()
            if not tid or tid == "default":
                self._send_json({"ok": False, "error": "默认系统账号不能删除"}, status=400)
                return
            st = load_accounts_state()
            removed = next((p for p in st.get("profiles", []) if p.get("id") == tid), None)
            st["profiles"] = [p for p in st.get("profiles", []) if p.get("id") != tid]
            if st.get("active") == tid:
                st["active"] = "default"
                invalidate_usage_cache()
            save_accounts_state(st)
            if removed and removed.get("home"):
                shutil.rmtree(removed["home"], ignore_errors=True)
            self._send_json({"ok": True, "active": st["active"]})
            return

        if path == "/api/cache/clean":
            raw_days = body.get("older_than_days", 30)
            try:
                older_than_days = int(raw_days)
            except (TypeError, ValueError):
                self._send_json({"ok": False, "error": "older_than_days 参数无效"}, status=400)
                return
            if older_than_days < 0:
                self._send_json({"ok": False, "error": "older_than_days 不能为负数"}, status=400)
                return
            with ACTIVE_RUNS_LOCK:
                active_ids = set(ACTIVE_RUNS.keys())
            self._send_json(cleanup_server_cache(older_than_days=older_than_days, active_run_ids=active_ids))
            return

        if path == "/api/sync/export":
            if platform.system() == "Windows" and (exp := _server_root_dir() / "export_desktop_mirror.py").exists():
                r = subprocess.run([sys.executable, str(exp), "--workspace", str(cfg.workspace_root), "--force"], capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=30)
                self._send_json({"ok": r.returncode == 0, "message": (r.stdout or r.stderr).strip()})
                return
            recent = load_history()[:15]
            lines = [f"# 云端对话手动汇总导出 ({time.strftime('%Y-%m-%d %H:%M:%S')})\n- 服务器：`{socket.gethostname()}`\n\n"]
            for item in recent:
                lines.append(f"## {item.get('title', '对话')} (`{item.get('project', '自由对话')}`)\n- 最后提问：{item.get('last_prompt', '')}\n- 最后回复：{item.get('last_response', '')}\n\n")
            (cfg.cloud_notes_dir / "MANUAL_SYNC_SUMMARY.md").write_text("".join(lines), encoding="utf-8")
            self._send_json({"ok": True, "message": f"已导出 {len(recent)} 条云端对话摘要到 .agy-sync/cloud_notes/MANUAL_SYNC_SUMMARY.md"})
            return

        if path == "/api/conversations/fork":
            pid = (body.get("parent_conversation_id") or "").strip()
            if not pid:
                self._send_json({"ok": False, "error": "缺少主对话 ID"}, status=400)
                return
            fork_mode = (body.get("mode") or "branch").strip()
            up_to_mid = (body.get("up_to_message_id") or "").strip()
            rec, msgs = fork_conversation_record(
                pid,
                (body.get("project") or "(workspace)").strip(),
                (body.get("title") or "").strip(),
                mode=fork_mode,
                up_to_message_id=up_to_mid,
            )
            self._send_json({"ok": True, "branch": rec, "messages": msgs})
            return

        if path == "/api/conversations/merge":
            bid, tid = (body.get("branch_conversation_id") or "").strip(), (body.get("target_conversation_id") or "").strip()
            if not bid or not tid:
                self._send_json({"ok": False, "error": "缺少分支 ID 或主对话 ID"}, status=400)
                return
            self._send_json({"ok": True, "target_conversation_id": tid, "merge_prompt": build_merge_prompt(bid, (body.get("branch_title") or "分支对话").strip())})
            return

        if path == "/api/conversations/delete":
            cid, clear_all = (body.get("conversation_id") or "").strip(), bool(body.get("all", False))
            if not clear_all and not cid:
                self._send_json({"error": "请提供 conversation_id 或设置 all=true"}, status=400)
                return
            if clear_all:
                to_clean = [c["conversation_id"] for c in load_all_conversations()]
                add_hidden_ids(to_clean)
                delete_conversations_from_history(clear_all=True)
                save_branches_index([])
            else:
                add_hidden_ids([cid])
                removed = delete_conversations_from_history(conversation_ids=[cid])
                save_branches_index([b for b in load_branches_index() if b.get("conversation_id") != cid])
                to_clean = removed or [cid]
            cleaned = False
            if (agy := resolve_agy_binary()) and to_clean:
                try:
                    cleaned = subprocess.run([agy, "conversations", "clean", "--yes", *to_clean[:30]], capture_output=True, text=True, timeout=15).returncode == 0
                except Exception:
                    pass
            self._send_json({"ok": True, "deleted_count": len(to_clean), "cleaned_disk": cleaned})
            return

        if m := re.match(r"^/api/projects/([^/]+)/(file|git/pull|git/push|git/checkpoint/restore|git/branch/create|git/branch/checkout|git/branch/delete|exec/stream|exec)$", path):
            project_name, action = unquote(m.group(1)), m.group(2)
            pdir = self._resolve_existing_project(project_name)
            if pdir is None:
                return
            self._handle_project_post(pdir, action, body)
            return

        self._send_json({"error": f"未知路径: {path}"}, status=404)

    def _handle_project_post(self, pdir: Path, action: str, body: dict[str, Any]) -> None:
        if action == "file":
            rel, content = (body.get("path") or "").strip(), body.get("content")
            if not rel or not isinstance(content, str):
                self._send_json({"error": "缺少 path 或非法 content"}, status=400)
                return
            raw = content.encode("utf-8")
            if len(raw) > 1024 * 1024:
                self._send_json({"error": "文件超过 1MB，拒绝直接保存"}, status=413)
                return
            target = (pdir / rel).resolve()
            try:
                rel_res = target.relative_to(pdir)
            except ValueError:
                self._send_json({"error": "路径越界"}, status=400)
                return
            if ".git" in rel_res.parts:
                self._send_json({"error": "禁止直接修改 .git 内部文件"}, status=403)
                return
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(raw)
            self._send_json({"ok": True, "path": rel_res.as_posix(), "size": len(raw)})
        elif action == "git/pull":
            rc, out, err = run_git(pdir, ["pull", "--rebase"], timeout=60)
            self._send_json({"ok": rc == 0, "code": rc, "output": (out + "\n" + err).strip()})
        elif action == "git/push":
            code, payload = git_push_selective(pdir, body.get("message") or "", (body.get("branch") or "").strip(), body.get("files"))
            self._send_json(payload, status=code)
        elif action == "git/checkpoint/restore":
            res = restore_git_checkpoint(pdir, (body.get("ref") or "").strip(), (body.get("kind") or "stash").strip())
            self._send_json(res, status=200 if res.get("ok") else 400)
        elif action in ("git/branch/create", "git/branch/checkout", "git/branch/delete"):
            bname = (body.get("name") or "").strip()
            if not bname or not (pdir / ".git").exists():
                self._send_json({"error": "分支名为空或当前目录不是 Git 仓库"}, status=400)
                return
            if action == "git/branch/create":
                if run_git(pdir, ["check-ref-format", "--branch", bname])[0] != 0:
                    self._send_json({"error": f"分支名格式不合法: {bname}"}, status=400)
                    return
                base = (body.get("base") or "").strip()
                rc, out, err = run_git(pdir, ["checkout", "-b", bname, *([base] if base else [])])
            elif action == "git/branch/checkout":
                if bname.startswith("origin/"):
                    rc, out, err = run_git(pdir, ["checkout", bname[7:]])
                    if rc != 0:
                        rc, out, err = run_git(pdir, ["checkout", "-t", bname])
                else:
                    rc, out, err = run_git(pdir, ["checkout", bname])
            else:
                _, cur_b, _ = run_git(pdir, ["rev-parse", "--abbrev-ref", "HEAD"])
                if bname == cur_b.strip():
                    self._send_json({"error": "不能删除当前正在使用的分支"}, status=400)
                    return
                rc, out, err = run_git(pdir, ["branch", "-D" if body.get("force") else "-d", bname])
            self._send_json({"ok": rc == 0, "branch": bname, "output": (out + "\n" + err).strip()}, status=200 if rc == 0 else 400)
        elif action == "exec/stream":
            cmd = (body.get("command") or "").strip()
            if not cmd:
                self._send_json({"error": "命令不能为空"}, status=400)
                return
            self._handle_exec_stream(pdir, cmd)
        elif action == "exec":
            cmd = (body.get("command") or "").strip()
            if not cmd:
                self._send_json({"error": "命令不能为空"}, status=400)
                return
            timeout = min(max(int(body.get("timeout", 60)), 5), 180)
            try:
                r = subprocess.run(cmd, shell=True, cwd=str(pdir), capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=timeout)
                out = (r.stdout + "\n" + r.stderr).strip()
                if len(out) > 40_000:
                    out = out[:40_000] + "\n... (输出已截断)"
                self._send_json({"ok": r.returncode == 0, "code": r.returncode, "output": out})
            except subprocess.TimeoutExpired:
                self._send_json({"ok": False, "code": 124, "output": f"命令执行超过 {timeout} 秒已超时"})


def main() -> None:
    if sys.stdout is None:
        sys.stdout = open(os.devnull, "w", encoding="utf-8")  # type: ignore[name-defined]
    if sys.stderr is None:
        sys.stderr = open(os.devnull, "w", encoding="utf-8")  # type: ignore[name-defined]

    parser = argparse.ArgumentParser(description="AGY Pocket Gateway Server (Modular ACP Edition)")
    parser.add_argument("--config", help="JSON 配置文件路径", default="")
    parser.add_argument("--host", help="监听地址", default="")
    parser.add_argument("--port", help="监听端口", type=int, default=0)
    parser.add_argument("--token", help="访问密钥", default="")
    parser.add_argument("--workspace", help="项目工作区根目录", default="")
    parser.add_argument("--agy-bin", help="agy 可执行文件路径", default="")
    parser.add_argument("--mode", help="agy 默认模式 (auto/accept-edits/plan)", default="")
    parser.add_argument("--skip-permissions", action="store_true", help="跳过权限确认弹窗")
    parser.add_argument("--disable-acp", action="store_true", help="禁用 ACP 双向引擎，回退单向 -p 模式")
    parser.add_argument("--allow-git-push", action="store_true", help="允许手机端执行 Git Push")
    parser.add_argument("--allow-query-token", action="store_true", help="兼容 URL ?token= 传参")
    parser.add_argument("--tls", action="store_true", help="启用 HTTPS/TLS 加密")
    parser.add_argument("--tls-cert", help="TLS 证书路径", default="")
    parser.add_argument("--tls-key", help="TLS 私钥路径", default="")
    parser.add_argument("--init-tls", metavar="HOST_OR_IP", help="一键生成自签证书并写入 config.json 后退出", default="")
    args = parser.parse_args()

    if args.init_tls:
        cert_p, key_p, fp = init_self_signed_tls(args.config, args.init_tls)
        print("============================================================")
        print("  AGY Pocket HTTPS 自签证书已生成并自动启用！")
        print(f"  证书路径 : {cert_p}\n  私钥路径 : {key_p}\n  SHA-256  : {fp}")
        print("============================================================")
        return

    cfg = load_config(args.config or None, args)
    agy = resolve_agy_binary()
    acp_ok = bool(cfg.prefer_acp and check_acp_supported(agy))
    warmup_agy_caches(agy)
    httpd = ThreadingHTTPServer((cfg.host, cfg.port), GatewayHandler)
    scheme, tls_fp = "http", ""
    if cfg.tls_enabled and cfg.tls_cert and cfg.tls_key and Path(cfg.tls_cert).exists() and Path(cfg.tls_key).exists():
        ssl_ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        ssl_ctx.load_cert_chain(certfile=cfg.tls_cert, keyfile=cfg.tls_key)
        httpd.socket = ssl_ctx.wrap_socket(httpd.socket, server_side=True)
        scheme, tls_fp = "https", get_cert_sha256_fingerprint(cfg.tls_cert)

    print("============================================================")
    print(f"  AGY Pocket Gateway v{VERSION} 已启动 (模块化 ACP 架构)")
    print(f"  监听地址 : {scheme}://{cfg.host}:{cfg.port}")
    print(f"  工作目录 : {cfg.workspace_root}")
    print(f"  agy CLI  : {agy or '未检测到'} (ACP 实时审批: {'开启' if acp_ok else '关闭/回退'})")
    print(f"  访问密钥 : {'已配置 (' + cfg.token[:6] + '...)' if cfg.token else '警告：未设置密钥'}")
    if tls_fp:
        print(f"  TLS 指纹 : {tls_fp}")
    print("============================================================")
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        print("\n正在关闭 AGY Pocket 网关...")
        httpd.shutdown()

#!/usr/bin/env python3
"""
AGY Pocket Gateway Server
Zero-dependency, ultra-lightweight (~20MB RAM) HTTP/SSE bridge for Google Antigravity CLI (`agy`).
Works on Ubuntu Linux (including 1GB RAM + Swap VPS) and Windows PCs.
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import ipaddress
import json
import os
import platform
import re
import secrets
import shutil
import signal
import socket
import sqlite3
import ssl
import subprocess
import sys
import threading
import time
from datetime import datetime, timezone
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any
from urllib.parse import parse_qs, unquote, urlparse

VERSION = "4.0.0"

# Track active agy/terminal processes for cancellation
ACTIVE_RUNS: dict[str, subprocess.Popen[str]] = {}
ACTIVE_RUNS_LOCK = threading.Lock()

# Detached background chat runs with buffered SSE events for lossless reconnect/resume!
CHAT_RUNS: dict[str, dict[str, Any]] = {}
CHAT_RUNS_LOCK = threading.Lock()
CHAT_RUN_TTL_SECONDS = 900  # keep completed runs in RAM for 15 minutes for reconnects

# Track active interactive `agy login --no-browser` sessions for phone-based account switching
LOGIN_SESSIONS: dict[str, dict[str, Any]] = {}
LOGIN_SESSIONS_LOCK = threading.Lock()

# Simple JSON file store for conversation history metadata per project
STATE_LOCK = threading.Lock()
# Serialize lightweight `agy` CLI metadata calls (login/usage/models) so a 1GB VPS never spawns 3-4 agy processes at once!
AGY_META_LOCK = threading.Lock()
USAGE_CACHE: dict[str, Any] = {"ts": 0.0, "data": None}
LOGIN_CACHE: dict[str, Any] = {"ts": 0.0, "logged_in": False, "email": ""}
MODELS_CACHE: dict[str, Any] = {"ts": 0.0, "models": None, "raw": ""}
USAGE_CACHE_LOCK = threading.Lock()


def is_proot_or_termux() -> bool:
    """Detect Android Termux / proot-distro where Linux user namespaces are unavailable."""
    if sys.platform != "linux":
        return False
    if "proot" in os.environ.get("container", "").lower():
        return True
    if os.environ.get("PROOT_L2S_DIR") or os.environ.get("PROOT_TMP_DIR"):
        return True
    if os.environ.get("TERMUX_VERSION") or "com.termux" in os.environ.get("PREFIX", ""):
        return True
    if "proot" in platform.release().lower():
        return True
    if Path("/data/data/com.termux").exists():
        return True
    return False


class GatewayConfig:
    def __init__(
        self,
        host: str = "0.0.0.0",
        port: int = 8765,
        token: str = "",
        workspace_root: str = "",
        agy_bin: str = "agy",
        default_mode: str = "auto",
        default_skip_permissions: bool = False,
        data_dir: str = "",
        tls_enabled: bool = False,
        tls_cert: str = "",
        tls_key: str = "",
    ) -> None:
        self.host = host
        self.port = port
        self.token = token
        self.workspace_root = Path(workspace_root).expanduser().resolve()
        self.agy_bin = agy_bin
        self.default_mode = default_mode
        self.default_skip_permissions = default_skip_permissions
        self.tls_enabled = tls_enabled
        self.tls_cert = str(Path(tls_cert).expanduser().resolve()) if tls_cert else ""
        self.tls_key = str(Path(tls_key).expanduser().resolve()) if tls_key else ""
        self.data_dir = Path(data_dir).expanduser().resolve() if data_dir else (self.workspace_root / ".agy-pocket")
        self.workspace_root.mkdir(parents=True, exist_ok=True)
        self.data_dir.mkdir(parents=True, exist_ok=True)
        self.history_file = self.data_dir / "conversations.json"
        self.hidden_file = self.data_dir / "hidden_conversations.json"
        self.accounts_dir = Path.home() / ".agy-pocket-accounts"
        self.accounts_dir.mkdir(parents=True, exist_ok=True)
        # Keep accounts.json strictly machine-local (NEVER inside Syncthing-synced workspace!)
        self.accounts_file = self.accounts_dir / "accounts.json"
        self.legacy_accounts_file = self.data_dir / "accounts.json"
        self.sync_dir = self.workspace_root / ".agy-sync"
        self.desktop_mirror_dir = self.sync_dir / "desktop_mirror"
        self.cloud_notes_dir = self.sync_dir / "cloud_notes"
        self.branches_dir = self.sync_dir / "branches"
        self.uploads_dir = self.sync_dir / "uploads"
        self.cloud_notes_dir.mkdir(parents=True, exist_ok=True)
        self.branches_dir.mkdir(parents=True, exist_ok=True)
        self.uploads_dir.mkdir(parents=True, exist_ok=True)
        self.branches_index_file = self.branches_dir / "branches.json"


CONFIG: GatewayConfig


def get_cert_sha256_fingerprint(cert_path: str) -> str:
    if not cert_path:
        return ""
    p = Path(cert_path)
    if not p.is_file():
        return ""
    try:
        pem = p.read_text(encoding="utf-8", errors="ignore")
        der = ssl.PEM_cert_to_DER_cert(pem)
        digest = hashlib.sha256(der).hexdigest().upper()
        return ":".join(digest[i : i + 2] for i in range(0, len(digest), 2))
    except Exception:
        return ""


def init_self_signed_tls(config_path: str, san_host: str) -> tuple[str, str, str]:
    cfg_file = Path(config_path).expanduser().resolve() if config_path else (Path("/opt/agy-pocket/config.json"))
    tls_dir = cfg_file.parent / "tls"
    tls_dir.mkdir(parents=True, exist_ok=True)
    cert_file = tls_dir / "cert.pem"
    key_file = tls_dir / "key.pem"

    san_entries = ["DNS:localhost", "IP:127.0.0.1"]
    target = (san_host or "").strip()
    if target:
        try:
            ipaddress.ip_address(target)
            san_entries.insert(0, f"IP:{target}")
        except ValueError:
            san_entries.insert(0, f"DNS:{target}")
    san_ext = "subjectAltName=" + ",".join(san_entries)

    cmd = [
        "openssl",
        "req",
        "-x509",
        "-newkey",
        "ec",
        "-pkeyopt",
        "ec_paramgen_curve:prime256v1",
        "-nodes",
        "-days",
        "3650",
        "-keyout",
        str(key_file),
        "-out",
        str(cert_file),
        "-subj",
        f"/CN={target or 'agy-pocket'}",
        "-addext",
        san_ext,
    ]
    res = subprocess.run(cmd, capture_output=True, text=True, timeout=20)
    if res.returncode != 0:
        raise RuntimeError(f"openssl 生成自签证书失败: {(res.stderr or res.stdout).strip()}")
    try:
        os.chmod(key_file, 0o600)
    except Exception:
        pass

    # If run under sudo, hand ownership back to the original service/config user so non-root systemd can read key.pem!
    if hasattr(os, "chown"):
        try:
            target_uid, target_gid = -1, -1
            if cfg_file.exists():
                st_cfg = cfg_file.stat()
                if st_cfg.st_uid != 0:
                    target_uid, target_gid = st_cfg.st_uid, st_cfg.st_gid
            if target_uid == -1 and os.environ.get("SUDO_UID"):
                target_uid = int(os.environ["SUDO_UID"])
                target_gid = int(os.environ.get("SUDO_GID", target_uid))
            if target_uid != -1:
                os.chown(tls_dir, target_uid, target_gid)
                os.chown(cert_file, target_uid, target_gid)
                os.chown(key_file, target_uid, target_gid)
        except Exception:
            pass

    if cfg_file.exists():
        try:
            data = json.loads(cfg_file.read_text(encoding="utf-8-sig"))
        except Exception:
            data = {}
    else:
        data = {}
    data["tls_enabled"] = True
    data["tls_cert"] = str(cert_file)
    data["tls_key"] = str(key_file)
    cfg_file.parent.mkdir(parents=True, exist_ok=True)
    cfg_file.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
    if hasattr(os, "chown"):
        try:
            if os.environ.get("SUDO_UID"):
                os.chown(cfg_file, int(os.environ["SUDO_UID"]), int(os.environ.get("SUDO_GID", os.environ["SUDO_UID"])))
        except Exception:
            pass

    fp = get_cert_sha256_fingerprint(str(cert_file))
    return str(cert_file), str(key_file), fp


def prune_old_chat_runs() -> None:
    now = time.time()
    with CHAT_RUNS_LOCK:
        stale = [
            rid
            for rid, rec in CHAT_RUNS.items()
            if rec.get("done") and (now - float(rec.get("finished_at") or now) > CHAT_RUN_TTL_SECONDS)
        ]
        for rid in stale:
            CHAT_RUNS.pop(rid, None)


def append_chat_run_event(run_rec: dict[str, Any], event_name: str, payload: dict[str, Any]) -> int:
    cond: threading.Condition = run_rec["cond"]
    with cond:
        seq = int(run_rec["next_seq"])
        run_rec["next_seq"] = seq + 1
        data = dict(payload)
        data["_seq"] = seq
        run_rec["events"].append((seq, event_name, data))
        # Cap memory per run to 4000 events (~1-2MB max)
        if len(run_rec["events"]) > 4000:
            run_rec["events"] = run_rec["events"][-3500:]
        cond.notify_all()
        return seq


def load_history() -> list[dict[str, Any]]:
    with STATE_LOCK:
        if not CONFIG.history_file.exists():
            return []
        try:
            data = json.loads(CONFIG.history_file.read_text(encoding="utf-8"))
            return data if isinstance(data, list) else []
        except Exception:
            return []


AUTO_TITLE_PROMPT_SUFFIX = (
    "\n\n[系统自动命名指令，请勿在正文中提及] "
    "请在回答正文的最末尾另起一行输出 <!--TITLE:6到16字的简短中文标题--> "
    "（准确概括本轮问答主题，不要加引号、反引号或多余标点），用于自动生成对话标题。"
)

_AUTO_TITLE_TAG_RE = re.compile(
    r"[ \t]*\r?\n?[ \t]*(?:`<!--\s*TITLE\s*:\s*([^>\r\n]{1,80}?)\s*-->`|(?<!`)<!--\s*TITLE\s*:\s*([^>\r\n]{1,80}?)\s*-->)[ \t]*"
)
_AUTO_TITLE_LOOSE_TAG_RE = re.compile(
    r"[ \t]*\r?\n?[ \t]*`?<!--\s*TITLE\s*:\s*([^>\r\n]{1,80}?)\s*-->`?[ \t]*"
)
_AUTO_TITLE_INSTR_RE = re.compile(
    r"\s*\[系统自动命名指令，请勿在正文中提及\][^\n]*"
)
PLAN_MODE_PROMPT_PREFIX = (
    "[系统 Plan 只读规划模式，请勿在正文中提及此提示] "
    "当前处于只读规划模式：请仅做分析、代码调研、方案对比与实施步骤规划；"
    "严格禁止创建、修改或删除任何项目文件，禁止执行会改动磁盘或仓库状态的写操作/Git提交推送命令。"
    "你可以自由读取文件并运行只读查询命令来了解项目现状。\n\n"
)
_PLAN_MODE_INSTR_RE = re.compile(
    r"^\s*\[系统 Plan 只读规划模式，请勿在正文中提及此提示\][^\n]*\r?\n*"
)
_DEFAULT_BRANCH_TITLE_RE = re.compile(r"^分支\s*·\s*\d{1,2}:\d{2}$")
_VOICE_PROMPT_PREFIX = "用户通过手机录制并上传了以下语音附件"
_ATTACH_PROMPT_PREFIX = "用户通过手机上传了以下附件"


def is_default_branch_placeholder(title: str) -> bool:
    t = (title or "").strip()
    return (not t) or bool(_DEFAULT_BRANCH_TITLE_RE.match(t))


def sanitize_auto_title(raw: str) -> str:
    t = (raw or "").strip()
    t = re.sub(r"^(?:对话标题|分支标题|标题)\s*[：:]\s*", "", t)
    t = t.strip(" \t\r\n`'\"「」『』《》【】[]()")
    t = re.sub(r"\s+", " ", t).strip()
    t = t.rstrip("。！!?.？：:；;，,")
    if not t or t in ("分支", "新对话", "对话", "分支对话", "6到16字的简短中文标题"):
        return ""
    if "系统自动命名指令" in t or "<!--" in t:
        return ""
    return t[:28]


def extract_and_strip_auto_title(text: str) -> tuple[str, str]:
    if not text:
        return "", ""
    extracted = ""
    for m in _AUTO_TITLE_LOOSE_TAG_RE.finditer(text):
        cand = sanitize_auto_title(m.group(1))
        if cand:
            extracted = cand
    cleaned = _AUTO_TITLE_LOOSE_TAG_RE.sub("", text).rstrip()
    return cleaned, extracted


def _clean_prompt_for_preview(
    prompt: str,
    raw_prompt: str = "",
    has_audio: bool = False,
    has_attachments: bool = False,
) -> str:
    if raw_prompt.strip():
        return raw_prompt.strip().replace("\n", " ")[:80]
    p = (prompt or "").strip()
    if has_audio or p.startswith(_VOICE_PROMPT_PREFIX):
        return "🎤 语音消息"
    if has_attachments or p.startswith(_ATTACH_PROMPT_PREFIX):
        return "📎 附件消息"
    return p.replace("\n", " ")[:80]


def fallback_derive_title(raw_prompt: str, response: str, default: str = "") -> str:
    """Derive a concise title from the AI reply (preferred for voice/long prompts) or user prompt."""
    resp = (response or "").strip()
    if resp:
        for line in resp.splitlines():
            s = line.strip()
            if not s or s.startswith("```") or s.startswith("---"):
                continue
            s = re.sub(r"^#{1,6}\s*", "", s)
            s = re.sub(r"^[-*•>\d.)\s]+", "", s)
            s = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", s)
            s = re.sub(r"[`*_~]", "", s).strip()
            if len(s) < 3:
                continue
            first_clause = re.split(r"[。！？!?；;\n]", s, maxsplit=1)[0].strip()
            cand = sanitize_auto_title(first_clause[:22])
            if cand and len(cand) >= 3:
                return cand
    rp = (raw_prompt or "").strip()
    if rp and not rp.startswith(_VOICE_PROMPT_PREFIX) and not rp.startswith(_ATTACH_PROMPT_PREFIX):
        first_line = rp.splitlines()[0].strip()
        cand = sanitize_auto_title(first_line[:22])
        if cand:
            return cand
    return default


class _TitleTagStreamFilter:
    """Streaming filter that strips hidden <!--TITLE:...--> tags without flickering partial tags."""

    _PARTIAL_TAIL_RE = re.compile(
        r"[ \t]*(?:`<!--(?:\s*(?:T(?:I(?:T(?:L(?:E(?:\s*:[^>\r\n]{0,80}(?:-->)?)?)?)?)?)?)?)?"
        r"|<!--(?:\s*(?:T(?:I(?:T(?:L(?:E(?:\s*:[^>\r\n]{0,80})?)?)?)?)?)?)?)$"
    )
    _TINY_PREFIX_RE = re.compile(r"[ \t]*(?:`?<(?:!-?)?|`)$")

    def __init__(self) -> None:
        self.pending = ""
        self.extracted_title = ""

    def _capture_matches(self, text: str, pattern: re.Pattern[str]) -> str:
        for m in pattern.finditer(text):
            raw = next((g for g in m.groups() if g), "")
            cand = sanitize_auto_title(raw)
            if cand:
                self.extracted_title = cand
        return pattern.sub("", text)

    def feed(self, delta: str) -> str:
        if not delta:
            return ""
        buf = self.pending + delta
        self.pending = ""
        buf = self._capture_matches(buf, _AUTO_TITLE_TAG_RE)

        hold_idx: int | None = None
        m = self._PARTIAL_TAIL_RE.search(buf)
        if m:
            hold_idx = m.start()
        else:
            m2 = self._TINY_PREFIX_RE.search(buf)
            if m2:
                hold_idx = m2.start()

        if hold_idx is not None:
            self.pending = buf[hold_idx:]
            return buf[:hold_idx]
        return buf

    def flush(self) -> str:
        if not self.pending:
            return ""
        buf = self.pending
        self.pending = ""
        buf = self._capture_matches(buf, _AUTO_TITLE_LOOSE_TAG_RE)
        buf = re.sub(r"[ \t]*\r?\n?[ \t]*`?<!--\s*TITLE\s*:[^>\r\n]*$", "", buf)
        return buf


def upsert_conversation(
    conversation_id: str,
    project: str,
    last_prompt: str,
    last_response: str = "",
    model: str = "",
    status: str = "SUCCESS",
    title: str = "",
) -> None:
    if not conversation_id:
        return
    with STATE_LOCK:
        items: list[dict[str, Any]] = []
        if CONFIG.history_file.exists():
            try:
                loaded = json.loads(CONFIG.history_file.read_text(encoding="utf-8"))
                if isinstance(loaded, list):
                    items = loaded
            except Exception:
                items = []

        now = int(time.time() * 1000)
        found = None
        for item in items:
            if item.get("conversation_id") == conversation_id:
                found = item
                break

        snippet = (last_prompt or "").strip().replace("\n", " ")[:80]
        reply_snippet = (last_response or "").strip().replace("\n", " ")[:120]
        clean_title = sanitize_auto_title(title)

        if found:
            found["project"] = project
            found["last_prompt"] = snippet or found.get("last_prompt", "")
            if clean_title and (found.get("auto_title") or not found.get("title")):
                found["title"] = clean_title
                found["auto_title"] = False
            if reply_snippet:
                found["last_response"] = reply_snippet
            if model:
                found["model"] = model
            found["status"] = status
            found["updated_at"] = now
            found["turns"] = int(found.get("turns", 1)) + 1
        else:
            items.append(
                {
                    "conversation_id": conversation_id,
                    "project": project,
                    "title": clean_title or snippet or f"{project} 会话",
                    "auto_title": False,
                    "last_prompt": snippet,
                    "last_response": reply_snippet,
                    "model": model,
                    "status": status,
                    "created_at": now,
                    "updated_at": now,
                    "turns": 1,
                }
            )

        items.sort(key=lambda x: x.get("updated_at", 0), reverse=True)
        items = items[:100]
        CONFIG.history_file.write_text(
            json.dumps(items, ensure_ascii=False, indent=2),
            encoding="utf-8",
        )


def load_hidden_ids() -> set[str]:
    with STATE_LOCK:
        if not CONFIG.hidden_file.exists():
            return set()
        try:
            data = json.loads(CONFIG.hidden_file.read_text(encoding="utf-8"))
            return set(str(x) for x in data) if isinstance(data, list) else set()
        except Exception:
            return set()


def add_hidden_ids(ids: list[str]) -> None:
    if not ids:
        return
    with STATE_LOCK:
        existing: set[str] = set()
        if CONFIG.hidden_file.exists():
            try:
                loaded = json.loads(CONFIG.hidden_file.read_text(encoding="utf-8"))
                if isinstance(loaded, list):
                    existing = set(str(x) for x in loaded)
            except Exception:
                pass
        existing.update(str(x) for x in ids if x)
        CONFIG.hidden_file.write_text(
            json.dumps(sorted(existing), ensure_ascii=False, indent=2),
            encoding="utf-8",
        )


def _parse_iso_to_ms(ts: str) -> int:
    if not ts:
        return 0
    try:
        clean = ts.strip().replace(" ", "T")
        # Normalize fractional seconds to max 6 digits for Python <3.11 compatibility
        clean = re.sub(r"(\.\d{6})\d+", r"\1", clean)
        if clean.endswith("Z"):
            clean = clean[:-1] + "+00:00"
        dt = datetime.fromisoformat(clean)
        if dt.tzinfo is None:
            dt = dt.replace(tzinfo=timezone.utc)
        return int(dt.timestamp() * 1000)
    except Exception:
        return 0


def _project_from_workspace_uris(raw_uris: str) -> str:
    if not raw_uris:
        return ""
    try:
        uris = json.loads(raw_uris) if raw_uris.strip().startswith("[") else [raw_uris]
        for u in uris:
            if not isinstance(u, str) or not u.strip():
                continue
            cleaned = unquote(u).rstrip("/\\")
            name = cleaned.split("/")[-1].split("\\")[-1]
            if name:
                return name
    except Exception:
        pass
    return ""


def load_branches_index() -> list[dict[str, Any]]:
    with STATE_LOCK:
        if not CONFIG.branches_index_file.exists():
            return []
        try:
            data = json.loads(CONFIG.branches_index_file.read_text(encoding="utf-8-sig"))
            return data if isinstance(data, list) else []
        except Exception:
            return []


def save_branches_index(items: list[dict[str, Any]]) -> None:
    with STATE_LOCK:
        CONFIG.branches_index_file.write_text(
            json.dumps(items[:200], ensure_ascii=False, indent=2),
            encoding="utf-8",
        )


def upsert_branch_record(record: dict[str, Any]) -> None:
    items = load_branches_index()
    cid = record.get("conversation_id")
    updated = False
    for idx, it in enumerate(items):
        if it.get("conversation_id") == cid:
            items[idx] = {**it, **record}
            updated = True
            break
    if not updated:
        items.insert(0, record)
    save_branches_index(items)


def load_branch_context_messages(branch_id: str) -> list[dict[str, Any]]:
    ctx_file = CONFIG.branches_dir / f"{branch_id}.json"
    if not ctx_file.is_file():
        return []
    try:
        data = json.loads(ctx_file.read_text(encoding="utf-8-sig"))
        return data.get("messages", []) if isinstance(data, dict) else []
    except Exception:
        return []


def save_branch_context_messages(branch_id: str, parent_id: str, messages: list[dict[str, Any]], extra_note: str = "") -> None:
    ctx_file = CONFIG.branches_dir / f"{branch_id}.json"
    payload = {
        "branch_id": branch_id,
        "parent_conversation_id": parent_id,
        "extra_note": extra_note,
        "updated_at": int(time.time() * 1000),
        "messages": messages[-80:],
    }
    ctx_file.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")


def _extract_desktop_branch_titles(raw: bytes | None) -> dict[str, str]:
    """Decode Antigravity Desktop side-branch titles from raw_summary protobuf (field 15 -> repeated field 18)."""
    titles: dict[str, str] = {}
    if not raw:
        return titles

    def _iter_fields(data: bytes):
        i = 0
        n = len(data)
        while i < n:
            tag = 0
            shift = 0
            while i < n:
                b = data[i]
                i += 1
                tag |= (b & 0x7F) << shift
                if not (b & 0x80):
                    break
                shift += 7
            field = tag >> 3
            wt = tag & 7
            if wt == 0:
                val = 0
                shift = 0
                while i < n:
                    b = data[i]
                    i += 1
                    val |= (b & 0x7F) << shift
                    if not (b & 0x80):
                        break
                    shift += 7
                yield field, wt, val
            elif wt == 2:
                ln = 0
                shift = 0
                while i < n:
                    b = data[i]
                    i += 1
                    ln |= (b & 0x7F) << shift
                    if not (b & 0x80):
                        break
                    shift += 7
                chunk = data[i : i + ln]
                i += ln
                yield field, wt, chunk
            elif wt == 1:
                i += 8
            elif wt == 5:
                i += 4
            else:
                break

    try:
        for f, wt, val in _iter_fields(bytes(raw)):
            if f == 15 and wt == 2 and isinstance(val, (bytes, bytearray)):
                for sf, swt, sval in _iter_fields(val):
                    if sf == 18 and swt == 2 and isinstance(sval, (bytes, bytearray)):
                        bid = ""
                        btitle = ""
                        for bf, bwt, bval in _iter_fields(sval):
                            if bf == 1 and bwt == 2 and isinstance(bval, (bytes, bytearray)):
                                bid = bval.decode("utf-8", errors="ignore").strip()
                            elif bf == 2 and bwt == 2 and isinstance(bval, (bytes, bytearray)):
                                btitle = bval.decode("utf-8", errors="ignore").strip()
                        if bid:
                            titles[bid] = btitle
    except Exception:
        pass
    return titles


def load_antigravity_db_conversations(app_dir: Path, source_label: str, limit: int = 240) -> list[dict[str, Any]]:
    db_path = app_dir / "conversation_summaries.db"
    if not db_path.exists():
        return []
    results: list[dict[str, Any]] = []
    conn = None
    try:
        uri = f"file:{db_path.as_posix()}?mode=ro"
        conn = sqlite3.connect(uri, uri=True, timeout=2.0)
        cur = conn.cursor()
        cols = {row[1] for row in cur.execute("PRAGMA table_info(conversation_summaries)").fetchall()}
        has_agent = "agent_name" in cols
        has_raw = "raw_summary" in cols
        where_clause = (
            "(agent_name = '' OR agent_name IS NULL) AND (title != '' OR preview != '') AND (killed = 0 OR killed IS NULL)"
            if has_agent
            else "(title != '' OR preview != '') AND (killed = 0 OR killed IS NULL)"
        )
        select_raw = ", raw_summary" if has_raw else ", NULL"
        rows = cur.execute(
            f"""
            SELECT conversation_id, title, preview, workspace_uris, step_count, last_modified_time, parent_conversation_id{select_raw}
            FROM conversation_summaries
            WHERE {where_clause}
            ORDER BY last_modified_time DESC
            LIMIT ?
            """,
            (limit,),
        ).fetchall()

        seen_ids: set[str] = set()
        by_id: dict[str, dict[str, Any]] = {}
        branch_titles: dict[str, str] = {}

        for cid, title, preview, ws_uris, step_count, mtime, parent_cid, raw_summary in rows:
            if not cid:
                continue
            cid_s = str(cid)
            seen_ids.add(cid_s)
            proj = _project_from_workspace_uris(ws_uris or "")
            item = {
                "conversation_id": cid_s,
                "parent_conversation_id": str(parent_cid or ""),
                "project": proj or "(workspace)",
                "title": (title or preview or f"{proj or '对话'}").strip()[:80],
                "last_prompt": (preview or title or "").strip()[:100],
                "last_response": "",
                "model": "",
                "status": "IDLE",
                "updated_at": _parse_iso_to_ms(str(mtime or "")),
                "turns": max(1, int(step_count or 0) // 2),
                "source": source_label,
            }
            results.append(item)
            by_id[cid_s] = item
            if raw_summary:
                branch_titles.update(_extract_desktop_branch_titles(raw_summary))

        # Also load native Antigravity Desktop side-branches from `conversation_parents` table!
        try:
            cp_rows = cur.execute("SELECT conversation_id, parent_id FROM conversation_parents").fetchall()
        except Exception:
            cp_rows = []
        for bid, pid in cp_rows:
            bid_s = str(bid or "")
            pid_s = str(pid or "")
            if not bid_s or not pid_s or bid_s in seen_ids:
                continue
            parent_item = by_id.get(pid_s)
            if not parent_item:
                continue
            seen_ids.add(bid_s)
            btitle = branch_titles.get(bid_s) or f"分支对话 ({bid_s[:6]})"
            updated_ms = parent_item["updated_at"]
            t_path = app_dir / "brain" / bid_s / ".system_generated" / "logs" / "transcript.jsonl"
            if t_path.is_file():
                try:
                    updated_ms = int(t_path.stat().st_mtime * 1000)
                except Exception:
                    pass
            results.append(
                {
                    "conversation_id": bid_s,
                    "parent_conversation_id": pid_s,
                    "project": parent_item["project"],
                    "title": btitle[:80],
                    "last_prompt": f"分支自 {parent_item['title']}"[:100],
                    "last_response": "",
                    "model": "",
                    "status": "IDLE",
                    "updated_at": updated_ms,
                    "turns": 2,
                    "source": source_label,
                }
            )
    except Exception:
        pass
    finally:
        if conn is not None:
            try:
                conn.close()
            except Exception:
                pass
    return results


def invalidate_usage_cache() -> None:
    with USAGE_CACHE_LOCK:
        USAGE_CACHE["ts"] = 0.0
        USAGE_CACHE["data"] = None
        LOGIN_CACHE["ts"] = 0.0
        MODELS_CACHE["ts"] = 0.0
        MODELS_CACHE["models"] = None


def load_accounts_state() -> dict[str, Any]:
    with STATE_LOCK:
        # On Windows, credentials live in Windows Credential Manager (single local profile)
        if platform.system() == "Windows":
            if CONFIG.accounts_file.exists():
                try:
                    data = json.loads(CONFIG.accounts_file.read_text(encoding="utf-8-sig"))
                    if isinstance(data, dict) and isinstance(data.get("profiles"), list):
                        clean = [p for p in data["profiles"] if p.get("id") == "default"]
                        if clean:
                            clean[0]["home"] = ""
                            return {"active": "default", "profiles": clean}
                except Exception:
                    pass
            return {
                "active": "default",
                "profiles": [
                    {"id": "default", "label": "本机 Windows 账号", "email": "", "home": ""}
                ],
            }

        # On Linux: read strictly machine-local accounts.json; one-time safe migration from legacy file
        if not CONFIG.accounts_file.exists() and CONFIG.legacy_accounts_file.exists():
            try:
                legacy = json.loads(CONFIG.legacy_accounts_file.read_text(encoding="utf-8-sig"))
                if isinstance(legacy, dict) and isinstance(legacy.get("profiles"), list):
                    valid_profiles = []
                    for p in legacy["profiles"]:
                        pid = str(p.get("id") or "")
                        phome = str(p.get("home") or "")
                        if pid == "default":
                            valid_profiles.append({"id": "default", "label": "默认系统账号", "email": "", "home": ""})
                        elif pid and phome.startswith("/") and Path(phome).exists():
                            valid_profiles.append({"id": pid, "label": p.get("label") or pid, "email": "", "home": phome})
                    if valid_profiles:
                        migrated = {"active": legacy.get("active", "default"), "profiles": valid_profiles}
                        if not any(p["id"] == migrated["active"] for p in valid_profiles):
                            migrated["active"] = "default"
                        CONFIG.accounts_file.write_text(json.dumps(migrated, ensure_ascii=False, indent=2), encoding="utf-8")
            except Exception:
                pass

        if CONFIG.accounts_file.exists():
            try:
                data = json.loads(CONFIG.accounts_file.read_text(encoding="utf-8-sig"))
                if isinstance(data, dict) and isinstance(data.get("profiles"), list):
                    return data
            except Exception:
                pass
        return {
            "active": "default",
            "profiles": [
                {"id": "default", "label": "默认系统账号", "email": "", "home": ""}
            ],
        }


def save_accounts_state(data: dict[str, Any]) -> None:
    with STATE_LOCK:
        CONFIG.accounts_file.parent.mkdir(parents=True, exist_ok=True)
        CONFIG.accounts_file.write_text(
            json.dumps(data, ensure_ascii=False, indent=2),
            encoding="utf-8",
        )


def _prepare_profile_home(profile_home: Path) -> None:
    """Create an isolated HOME directory for a secondary agy account while keeping .local/.ssh/.gitconfig working."""
    profile_home.mkdir(parents=True, exist_ok=True)
    if platform.system() != "Windows":
        real_home = Path.home()
        for name in (".local", ".ssh", ".gitconfig"):
            src = real_home / name
            dst = profile_home / name
            if src.exists() and not dst.exists() and not dst.is_symlink():
                try:
                    os.symlink(str(src), str(dst))
                except Exception:
                    pass


def get_agy_env(profile_id: str | None = None) -> dict[str, str]:
    env = os.environ.copy()
    if platform.system() == "Windows":
        # Windows agy uses Windows Credential Manager directly; never override USERPROFILE with Linux paths!
        return env
    env.setdefault("SSH_CONNECTION", "127.0.0.1 0 127.0.0.1 22")
    st = load_accounts_state()
    target_id = profile_id or st.get("active", "default")
    profile = next((p for p in st.get("profiles", []) if p.get("id") == target_id), None)
    if profile and profile.get("home"):
        p_home = Path(profile["home"])
        _prepare_profile_home(p_home)
        env["HOME"] = str(p_home)
        env["XDG_CONFIG_HOME"] = str(p_home / ".config")
        env["XDG_DATA_HOME"] = str(p_home / ".local" / "share")
    return env


def append_cloud_handoff_markdown(
    project: str,
    conversation_id: str,
    prompt: str,
    response: str,
    tools_used: list[str],
    model: str = "",
) -> Path | None:
    """Write a clean Markdown handoff note inside <workspace>/.agy-sync/cloud_notes/ (outside every Git repo!)."""
    try:
        proj_folder = re.sub(r"[^a-zA-Z0-9._-]", "_", project) if project and project != "(workspace)" else "general"
        target_dir = CONFIG.cloud_notes_dir / proj_folder
        target_dir.mkdir(parents=True, exist_ok=True)
        day = time.strftime("%Y-%m-%d")
        now_str = time.strftime("%Y-%m-%d %H:%M:%S")
        short_id = (conversation_id or "chat")[:8]
        note_path = target_dir / f"{day}_{short_id}.md"

        entry = [
            f"\n## [{now_str}] ({socket.gethostname()})\n",
            f"- **项目**：`{project or '自由对话'}`  |  **模型**：`{model or 'default'}`  |  **会话**：`{short_id}`\n",
            f"\n### 提问\n{prompt.strip()}\n",
        ]
        if tools_used:
            entry.append("\n### 执行动作\n" + "\n".join(f"- `{t}`" for t in tools_used[:15]) + "\n")
        if response.strip():
            entry.append(f"\n### 回复摘要\n{response.strip()[:6000]}\n")
        entry.append("\n---\n")
        block = "".join(entry)

        if not note_path.exists():
            header = f"# AGY Pocket 云端交接记录 — {project or '自由对话'} ({day})\n\n> 本文件由 AGY Pocket 自动生成在 `.agy-sync/cloud_notes/` 中，不干扰你的 Git 仓库。\n"
            note_path.write_text(header + block, encoding="utf-8")
        else:
            with note_path.open("a", encoding="utf-8") as f:
                f.write(block)

        latest_path = CONFIG.cloud_notes_dir / "LATEST.md"
        latest_path.write_text(
            f"# 最近一次云端对话交接 ({now_str})\n\n"
            f"- 来源节点：`{socket.gethostname()}`\n"
            f"- 所属项目：`{project or '自由对话'}`\n"
            f"- 完整记录：`{note_path.relative_to(CONFIG.sync_dir).as_posix()}`\n"
            + block,
            encoding="utf-8",
        )
        return note_path
    except Exception:
        return None


def start_interactive_agy_login(agy_path: str, mode: str = "new_profile", label: str = "") -> dict[str, Any]:
    """Start `agy login --no-browser` and capture its OAuth URL so the phone can complete Google sign-in."""
    session_id = secrets.token_hex(8)
    profile_id = "default"
    profile_home_str = ""

    if mode == "new_profile" and platform.system() != "Windows":
        profile_id = f"acc_{secrets.token_hex(4)}"
        profile_home = CONFIG.accounts_dir / profile_id
        _prepare_profile_home(profile_home)
        profile_home_str = str(profile_home)
        env = get_agy_env("default")
        env["HOME"] = profile_home_str
        env["XDG_CONFIG_HOME"] = str(profile_home / ".config")
        env["XDG_DATA_HOME"] = str(profile_home / ".local" / "share")
        env["SSH_CONNECTION"] = "127.0.0.1 0 127.0.0.1 22"
    else:
        st = load_accounts_state()
        profile_id = st.get("active", "default")
        cur_p = next((p for p in st.get("profiles", []) if p.get("id") == profile_id), None)
        profile_home_str = (cur_p or {}).get("home", "")
        env = get_agy_env(profile_id)
        try:
            subprocess.run([agy_path, "logout"], env=env, capture_output=True, timeout=8)
        except Exception:
            pass

    output_buf: list[str] = []
    auth_url_holder = {"url": ""}
    master_fd: int | None = None
    proc: subprocess.Popen[Any] | None = None

    if platform.system() != "Windows":
        import pty
        master_fd, slave_fd = pty.openpty()
        proc = subprocess.Popen(
            [agy_path, "login", "--no-browser"],
            stdin=slave_fd,
            stdout=slave_fd,
            stderr=slave_fd,
            env=env,
            close_fds=True,
        )
        os.close(slave_fd)

        def reader_pty() -> None:
            assert master_fd is not None
            while True:
                try:
                    chunk = os.read(master_fd, 4096)
                    if not chunk:
                        break
                    text = chunk.decode("utf-8", errors="replace")
                    output_buf.append(text)
                    joined = "".join(output_buf)
                    m = re.search(r"https://accounts\.google\.com/[^\s\r\n]+", joined)
                    if m:
                        auth_url_holder["url"] = m.group(0).rstrip(".,;)")
                except OSError:
                    break

        threading.Thread(target=reader_pty, daemon=True).start()
    else:
        proc = subprocess.Popen(
            [agy_path, "login", "--no-browser"],
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            encoding="utf-8",
            errors="replace",
            env=env,
            bufsize=1,
        )

        def reader_pipe() -> None:
            assert proc is not None and proc.stdout is not None
            for line in proc.stdout:
                output_buf.append(line)
                m = re.search(r"https://accounts\.google\.com/[^\s\r\n]+", line)
                if m:
                    auth_url_holder["url"] = m.group(0).rstrip(".,;)")

        threading.Thread(target=reader_pipe, daemon=True).start()

    # Wait up to 8 seconds for OAuth URL to appear
    deadline = time.time() + 8.0
    while time.time() < deadline and not auth_url_holder["url"]:
        if proc.poll() is not None:
            break
        time.sleep(0.2)

    if not auth_url_holder["url"]:
        try:
            proc.terminate()
        except Exception:
            pass
        if master_fd is not None:
            try:
                os.close(master_fd)
            except Exception:
                pass
        return {
            "ok": False,
            "error": "未能获取到 Google 登录链接，原始输出：\n" + "".join(output_buf)[-600:],
        }

    with LOGIN_SESSIONS_LOCK:
        LOGIN_SESSIONS[session_id] = {
            "proc": proc,
            "master_fd": master_fd,
            "output_buf": output_buf,
            "profile_id": profile_id,
            "profile_home": profile_home_str,
            "label": label,
            "env": env,
            "created_at": time.time(),
        }

    return {
        "ok": True,
        "session_id": session_id,
        "auth_url": auth_url_holder["url"],
        "profile_id": profile_id,
    }


def submit_interactive_agy_login_code(agy_path: str, session_id: str, code: str) -> dict[str, Any]:
    with LOGIN_SESSIONS_LOCK:
        sess = LOGIN_SESSIONS.pop(session_id, None)
    if not sess:
        return {"ok": False, "error": "登录会话已过期，请重新点击「添加/切换账号」"}

    proc = sess["proc"]
    master_fd = sess["master_fd"]
    output_buf = sess["output_buf"]
    profile_id = sess["profile_id"]
    profile_home = sess["profile_home"]
    label = sess["label"]
    env = sess["env"]

    try:
        clean_code = code.strip() + "\n"
        if master_fd is not None:
            os.write(master_fd, clean_code.encode("utf-8"))
        elif proc.stdin is not None:
            proc.stdin.write(clean_code)
            proc.stdin.flush()

        rc = proc.wait(timeout=20)
    except subprocess.TimeoutExpired:
        try:
            proc.terminate()
        except Exception:
            pass
        return {"ok": False, "error": "提交授权码后超时，请确认授权码完整有效"}
    finally:
        if master_fd is not None:
            try:
                os.close(master_fd)
            except Exception:
                pass

    logged_in, email = check_agy_login(agy_path, env_override=env)
    if not logged_in:
        return {
            "ok": False,
            "error": f"授权未成功 (code={rc})：\n" + "".join(output_buf)[-500:],
        }

    st = load_accounts_state()
    profiles: list[dict[str, Any]] = st.get("profiles", [])
    existing = next((p for p in profiles if p.get("id") == profile_id), None)
    if existing:
        existing["email"] = email
        if label:
            existing["label"] = label
    else:
        profiles.append(
            {
                "id": profile_id,
                "label": label or email or profile_id,
                "email": email,
                "home": profile_home,
            }
        )
    st["profiles"] = profiles
    st["active"] = profile_id
    save_accounts_state(st)
    invalidate_usage_cache()
    return {"ok": True, "email": email, "active": profile_id, "profiles": profiles}


def load_all_conversations(project_filter: str = "") -> list[dict[str, Any]]:
    hidden = load_hidden_ids()
    merged: dict[str, dict[str, Any]] = {}

    # 0. Syncthing-synced branch conversations (<workspace>/.agy-sync/branches/branches.json)
    branch_backing_cli_ids: set[str] = set()
    for item in load_branches_index():
        cid = str(item.get("conversation_id") or "")
        backing_cli = str(item.get("cli_conversation_id") or "")
        if backing_cli:
            branch_backing_cli_ids.add(backing_cli)
        if cid and cid not in hidden:
            copy_item = dict(item)
            copy_item.setdefault("source", "branch")
            merged[cid] = copy_item

    # 1. Gateway-created history
    for item in load_history():
        cid = str(item.get("conversation_id") or "")
        if cid and cid not in hidden and cid not in branch_backing_cli_ids:
            copy_item = dict(item)
            copy_item.setdefault("source", "pocket")
            if cid in merged:
                merged[cid]["updated_at"] = max(merged[cid].get("updated_at", 0), copy_item.get("updated_at", 0))
                if copy_item.get("last_response"):
                    merged[cid]["last_response"] = copy_item["last_response"]
            else:
                merged[cid] = copy_item

    # 2. Antigravity CLI local DB (~/.gemini/antigravity-cli)
    for item in load_antigravity_db_conversations(Path.home() / ".gemini" / "antigravity-cli", "cli"):
        cid = item["conversation_id"]
        if cid in hidden or cid in branch_backing_cli_ids:
            continue
        if cid not in merged:
            merged[cid] = item
        else:
            if not merged[cid].get("title") and item.get("title"):
                merged[cid]["title"] = item["title"]
            merged[cid]["updated_at"] = max(merged[cid].get("updated_at", 0), item.get("updated_at", 0))

    # 3. Syncthing auto-synced Windows Desktop mirror (<workspace>/.agy-sync/desktop_mirror)
    for item in load_antigravity_db_conversations(CONFIG.desktop_mirror_dir, "desktop"):
        cid = item["conversation_id"]
        if cid in hidden:
            continue
        if cid not in merged:
            merged[cid] = item

    # 4. Local Antigravity Desktop DB (~/.gemini/antigravity)
    for item in load_antigravity_db_conversations(Path.home() / ".gemini" / "antigravity", "desktop"):
        cid = item["conversation_id"]
        if cid in hidden:
            continue
        if cid not in merged:
            merged[cid] = item

    all_items = list(merged.values())
    if project_filter:
        all_items = [c for c in all_items if c.get("project") == project_filter]
    all_items.sort(key=lambda x: int(x.get("updated_at") or 0), reverse=True)
    return all_items[:260]


def _clean_user_transcript_text(raw: str) -> str:
    text = raw or ""
    m = re.search(r"<USER_REQUEST>\s*(.*?)\s*</USER_REQUEST>", text, flags=re.DOTALL)
    if m:
        text = m.group(1)
    # Remove internal voice instructions / talker XML wrappers if present
    text = re.sub(r"<voice_instructions>.*?</voice_instructions>", "", text, flags=re.DOTALL)
    if "<talker_agent_context>" in text:
        user_lines = re.findall(r'user:\s*"([^"]+)"', text)
        if user_lines:
            text = "\n".join(user_lines[-3:])
        else:
            text = re.sub(r"<talker_agent_context>.*?</talker_agent_context>", "", text, flags=re.DOTALL)
    text = re.sub(r"<ADDITIONAL_METADATA>.*?</ADDITIONAL_METADATA>", "", text, flags=re.DOTALL)
    text = re.sub(r"<SYSTEM_MESSAGE>.*?</SYSTEM_MESSAGE>", "", text, flags=re.DOTALL)
    text = _PLAN_MODE_INSTR_RE.sub("", text)
    text = _AUTO_TITLE_INSTR_RE.sub("", text)
    return text.strip()


def load_conversation_messages(conversation_id: str, max_messages: int = 80) -> tuple[str, list[dict[str, Any]]]:
    """Read real chat messages from Antigravity Desktop or CLI transcript.jsonl."""
    if not re.match(r"^[a-zA-Z0-9_-]{6,80}$", conversation_id):
        return "", []

    candidates = [
        ("cli", Path.home() / ".gemini" / "antigravity-cli" / "brain" / conversation_id / ".system_generated" / "logs" / "transcript.jsonl"),
        ("desktop", CONFIG.desktop_mirror_dir / "brain" / conversation_id / ".system_generated" / "logs" / "transcript.jsonl"),
        ("desktop", Path.home() / ".gemini" / "antigravity" / "brain" / conversation_id / ".system_generated" / "logs" / "transcript.jsonl"),
    ]
    found_source = ""
    transcript_path: Path | None = None
    for src, path in candidates:
        if path.is_file():
            found_source = src
            transcript_path = path
            break

    def _ensure_unique_ids(items: list[dict[str, Any]]) -> list[dict[str, Any]]:
        seen: set[str] = set()
        out: list[dict[str, Any]] = []
        for idx, item in enumerate(items):
            copy_item = dict(item)
            raw_id = str(copy_item.get("id") or f"m-{idx}")
            uid = raw_id
            if uid in seen:
                suffix = 1
                while f"{raw_id}-{suffix}" in seen:
                    suffix += 1
                uid = f"{raw_id}-{suffix}"
            seen.add(uid)
            copy_item["id"] = uid
            out.append(copy_item)
        return out

    if transcript_path is None:
        branch_msgs = load_branch_context_messages(conversation_id)
        if branch_msgs:
            return "branch", _ensure_unique_ids(branch_msgs[-max_messages:])
        return found_source, []

    messages: list[dict[str, Any]] = []
    pending_tools: list[dict[str, Any]] = []
    pending_ts = 0
    pending_step_id = "0"
    last_user_step: Any = None
    ignored_tools = {"update_focus", "update_steps"}

    def _clean_tool_summary(tname: str, args: Any) -> str:
        if not isinstance(args, dict):
            return tname
        # Prefer human-friendly toolSummary for run_command
        if tname == "run_command" and args.get("toolSummary"):
            return str(args["toolSummary"]).strip()[:80]
        # For file operations, show clean basename instead of giant Windows paths
        for pkey in ("Path", "AbsolutePath", "TargetFile", "DirectoryPath"):
            val = args.get(pkey)
            if val:
                s = str(val).strip('"').replace("\\", "/").rstrip("/")
                base = s.rsplit("/", 1)[-1] if "/" in s else s
                return (base or s)[:72]
        for key in ("toolSummary", "CommandLine", "query", "Query", "Description", "Action"):
            val = args.get(key)
            if val:
                first_line = str(val).strip().splitlines()[0] if str(val).strip() else ""
                return first_line.strip('"')[:72]
        return tname

    def _flush_pending_tools() -> None:
        nonlocal pending_tools, pending_ts, pending_step_id
        if pending_tools:
            messages.append(
                {
                    "id": f"tools-{pending_step_id}-{len(messages)}",
                    "is_user": False,
                    "text": "",
                    "tools": pending_tools,
                    "meta": "",
                    "timestamp": pending_ts,
                }
            )
            pending_tools = []

    try:
        with transcript_path.open("r", encoding="utf-8", errors="replace") as f:
            for line in f:
                line = line.strip()
                if not line:
                    continue
                try:
                    rec = json.loads(line)
                except Exception:
                    continue
                rtype = rec.get("type", "")
                ts_ms = _parse_iso_to_ms(str(rec.get("created_at") or ""))
                if rtype == "USER_INPUT":
                    content = _clean_user_transcript_text(str(rec.get("content") or ""))
                    if content:
                        step_idx = rec.get("step_index")
                        if (
                            messages
                            and messages[-1].get("is_user")
                            and not pending_tools
                            and step_idx is not None
                            and step_idx == last_user_step
                        ):
                            # Edited/re-sent prompt sharing the same step_index: replace earlier draft in-place
                            messages[-1] = {
                                "id": f"u-{step_idx}-{len(messages) - 1}",
                                "is_user": True,
                                "text": content[:6000],
                                "tools": [],
                                "meta": "",
                                "timestamp": ts_ms,
                            }
                        else:
                            _flush_pending_tools()
                            step_token = step_idx if step_idx is not None else len(messages)
                            messages.append(
                                {
                                    "id": f"u-{step_token}-{len(messages)}",
                                    "is_user": True,
                                    "text": content[:6000],
                                    "tools": [],
                                    "meta": "",
                                    "timestamp": ts_ms,
                                }
                            )
                            last_user_step = step_idx
                elif rtype in ("PLANNER_RESPONSE", "AGENT_RESPONSE"):
                    content, _ = extract_and_strip_auto_title(str(rec.get("content") or "").strip())
                    tool_calls = rec.get("tool_calls") or []
                    traces = []
                    for idx, tc in enumerate(tool_calls[:16]):
                        if isinstance(tc, dict):
                            tname = str(tc.get("name") or "tool")
                            if tname in ignored_tools:
                                continue
                            summary = _clean_tool_summary(tname, tc.get("args"))
                            traces.append(
                                {
                                    "step_index": len(pending_tools) + idx,
                                    "tool_name": tname,
                                    "state": "DONE",
                                    "summary": summary,
                                    "output": "",
                                    "error": "",
                                }
                            )
                    if content:
                        last_user_step = None
                        combined_tools = pending_tools + traces
                        pending_tools = []
                        model_str = str(rec.get("model") or "")
                        messages.append(
                            {
                                "id": f"a-{rec.get('step_index', len(messages))}-{len(messages)}",
                                "is_user": False,
                                "text": content[:8000],
                                "tools": combined_tools,
                                "meta": model_str,
                                "timestamp": ts_ms,
                            }
                        )
                    elif traces:
                        last_user_step = None
                        if not pending_tools:
                            pending_ts = ts_ms
                            pending_step_id = str(rec.get("step_index", len(messages)))
                        pending_tools.extend(traces)
        _flush_pending_tools()
    except Exception:
        pass

    return found_source, _ensure_unique_ids(messages[-max_messages:])


def search_conversations(query: str, limit: int = 25) -> list[dict[str, Any]]:
    """Fast full-text search across Desktop FTS5 index, mirrored transcripts, titles, and branches."""
    q = (query or "").strip()
    if not q:
        return []
    q_lower = q.lower()
    all_convs = load_all_conversations()
    by_id = {c["conversation_id"]: c for c in all_convs}
    hits: dict[str, dict[str, Any]] = {}

    def _record_hit(cid: str, snippet: str, score: int) -> None:
        conv = by_id.get(cid)
        if not conv:
            return
        prev = hits.get(cid)
        if prev is None or score > prev["score"]:
            hits[cid] = {
                **conv,
                "snippet": snippet.strip().replace("\n", " ")[:180],
                "score": score,
            }

    # 1. Instant match on conversation titles & project names
    for conv in all_convs:
        title = str(conv.get("title") or "")
        proj = str(conv.get("project") or "")
        lp = str(conv.get("last_prompt") or "")
        if q_lower in title.lower():
            _record_hit(conv["conversation_id"], title, 100)
        elif q_lower in proj.lower():
            _record_hit(conv["conversation_id"], f"项目：{proj} · {title}", 80)
        elif q_lower in lp.lower():
            _record_hit(conv["conversation_id"], lp, 70)

    # 2. Native Antigravity Desktop SQLite FTS5 index (instant millisecond search on Windows!)
    desktop_db = Path.home() / ".gemini" / "antigravity" / "conversation_summaries.db"
    if desktop_db.exists():
        conn = None
        try:
            conn = sqlite3.connect(f"file:{desktop_db.as_posix()}?mode=ro", uri=True, timeout=1.5)
            safe_q = '"' + q.replace('"', '""') + '"'
            rows = conn.execute(
                """
                SELECT conversation_id,
                       snippet(conversations_fts, 13, '', '', '...', 18),
                       snippet(conversations_fts, 14, '', '', '...', 18)
                FROM conversations_fts
                WHERE conversations_fts MATCH ?
                LIMIT ?
                """,
                (safe_q, limit * 2),
            ).fetchall()
            for cid, u_snip, a_snip in rows:
                snip = (u_snip or a_snip or "").strip()
                if cid in by_id and snip:
                    _record_hit(str(cid), snip, 90)
        except Exception:
            pass
        finally:
            if conn:
                try:
                    conn.close()
                except Exception:
                    pass

    # 3. Fast substring scan across mirrored/local transcripts & synced branches (works on Linux & Windows!)
    if len(hits) < limit:
        search_roots = [
            CONFIG.desktop_mirror_dir / "brain",
            Path.home() / ".gemini" / "antigravity-cli" / "brain",
        ]
        if platform.system() == "Windows":
            search_roots.append(Path.home() / ".gemini" / "antigravity" / "brain")

        checked: set[str] = set()
        for conv in all_convs:
            cid = conv["conversation_id"]
            if cid in hits or cid in checked:
                continue
            checked.add(cid)
            # Check branch JSON first
            bf = CONFIG.branches_dir / f"{cid}.json"
            if bf.is_file():
                try:
                    raw_b = bf.read_text(encoding="utf-8", errors="ignore")
                    idx = raw_b.lower().find(q_lower)
                    if idx >= 0:
                        snip = raw_b[max(0, idx - 35) : idx + 120]
                        _record_hit(cid, snip, 75)
                        if len(hits) >= limit:
                            break
                        continue
                except Exception:
                    pass
            # Check transcript.jsonl
            for root in search_roots:
                tp = root / cid / ".system_generated" / "logs" / "transcript.jsonl"
                if tp.is_file():
                    try:
                        # Cap scan to last 400KB per transcript to stay super fast on 1GB VPS
                        sz = tp.stat().st_size
                        with tp.open("rb") as f:
                            if sz > 400_000:
                                f.seek(sz - 400_000)
                            chunk = f.read().decode("utf-8", errors="ignore")
                        idx = chunk.lower().find(q_lower)
                        if idx >= 0:
                            raw_snip = chunk[max(0, idx - 40) : idx + 130]
                            clean_snip = re.sub(r'["{}\[\]\\]+', " ", raw_snip)
                            _record_hit(cid, clean_snip, 65)
                    except Exception:
                        pass
                    break
            if len(hits) >= limit:
                break

    ordered = sorted(hits.values(), key=lambda x: (x["score"], int(x.get("updated_at") or 0)), reverse=True)
    for item in ordered:
        item.pop("score", None)
    return ordered[:limit]


def parse_vcd_file(vcd_path: Path, max_signals: int = 48, max_changes_per_sig: int = 2500) -> dict[str, Any]:
    """Fast IEEE 1364 VCD parser for mobile 120Hz Canvas waveform viewing (scalar + multi-bit vectors)."""
    timescale = "1ns"
    scopes: list[str] = []
    # Map VCD symbol code -> signal index; keep first symbol alias cleanly
    sym_to_idx: dict[str, int] = {}
    signals: list[dict[str, Any]] = []
    min_time: int | None = None
    max_time = 0
    cur_time = 0
    in_header = True
    expect_timescale = False
    truncated = False

    max_bytes = 25 * 1024 * 1024  # Safely inspect up to 25MB VCD stream
    bytes_read = 0

    with vcd_path.open("r", encoding="utf-8", errors="replace") as f:
        for raw_line in f:
            bytes_read += len(raw_line)
            if bytes_read > max_bytes:
                truncated = True
                break
            line = raw_line.strip()
            if not line:
                continue

            if in_header:
                if expect_timescale:
                    if "$end" in line:
                        ts_part = line.replace("$end", "").strip()
                        if ts_part:
                            timescale = ts_part
                        expect_timescale = False
                    else:
                        timescale = line
                    continue
                if line.startswith("$timescale"):
                    rest = line[len("$timescale") :].replace("$end", "").strip()
                    if rest:
                        timescale = rest
                    else:
                        expect_timescale = True
                elif line.startswith("$scope"):
                    parts = line.split()
                    if len(parts) >= 3:
                        scopes.append(parts[2])
                elif line.startswith("$upscope"):
                    if scopes:
                        scopes.pop()
                elif line.startswith("$var"):
                    # $var wire 32 ! pc [31:0] $end
                    parts = line.split()
                    if len(parts) >= 5:
                        try:
                            width = int(parts[2])
                        except ValueError:
                            width = 1
                        sym = parts[3]
                        name = parts[4]
                        if sym not in sym_to_idx and len(signals) < max_signals:
                            sym_to_idx[sym] = len(signals)
                            signals.append(
                                {
                                    "id": sym,
                                    "name": name,
                                    "scope": ".".join(scopes[-2:]),
                                    "width": max(1, width),
                                    "changes": [],
                                }
                            )
                elif line.startswith("$enddefinitions"):
                    in_header = False
                continue

            # Value change section
            c0 = line[0]
            if c0 == "#":
                try:
                    cur_time = int(line[1:].split()[0])
                    if min_time is None:
                        min_time = cur_time
                    if cur_time > max_time:
                        max_time = cur_time
                except ValueError:
                    pass
            elif c0 in ("0", "1", "x", "X", "z", "Z"):
                val = c0.lower()
                sym = line[1:].strip()
                idx = sym_to_idx.get(sym)
                if idx is not None:
                    ch = signals[idx]["changes"]
                    if len(ch) < max_changes_per_sig:
                        if not ch or ch[-1][1] != val:
                            ch.append([cur_time, val])
                        if min_time is None:
                            min_time = cur_time
            elif c0 in ("b", "B", "r", "R"):
                parts = line.split()
                if len(parts) >= 2:
                    raw_val = parts[0][1:].lower()
                    sym = parts[1]
                    idx = sym_to_idx.get(sym)
                    if idx is not None:
                        ch = signals[idx]["changes"]
                        if len(ch) < max_changes_per_sig:
                            # Convert clean binary vector into compact hex for display
                            if c0 in ("b", "B") and raw_val and all(ch_b in "01" for ch_b in raw_val):
                                hex_digits = max(1, (signals[idx]["width"] + 3) // 4)
                                fmt_val = "0x" + format(int(raw_val, 2), f"0{hex_digits}X")
                            else:
                                fmt_val = raw_val
                            if not ch or ch[-1][1] != fmt_val:
                                ch.append([cur_time, fmt_val])
                            if min_time is None:
                                min_time = cur_time
            elif line.startswith("$"):
                # Skip $dumpvars / $end / $comment markers cleanly
                continue

    if min_time is None:
        min_time = 0
    if max_time <= min_time:
        max_time = min_time + 100

    # Keep only signals that have at least one value sample (or top 24 if empty)
    active_signals = [s for s in signals if s["changes"]] or signals[:24]
    return {
        "ok": True,
        "path": vcd_path.name,
        "timescale": timescale,
        "min_time": min_time,
        "max_time": max_time,
        "signal_count": len(active_signals),
        "truncated": truncated,
        "signals": active_signals,
    }


def list_directory_entries(project_dir: Path, rel_dir: str = "") -> tuple[str, list[dict[str, Any]]]:
    """Return hierarchical direct children (folders first, then files) for a project directory."""
    ignore = {".git", "node_modules", "build", ".gradle", "__pycache__", ".idea", ".vscode", "obj_dir"}
    clean_rel = rel_dir.strip().strip("/\\").replace("\\", "/")
    target = (project_dir / clean_rel).resolve() if clean_rel else project_dir
    try:
        target.relative_to(project_dir)
    except ValueError as exc:
        raise ValueError("目录路径越界") from exc
    if not target.is_dir():
        raise FileNotFoundError(f"目录不存在: {clean_rel}")

    folders: list[dict[str, Any]] = []
    files: list[dict[str, Any]] = []
    for child in target.iterdir():
        if child.name in ignore:
            continue
        rel_path = child.relative_to(project_dir).as_posix()
        if child.is_dir():
            try:
                cnt = sum(1 for c in child.iterdir() if c.name not in ignore)
            except Exception:
                cnt = 0
            folders.append(
                {
                    "name": child.name,
                    "path": rel_path,
                    "is_dir": True,
                    "size": 0,
                    "item_count": cnt,
                }
            )
        elif child.is_file():
            try:
                sz = child.stat().st_size
            except Exception:
                sz = 0
            files.append(
                {
                    "name": child.name,
                    "path": rel_path,
                    "is_dir": False,
                    "size": sz,
                    "item_count": 0,
                }
            )

    folders.sort(key=lambda x: x["name"].lower())
    files.sort(key=lambda x: x["name"].lower())
    return clean_rel, folders + files


def delete_conversations_from_history(conversation_ids: list[str] | None = None, clear_all: bool = False) -> list[str]:
    removed_ids: list[str] = []
    with STATE_LOCK:
        items: list[dict[str, Any]] = []
        if CONFIG.history_file.exists():
            try:
                loaded = json.loads(CONFIG.history_file.read_text(encoding="utf-8"))
                if isinstance(loaded, list):
                    items = loaded
            except Exception:
                items = []

        if clear_all:
            removed_ids = [str(x.get("conversation_id", "")) for x in items if x.get("conversation_id")]
            remaining: list[dict[str, Any]] = []
        else:
            target = set(conversation_ids or [])
            remaining = []
            for x in items:
                cid = str(x.get("conversation_id", ""))
                if cid in target:
                    removed_ids.append(cid)
                else:
                    remaining.append(x)

        CONFIG.history_file.write_text(
            json.dumps(remaining, ensure_ascii=False, indent=2),
            encoding="utf-8",
        )
    return removed_ids


def resolve_agy_binary() -> str | None:
    if CONFIG.agy_bin and os.path.isabs(CONFIG.agy_bin) and os.path.exists(CONFIG.agy_bin):
        return CONFIG.agy_bin
    found = shutil.which(CONFIG.agy_bin or "agy")
    if found:
        return found
    # Common install locations on Linux & Windows
    candidates = [
        Path.home() / ".local" / "bin" / "agy",
        Path.home() / ".local" / "bin" / "agy.exe",
        Path.home() / ".antigravity" / "bin" / "agy",
        Path.home() / ".antigravity" / "bin" / "agy.exe",
        Path("/usr/local/bin/agy"),
        Path.home() / "AppData" / "Local" / "agy" / "bin" / "agy.exe",
        Path.home() / "AppData" / "Local" / "Programs" / "Antigravity" / "agy.exe",
        Path.home() / "AppData" / "Local" / "Antigravity" / "agy.exe",
    ]
    for c in candidates:
        if c.exists():
            return str(c)
    return None


def get_memory_stats() -> dict[str, Any]:
    """Read Linux /proc/meminfo without psutil."""
    stats: dict[str, Any] = {
        "ram_total_mb": None,
        "ram_used_mb": None,
        "swap_total_mb": None,
        "swap_used_mb": None,
    }
    meminfo = Path("/proc/meminfo")
    if meminfo.exists():
        try:
            values: dict[str, int] = {}
            for line in meminfo.read_text(encoding="utf-8").splitlines():
                parts = line.split(":")
                if len(parts) == 2:
                    num = parts[1].strip().split()[0]
                    if num.isdigit():
                        values[parts[0].strip()] = int(num)
            mem_total = values.get("MemTotal", 0)
            mem_avail = values.get("MemAvailable", values.get("MemFree", 0))
            swap_total = values.get("SwapTotal", 0)
            swap_free = values.get("SwapFree", 0)
            stats["ram_total_mb"] = round(mem_total / 1024, 1)
            stats["ram_used_mb"] = round((mem_total - mem_avail) / 1024, 1)
            stats["swap_total_mb"] = round(swap_total / 1024, 1)
            stats["swap_used_mb"] = round((swap_total - swap_free) / 1024, 1)
        except Exception:
            pass
    elif platform.system() == "Windows":
        try:
            import ctypes

            class MEMORYSTATUSEX(ctypes.Structure):
                _fields_ = [
                    ("dwLength", ctypes.c_ulong),
                    ("dwMemoryLoad", ctypes.c_ulong),
                    ("ullTotalPhys", ctypes.c_ulonglong),
                    ("ullAvailPhys", ctypes.c_ulonglong),
                    ("ullTotalPageFile", ctypes.c_ulonglong),
                    ("ullAvailPageFile", ctypes.c_ulonglong),
                    ("ullTotalVirtual", ctypes.c_ulonglong),
                    ("ullAvailVirtual", ctypes.c_ulonglong),
                    ("sullAvailExtendedVirtual", ctypes.c_ulonglong),
                ]

            ms = MEMORYSTATUSEX()
            ms.dwLength = ctypes.sizeof(MEMORYSTATUSEX)
            if ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(ms)):
                total_mb = ms.ullTotalPhys / (1024 * 1024)
                avail_mb = ms.ullAvailPhys / (1024 * 1024)
                stats["ram_total_mb"] = round(total_mb, 1)
                stats["ram_used_mb"] = round(total_mb - avail_mb, 1)
                swap_total = max(0.0, (ms.ullTotalPageFile - ms.ullTotalPhys) / (1024 * 1024))
                swap_avail = max(0.0, (ms.ullAvailPageFile - ms.ullAvailPhys) / (1024 * 1024))
                if swap_total > 0:
                    stats["swap_total_mb"] = round(swap_total, 1)
                    stats["swap_used_mb"] = round(max(0.0, swap_total - swap_avail), 1)
        except Exception:
            pass
    return stats


def get_disk_stats() -> dict[str, Any]:
    try:
        usage = shutil.disk_usage(CONFIG.workspace_root)
        return {
            "disk_total_gb": round(usage.total / (1024**3), 2),
            "disk_free_gb": round(usage.free / (1024**3), 2),
        }
    except Exception:
        return {"disk_total_gb": None, "disk_free_gb": None}


def check_agy_login(agy_path: str | None, env_override: dict[str, str] | None = None) -> tuple[bool, str]:
    if not agy_path:
        return False, ""
    if env_override is None:
        now = time.time()
        with USAGE_CACHE_LOCK:
            if LOGIN_CACHE["ts"] > 0 and (now - LOGIN_CACHE["ts"] < 60):
                return bool(LOGIN_CACHE["logged_in"]), str(LOGIN_CACHE["email"])
    try:
        with AGY_META_LOCK:
            if env_override is None:
                now = time.time()
                with USAGE_CACHE_LOCK:
                    if LOGIN_CACHE["ts"] > 0 and (now - LOGIN_CACHE["ts"] < 60):
                        return bool(LOGIN_CACHE["logged_in"]), str(LOGIN_CACHE["email"])
            res = subprocess.run(
                [agy_path, "login", "--status"],
                capture_output=True,
                text=True,
                encoding="utf-8",
                errors="replace",
                env=env_override or get_agy_env(),
                timeout=8,
            )
        out = (res.stdout or "").strip()
        m = re.search(r"Signed in as\s+([^\s(]+)", out)
        email = m.group(1) if m else ""
        ok = res.returncode == 0
        if env_override is None:
            with USAGE_CACHE_LOCK:
                LOGIN_CACHE["ts"] = time.time()
                LOGIN_CACHE["logged_in"] = ok
                LOGIN_CACHE["email"] = email
        return ok, email
    except Exception:
        return False, ""


def fetch_agy_usage(agy_path: str | None, force_refresh: bool = False) -> dict[str, Any]:
    if not agy_path:
        return {"ok": False, "error": "服务器未安装 agy CLI", "groups": []}
    now = time.time()
    with USAGE_CACHE_LOCK:
        if not force_refresh and USAGE_CACHE["data"] is not None and (now - USAGE_CACHE["ts"] < 90):
            return USAGE_CACHE["data"]

    logged_in, account_email = check_agy_login(agy_path)
    if not logged_in:
        return {"ok": False, "error": "agy 尚未登录账号", "account": "", "groups": []}

    env = get_agy_env()
    try:
        with AGY_META_LOCK:
            res = subprocess.run(
                [agy_path, "usage", "--json"],
                capture_output=True,
                text=True,
                encoding="utf-8",
                errors="replace",
                env=env,
                timeout=25,
            )
        stdout = (res.stdout or "").strip()
        if res.returncode != 0 or not stdout:
            return {
                "ok": False,
                "account": account_email,
                "error": (res.stderr or stdout or "获取额度失败").strip()[:300],
                "groups": [],
            }
        parsed = json.loads(stdout)
        cmd_data = (parsed.get("command") or {}).get("data") or {}
        groups = cmd_data.get("groups") or []
        result = {
            "ok": True,
            "account": account_email,
            "description": cmd_data.get("description") or "",
            "groups": groups,
            "raw_response": parsed.get("response") or "",
            "fetched_at": int(time.time() * 1000),
        }
        with USAGE_CACHE_LOCK:
            USAGE_CACHE["ts"] = time.time()
            USAGE_CACHE["data"] = result
        return result
    except Exception as e:
        return {"ok": False, "account": account_email, "error": str(e), "groups": []}


def safe_project_path(project_name: str) -> Path:
    if not project_name or "/" in project_name or "\\" in project_name or project_name in (".", ".."):
        raise ValueError("非法的项目名称")
    target = (CONFIG.workspace_root / project_name).resolve()
    try:
        target.relative_to(CONFIG.workspace_root)
    except ValueError as exc:
        raise ValueError("路径越界") from exc
    return target


def run_git(project_dir: Path, args: list[str], timeout: int = 45) -> tuple[int, str, str]:
    try:
        res = subprocess.run(
            ["git", *args],
            cwd=str(project_dir),
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=timeout,
        )
        return res.returncode, res.stdout, res.stderr
    except FileNotFoundError:
        return 127, "", "服务器未安装 git"
    except subprocess.TimeoutExpired:
        return 124, "", "git 命令执行超时"


def inspect_project(project_dir: Path) -> dict[str, Any]:
    is_git = (project_dir / ".git").exists()
    branch = ""
    dirty_count = 0
    if is_git:
        rc, out, _ = run_git(project_dir, ["rev-parse", "--abbrev-ref", "HEAD"], timeout=5)
        if rc == 0:
            branch = out.strip()
        rc, out, _ = run_git(project_dir, ["status", "--porcelain"], timeout=5)
        if rc == 0:
            dirty_count = len([l for l in out.splitlines() if l.strip()])

    hdl_count = 0
    try:
        for root, dirs, files in os.walk(project_dir):
            dirs[:] = [d for d in dirs if d not in (".git", "node_modules", "build", ".gradle", "__pycache__")]
            for fn in files:
                if fn.endswith((".v", ".sv", ".vh", ".svh")):
                    hdl_count += 1
            if hdl_count > 500:
                break
    except Exception:
        pass

    return {
        "name": project_dir.name,
        "path": str(project_dir),
        "is_git": is_git,
        "branch": branch,
        "dirty_count": dirty_count,
        "has_progress_md": (project_dir / "PROGRESS.md").exists(),
        "hdl_file_count": hdl_count,
        "updated_at": int(project_dir.stat().st_mtime * 1000),
    }


def list_project_files(project_dir: Path, max_files: int = 300) -> list[dict[str, Any]]:
    ignore = {".git", "node_modules", "build", ".gradle", "__pycache__", ".idea", ".vscode", "obj_dir"}
    result: list[dict[str, Any]] = []
    for root, dirs, files in os.walk(project_dir):
        dirs[:] = sorted([d for d in dirs if d not in ignore])
        for fn in sorted(files):
            full = Path(root) / fn
            rel = full.relative_to(project_dir).as_posix()
            try:
                size = full.stat().st_size
            except Exception:
                size = 0
            result.append({"path": rel, "size": size})
            if len(result) >= max_files:
                return result
    return result


def resolve_project_file_smart(pdir: Path, rel: str) -> tuple[Path | None, str]:
    """Resolve an exact relative path, or fuzzy-match a bare filename / suffix inside project root."""
    clean = (rel or "").strip().replace("\\", "/").lstrip("./")
    if not clean:
        return None, ""
    direct = (pdir / clean).resolve()
    try:
        rel_direct = direct.relative_to(pdir)
        if direct.is_file():
            return direct, rel_direct.as_posix()
    except ValueError:
        return None, ""

    # Smart fallback for bare filenames or suffix paths mentioned in chat (e.g. `alu.v`, `ChatScreen.kt`)
    ignore = {".git", "node_modules", "build", ".gradle", "__pycache__", ".idea", ".vscode", "obj_dir"}
    target_suffix = "/" + clean
    checked = 0
    for root, dirs, files in os.walk(pdir):
        dirs[:] = sorted([d for d in dirs if d not in ignore])
        for fn in sorted(files):
            checked += 1
            if checked > 2000:
                return None, ""
            full = Path(root) / fn
            rel_posix = full.relative_to(pdir).as_posix()
            if rel_posix == clean or rel_posix.endswith(target_suffix) or fn == clean:
                return full, rel_posix
    return None, ""


DEPLOY_FILES = {
    "/deploy/termux.sh": "deploy-termux.sh",
    "/deploy/server.py": "server.py",
}


class GatewayHandler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, format: str, *args: Any) -> None:
        sys.stdout.write(f"[{time.strftime('%H:%M:%S')}] {self.address_string()} - {format % args}\n")
        sys.stdout.flush()

    def _send_json(self, payload: Any, status: int = 200) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Headers", "Authorization, Content-Type")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.end_headers()
        self.wfile.write(body)

    def _send_deploy_file(self, path: str) -> None:
        """免鉴权下发部署脚本与网关源码（只放行白名单文件，不含 config/token）。"""
        src = Path(__file__).resolve().parent / DEPLOY_FILES[path]
        if not src.is_file():
            self._send_json({"error": f"服务器上缺少 {src.name}"}, status=HTTPStatus.NOT_FOUND)
            return
        text = src.read_text(encoding="utf-8").replace("\r\n", "\n")
        if path.endswith(".sh"):
            # 把本网关地址写进脚本，让脚本后续从这里拉 server.py，而不是 GitHub
            proto = (self.headers.get("X-Forwarded-Proto") or "http").split(",")[0].strip()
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
        raw = self.rfile.read(length)
        return json.loads(raw.decode("utf-8"))

    def _check_auth(self, query_params: dict[str, list[str]]) -> bool:
        if not CONFIG.token:
            return True
        auth_header = self.headers.get("Authorization", "")
        if auth_header.startswith("Bearer "):
            candidate = auth_header[7:].strip()
            if secrets.compare_digest(candidate, CONFIG.token):
                return True
        q_token = (query_params.get("token") or [""])[0]
        if q_token and secrets.compare_digest(q_token, CONFIG.token):
            return True
        self._send_json({"error": "未授权：请检查访问密钥 (Token)"}, status=HTTPStatus.UNAUTHORIZED)
        return False

    def do_OPTIONS(self) -> None:
        self.send_response(HTTPStatus.NO_CONTENT)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Headers", "Authorization, Content-Type")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_GET(self) -> None:
        parsed = urlparse(self.path)
        path = parsed.path.rstrip("/") or "/"
        qs = parse_qs(parsed.query)

        if path == "/health":
            agy_path = resolve_agy_binary()
            self._send_json(
                {
                    "ok": True,
                    "service": "agy-pocket-gateway",
                    "version": VERSION,
                    "hostname": socket.gethostname(),
                    "os": platform.system(),
                    "agy_installed": agy_path is not None,
                }
            )
            return

        if path in DEPLOY_FILES:
            self._send_deploy_file(path)
            return

        if not self._check_auth(qs):
            return

        if path == "/api/info":
            agy_path = resolve_agy_binary()
            logged_in, account_email = check_agy_login(agy_path)
            self._send_json(
                {
                    "ok": True,
                    "version": VERSION,
                    "hostname": socket.gethostname(),
                    "os": f"{platform.system()} {platform.release()}",
                    "arch": platform.machine(),
                    "workspace_root": str(CONFIG.workspace_root),
                    "agy_installed": agy_path is not None,
                    "agy_path": agy_path or "",
                    "agy_logged_in": logged_in,
                    "account": account_email,
                    "git_installed": shutil.which("git") is not None,
                    "iverilog_installed": shutil.which("iverilog") is not None,
                    "verilator_installed": shutil.which("verilator") is not None,
                    "tls_enabled": CONFIG.tls_enabled,
                    "tls_fingerprint": get_cert_sha256_fingerprint(CONFIG.tls_cert) if CONFIG.tls_enabled else "",
                    **get_memory_stats(),
                    **get_disk_stats(),
                }
            )
            return

        # Reconnect / Resume SSE stream for an active or recently finished run!
        m_run = re.match(r"^/api/runs/([^/]+)/stream$", path)
        if m_run:
            run_id = unquote(m_run.group(1))
            try:
                after_seq = int((qs.get("after") or ["0"])[0] or "0")
            except ValueError:
                after_seq = 0
            self._stream_existing_run(run_id, after_seq)
            return

        if path == "/api/usage":
            agy_path = resolve_agy_binary()
            force = (qs.get("refresh") or ["0"])[0] in ("1", "true", "yes")
            self._send_json(fetch_agy_usage(agy_path, force_refresh=force))
            return

        if path == "/api/accounts":
            agy_path = resolve_agy_binary()
            st = load_accounts_state()
            profiles = st.get("profiles", [])
            active_id = st.get("active", "default")
            # Refresh current active profile's live email cleanly (only when actually logged in!)
            logged_in, cur_email = check_agy_login(agy_path)
            changed = False
            for p in profiles:
                if p.get("id") == active_id and logged_in and cur_email and p.get("email") != cur_email:
                    p["email"] = cur_email
                    changed = True
                # On Linux, if another profile has an empty email after migration, probe it once safely
                elif platform.system() != "Windows" and p.get("id") != active_id and not p.get("email") and agy_path:
                    ok_other, other_email = check_agy_login(agy_path, env_override=get_agy_env(p.get("id")))
                    if ok_other and other_email:
                        p["email"] = other_email
                        changed = True
            if changed:
                save_accounts_state(st)
            self._send_json(
                {
                    "ok": True,
                    "active": active_id,
                    "current_email": cur_email,
                    "logged_in": logged_in,
                    "multi_profile_supported": platform.system() != "Windows",
                    "profiles": [
                        {
                            "id": p.get("id", ""),
                            "label": p.get("label", ""),
                            "email": p.get("email", ""),
                            "is_default": p.get("id") == "default",
                        }
                        for p in profiles
                    ],
                }
            )
            return

        if path == "/api/search":
            q = (qs.get("q") or [""])[0]
            results = search_conversations(q, limit=25)
            self._send_json({"ok": True, "query": q, "results": results})
            return

        if path == "/api/sync/status":
            mirror_state = CONFIG.desktop_mirror_dir / ".export_state.json"
            mirror_meta: dict[str, Any] = {}
            if mirror_state.exists():
                try:
                    mirror_meta = json.loads(mirror_state.read_text(encoding="utf-8"))
                except Exception:
                    pass
            notes_count = sum(1 for _ in CONFIG.cloud_notes_dir.rglob("*.md")) if CONFIG.cloud_notes_dir.exists() else 0
            syncthing_running = False
            if platform.system() != "Windows":
                try:
                    r = subprocess.run(["systemctl", "is-active", "syncthing-agy"], capture_output=True, text=True, timeout=3)
                    syncthing_running = r.stdout.strip() == "active"
                except Exception:
                    pass
            else:
                syncthing_running = shutil.which("syncthing") is not None or (CONFIG.workspace_root / ".tools" / "syncthing").exists()
            self._send_json(
                {
                    "ok": True,
                    "sync_dir": str(CONFIG.sync_dir),
                    "cloud_notes_dir": str(CONFIG.cloud_notes_dir),
                    "cloud_notes_count": notes_count,
                    "desktop_mirror_convs": mirror_meta.get("conversation_count", 0),
                    "desktop_mirror_updated_at": mirror_meta.get("exported_at", 0),
                    "syncthing_active": syncthing_running,
                }
            )
            return

        if path == "/api/projects":
            projects = []
            for entry in sorted(CONFIG.workspace_root.iterdir(), key=lambda p: p.stat().st_mtime, reverse=True):
                if entry.is_dir() and not entry.name.startswith("."):
                    projects.append(inspect_project(entry))
            self._send_json({"projects": projects, "workspace_root": str(CONFIG.workspace_root)})
            return

        if path == "/api/conversations":
            project_filter = (qs.get("project") or [""])[0]
            items = load_all_conversations(project_filter)
            self._send_json({"conversations": items})
            return

        m_conv = re.match(r"^/api/conversations/([^/]+)/messages$", path)
        if m_conv:
            conv_id = unquote(m_conv.group(1))
            src, msgs = load_conversation_messages(conv_id)
            self._send_json({"conversation_id": conv_id, "source": src, "messages": msgs})
            return

        if path == "/api/models":
            now = time.time()
            with USAGE_CACHE_LOCK:
                if MODELS_CACHE["models"] is not None and (now - MODELS_CACHE["ts"] < 600):
                    self._send_json({"models": MODELS_CACHE["models"], "raw": MODELS_CACHE["raw"]})
                    return
            agy_path = resolve_agy_binary()
            models: list[str] = []
            raw_out = ""
            if agy_path:
                try:
                    with AGY_META_LOCK:
                        res = subprocess.run([agy_path, "models"], env=get_agy_env(), capture_output=True, text=True, timeout=10)
                    raw_out = res.stdout or ""
                    for line in raw_out.splitlines():
                        cleaned = line.strip()
                        if cleaned and not cleaned.lower().startswith(("model", "available", "---", "name")):
                            token = cleaned.split()[0].strip("*•-")
                            if token and len(token) > 2:
                                models.append(token)
                except Exception:
                    pass
            if not models:
                models = ["default"]
            else:
                with USAGE_CACHE_LOCK:
                    MODELS_CACHE["ts"] = time.time()
                    MODELS_CACHE["models"] = models
                    MODELS_CACHE["raw"] = raw_out
            self._send_json({"models": models, "raw": raw_out})
            return

        # Project-scoped GET routes: /api/projects/<name>/<action>
        m = re.match(r"^/api/projects/([^/]+)/(files|file|vcd|git/status|git/diff|git/branches)$", path)
        if m:
            project_name = unquote(m.group(1))
            action = m.group(2)
            try:
                pdir = safe_project_path(project_name)
                if not pdir.exists():
                    self._send_json({"error": f"项目不存在: {project_name}"}, status=404)
                    return
            except ValueError as e:
                self._send_json({"error": str(e)}, status=400)
                return

            if action == "files":
                rel_dir = (qs.get("dir") or [""])[0]
                if "dir" in qs or (qs.get("tree") or [""])[0] == "1":
                    try:
                        norm_dir, entries = list_directory_entries(pdir, rel_dir)
                        self._send_json({"project": project_name, "dir": norm_dir, "entries": entries})
                    except FileNotFoundError as e:
                        self._send_json({"error": str(e)}, status=404)
                    except ValueError as e:
                        self._send_json({"error": str(e)}, status=400)
                else:
                    norm_dir, entries = list_directory_entries(pdir, "")
                    self._send_json(
                        {
                            "project": project_name,
                            "dir": norm_dir,
                            "entries": entries,
                            "files": list_project_files(pdir),
                        }
                    )
                return

            if action == "file":
                rel = (qs.get("path") or [""])[0]
                if not rel:
                    self._send_json({"error": "缺少 path 参数"}, status=400)
                    return
                target, resolved_rel = resolve_project_file_smart(pdir, rel)
                if target is None:
                    self._send_json({"error": f"文件不存在: {rel}"}, status=404)
                    return
                if target.stat().st_size > 512 * 1024:
                    self._send_json({"error": "文件超过 512KB，暂不支持直接预览"}, status=413)
                    return
                content = target.read_text(encoding="utf-8", errors="replace")
                self._send_json({"path": resolved_rel, "content": content})
                return

            if action == "vcd":
                rel = (qs.get("path") or [""])[0]
                if not rel:
                    self._send_json({"ok": False, "error": "缺少 path 参数"}, status=400)
                    return
                target, resolved_rel = resolve_project_file_smart(pdir, rel)
                if target is None:
                    self._send_json({"ok": False, "error": f"波形文件不存在: {rel}"}, status=404)
                    return
                try:
                    parsed_vcd = parse_vcd_file(target)
                    parsed_vcd["path"] = resolved_rel
                    self._send_json(parsed_vcd)
                except Exception as e:
                    self._send_json({"ok": False, "error": f"解析 VCD 波形失败: {e}"}, status=500)
                return

            if action == "git/status":
                if not (pdir / ".git").exists():
                    self._send_json({"is_git": False, "branch": "", "status": "", "commits": []})
                    return
                _, branch, _ = run_git(pdir, ["rev-parse", "--abbrev-ref", "HEAD"])
                _, status_out, _ = run_git(pdir, ["status", "--short", "--branch"])
                _, log_out, _ = run_git(pdir, ["log", "-n", "10", "--pretty=format:%h|%s|%cr"])
                commits = []
                for line in log_out.splitlines():
                    parts = line.split("|", 2)
                    if len(parts) == 3:
                        commits.append({"hash": parts[0], "message": parts[1], "time": parts[2]})
                self._send_json(
                    {
                        "is_git": True,
                        "branch": branch.strip(),
                        "status": status_out,
                        "commits": commits,
                    }
                )
                return

            if action == "git/diff":
                if not (pdir / ".git").exists():
                    self._send_json({"diff": "", "error": "当前项目不是 Git 仓库"})
                    return
                _, diff_unstaged, _ = run_git(pdir, ["diff", "--stat", "-p"])
                _, diff_staged, _ = run_git(pdir, ["diff", "--cached", "--stat", "-p"])
                _, untracked, _ = run_git(pdir, ["ls-files", "--others", "--exclude-standard"])
                combined = ""
                if diff_staged.strip():
                    combined += "=== 已暂存改动 (Staged) ===\n" + diff_staged + "\n"
                if diff_unstaged.strip():
                    combined += "=== 工作区改动 (Unstaged) ===\n" + diff_unstaged + "\n"
                if untracked.strip():
                    combined += "=== 新增未跟踪文件 (Untracked) ===\n" + untracked + "\n"
                if len(combined) > 120_000:
                    combined = combined[:120_000] + "\n... (Diff 过长已截断) ..."
                self._send_json({"diff": combined or "当前工作区干净，没有未提交的修改。"})
                return

            if action == "git/branches":
                if not (pdir / ".git").exists():
                    self._send_json({"is_git": False, "current": "", "local": [], "remote": []})
                    return
                _, cur_out, _ = run_git(pdir, ["rev-parse", "--abbrev-ref", "HEAD"])
                current = cur_out.strip()
                _, local_out, _ = run_git(pdir, ["for-each-ref", "--format=%(refname:short)", "refs/heads/"])
                local_branches = [b.strip() for b in local_out.splitlines() if b.strip()]
                _, remote_out, _ = run_git(pdir, ["for-each-ref", "--format=%(refname:short)", "refs/remotes/"])
                remote_branches = [
                    b.strip()
                    for b in remote_out.splitlines()
                    if b.strip() and not b.strip().endswith("/HEAD")
                ]
                self._send_json(
                    {
                        "is_git": True,
                        "current": current,
                        "local": local_branches,
                        "remote": remote_branches,
                    }
                )
                return

        self._send_json({"error": f"未知路径: {path}"}, status=404)

    def do_POST(self) -> None:
        parsed = urlparse(self.path)
        path = parsed.path.rstrip("/") or "/"
        qs = parse_qs(parsed.query)

        if not self._check_auth(qs):
            return

        try:
            body = self._read_json_body()
        except Exception as e:
            self._send_json({"error": f"JSON 解析失败: {e}"}, status=400)
            return

        if path == "/api/projects/create":
            name = (body.get("name") or "").strip()
            init_git = bool(body.get("init_git", True))
            try:
                pdir = safe_project_path(name)
            except ValueError as e:
                self._send_json({"error": str(e)}, status=400)
                return
            if pdir.exists():
                self._send_json({"error": f"项目已存在: {name}"}, status=409)
                return
            pdir.mkdir(parents=True, exist_ok=False)
            (pdir / "PROGRESS.md").write_text(
                f"# {name} 开发进度交接记录\n\n"
                "- 创建方式：AGY Pocket 手机端\n"
                "- 当前状态：初始化完成\n",
                encoding="utf-8",
            )
            if init_git:
                run_git(pdir, ["init"])
            self._send_json({"ok": True, "project": inspect_project(pdir)}, status=201)
            return

        if path == "/api/projects/clone":
            repo_url = (body.get("url") or "").strip()
            folder_name = (body.get("name") or "").strip()
            if not repo_url:
                self._send_json({"error": "请填写 GitHub 仓库地址"}, status=400)
                return
            if not folder_name:
                folder_name = repo_url.rstrip("/").split("/")[-1]
                if folder_name.endswith(".git"):
                    folder_name = folder_name[:-4]
            try:
                pdir = safe_project_path(folder_name)
            except ValueError as e:
                self._send_json({"error": str(e)}, status=400)
                return
            if pdir.exists():
                self._send_json({"error": f"目标文件夹已存在: {folder_name}"}, status=409)
                return
            rc, out, err = run_git(CONFIG.workspace_root, ["clone", repo_url, str(pdir)], timeout=120)
            if rc != 0:
                self._send_json({"error": err or out or "git clone 失败"}, status=500)
                return
            self._send_json({"ok": True, "project": inspect_project(pdir), "output": out + err}, status=201)
            return

        if path == "/api/accounts/switch":
            if platform.system() == "Windows":
                self._send_json({"ok": False, "error": "Windows 端仅支持单个系统凭据账号，请使用「替换当前账号」"}, status=400)
                return
            target_id = (body.get("account_id") or "").strip()
            st = load_accounts_state()
            profiles = st.get("profiles", [])
            if not any(p.get("id") == target_id for p in profiles):
                self._send_json({"ok": False, "error": "未找到目标账号配置"}, status=404)
                return
            st["active"] = target_id
            save_accounts_state(st)
            invalidate_usage_cache()
            agy_path = resolve_agy_binary()
            logged_in, email = check_agy_login(agy_path)
            if logged_in and email:
                for p in profiles:
                    if p.get("id") == target_id:
                        p["email"] = email
                save_accounts_state(st)
            self._send_json({"ok": True, "active": target_id, "email": email, "logged_in": logged_in})
            return

        if path == "/api/upload":
            filename = re.sub(r"[^a-zA-Z0-9._-]", "_", (body.get("filename") or "image.jpg").strip())
            b64_data = (body.get("data_base64") or "").strip()
            if not b64_data:
                self._send_json({"ok": False, "error": "缺少上传文件数据"}, status=400)
                return
            try:
                raw_bytes = base64.b64decode(b64_data)
            except Exception as e:
                self._send_json({"ok": False, "error": f"Base64 解码失败: {e}"}, status=400)
                return
            if len(raw_bytes) > 12 * 1024 * 1024:
                self._send_json({"ok": False, "error": "单张图片不能超过 12MB"}, status=413)
                return
            ts_name = f"{int(time.time())}_{secrets.token_hex(3)}_{filename[-40:]}"
            dest = CONFIG.uploads_dir / ts_name
            dest.write_bytes(raw_bytes)
            self._send_json(
                {
                    "ok": True,
                    "path": str(dest),
                    "rel_path": f".agy-sync/uploads/{ts_name}",
                    "filename": filename,
                    "size": len(raw_bytes),
                }
            )
            return

        if path == "/api/accounts/login/start":
            agy_path = resolve_agy_binary()
            if not agy_path:
                self._send_json({"ok": False, "error": "服务器未安装 agy CLI"}, status=500)
                return
            mode = (body.get("mode") or "new_profile").strip()
            label = (body.get("label") or "").strip()
            res = start_interactive_agy_login(agy_path, mode=mode, label=label)
            self._send_json(res, status=200 if res.get("ok") else 500)
            return

        if path == "/api/accounts/login/submit":
            agy_path = resolve_agy_binary()
            if not agy_path:
                self._send_json({"ok": False, "error": "服务器未安装 agy CLI"}, status=500)
                return
            session_id = (body.get("session_id") or "").strip()
            code = (body.get("code") or "").strip()
            if not session_id or not code:
                self._send_json({"ok": False, "error": "缺少会话 ID 或授权码"}, status=400)
                return
            res = submit_interactive_agy_login_code(agy_path, session_id, code)
            self._send_json(res, status=200 if res.get("ok") else 400)
            return

        if path == "/api/accounts/delete":
            target_id = (body.get("account_id") or "").strip()
            if not target_id or target_id == "default":
                self._send_json({"ok": False, "error": "默认系统账号不能删除，可直接点「重新登录」替换"}, status=400)
                return
            st = load_accounts_state()
            profiles = st.get("profiles", [])
            removed = next((p for p in profiles if p.get("id") == target_id), None)
            st["profiles"] = [p for p in profiles if p.get("id") != target_id]
            if st.get("active") == target_id:
                st["active"] = "default"
                invalidate_usage_cache()
            save_accounts_state(st)
            if removed and removed.get("home"):
                try:
                    shutil.rmtree(removed["home"], ignore_errors=True)
                except Exception:
                    pass
            self._send_json({"ok": True, "active": st["active"]})
            return

        if path == "/api/sync/export":
            if platform.system() == "Windows":
                exporter = Path(__file__).resolve().parent / "export_desktop_mirror.py"
                if exporter.exists():
                    r = subprocess.run(
                        [sys.executable, str(exporter), "--workspace", str(CONFIG.workspace_root), "--force"],
                        capture_output=True,
                        text=True,
                        encoding="utf-8",
                        errors="replace",
                        timeout=30,
                    )
                    self._send_json({"ok": r.returncode == 0, "message": (r.stdout or r.stderr).strip()})
                    return
            # On Linux (or fallback): export a consolidated Markdown summary of recent gateway conversations into .agy-sync/cloud_notes/
            recent = load_history()[:15]
            lines = [
                f"# 云端对话手动汇总导出 ({time.strftime('%Y-%m-%d %H:%M:%S')})\n",
                f"- 服务器：`{socket.gethostname()}`\n",
                f"- 保存位置：`{CONFIG.cloud_notes_dir}`（自动通过 Syncthing 回传电脑，不干扰任何 Git 仓库）\n\n",
            ]
            for item in recent:
                lines.append(
                    f"## {item.get('title', '对话')} (`{item.get('project', '自由对话')}`)\n"
                    f"- 最后提问：{item.get('last_prompt', '')}\n"
                    f"- 最后回复：{item.get('last_response', '')}\n\n"
                )
            summary_path = CONFIG.cloud_notes_dir / "MANUAL_SYNC_SUMMARY.md"
            summary_path.write_text("".join(lines), encoding="utf-8")
            self._send_json(
                {
                    "ok": True,
                    "message": f"已导出 {len(recent)} 条云端对话摘要到 .agy-sync/cloud_notes/MANUAL_SYNC_SUMMARY.md，Syncthing 将自动同步回电脑！",
                }
            )
            return

        if path == "/api/conversations/fork":
            parent_id = (body.get("parent_conversation_id") or "").strip()
            project = (body.get("project") or "(workspace)").strip() or "(workspace)"
            title = (body.get("title") or "").strip()
            if not parent_id:
                self._send_json({"ok": False, "error": "缺少主对话 ID"}, status=400)
                return

            _, parent_msgs = load_conversation_messages(parent_id, max_messages=40)
            branch_id = f"branch_{secrets.token_hex(6)}"
            now_ms = int(time.time() * 1000)
            branch_title = title or f"分支 · {time.strftime('%H:%M')}"

            # Keep inherited messages plus a clean visual branch divider message
            forked_msgs = list(parent_msgs[-24:])
            forked_msgs.append(
                {
                    "id": f"fork-{branch_id}",
                    "is_user": False,
                    "text": f"已从主对话创建分支「**{branch_title}**」（继承最近 {len(parent_msgs[-24:])} 条上下文）。\n\n在这里可以独立探索方案，随时点击右上角分支按钮将结论合并回主对话。",
                    "tools": [],
                    "meta": "分支起点",
                    "timestamp": now_ms,
                }
            )
            save_branch_context_messages(branch_id, parent_id, forked_msgs)
            record = {
                "conversation_id": branch_id,
                "parent_conversation_id": parent_id,
                "project": project,
                "title": branch_title,
                "auto_title": not bool(title),
                "last_prompt": f"分支自 {parent_id[:8]}",
                "last_response": "",
                "model": "",
                "status": "IDLE",
                "created_at": now_ms,
                "updated_at": now_ms,
                "turns": 1,
                "source": "branch",
            }
            upsert_branch_record(record)
            self._send_json({"ok": True, "branch": record, "messages": forked_msgs})
            return

        if path == "/api/conversations/merge":
            branch_id = (body.get("branch_conversation_id") or "").strip()
            target_id = (body.get("target_conversation_id") or "").strip()
            branch_title = (body.get("branch_title") or "分支对话").strip()
            if not branch_id or not target_id:
                self._send_json({"ok": False, "error": "缺少分支 ID 或主对话 ID"}, status=400)
                return

            _, branch_msgs = load_conversation_messages(branch_id, max_messages=30)
            # Filter out the fork banner and pick the substantive turns from the branch
            meaningful = [m for m in branch_msgs if not str(m.get("id", "")).startswith("fork-")]
            tail = meaningful[-6:] if meaningful else []
            summary_lines = []
            for m in tail:
                role = "我" if m.get("is_user") else "AI"
                txt = str(m.get("text") or "").strip().replace("\n", " ")[:400]
                if txt:
                    summary_lines.append(f"- **{role}**：{txt}")
            merge_prompt = (
                f"我已经把分支对话「{branch_title}」的探索结论合并回本主对话，以下是该分支的关键讨论内容：\n"
                + ("\n".join(summary_lines) if summary_lines else "（该分支暂无新回复）")
                + "\n\n请简要确认你已吸收上述分支结论，并准备好在主对话中继续推进。"
            )
            self._send_json({"ok": True, "target_conversation_id": target_id, "merge_prompt": merge_prompt})
            return

        if path == "/api/conversations/delete":
            conv_id = (body.get("conversation_id") or "").strip()
            clear_all = bool(body.get("all", False))
            if not clear_all and not conv_id:
                self._send_json({"error": "请提供 conversation_id 或设置 all=true"}, status=400)
                return
            if clear_all:
                all_ids = [c["conversation_id"] for c in load_all_conversations()]
                add_hidden_ids(all_ids)
                delete_conversations_from_history(clear_all=True)
                save_branches_index([])
                to_clean = all_ids
            else:
                add_hidden_ids([conv_id])
                removed = delete_conversations_from_history(conversation_ids=[conv_id])
                b_items = [b for b in load_branches_index() if b.get("conversation_id") != conv_id]
                save_branches_index(b_items)
                to_clean = removed if removed else [conv_id]
            agy_path = resolve_agy_binary()
            cleaned_disk = False
            if agy_path and to_clean:
                try:
                    res = subprocess.run(
                        [agy_path, "conversations", "clean", "--yes", *to_clean[:30]],
                        capture_output=True,
                        text=True,
                        timeout=15,
                    )
                    cleaned_disk = res.returncode == 0
                except Exception:
                    pass
            self._send_json({"ok": True, "deleted_count": len(to_clean), "cleaned_disk": cleaned_disk})
            return

        if path == "/api/chat/cancel":
            run_id = (body.get("run_id") or "").strip()
            with ACTIVE_RUNS_LOCK:
                proc = ACTIVE_RUNS.get(run_id)
            if not proc:
                self._send_json({"ok": False, "message": "未找到正在运行的任务"}, status=404)
                return
            try:
                proc.terminate()
                self._send_json({"ok": True, "message": "已发送终止信号"})
            except Exception as e:
                self._send_json({"ok": False, "error": str(e)}, status=500)
            return

        if path == "/api/chat/stream":
            self._handle_chat_stream(body)
            return

        # Project-scoped POST routes
        m = re.match(
            r"^/api/projects/([^/]+)/(file|git/pull|git/push|git/branch/create|git/branch/checkout|git/branch/delete|exec/stream|exec)$",
            path,
        )
        if m:
            project_name = unquote(m.group(1))
            action = m.group(2)
            try:
                pdir = safe_project_path(project_name)
                if not pdir.exists():
                    self._send_json({"error": f"项目不存在: {project_name}"}, status=404)
                    return
            except ValueError as e:
                self._send_json({"error": str(e)}, status=400)
                return

            if action == "file":
                rel = (body.get("path") or "").strip()
                content = body.get("content")
                if not rel or content is None:
                    self._send_json({"error": "缺少 path 或 content 参数"}, status=400)
                    return
                if not isinstance(content, str):
                    self._send_json({"error": "content 必须为文本"}, status=400)
                    return
                raw_bytes = content.encode("utf-8")
                if len(raw_bytes) > 1024 * 1024:
                    self._send_json({"error": "文件超过 1MB，拒绝直接保存"}, status=413)
                    return
                target = (pdir / rel).resolve()
                try:
                    rel_resolved = target.relative_to(pdir)
                except ValueError:
                    self._send_json({"error": "路径越界"}, status=400)
                    return
                if ".git" in rel_resolved.parts:
                    self._send_json({"error": "禁止直接修改 .git 内部文件"}, status=403)
                    return
                try:
                    target.parent.mkdir(parents=True, exist_ok=True)
                    target.write_bytes(raw_bytes)
                    self._send_json(
                        {
                            "ok": True,
                            "path": rel_resolved.as_posix(),
                            "size": len(raw_bytes),
                        }
                    )
                except Exception as e:
                    self._send_json({"error": f"保存文件失败: {e}"}, status=500)
                return

            if action == "git/pull":
                rc, out, err = run_git(pdir, ["pull", "--rebase"], timeout=60)
                self._send_json({"ok": rc == 0, "code": rc, "output": (out + "\n" + err).strip()})
                return

            if action == "git/push":
                message = (body.get("message") or "").strip() or f"AGY Pocket update ({time.strftime('%Y-%m-%d %H:%M')})"
                branch = (body.get("branch") or "").strip()
                logs: list[str] = []

                rc_add, o1, e1 = run_git(pdir, ["add", "-A"])
                if o1 or e1:
                    logs.append((o1 + e1).strip())

                _, status_out, _ = run_git(pdir, ["status", "--porcelain"])
                if status_out.strip():
                    rc_c, o2, e2 = run_git(pdir, ["commit", "-m", message])
                    logs.append((o2 + "\n" + e2).strip())
                    if rc_c != 0:
                        self._send_json({"ok": False, "output": "\n".join(logs)})
                        return
                else:
                    logs.append("没有新文件改动需要 commit，尝试直接 push...")

                push_args = ["push"]
                if branch:
                    push_args = ["push", "-u", "origin", branch]
                else:
                    rc_u, _, _ = run_git(pdir, ["rev-parse", "--abbrev-ref", "--symbolic-full-name", "@{u}"])
                    if rc_u != 0:
                        rc_b, cur_b, _ = run_git(pdir, ["rev-parse", "--abbrev-ref", "HEAD"])
                        cur_name = cur_b.strip()
                        if rc_b == 0 and cur_name and cur_name != "HEAD":
                            push_args = ["push", "-u", "origin", cur_name]
                rc_p, o3, e3 = run_git(pdir, push_args, timeout=60)
                logs.append((o3 + "\n" + e3).strip())
                self._send_json({"ok": rc_p == 0, "code": rc_p, "output": "\n".join(l for l in logs if l)})
                return

            if action == "git/branch/create":
                bname = (body.get("name") or "").strip()
                base = (body.get("base") or "").strip()
                if not bname:
                    self._send_json({"error": "分支名不能为空"}, status=400)
                    return
                if not (pdir / ".git").exists():
                    self._send_json({"error": "当前项目还不是 Git 仓库"}, status=400)
                    return
                rc_chk, _, err_chk = run_git(pdir, ["check-ref-format", "--branch", bname])
                if rc_chk != 0:
                    self._send_json({"error": f"分支名格式不合法: {err_chk.strip() or bname}"}, status=400)
                    return
                args = ["checkout", "-b", bname]
                if base:
                    args.append(base)
                rc_br, out_br, err_br = run_git(pdir, args)
                self._send_json(
                    {
                        "ok": rc_br == 0,
                        "branch": bname,
                        "output": (out_br + "\n" + err_br).strip(),
                    },
                    status=200 if rc_br == 0 else 400,
                )
                return

            if action == "git/branch/checkout":
                bname = (body.get("name") or "").strip()
                if not bname:
                    self._send_json({"error": "请指定要切换的分支"}, status=400)
                    return
                if not (pdir / ".git").exists():
                    self._send_json({"error": "当前项目还不是 Git 仓库"}, status=400)
                    return
                if bname.startswith("origin/"):
                    short = bname[len("origin/"):]
                    rc_co, out_co, err_co = run_git(pdir, ["checkout", short])
                    if rc_co != 0:
                        rc_co, out_co, err_co = run_git(pdir, ["checkout", "-t", bname])
                else:
                    rc_co, out_co, err_co = run_git(pdir, ["checkout", bname])
                self._send_json(
                    {
                        "ok": rc_co == 0,
                        "branch": bname,
                        "output": (out_co + "\n" + err_co).strip(),
                    },
                    status=200 if rc_co == 0 else 400,
                )
                return

            if action == "git/branch/delete":
                bname = (body.get("name") or "").strip()
                force = bool(body.get("force", False))
                if not bname:
                    self._send_json({"error": "请指定要删除的分支"}, status=400)
                    return
                _, cur_b, _ = run_git(pdir, ["rev-parse", "--abbrev-ref", "HEAD"])
                if bname == cur_b.strip():
                    self._send_json({"error": "不能删除当前正在使用的分支，请先切换到其他分支"}, status=400)
                    return
                flag = "-D" if force else "-d"
                rc_del, out_del, err_del = run_git(pdir, ["branch", flag, bname])
                self._send_json(
                    {
                        "ok": rc_del == 0,
                        "output": (out_del + "\n" + err_del).strip(),
                    },
                    status=200 if rc_del == 0 else 400,
                )
                return

            if action == "exec/stream":
                cmd = (body.get("command") or "").strip()
                if not cmd:
                    self._send_json({"error": "命令不能为空"}, status=400)
                    return
                self._handle_exec_stream(pdir, cmd)
                return

            if action == "exec":
                cmd = (body.get("command") or "").strip()
                if not cmd:
                    self._send_json({"error": "命令不能为空"}, status=400)
                    return
                timeout = min(max(int(body.get("timeout", 60)), 5), 180)
                try:
                    res = subprocess.run(
                        cmd,
                        shell=True,
                        cwd=str(pdir),
                        capture_output=True,
                        text=True,
                        encoding="utf-8",
                        errors="replace",
                        timeout=timeout,
                    )
                    output = (res.stdout + "\n" + res.stderr).strip()
                    if len(output) > 40_000:
                        output = output[:40_000] + "\n... (输出已截断)"
                    self._send_json({"ok": res.returncode == 0, "code": res.returncode, "output": output})
                except subprocess.TimeoutExpired:
                    self._send_json({"ok": False, "code": 124, "output": f"命令执行超过 {timeout} 秒已超时"})
                return

        self._send_json({"error": f"未知路径: {path}"}, status=404)

    def _send_sse(self, event_name: str, data: Any, event_id: int | None = None) -> bool:
        try:
            payload = json.dumps(data, ensure_ascii=False)
            id_prefix = f"id: {event_id}\n" if event_id is not None else ""
            chunk = f"{id_prefix}event: {event_name}\ndata: {payload}\n\n".encode("utf-8")
            self.wfile.write(chunk)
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

    def _stream_existing_run(self, run_id: str, after_seq: int = 0) -> None:
        prune_old_chat_runs()
        with CHAT_RUNS_LOCK:
            run_rec = CHAT_RUNS.get(run_id)
        if not run_rec:
            self._send_json({"error": "未找到该任务或任务缓存已过期"}, status=404)
            return

        self.close_connection = True
        self.send_response(HTTPStatus.OK)
        self.send_header("Content-Type", "text/event-stream; charset=utf-8")
        self.send_header("Cache-Control", "no-cache")
        self.send_header("X-Accel-Buffering", "no")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Connection", "close")
        self.end_headers()

        self._tail_chat_run(run_rec, after_seq=after_seq)

    def _tail_chat_run(self, run_rec: dict[str, Any], after_seq: int = 0) -> None:
        cond: threading.Condition = run_rec["cond"]
        last_sent = after_seq
        while True:
            batch: list[tuple[int, str, dict[str, Any]]] = []
            is_done = False
            with cond:
                batch = [ev for ev in run_rec["events"] if ev[0] > last_sent]
                is_done = bool(run_rec.get("done"))
                if not batch and not is_done:
                    cond.wait(timeout=15.0)
                    batch = [ev for ev in run_rec["events"] if ev[0] > last_sent]
                    is_done = bool(run_rec.get("done"))

            if not batch:
                if is_done:
                    break
                if not self._send_sse_ping():
                    break
                continue

            disconnected = False
            for seq, ev_name, payload in batch:
                if not self._send_sse(ev_name, payload, event_id=seq):
                    disconnected = True
                    break
                last_sent = seq
            if disconnected or is_done:
                break

    def _handle_exec_stream(self, pdir: Path, cmd: str) -> None:
        run_id = f"term_{secrets.token_hex(6)}"
        self.close_connection = True
        self.send_response(HTTPStatus.OK)
        self.send_header("Content-Type", "text/event-stream; charset=utf-8")
        self.send_header("Cache-Control", "no-cache")
        self.send_header("X-Accel-Buffering", "no")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Connection", "close")
        self.end_headers()

        self._send_sse("run_started", {"run_id": run_id, "command": cmd, "cwd": str(pdir)})
        proc: subprocess.Popen[str] | None = None
        try:
            proc = subprocess.Popen(
                cmd,
                shell=True,
                cwd=str(pdir),
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                encoding="utf-8",
                errors="replace",
                bufsize=1,
            )
            with ACTIVE_RUNS_LOCK:
                ACTIVE_RUNS[run_id] = proc
            assert proc.stdout is not None
            for line in proc.stdout:
                if not self._send_sse("log", {"text": line.rstrip("\r\n")}):
                    break
            rc = proc.wait()
            self._send_sse("done", {"run_id": run_id, "exit_code": rc})
        except Exception as e:
            self._send_sse("error", {"message": str(e)})
        finally:
            with ACTIVE_RUNS_LOCK:
                ACTIVE_RUNS.pop(run_id, None)
            if proc and proc.poll() is None:
                try:
                    proc.terminate()
                except Exception:
                    pass

    def _handle_chat_stream(self, body: dict[str, Any]) -> None:
        raw_user_prompt = (body.get("prompt") or "").strip()
        prompt = raw_user_prompt
        project_name = (body.get("project") or "").strip()
        conversation_id = (body.get("conversation_id") or "").strip()
        conversation_source = (body.get("conversation_source") or "").strip()
        model = (body.get("model") or "").strip()
        mode = (body.get("mode") or CONFIG.default_mode or "").strip()
        raw_skip_permissions = body.get("skip_permissions")
        skip_permissions = (
            CONFIG.default_skip_permissions
            if raw_skip_permissions is None
            else bool(raw_skip_permissions)
        )
        attachments = body.get("attachments") or []
        has_audio_att = False
        has_any_att = False

        if not prompt and not attachments:
            self._send_json({"error": "prompt 不能为空"}, status=400)
            return

        if isinstance(attachments, list) and attachments:
            att_list = [str(p).strip() for p in attachments[:5] if str(p).strip()]
            att_lines = "\n".join(f"- {p}" for p in att_list)
            if att_lines:
                has_any_att = True
                audio_exts = (".m4a", ".mp3", ".wav", ".ogg", ".aac", ".opus", ".flac", ".webm")
                has_audio_att = any(p.lower().endswith(audio_exts) for p in att_list)
                if has_audio_att:
                    base_q = prompt or "请直接收听这段语音，并严格按我在语音里说的要求回答或执行。"
                    prompt = f"用户通过手机录制并上传了以下语音附件，请先直接读取/收听音频文件内容再响应：\n{att_lines}\n\n补充文字说明：\n{base_q}"
                else:
                    base_q = prompt or "请查看并分析这个附件的内容。"
                    prompt = f"用户通过手机上传了以下附件（可能是图片、文档、代码或音频），请先用读取文件工具查看/分析附件内容再回答：\n{att_lines}\n\n用户问题：\n{base_q}"

        # If continuing a branch or desktop conversation whose DB doesn't exist in antigravity-cli,
        # bridge the latest turns as context into a live CLI conversation seamlessly!
        effective_prompt = prompt
        cli_conv_id = conversation_id
        parent_for_branch = ""
        branch_record = next((b for b in load_branches_index() if b.get("conversation_id") == conversation_id), None)
        need_auto_title = False
        if branch_record:
            need_auto_title = bool(branch_record.get("auto_title")) or (
                "auto_title" not in branch_record
                and is_default_branch_placeholder(str(branch_record.get("title") or ""))
            )
            parent_for_branch = str(branch_record.get("parent_conversation_id") or "")
            mapped_cli = str(branch_record.get("cli_conversation_id") or "")
            if mapped_cli and (Path.home() / ".gemini" / "antigravity-cli" / "conversations" / f"{mapped_cli}.db").exists():
                cli_conv_id = mapped_cli
            else:
                cli_conv_id = ""
                _, prev_msgs = load_conversation_messages(conversation_id, max_messages=10)
                if prev_msgs:
                    excerpt_lines = []
                    for m in prev_msgs[-6:]:
                        if str(m.get("id", "")).startswith("fork-"):
                            continue
                        role = "用户" if m["is_user"] else "助手"
                        excerpt_lines.append(f"[{role}]: {m['text'][:450]}")
                    if excerpt_lines:
                        excerpt = "\n".join(excerpt_lines)
                        effective_prompt = (
                            f"这是从主对话分叉出来的分支对话「{branch_record.get('title', '分支')}」，以下是继承的上下文：\n"
                            f"{excerpt}\n\n"
                            f"用户在分支中的新消息：\n{prompt}"
                        )
        elif conversation_id:
            cli_conv_db = Path.home() / ".gemini" / "antigravity-cli" / "conversations" / f"{conversation_id}.db"
            desktop_conv_db = Path.home() / ".gemini" / "antigravity" / "conversations" / f"{conversation_id}.db"
            if not cli_conv_db.exists() and (conversation_source == "desktop" or desktop_conv_db.exists() or (CONFIG.desktop_mirror_dir / "brain" / conversation_id).exists()):
                cli_conv_id = ""
                _, prev_msgs = load_conversation_messages(conversation_id, max_messages=8)
                if prev_msgs:
                    excerpt_lines = []
                    for m in prev_msgs[-6:]:
                        role = "用户" if m["is_user"] else "助手"
                        excerpt_lines.append(f"[{role}]: {m['text'][:450]}")
                    excerpt = "\n".join(excerpt_lines)
                    effective_prompt = (
                        "以下是我在 Antigravity 桌面端该对话中的最近上下文，请无缝衔接继续回答我的新消息：\n"
                        f"{excerpt}\n\n"
                        f"我的新消息：\n{prompt}"
                    )
        else:
            # Brand-new mobile conversation: auto-generate a concise title after the first reply
            need_auto_title = True

        if mode == "plan":
            effective_prompt = f"{PLAN_MODE_PROMPT_PREFIX}{effective_prompt}"
        if need_auto_title:
            effective_prompt = f"{effective_prompt}{AUTO_TITLE_PROMPT_SUFFIX}"

        if project_name:
            try:
                candidate = safe_project_path(project_name)
                cwd = candidate if candidate.exists() else CONFIG.workspace_root
            except ValueError as e:
                self._send_json({"error": str(e)}, status=400)
                return
        else:
            cwd = CONFIG.workspace_root

        agy_path = resolve_agy_binary()
        if not agy_path:
            self._send_json({"error": "服务器未检测到 agy CLI，请先运行 deploy-ubuntu.sh 安装并登录"}, status=500)
            return

        cmd = [agy_path, "-p", effective_prompt, "--output-format", "stream-json"]
        if cli_conv_id:
            cmd.extend(["--conversation", cli_conv_id])
        if model and model != "default":
            cmd.extend(["--model", model])
        if skip_permissions:
            cmd.append("--dangerously-skip-permissions")
        elif mode == "plan":
            # In headless (-p) mode, agy --mode plan falls back to request-review and auto-denies
            # read-only shell commands (ls/find/grep/git). Run under sandboxed --mode auto with
            # PLAN_MODE_PROMPT_PREFIX so codebase inspection works smoothly without headless aborts.
            cmd.extend(["--mode", "auto"])
        elif mode in ("auto", "accept-edits"):
            cmd.extend(["--mode", mode])

        run_id = secrets.token_hex(8)
        prune_old_chat_runs()

        run_rec: dict[str, Any] = {
            "run_id": run_id,
            "conversation_id": conversation_id,
            "project": project_name or "(workspace)",
            "cond": threading.Condition(),
            "events": [],
            "next_seq": 1,
            "done": False,
            "created_at": time.time(),
            "finished_at": 0.0,
        }
        append_chat_run_event(
            run_rec,
            "run_started",
            {"run_id": run_id, "project": project_name or "(workspace)", "cmd": " ".join(cmd[:4])},
        )
        with CHAT_RUNS_LOCK:
            CHAT_RUNS[run_id] = run_rec

        # Detached background runner: survives phone 5G/Wi-Fi switch or tunnel dropouts!
        def run_worker() -> None:
            proc: subprocess.Popen[str] | None = None
            captured_conv_id = conversation_id
            captured_response = ""
            captured_status = "SUCCESS"
            captured_tools: list[str] = []
            stderr_lines: list[str] = []
            title_filter = _TitleTagStreamFilter() if need_auto_title else None
            extracted_title = ""

            def _flush_title_filter() -> None:
                nonlocal extracted_title
                if not title_filter:
                    return
                flushed = title_filter.flush()
                if title_filter.extracted_title:
                    extracted_title = title_filter.extracted_title
                if flushed:
                    append_chat_run_event(
                        run_rec,
                        "agy",
                        {
                            "event": "step_update",
                            "step_update": {
                                "step_type": "agent_response",
                                "text_delta": flushed,
                            },
                        },
                    )

            try:
                proc = subprocess.Popen(
                    cmd,
                    cwd=str(cwd),
                    env=get_agy_env(),
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                    text=True,
                    encoding="utf-8",
                    errors="replace",
                    bufsize=1,
                )
                with ACTIVE_RUNS_LOCK:
                    ACTIVE_RUNS[run_id] = proc

                def pump_stderr() -> None:
                    assert proc is not None and proc.stderr is not None
                    for line in proc.stderr:
                        clean = line.rstrip("\r\n")
                        if clean:
                            stderr_lines.append(clean)
                            append_chat_run_event(run_rec, "stderr", {"text": clean})

                t_err = threading.Thread(target=pump_stderr, daemon=True)
                t_err.start()

                assert proc.stdout is not None
                for raw_line in proc.stdout:
                    line = raw_line.strip()
                    if not line:
                        continue
                    try:
                        ev = json.loads(line)
                        ev_type = ev.get("event", "")
                        if ev_type == "init":
                            cid = ev.get("conversation_id") or (ev.get("init") or {}).get("conversation_id")
                            if cid:
                                captured_conv_id = cid
                        elif ev_type == "step_update":
                            su = ev.get("step_update") or {}
                            if su.get("conversation_id"):
                                captured_conv_id = su["conversation_id"]
                            if su.get("step_type") == "agent_response" and title_filter is not None:
                                raw_delta = su.get("text_delta") or ""
                                if raw_delta:
                                    safe_delta = title_filter.feed(raw_delta)
                                    if title_filter.extracted_title:
                                        extracted_title = title_filter.extracted_title
                                    su["text_delta"] = safe_delta
                                    if not safe_delta:
                                        continue
                            else:
                                _flush_title_filter()
                            if su.get("step_type") == "tool" and su.get("state") == "DONE":
                                tname = su.get("tool_name") or "tool"
                                tinfo = su.get("tool_info") or {}
                                tparams = tinfo.get("parameters") or {}
                                detail = tparams.get("Path") or tparams.get("CommandLine") or ""
                                captured_tools.append(f"{tname}: {str(detail)[:70]}" if detail else str(tname))
                        elif ev_type == "result":
                            _flush_title_filter()
                            res_obj = ev.get("result") or {}
                            if res_obj.get("conversation_id"):
                                captured_conv_id = res_obj["conversation_id"]
                            raw_resp = res_obj.get("response") or ""
                            if need_auto_title or "<!--" in raw_resp:
                                clean_resp, res_title = extract_and_strip_auto_title(raw_resp)
                                if res_title:
                                    extracted_title = res_title
                                res_obj["response"] = clean_resp
                                captured_response = clean_resp
                            else:
                                captured_response = raw_resp
                            captured_status = res_obj.get("status") or "SUCCESS"

                        append_chat_run_event(run_rec, "agy", ev)
                    except json.JSONDecodeError:
                        append_chat_run_event(run_rec, "raw", {"text": line})

                _flush_title_filter()
                t_err.join(timeout=2)
                exit_code = proc.wait()

                preview_prompt = _clean_prompt_for_preview(prompt, raw_user_prompt, has_audio_att, has_any_att)
                resolved_title = ""
                if need_auto_title and exit_code == 0 and (extracted_title or captured_response):
                    resolved_title = extracted_title or fallback_derive_title(raw_user_prompt, captured_response)

                if branch_record:
                    now_ms = int(time.time() * 1000)
                    existing_bmsgs = load_branch_context_messages(conversation_id)
                    existing_bmsgs.append({"id": f"bu-{now_ms}", "is_user": True, "text": preview_prompt if has_any_att and not raw_user_prompt else prompt, "tools": [], "meta": "", "timestamp": now_ms})
                    if captured_response:
                        existing_bmsgs.append({"id": f"ba-{now_ms}", "is_user": False, "text": captured_response, "tools": [], "meta": model, "timestamp": now_ms})
                    save_branch_context_messages(conversation_id, parent_for_branch, existing_bmsgs)
                    branch_update: dict[str, Any] = {
                        "conversation_id": conversation_id,
                        "cli_conversation_id": captured_conv_id or branch_record.get("cli_conversation_id", ""),
                        "last_prompt": preview_prompt[:80],
                        "last_response": captured_response[:120],
                        "updated_at": now_ms,
                        "turns": int(branch_record.get("turns", 1)) + 1,
                    }
                    if resolved_title:
                        branch_update["title"] = resolved_title
                        branch_update["auto_title"] = False
                    upsert_branch_record(branch_update)
                    captured_conv_id = conversation_id
                elif captured_conv_id:
                    upsert_conversation(
                        conversation_id=captured_conv_id,
                        project=project_name or "(workspace)",
                        last_prompt=preview_prompt,
                        last_response=captured_response,
                        model=model,
                        status=captured_status if exit_code == 0 else "ERROR",
                        title=resolved_title,
                    )
                if captured_conv_id and platform.system() != "Windows":
                    append_cloud_handoff_markdown(
                        project=project_name or "(workspace)",
                        conversation_id=captured_conv_id,
                        prompt=preview_prompt,
                        response=captured_response,
                        tools_used=captured_tools,
                        model=model,
                    )

                append_chat_run_event(
                    run_rec,
                    "done",
                    {
                        "run_id": run_id,
                        "exit_code": exit_code,
                        "conversation_id": captured_conv_id,
                        "title": resolved_title,
                        "stderr_summary": "\n".join(stderr_lines[-5:]),
                    },
                )
            except Exception as e:
                append_chat_run_event(run_rec, "error", {"message": str(e)})
            finally:
                with ACTIVE_RUNS_LOCK:
                    ACTIVE_RUNS.pop(run_id, None)
                if proc and proc.poll() is None:
                    try:
                        proc.terminate()
                    except Exception:
                        pass
                cond: threading.Condition = run_rec["cond"]
                with cond:
                    run_rec["done"] = True
                    run_rec["finished_at"] = time.time()
                    cond.notify_all()

        threading.Thread(target=run_worker, daemon=True, name=f"agy-run-{run_id[:6]}").start()

        # Send SSE headers & tail buffered events from seq=0 (disconnecting client NEVER kills run_worker!)
        self.close_connection = True
        self.send_response(HTTPStatus.OK)
        self.send_header("Content-Type", "text/event-stream; charset=utf-8")
        self.send_header("Cache-Control", "no-cache")
        self.send_header("X-Accel-Buffering", "no")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Connection", "close")
        self.end_headers()

        self._tail_chat_run(run_rec, after_seq=0)


def load_config(config_path: str | None, args: argparse.Namespace) -> GatewayConfig:
    file_cfg: dict[str, Any] = {}
    if config_path and Path(config_path).exists():
        file_cfg = json.loads(Path(config_path).read_text(encoding="utf-8-sig"))

    host = args.host or os.environ.get("AGY_GATEWAY_HOST") or file_cfg.get("host", "0.0.0.0")
    port = int(args.port or os.environ.get("AGY_GATEWAY_PORT") or file_cfg.get("port", 8765))
    token = args.token or os.environ.get("AGY_GATEWAY_TOKEN") or file_cfg.get("token", "")
    workspace = (
        args.workspace
        or os.environ.get("AGY_WORKSPACE_ROOT")
        or file_cfg.get("workspace_root")
        or str(Path.home() / "projects")
    )
    agy_bin = args.agy_bin or os.environ.get("AGY_BIN") or file_cfg.get("agy_bin", "agy")
    default_mode = args.mode or os.environ.get("AGY_DEFAULT_MODE") or file_cfg.get("default_mode", "auto")
    env_skip_perm = os.environ.get("AGY_SKIP_PERMISSIONS")
    if getattr(args, "skip_permissions", False):
        default_skip_permissions = True
    elif env_skip_perm is not None and env_skip_perm.strip() != "":
        default_skip_permissions = env_skip_perm.strip().lower() in ("1", "true", "yes", "on")
    elif "skip_permissions" in file_cfg:
        default_skip_permissions = bool(file_cfg.get("skip_permissions"))
    else:
        default_skip_permissions = is_proot_or_termux()
    data_dir = os.environ.get("AGY_DATA_DIR") or file_cfg.get("data_dir", "")
    tls_enabled = bool(args.tls or file_cfg.get("tls_enabled", False))
    tls_cert = args.tls_cert or os.environ.get("AGY_TLS_CERT") or file_cfg.get("tls_cert", "")
    tls_key = args.tls_key or os.environ.get("AGY_TLS_KEY") or file_cfg.get("tls_key", "")

    if not token:
        token = secrets.token_urlsafe(24)
        print(f"[WARN] 未配置 Token，本次临时生成访问密钥: {token}")

    return GatewayConfig(
        host=host,
        port=port,
        token=token,
        workspace_root=workspace,
        agy_bin=agy_bin,
        default_mode=default_mode,
        default_skip_permissions=default_skip_permissions,
        data_dir=data_dir,
        tls_enabled=tls_enabled,
        tls_cert=tls_cert,
        tls_key=tls_key,
    )


def main() -> None:
    global CONFIG
    # Under Windows pythonw.exe (windowless background mode), stdout/stderr are None!
    if sys.stdout is None or sys.stderr is None:
        log_dir = Path.home() / ".agy-pocket-accounts"
        log_dir.mkdir(parents=True, exist_ok=True)
        log_f = open(log_dir / "gateway.log", "a", encoding="utf-8", buffering=1)
        if sys.stdout is None:
            sys.stdout = log_f
        if sys.stderr is None:
            sys.stderr = log_f
    parser = argparse.ArgumentParser(description="AGY Pocket Gateway Server")
    parser.add_argument("--config", help="JSON 配置文件路径", default="")
    parser.add_argument("--host", help="监听地址 (默认 0.0.0.0)", default="")
    parser.add_argument("--port", type=int, help="监听端口 (默认 8765)", default=0)
    parser.add_argument("--token", help="访问密钥 Bearer Token", default="")
    parser.add_argument("--workspace", help="项目工作区根目录", default="")
    parser.add_argument("--agy-bin", help="agy CLI 路径", default="")
    parser.add_argument("--mode", help="agy 默认模式 (auto/accept-edits/plan)", default="")
    parser.add_argument(
        "--skip-permissions",
        action="store_true",
        help="默认向 agy 传递 --dangerously-skip-permissions（proot/Termux 环境会自动开启）",
    )
    parser.add_argument("--tls", action="store_true", help="启用 HTTPS / TLS 加密传输")
    parser.add_argument("--tls-cert", help="TLS 证书 PEM 路径", default="")
    parser.add_argument("--tls-key", help="TLS 私钥 PEM 路径", default="")
    parser.add_argument("--init-tls", help="一键生成自签 ECDSA 证书并写入 config.json，参数为公网 IP 或域名", default="")
    args = parser.parse_args()

    if args.init_tls:
        cert_p, key_p, fp = init_self_signed_tls(args.config or "/opt/agy-pocket/config.json", args.init_tls)
        print("=" * 64)
        print(" AGY Pocket TLS 自签证书已生成并启用！")
        print(f" Cert        : {cert_p}")
        print(f" Key         : {key_p}")
        print(f" SHA-256 Pin : {fp}")
        print("=" * 64)
        return

    CONFIG = load_config(args.config or None, args)
    agy_path = resolve_agy_binary()

    server = ThreadingHTTPServer((CONFIG.host, CONFIG.port), GatewayHandler)
    server.daemon_threads = True

    scheme = "http"
    tls_fp = ""
    if CONFIG.tls_enabled and CONFIG.tls_cert and CONFIG.tls_key and Path(CONFIG.tls_cert).exists() and Path(CONFIG.tls_key).exists():
        ssl_ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        ssl_ctx.minimum_version = ssl.TLSVersion.TLSv1_2
        ssl_ctx.load_cert_chain(certfile=CONFIG.tls_cert, keyfile=CONFIG.tls_key)
        server.socket = ssl_ctx.wrap_socket(server.socket, server_side=True)
        scheme = "https"
        tls_fp = get_cert_sha256_fingerprint(CONFIG.tls_cert)

    print("=" * 60)
    print(f" AGY Pocket Gateway v{VERSION}")
    print(f" Listen    : {scheme}://{CONFIG.host}:{CONFIG.port}")
    if tls_fp:
        print(f" TLS Pin   : {tls_fp}")
    print(f" Workspace : {CONFIG.workspace_root}")
    print(f" agy CLI   : {agy_path or 'NOT FOUND (请先安装 agy)'}")
    print(f" Mode      : {CONFIG.default_mode}")
    if CONFIG.default_skip_permissions:
        reason = " (auto: proot/Termux)" if is_proot_or_termux() else ""
        print(f" Skip Perm : True{reason}")
    print("=" * 60)

    def handle_sig(signum: int, _frame: Any) -> None:
        print(f"\n收到信号 {signum}，正在优雅关闭网关...")
        threading.Thread(target=server.shutdown, daemon=True).start()

    signal.signal(signal.SIGINT, handle_sig)
    if hasattr(signal, "SIGTERM"):
        signal.signal(signal.SIGTERM, handle_sig)

    try:
        server.serve_forever()
    finally:
        server.server_close()


if __name__ == "__main__":
    main()

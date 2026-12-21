from __future__ import annotations

import difflib
import json
import platform
import re
import secrets
import socket
import sqlite3
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.parse import unquote

from .accounts import iter_cli_app_dirs
from .config import STATE_LOCK, get_config, read_json_file, write_json_file

AUTO_TITLE_PROMPT_SUFFIX = (
    "\n\n[系统自动命名指令，请勿在正文中提及] "
    "请在回答正文的最末尾另起一行输出 <!--TITLE:6到16字的简短中文标题--> "
    "（准确概括本轮问答主题，不要加引号、反引号或多余标点），用于自动生成对话标题。"
)
PLAN_MODE_PROMPT_PREFIX = (
    "[系统 Plan 只读规划模式，请勿在正文中提及此提示] "
    "当前处于只读规划模式：请仅做分析、代码调研、方案对比与实施步骤规划；"
    "严格禁止创建、修改或删除任何项目文件，禁止执行会改动磁盘或仓库状态的写操作/Git提交推送命令。"
    "你可以自由读取文件并运行只读查询命令来了解项目现状。\n\n"
)

_AUTO_TITLE_TAG_RE = re.compile(
    r"[ \t]*\r?\n?[ \t]*(?:`<!--\s*TITLE\s*:\s*([^>\r\n]{1,80}?)\s*-->`|(?<!`)<!--\s*TITLE\s*:\s*([^>\r\n]{1,80}?)\s*-->)[ \t]*"
)
_AUTO_TITLE_LOOSE_RE = re.compile(r"[ \t]*\r?\n?[ \t]*`?<!--\s*TITLE\s*:\s*([^>\r\n]{1,80}?)\s*-->`?[ \t]*")
_AUTO_TITLE_INSTR_RE = re.compile(r"\s*\[系统自动命名指令，请勿在正文中提及\][^\n]*")
_PLAN_MODE_INSTR_RE = re.compile(r"^\s*\[系统 Plan 只读规划模式，请勿在正文中提及此提示\][^\n]*\r?\n*")
_DEFAULT_BRANCH_TITLE_RE = re.compile(r"^分支\s*·\s*\d{1,2}:\d{2}$")

VOICE_PROMPT_PREFIX = "用户通过手机录制并上传了以下语音附件"
ATTACH_PROMPT_PREFIX = "用户通过手机上传了以下附件"
MIXED_PROMPT_PREFIX = "用户通过手机同时上传了语音和其他附件"

_BOILERPLATE_PROMPTS = (
    "请直接收听这段语音",
    "请先查看/分析附带的图片或文件",
    "请查看并分析这些附件的内容",
    "请查看并分析这个附件的内容",
    "这是从主对话分叉出来的独立分支会话",
    "这是我从电脑端/其他账号同步过来的既有对话",
    VOICE_PROMPT_PREFIX,
    ATTACH_PROMPT_PREFIX,
    MIXED_PROMPT_PREFIX,
)


def is_boilerplate_prompt(text: str) -> bool:
    s = (text or "").strip()
    return any(s.startswith(p) for p in _BOILERPLATE_PROMPTS)

_USER_ATT_BLOCK_RE = re.compile(
    r"^(?:用户通过手机上传了以下附件[^\n]*|用户通过手机录制并上传了以下语音附件[^\n]*|用户通过手机同时上传了语音和其他附件[^\n]*)\n"
    r"((?:- [^\n]+\n?)+)"
    r"(?:\n*(?:补充文字说明|用户问题)[：:]\s*\n?)?(.*)$",
    flags=re.DOTALL,
)


def is_default_branch_placeholder(title: str) -> bool:
    t = (title or "").strip()
    return (not t) or bool(_DEFAULT_BRANCH_TITLE_RE.match(t))


def sanitize_auto_title(raw: str) -> str:
    t = re.sub(r"^(?:对话标题|分支标题|标题)\s*[：:]\s*", "", (raw or "").strip())
    t = re.sub(r"\s+", " ", t.strip(" \t\r\n`'\"「」『』《》【】[]()")).strip().rstrip("。！!?.？：:；;，,")
    if (
        not t
        or t in ("分支", "新对话", "对话", "分支对话", "6到16字的简短中文标题")
        or "系统自动命名指令" in t
        or "<!--" in t
        or is_boilerplate_prompt(t)
    ):
        return ""
    return t[:28]


def extract_and_strip_auto_title(text: str) -> tuple[str, str]:
    if not text:
        return "", ""
    extracted = ""
    for m in _AUTO_TITLE_LOOSE_RE.finditer(text):
        if cand := sanitize_auto_title(m.group(1)):
            extracted = cand
    return _AUTO_TITLE_LOOSE_RE.sub("", text).rstrip(), extracted


def clean_prompt_for_preview(
    prompt: str,
    raw_prompt: str = "",
    has_audio: bool = False,
    has_attachments: bool = False,
    has_non_audio: bool = False,
) -> str:
    rp = (raw_prompt or "").strip()
    if rp and not is_boilerplate_prompt(rp):
        return rp.replace("\n", " ")[:80]
    p = (prompt or "").strip()
    if (has_audio and has_non_audio) or p.startswith(MIXED_PROMPT_PREFIX) or rp.startswith("请先查看/分析附带的图片或文件"):
        return "🎤📎 语音与附件消息"
    if has_audio or p.startswith(VOICE_PROMPT_PREFIX) or rp.startswith("请直接收听这段语音"):
        return "🎤 语音消息"
    if has_attachments or p.startswith(ATTACH_PROMPT_PREFIX) or rp.startswith("请查看并分析"):
        return "📎 附件消息"
    if is_boilerplate_prompt(p):
        return "🎤 语音/附件对话"
    return p.replace("\n", " ")[:80]


def fallback_derive_title(raw_prompt: str, response: str, default: str = "") -> str:
    for line in (response or "").strip().splitlines():
        s = line.strip()
        if not s or s.startswith(("```", "---")):
            continue
        s = re.sub(r"^#{1,6}\s*", "", s)
        s = re.sub(r"^[-*•>\d.)\s]+", "", s)
        s = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", s)
        s = re.sub(r"[`*_~]", "", s).strip()
        if len(s) >= 3:
            clause = re.split(r"[。！？!?；;\n]", s, maxsplit=1)[0].strip()
            if (cand := sanitize_auto_title(clause[:22])) and len(cand) >= 3:
                return cand
    rp = (raw_prompt or "").strip()
    if rp and not is_boilerplate_prompt(rp):
        if cand := sanitize_auto_title(rp.splitlines()[0].strip()[:22]):
            return cand
    return default


class TitleTagStreamFilter:
    """Streaming filter that strips hidden <!--TITLE:...--> tags without flickering partial tags."""

    _PARTIAL_TAIL_RE = re.compile(
        r"[ \t]*(?:`<!--(?:\s*(?:T(?:I(?:T(?:L(?:E(?:\s*:[^>\r\n]{0,80}(?:-->)?)?)?)?)?)?)?)?"
        r"|<!--(?:\s*(?:T(?:I(?:T(?:L(?:E(?:\s*:[^>\r\n]{0,80})?)?)?)?)?)?)?)$"
    )
    _TINY_PREFIX_RE = re.compile(r"[ \t]*(?:`?<(?:!-?)?|`)$")

    def __init__(self) -> None:
        self.pending = ""
        self.extracted_title = ""

    def _capture(self, text: str, pattern: re.Pattern[str]) -> str:
        for m in pattern.finditer(text):
            raw = next((g for g in m.groups() if g), "")
            if cand := sanitize_auto_title(raw):
                self.extracted_title = cand
        return pattern.sub("", text)

    def feed(self, delta: str) -> str:
        if not delta:
            return ""
        buf = self._capture(self.pending + delta, _AUTO_TITLE_TAG_RE)
        self.pending = ""
        m = self._PARTIAL_TAIL_RE.search(buf) or self._TINY_PREFIX_RE.search(buf)
        if m:
            self.pending = buf[m.start() :]
            return buf[: m.start()]
        return buf

    def flush(self) -> str:
        if not self.pending:
            return ""
        buf = self._capture(self.pending, _AUTO_TITLE_LOOSE_RE)
        self.pending = ""
        return re.sub(r"[ \t]*\r?\n?[ \t]*`?<!--\s*TITLE\s*:[^>\r\n]*$", "", buf)


# ---------------------------------------------------------------------------
# JSON History / Hidden / Branch Storage
# ---------------------------------------------------------------------------
def load_history() -> list[dict[str, Any]]:
    with STATE_LOCK:
        data = read_json_file(get_config().history_file, [])
        return data if isinstance(data, list) else []


def upsert_conversation(
    conversation_id: str,
    project: str,
    last_prompt: str,
    last_response: str = "",
    model: str = "",
    status: str = "SUCCESS",
    title: str = "",
    parent_conversation_id: str = "",
) -> None:
    if not conversation_id:
        return
    cfg = get_config()
    with STATE_LOCK:
        items = read_json_file(cfg.history_file, [])
        items = items if isinstance(items, list) else []
        now = int(time.time() * 1000)
        snippet = clean_prompt_for_preview(last_prompt, last_prompt)
        reply_snip = (last_response or "").strip().replace("\n", " ")[:120]
        clean_title = sanitize_auto_title(title)
        found = next((x for x in items if x.get("conversation_id") == conversation_id), None)
        if found:
            found["project"] = project
            found["last_prompt"] = snippet or found.get("last_prompt", "")
            if parent_conversation_id and not found.get("parent_conversation_id"):
                found["parent_conversation_id"] = parent_conversation_id
            cur_t = str(found.get("title") or "")
            if clean_title and (found.get("auto_title") or not cur_t or is_boilerplate_prompt(cur_t)):
                found.update(title=clean_title, auto_title=False)
            if reply_snip:
                found["last_response"] = reply_snip
            if model:
                found["model"] = model
            found.update(status=status, updated_at=now, turns=int(found.get("turns", 1)) + 1)
        else:
            rec: dict[str, Any] = {
                "conversation_id": conversation_id, "project": project,
                "title": clean_title or snippet or f"{project} 会话", "auto_title": False,
                "last_prompt": snippet, "last_response": reply_snip, "model": model,
                "status": status, "created_at": now, "updated_at": now, "turns": 1,
            }
            if parent_conversation_id:
                rec["parent_conversation_id"] = parent_conversation_id
            items.append(rec)
        items.sort(key=lambda x: x.get("updated_at", 0), reverse=True)
        write_json_file(cfg.history_file, items[:100])


def load_hidden_ids() -> set[str]:
    with STATE_LOCK:
        data = read_json_file(get_config().hidden_file, [])
        return {str(x) for x in data} if isinstance(data, list) else set()


def add_hidden_ids(ids: list[str]) -> None:
    if not ids:
        return
    cfg = get_config()
    with STATE_LOCK:
        cur = read_json_file(cfg.hidden_file, [])
        existing = {str(x) for x in cur} if isinstance(cur, list) else set()
        existing.update(str(x) for x in ids if x)
        write_json_file(cfg.hidden_file, sorted(existing))


def delete_conversations_from_history(conversation_ids: list[str] | None = None, clear_all: bool = False) -> list[str]:
    cfg = get_config()
    with STATE_LOCK:
        items = read_json_file(cfg.history_file, [])
        items = items if isinstance(items, list) else []
        if clear_all:
            removed = [str(x.get("conversation_id", "")) for x in items if x.get("conversation_id")]
            remaining: list[dict[str, Any]] = []
        else:
            target = set(conversation_ids or [])
            removed = [str(x.get("conversation_id", "")) for x in items if str(x.get("conversation_id", "")) in target]
            remaining = [x for x in items if str(x.get("conversation_id", "")) not in target]
        write_json_file(cfg.history_file, remaining)
        return removed


def load_branches_index() -> list[dict[str, Any]]:
    with STATE_LOCK:
        data = read_json_file(get_config().branches_index_file, [])
        items = [dict(x) for x in data if isinstance(x, dict)] if isinstance(data, list) else []
        # Also self-heal from per-branch files (`branch_*.json`) in case Syncthing ever overwrote branches.json!
        by_id = {str(x.get("conversation_id") or ""): x for x in items if x.get("conversation_id")}
        bdir = get_config().branches_dir
        if bdir.is_dir():
            for bf in sorted(list(bdir.glob("branch_*.json")) + list(bdir.glob("fork_*.json"))):
                bdata = read_json_file(bf, {})
                if not isinstance(bdata, dict):
                    continue
                bid = str(bdata.get("branch_id") or bf.stem)
                cli_cid = str(bdata.get("cli_conversation_id") or "")
                pid = str(bdata.get("parent_conversation_id") or "")
                is_standalone = str(bdata.get("fork_mode") or "") == "standalone" or bid.startswith("fork_")
                if bid in by_id:
                    if cli_cid and not by_id[bid].get("cli_conversation_id"):
                        by_id[bid]["cli_conversation_id"] = cli_cid
                    if pid and not is_standalone and not by_id[bid].get("parent_conversation_id"):
                        by_id[bid]["parent_conversation_id"] = pid
                elif pid or is_standalone:
                    rec = {
                        "conversation_id": bid,
                        "parent_conversation_id": "" if is_standalone else pid,
                        "project": str(bdata.get("project") or "(workspace)"),
                        "title": str(bdata.get("title") or (f"分叉对话 ({bid[-4:]})" if is_standalone else f"分支对话 ({bid[-4:]})")),
                        "auto_title": False,
                        "last_prompt": f"分叉自 {str(bdata.get('forked_from') or pid)[:8]}" if is_standalone else f"分支自 {pid[:8]}",
                        "last_response": "",
                        "model": "",
                        "status": "IDLE",
                        "created_at": int(bdata.get("updated_at") or int(bf.stat().st_mtime * 1000)),
                        "updated_at": int(bdata.get("updated_at") or int(bf.stat().st_mtime * 1000)),
                        "turns": max(1, len(bdata.get("messages") or []) // 2),
                        "source": "pocket" if is_standalone else "branch",
                    }
                    if cli_cid:
                        rec["cli_conversation_id"] = cli_cid
                    by_id[bid] = rec
        return sorted(by_id.values(), key=lambda x: int(x.get("updated_at") or 0), reverse=True)


def save_branches_index(items: list[dict[str, Any]]) -> None:
    with STATE_LOCK:
        write_json_file(get_config().branches_index_file, items[:120])


def upsert_branch_record(record: dict[str, Any]) -> None:
    bid = str(record.get("conversation_id") or "")
    if not bid:
        return
    with STATE_LOCK:
        raw = read_json_file(get_config().branches_index_file, [])
        items = [dict(x) for x in raw if isinstance(x, dict)] if isinstance(raw, list) else []
        merged_rec = dict(record)
        for idx, item in enumerate(items):
            if item.get("conversation_id") == bid:
                merged_rec = {**item, **record}
                items[idx] = merged_rec
                break
        else:
            items.insert(0, merged_rec)
        write_json_file(get_config().branches_index_file, items[:120])

        # Mirror key branch metadata (including cli_conversation_id) into the individual branch file
        # so Syncthing conflicts on branches.json can NEVER orphan a branch's CLI session!
        bf = get_config().branches_dir / f"{bid}.json"
        if bf.is_file():
            bdata = read_json_file(bf, {})
            if isinstance(bdata, dict):
                changed = False
                for k in ("cli_conversation_id", "parent_conversation_id", "title", "project"):
                    if merged_rec.get(k) and bdata.get(k) != merged_rec.get(k):
                        bdata[k] = merged_rec[k]
                        changed = True
                if changed:
                    write_json_file(bf, bdata)


def load_branch_context_messages(branch_id: str) -> list[dict[str, Any]]:
    data = read_json_file(get_config().branches_dir / f"{branch_id}.json", {})
    return data.get("messages", []) if isinstance(data, dict) else []


def save_branch_context_messages(
    branch_id: str,
    parent_id: str,
    messages: list[dict[str, Any]],
    extra_note: str = "",
    cli_conversation_id: str = "",
    title: str = "",
    project: str = "",
    fork_mode: str = "",
    forked_from: str = "",
) -> None:
    bf = get_config().branches_dir / f"{branch_id}.json"
    with STATE_LOCK:
        existing = read_json_file(bf, {})
        existing = existing if isinstance(existing, dict) else {}
        resolved_mode = fork_mode or str(existing.get("fork_mode") or "")
        payload: dict[str, Any] = {
            **existing,
            "branch_id": branch_id,
            "parent_conversation_id": "" if resolved_mode == "standalone" else (parent_id or existing.get("parent_conversation_id", "")),
            "extra_note": extra_note,
            "updated_at": int(time.time() * 1000),
            "messages": messages[-80:],
        }
        if resolved_mode:
            payload["fork_mode"] = resolved_mode
        if forked_from:
            payload["forked_from"] = forked_from
        if cli_conversation_id:
            payload["cli_conversation_id"] = cli_conversation_id
        if title:
            payload["title"] = title
        if project:
            payload["project"] = project
        write_json_file(bf, payload)


# ---------------------------------------------------------------------------
# Protobuf Branch Titles & SQLite Conversation DB Aggregation
# ---------------------------------------------------------------------------
def _parse_iso_to_ms(ts: str) -> int:
    if not ts:
        return 0
    try:
        clean = re.sub(r"(\.\d{6})\d+", r"\1", ts.strip().replace(" ", "T"))
        if clean.endswith("Z"):
            clean = clean[:-1] + "+00:00"
        dt = datetime.fromisoformat(clean)
        return int((dt if dt.tzinfo else dt.replace(tzinfo=timezone.utc)).timestamp() * 1000)
    except Exception:
        return 0


def _project_from_workspace_uris(raw_uris: str) -> str:
    if not raw_uris:
        return ""
    try:
        uris = json.loads(raw_uris) if raw_uris.strip().startswith("[") else [raw_uris]
        for u in uris:
            if isinstance(u, str) and u.strip():
                name = unquote(u).rstrip("/\\").split("/")[-1].split("\\")[-1]
                if name:
                    return name
    except Exception:
        pass
    return ""


def _read_varint(data: bytes, idx: int) -> tuple[int, int]:
    val = shift = 0
    n = len(data)
    while idx < n:
        b = data[idx]
        idx += 1
        val |= (b & 0x7F) << shift
        if not (b & 0x80):
            break
        shift += 7
    return val, idx


def _iter_pb_fields(data: bytes):
    i, n = 0, len(data)
    while i < n:
        tag, i = _read_varint(data, i)
        field, wt = tag >> 3, tag & 7
        if wt == 0:
            val, i = _read_varint(data, i)
            yield field, wt, val
        elif wt == 2:
            ln, i = _read_varint(data, i)
            yield field, wt, data[i : i + ln]
            i += ln
        elif wt in (1, 5):
            i += 8 if wt == 1 else 4
        else:
            break


def _extract_desktop_branch_titles(raw: bytes | None) -> dict[str, str]:
    titles: dict[str, str] = {}
    if not raw:
        return titles
    try:
        for f, wt, val in _iter_pb_fields(bytes(raw)):
            if f == 15 and wt == 2 and isinstance(val, (bytes, bytearray)):
                for sf, swt, sval in _iter_pb_fields(val):
                    if sf == 18 and swt == 2 and isinstance(sval, (bytes, bytearray)):
                        bid = btitle = ""
                        for bf, bwt, bval in _iter_pb_fields(sval):
                            if bwt == 2 and isinstance(bval, (bytes, bytearray)):
                                if bf == 1:
                                    bid = bval.decode("utf-8", errors="ignore").strip()
                                elif bf == 2:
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
        conn = sqlite3.connect(f"file:{db_path.as_posix()}?mode=ro", uri=True, timeout=2.0)
        cur = conn.cursor()
        cols = {row[1] for row in cur.execute("PRAGMA table_info(conversation_summaries)").fetchall()}
        where = "(title != '' OR preview != '') AND (killed = 0 OR killed IS NULL)"
        if "agent_name" in cols:
            where = "(agent_name = '' OR agent_name IS NULL) AND " + where
        select_raw = ", raw_summary" if "raw_summary" in cols else ", NULL"
        rows = cur.execute(
            f"SELECT conversation_id, title, preview, workspace_uris, step_count, last_modified_time, parent_conversation_id{select_raw} "
            f"FROM conversation_summaries WHERE {where} ORDER BY last_modified_time DESC LIMIT ?",
            (limit,),
        ).fetchall()

        seen: set[str] = set()
        by_id: dict[str, dict[str, Any]] = {}
        branch_titles: dict[str, str] = {}
        for cid, title, preview, ws_uris, steps, mtime, parent_cid, raw_summary in rows:
            if not cid:
                continue
            cid_s = str(cid)
            seen.add(cid_s)
            proj = _project_from_workspace_uris(ws_uris or "")
            raw_title = (title or "").strip()
            raw_preview = (preview or "").strip()
            if is_boilerplate_prompt(raw_title):
                raw_title = clean_prompt_for_preview(raw_title, raw_title)
            if is_boilerplate_prompt(raw_preview):
                raw_preview = clean_prompt_for_preview(raw_preview, raw_preview)
            item = {
                "conversation_id": cid_s, "parent_conversation_id": str(parent_cid or ""),
                "project": proj or "(workspace)", "title": (raw_title or raw_preview or proj or "对话").strip()[:80],
                "last_prompt": (raw_preview or raw_title or "").strip()[:100], "last_response": "", "model": "",
                "status": "IDLE", "updated_at": _parse_iso_to_ms(str(mtime or "")),
                "turns": max(1, int(steps or 0) // 2), "source": source_label,
            }
            results.append(item)
            by_id[cid_s] = item
            if raw_summary:
                branch_titles.update(_extract_desktop_branch_titles(raw_summary))

        try:
            cp_rows = cur.execute("SELECT conversation_id, parent_id FROM conversation_parents").fetchall()
        except Exception:
            cp_rows = []
        for bid, pid in cp_rows:
            bid_s, pid_s = str(bid or ""), str(pid or "")
            if not bid_s or not pid_s or bid_s in seen or pid_s not in by_id:
                continue
            seen.add(bid_s)
            parent = by_id[pid_s]
            tp = app_dir / "brain" / bid_s / ".system_generated/logs/transcript.jsonl"
            updated_ms = int(tp.stat().st_mtime * 1000) if tp.is_file() else parent["updated_at"]
            results.append({
                "conversation_id": bid_s, "parent_conversation_id": pid_s, "project": parent["project"],
                "title": (branch_titles.get(bid_s) or f"分支对话 ({bid_s[:6]})")[:80],
                "last_prompt": f"分支自 {parent['title']}"[:100], "last_response": "", "model": "",
                "status": "IDLE", "updated_at": updated_ms, "turns": 2, "source": source_label,
            })
    except Exception:
        pass
    finally:
        if conn is not None:
            try:
                conn.close()
            except Exception:
                pass
    return results


def load_all_conversations(project_filter: str = "") -> list[dict[str, Any]]:
    cfg = get_config()
    hidden = load_hidden_ids()
    merged: dict[str, dict[str, Any]] = {}
    branch_cli_ids: set[str] = set()

    for item in load_branches_index():
        cid, backing = str(item.get("conversation_id") or ""), str(item.get("cli_conversation_id") or "")
        if backing:
            branch_cli_ids.add(backing)
        if cid and cid not in hidden:
            merged[cid] = {**item, "source": item.get("source") or "branch"}

    for item in load_history():
        cid = str(item.get("conversation_id") or "")
        if not cid or cid in hidden or cid in branch_cli_ids:
            continue
        if cid in merged:
            merged[cid]["updated_at"] = max(merged[cid].get("updated_at", 0), item.get("updated_at", 0))
            if item.get("last_response"):
                merged[cid]["last_response"] = item["last_response"]
        else:
            merged[cid] = {**item, "source": item.get("source") or "pocket"}

    for cli_dir in iter_cli_app_dirs():
        for item in load_antigravity_db_conversations(cli_dir, "cli"):
            cid = item["conversation_id"]
            if cid in hidden or cid in branch_cli_ids:
                continue
            if cid not in merged:
                merged[cid] = item
            else:
                if not merged[cid].get("title") and item.get("title"):
                    merged[cid]["title"] = item["title"]
                merged[cid]["updated_at"] = max(merged[cid].get("updated_at", 0), item.get("updated_at", 0))

    for d_dir in (cfg.desktop_mirror_dir, Path.home() / ".gemini/antigravity"):
        for item in load_antigravity_db_conversations(d_dir, "desktop"):
            cid = item["conversation_id"]
            if cid not in hidden and cid not in branch_cli_ids and cid not in merged:
                merged[cid] = item

    # Clean boilerplate previews/titles in merged records without mutating files
    for rec in merged.values():
        if is_boilerplate_prompt(str(rec.get("last_prompt") or "")):
            rec["last_prompt"] = clean_prompt_for_preview(str(rec.get("last_prompt") or ""), str(rec.get("last_prompt") or ""))
        if is_boilerplate_prompt(str(rec.get("title") or "")):
            rec["title"] = clean_prompt_for_preview(str(rec.get("title") or ""), str(rec.get("title") or ""))

    all_items = [c for c in merged.values() if not project_filter or c.get("project") == project_filter]
    all_items.sort(key=lambda x: int(x.get("updated_at") or 0), reverse=True)
    top = all_items[:260]
    # Guarantee that every returned branch keeps its parent in the response so the sidebar NEVER ejects branches!
    top_ids = {c["conversation_id"] for c in top}
    for c in list(top):
        pid = str(c.get("parent_conversation_id") or "").strip()
        if pid and pid not in top_ids and pid in merged:
            top.append(merged[pid])
            top_ids.add(pid)
    return top


# ---------------------------------------------------------------------------
# Transcript / Attachment / Diff Parsing & Search
# ---------------------------------------------------------------------------
def build_tool_diff_meta(tname: str, args: Any) -> tuple[int, int, str]:
    if not isinstance(args, dict):
        return 0, 0, ""
    low = (tname or "").lower()
    if low not in ("edit_file", "write_file", "replace_file_content", "multi_replace_file_content", "write_to_file"):
        return 0, 0, ""
    if low in ("write_file", "write_to_file"):
        content = str(args.get("Content") or args.get("CodeContent") or "")
        if not content:
            return 0, 0, ""
        lines = content.splitlines()
        preview = "\n".join(f"+{ln}" for ln in lines[:40]) + (f"\n... (+{len(lines) - 40} 行)" if len(lines) > 40 else "")
        return len(lines), 0, preview[:2400]

    pairs: list[tuple[str, str]] = []
    if low == "edit_file":
        if isinstance(args.get("Edits"), list):
            pairs = [(str(e.get("Target") or ""), str(e.get("Replacement") or "")) for e in args["Edits"][:6] if isinstance(e, dict)]
        elif "Target" in args or "Replacement" in args:
            pairs = [(str(args.get("Target") or ""), str(args.get("Replacement") or ""))]
    elif low == "replace_file_content":
        pairs = [(str(args.get("TargetContent") or ""), str(args.get("ReplacementContent") or ""))]
    elif low == "multi_replace_file_content" and isinstance(args.get("ReplacementChunks"), list):
        pairs = [(str(c.get("TargetContent") or ""), str(c.get("ReplacementContent") or "")) for c in args["ReplacementChunks"][:6] if isinstance(c, dict)]
    if not pairs:
        return 0, 0, ""

    added = removed = 0
    diff_lines: list[str] = []
    for old_s, new_s in pairs:
        for dl in difflib.unified_diff(old_s.splitlines(), new_s.splitlines(), lineterm="", n=2):
            if dl.startswith(("---", "+++")):
                continue
            added += dl.startswith("+")
            removed += dl.startswith("-")
            diff_lines.append(dl)
    preview = "\n".join(diff_lines[:80]) + (f"\n... (其余 {len(diff_lines) - 80} 行已折叠)" if len(diff_lines) > 80 else "")
    return added, removed, preview[:2400]


def clean_user_transcript_text(raw: str) -> str:
    text = raw or ""
    if m := re.search(r"<USER_REQUEST>\s*(.*?)\s*</USER_REQUEST>", text, flags=re.DOTALL):
        text = m.group(1)
    text = re.sub(r"<voice_instructions>.*?</voice_instructions>", "", text, flags=re.DOTALL)
    if "<talker_agent_context>" in text:
        user_lines = re.findall(r'user:\s*"([^"]+)"', text)
        text = "\n".join(user_lines[-3:]) if user_lines else re.sub(r"<talker_agent_context>.*?</talker_agent_context>", "", text, flags=re.DOTALL)
    text = re.sub(r"<(?:ADDITIONAL_METADATA|SYSTEM_MESSAGE)>.*?</(?:ADDITIONAL_METADATA|SYSTEM_MESSAGE)>", "", text, flags=re.DOTALL)
    text = _AUTO_TITLE_INSTR_RE.sub("", _PLAN_MODE_INSTR_RE.sub("", text))
    return text.strip()


def extract_user_attachments_and_text(raw: str) -> tuple[str, list[dict[str, str]]]:
    text = clean_user_transcript_text(raw)
    if not text:
        return "", []
    m = _USER_ATT_BLOCK_RE.match(text)
    if not m:
        return text, []
    attachments = []
    for line in (m.group(1) or "").splitlines():
        item = line.strip()
        if item.startswith("- ") and (p := item[2:].strip()):
            attachments.append({"name": p.replace("\\", "/").rsplit("/", 1)[-1] or p, "path": p})
    return (m.group(2) or "").strip(), attachments


def load_conversation_messages(conversation_id: str, max_messages: int = 80) -> tuple[str, list[dict[str, Any]]]:
    if not re.match(r"^[a-zA-Z0-9_-]{6,80}$", conversation_id):
        return "", []
    cfg = get_config()
    candidates = [("cli", d / "brain" / conversation_id / ".system_generated/logs/transcript.jsonl") for d in iter_cli_app_dirs()]
    candidates += [
        ("desktop", cfg.desktop_mirror_dir / "brain" / conversation_id / ".system_generated/logs/transcript.jsonl"),
        ("desktop", Path.home() / ".gemini/antigravity/brain" / conversation_id / ".system_generated/logs/transcript.jsonl"),
    ]
    found_src, t_path = next(((s, p) for s, p in candidates if p.is_file()), ("", None))

    def _dedup_ids(items: list[dict[str, Any]]) -> list[dict[str, Any]]:
        seen: set[str] = set()
        out = []
        for idx, item in enumerate(items):
            cp = dict(item)
            base = uid = str(cp.get("id") or f"m-{idx}")
            n = 1
            while uid in seen:
                uid = f"{base}-{n}"
                n += 1
            seen.add(uid)
            cp["id"] = uid
            out.append(cp)
        return out

    if t_path is None:
        bmsgs = load_branch_context_messages(conversation_id)
        if not bmsgs:
            return found_src, []
        norm = []
        for bm in bmsgs[-max_messages:]:
            item = dict(bm)
            if item.get("is_user") and not item.get("attachments"):
                ct, atts = extract_user_attachments_and_text(str(item.get("text") or ""))
                if atts:
                    item.update(text=ct, attachments=atts)
            norm.append(item)
        return "branch", _dedup_ids(norm)

    messages: list[dict[str, Any]] = []
    pending_tools: list[dict[str, Any]] = []
    pending_ts = pending_tokens = 0
    pending_step = "0"
    last_user_step: Any = None
    ignored = {"update_focus", "update_steps"}

    def _tool_summary(tname: str, args: Any) -> str:
        if not isinstance(args, dict):
            return tname
        if tname == "run_command" and args.get("toolSummary"):
            return str(args["toolSummary"]).strip()[:80]
        for pk in ("Path", "AbsolutePath", "TargetFile", "DirectoryPath"):
            if v := args.get(pk):
                s = str(v).strip('"').replace("\\", "/").rstrip("/")
                return (s.rsplit("/", 1)[-1] or s)[:72]
        for k in ("toolSummary", "CommandLine", "query", "Query", "Description", "Action"):
            if v := args.get(k):
                return (str(v).strip().splitlines()[0] if str(v).strip() else "").strip('"')[:72]
        return tname

    def _flush_tools() -> None:
        nonlocal pending_tools, pending_tokens
        if pending_tools:
            messages.append({
                "id": f"tools-{pending_step}-{len(messages)}", "is_user": False, "text": "",
                "tools": pending_tools, "meta": "", "timestamp": pending_ts, "token_count": pending_tokens,
            })
            pending_tools, pending_tokens = [], 0

    try:
        full_t_path = t_path.with_name("transcript_full.jsonl")
        full_lines_cache: list[str] | None = None

        def _hydrate_full_content(line_idx: int, rec_obj: dict[str, Any]) -> str:
            nonlocal full_lines_cache
            raw_c = str(rec_obj.get("content") or "")
            tf = rec_obj.get("truncated_fields") or []
            if not ((isinstance(tf, list) and "content" in tf) or "<truncated " in raw_c):
                return raw_c
            if not full_t_path.is_file():
                return raw_c
            if full_lines_cache is None:
                try:
                    full_lines_cache = full_t_path.read_text(encoding="utf-8", errors="replace").splitlines()
                except Exception:
                    full_lines_cache = []
            if line_idx < len(full_lines_cache):
                try:
                    cand = json.loads(full_lines_cache[line_idx])
                    if isinstance(cand, dict) and cand.get("type") == rec_obj.get("type") and isinstance(cand.get("content"), str):
                        return cand["content"]
                except Exception:
                    pass
            # Fallback scan by step_index
            target_step = rec_obj.get("step_index")
            target_type = rec_obj.get("type")
            for fl in full_lines_cache:
                try:
                    cand = json.loads(fl)
                    if isinstance(cand, dict) and cand.get("type") == target_type and cand.get("step_index") == target_step and isinstance(cand.get("content"), str):
                        return cand["content"]
                except Exception:
                    continue
            return raw_c

        with t_path.open("r", encoding="utf-8", errors="replace") as f:
            for line_idx, line in enumerate(f):
                if not (line := line.strip()):
                    continue
                try:
                    rec = json.loads(line)
                except Exception:
                    continue
                rtype, ts_ms = rec.get("type", ""), _parse_iso_to_ms(str(rec.get("created_at") or ""))
                if rtype == "USER_INPUT":
                    content, atts = extract_user_attachments_and_text(_hydrate_full_content(line_idx, rec))
                    if content or atts:
                        sidx = rec.get("step_index")
                        msg = {
                            "id": f"u-{sidx if sidx is not None else len(messages)}-{len(messages)}",
                            "is_user": True, "text": content[:60000], "tools": [], "meta": "", "timestamp": ts_ms,
                            **({"attachments": atts} if atts else {}),
                        }
                        if messages and messages[-1].get("is_user") and not pending_tools and sidx is not None and sidx == last_user_step:
                            msg["id"] = f"u-{sidx}-{len(messages) - 1}"
                            messages[-1] = msg
                        else:
                            _flush_tools()
                            messages.append(msg)
                            last_user_step = sidx
                elif rtype in ("PLANNER_RESPONSE", "AGENT_RESPONSE"):
                    content, _ = extract_and_strip_auto_title(_hydrate_full_content(line_idx, rec).strip())
                    tok = int(rec.get("input_tokens") or 0) + int(rec.get("output_tokens") or 0)
                    if tok <= 0 and isinstance(rec.get("usage"), dict):
                        u = rec["usage"]
                        tok = int(u.get("total_tokens") or (int(u.get("input_tokens") or 0) + int(u.get("output_tokens") or 0)))
                    traces = []
                    for idx, tc in enumerate((rec.get("tool_calls") or [])[:16]):
                        if isinstance(tc, dict) and (tname := str(tc.get("name") or "tool")) not in ignored:
                            al, rl, dp = build_tool_diff_meta(tname, tc.get("args"))
                            traces.append({
                                "step_index": len(pending_tools) + idx, "tool_name": tname, "state": "DONE",
                                "summary": _tool_summary(tname, tc.get("args")), "output": "", "error": "",
                                "added_lines": al, "removed_lines": rl, "diff_preview": dp,
                            })
                    if content:
                        last_user_step = None
                        messages.append({
                            "id": f"a-{rec.get('step_index', len(messages))}-{len(messages)}",
                            "is_user": False, "text": content[:120000], "tools": pending_tools + traces,
                            "meta": str(rec.get("model") or ""), "timestamp": ts_ms, "token_count": max(pending_tokens, tok),
                        })
                        pending_tools, pending_tokens = [], 0
                    elif traces:
                        last_user_step = None
                        if not pending_tools:
                            pending_ts, pending_step = ts_ms, str(rec.get("step_index", len(messages)))
                        pending_tools.extend(traces)
                        pending_tokens = max(pending_tokens, tok)
                    elif tok > 0:
                        pending_tokens = max(pending_tokens, tok)
        _flush_tools()
    except Exception:
        pass
    return found_src, _dedup_ids(messages[-max_messages:])


def search_conversations(query: str, limit: int = 25) -> list[dict[str, Any]]:
    q = (query or "").strip()
    if not q:
        return []
    cfg = get_config()
    q_low = q.lower()
    all_convs = load_all_conversations()
    by_id = {c["conversation_id"]: c for c in all_convs}
    hits: dict[str, dict[str, Any]] = {}

    def _hit(cid: str, snippet: str, score: int) -> None:
        if (conv := by_id.get(cid)) and (cid not in hits or score > hits[cid]["score"]):
            hits[cid] = {**conv, "snippet": snippet.strip().replace("\n", " ")[:180], "score": score}

    for conv in all_convs:
        title, proj, lp = str(conv.get("title") or ""), str(conv.get("project") or ""), str(conv.get("last_prompt") or "")
        if q_low in title.lower():
            _hit(conv["conversation_id"], title, 100)
        elif q_low in proj.lower():
            _hit(conv["conversation_id"], f"项目：{proj} · {title}", 80)
        elif q_low in lp.lower():
            _hit(conv["conversation_id"], lp, 70)

    desktop_db = Path.home() / ".gemini/antigravity/conversation_summaries.db"
    if desktop_db.exists():
        conn = None
        try:
            conn = sqlite3.connect(f"file:{desktop_db.as_posix()}?mode=ro", uri=True, timeout=1.5)
            rows = conn.execute(
                "SELECT conversation_id, snippet(conversations_fts, 13, '', '', '...', 18), snippet(conversations_fts, 14, '', '', '...', 18) "
                "FROM conversations_fts WHERE conversations_fts MATCH ? LIMIT ?",
                ('"' + q.replace('"', '""') + '"', limit * 2),
            ).fetchall()
            for cid, u_snip, a_snip in rows:
                if snip := (u_snip or a_snip or "").strip():
                    _hit(str(cid), snip, 90)
        except Exception:
            pass
        finally:
            if conn:
                try:
                    conn.close()
                except Exception:
                    pass

    if len(hits) < limit:
        roots = [cfg.desktop_mirror_dir / "brain", *(d / "brain" for d in iter_cli_app_dirs())]
        if platform.system() == "Windows":
            roots.append(Path.home() / ".gemini/antigravity/brain")
        for conv in all_convs:
            cid = conv["conversation_id"]
            if cid in hits:
                continue
            bf = cfg.branches_dir / f"{cid}.json"
            if bf.is_file():
                raw_b = bf.read_text(encoding="utf-8", errors="ignore")
                if (idx := raw_b.lower().find(q_low)) >= 0:
                    _hit(cid, raw_b[max(0, idx - 35) : idx + 120], 75)
                    if len(hits) >= limit:
                        break
                    continue
            for root in roots:
                tp = root / cid / ".system_generated/logs/transcript.jsonl"
                if tp.is_file():
                    try:
                        sz = tp.stat().st_size
                        with tp.open("rb") as f:
                            if sz > 400_000:
                                f.seek(sz - 400_000)
                            chunk = f.read().decode("utf-8", errors="ignore")
                        if (idx := chunk.lower().find(q_low)) >= 0:
                            _hit(cid, re.sub(r'["{}\[\]\\]+', " ", chunk[max(0, idx - 40) : idx + 130]), 65)
                    except Exception:
                        pass
                    break
            if len(hits) >= limit:
                break

    ordered = sorted(hits.values(), key=lambda x: (x["score"], int(x.get("updated_at") or 0)), reverse=True)
    for item in ordered:
        item.pop("score", None)
    return ordered[:limit]


# ---------------------------------------------------------------------------
# Cloud Handoff Markdown & Branch Fork / Merge Helpers
# ---------------------------------------------------------------------------
def append_cloud_handoff_markdown(
    project: str, conversation_id: str, prompt: str, response: str, tools_used: list[str], model: str = ""
) -> Path | None:
    cfg = get_config()
    try:
        proj_folder = re.sub(r"[^a-zA-Z0-9._-]", "_", project) if project and project != "(workspace)" else "general"
        target_dir = cfg.cloud_notes_dir / proj_folder
        target_dir.mkdir(parents=True, exist_ok=True)
        day, now_str, short_id = time.strftime("%Y-%m-%d"), time.strftime("%Y-%m-%d %H:%M:%S"), (conversation_id or "chat")[:8]
        note_path = target_dir / f"{day}_{short_id}.md"

        parts = [
            f"\n## [{now_str}] ({socket.gethostname()})\n",
            f"- **项目**：`{project or '自由对话'}`  |  **模型**：`{model or 'default'}`  |  **会话**：`{short_id}`\n",
            f"\n### 提问\n{prompt.strip()}\n",
        ]
        if tools_used:
            parts.append("\n### 执行动作\n" + "\n".join(f"- `{t}`" for t in tools_used[:15]) + "\n")
        if response.strip():
            parts.append(f"\n### 回复摘要\n{response.strip()[:6000]}\n")
        parts.append("\n---\n")
        block = "".join(parts)

        if not note_path.exists():
            hdr = f"# AGY Pocket 云端交接记录 — {project or '自由对话'} ({day})\n\n> 本文件由 AGY Pocket 自动生成在 `.agy-sync/cloud_notes/` 中，不干扰你的 Git 仓库。\n"
            note_path.write_text(hdr + block, encoding="utf-8")
        else:
            with note_path.open("a", encoding="utf-8") as f:
                f.write(block)

        (cfg.cloud_notes_dir / "LATEST.md").write_text(
            f"# 最近一次云端对话交接 ({now_str})\n\n"
            f"- 来源节点：`{socket.gethostname()}`\n- 所属项目：`{project or '自由对话'}`\n"
            f"- 完整记录：`{note_path.relative_to(cfg.sync_dir).as_posix()}`\n" + block,
            encoding="utf-8",
        )
        return note_path
    except Exception:
        return None


def fork_conversation_record(
    parent_id: str,
    project: str,
    title: str,
    mode: str = "branch",
    up_to_message_id: str = "",
) -> tuple[dict[str, Any], list[dict[str, Any]]]:
    """Create either:
    - mode == 'branch': a clean child sub-branch under `parent_id` (Desktop /btw style: ZERO duplicated history
      stored on disk; first turn dynamically bridges parent context on the fly).
    - mode == 'standalone': an independent top-level main conversation in the current workspace/project
      (Desktop Fork style: copies messages up to `up_to_message_id`, parent_conversation_id = '',
      and NEVER copies child branches of the original conversation).
    """
    now_ms = int(time.time() * 1000)
    proj = project or "(workspace)"
    clean_mode = (mode or "branch").strip().lower()

    if clean_mode == "standalone":
        _, src_msgs = load_conversation_messages(parent_id, max_messages=80)
        copied = [dict(m) for m in src_msgs if not str(m.get("id", "")).startswith("fork-")]
        target_mid = (up_to_message_id or "").strip()
        if target_mid and copied:
            hit_idx = next((idx for idx, m in enumerate(copied) if str(m.get("id") or "") == target_mid), -1)
            if hit_idx >= 0:
                copied = copied[: hit_idx + 1]
        fork_id = f"fork_{secrets.token_hex(6)}"
        fork_title = (title or "").strip() or f"分叉对话 · {time.strftime('%H:%M')}"
        save_branch_context_messages(
            fork_id,
            "",
            copied,
            title=fork_title,
            project=proj,
            fork_mode="standalone",
            forked_from=parent_id,
        )
        last_u = next((str(m.get("text") or "") for m in reversed(copied) if m.get("is_user")), "")
        last_a = next((str(m.get("text") or "") for m in reversed(copied) if not m.get("is_user")), "")
        record = {
            "conversation_id": fork_id,
            "parent_conversation_id": "",
            "project": proj,
            "title": fork_title,
            "auto_title": not bool((title or "").strip()),
            "last_prompt": clean_prompt_for_preview(last_u, f"分叉自 {parent_id[:8]}"),
            "last_response": last_a.strip().replace("\n", " ")[:120],
            "model": "",
            "status": "IDLE",
            "created_at": now_ms,
            "updated_at": now_ms,
            "turns": max(1, len(copied) // 2),
            "source": "pocket",
        }
        upsert_branch_record(record)
        return record, copied

    # Default: clean child sub-branch (matches Antigravity Desktop /btw side-branch!)
    branch_id = f"branch_{secrets.token_hex(6)}"
    branch_title = (title or "").strip() or f"分支 · {time.strftime('%H:%M')}"
    save_branch_context_messages(
        branch_id,
        parent_id,
        [],
        title=branch_title,
        project=proj,
        fork_mode="branch",
    )
    record = {
        "conversation_id": branch_id,
        "parent_conversation_id": parent_id,
        "project": proj,
        "title": branch_title,
        "auto_title": not bool((title or "").strip()),
        "last_prompt": f"分支自 {parent_id[:8]}",
        "last_response": "",
        "model": "",
        "status": "IDLE",
        "created_at": now_ms,
        "updated_at": now_ms,
        "turns": 0,
        "source": "branch",
    }
    upsert_branch_record(record)
    return record, []


def build_merge_prompt(branch_id: str, branch_title: str) -> str:
    _, bmsgs = load_conversation_messages(branch_id, max_messages=30)
    meaningful = [m for m in bmsgs if not str(m.get("id", "")).startswith("fork-")][-6:]
    lines = [
        f"- **{'我' if m.get('is_user') else 'AI'}**：{txt}"
        for m in meaningful
        if (txt := str(m.get("text") or "").strip().replace("\n", " ")[:400])
    ]
    return (
        f"我已经把分支对话「{branch_title}」的探索结论合并回本主对话，以下是该分支的关键讨论内容：\n"
        + ("\n".join(lines) if lines else "（该分支暂无新回复）")
        + "\n\n请简要确认你已吸收上述分支结论，并准备好在主对话中继续推进。"
    )

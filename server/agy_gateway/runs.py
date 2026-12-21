from __future__ import annotations

import json
import re
import threading
import time
from pathlib import Path
from typing import Any, Callable

from .config import get_config, terminate_process_tree

CHAT_RUN_TTL_SECONDS = 900
MAX_PERSISTED_RUN_LOGS = 20

ACTIVE_RUNS: dict[str, dict[str, Any]] = {}
ACTIVE_RUNS_LOCK = threading.Lock()

CHAT_RUNS: dict[str, dict[str, Any]] = {}
CHAT_RUNS_LOCK = threading.Lock()

PENDING_PERMISSIONS: dict[str, dict[str, Any]] = {}
PERMISSIONS_LOCK = threading.Lock()

PENDING_ELICITATIONS: dict[str, dict[str, Any]] = {}
ELICITATIONS_LOCK = threading.Lock()


def register_active_run(run_id: str, proc: Any = None, cancel_fn: Callable[[], None] | None = None) -> None:
    with ACTIVE_RUNS_LOCK:
        ACTIVE_RUNS[run_id] = {"proc": proc, "cancel_fn": cancel_fn}


def unregister_active_run(run_id: str) -> None:
    with ACTIVE_RUNS_LOCK:
        ACTIVE_RUNS.pop(run_id, None)


def cancel_active_run(run_id: str) -> bool:
    """Cancel an active chat/exec run and immediately unblock any pending permission wait."""
    with ACTIVE_RUNS_LOCK:
        entry = ACTIVE_RUNS.get(run_id)
    # Unblock any pending permission/elicitation dialogs bound to this run first
    cancel_permissions_for_run(run_id)
    cancel_elicitations_for_run(run_id)
    if not entry:
        return False
    cancel_fn = entry.get("cancel_fn")
    proc = entry.get("proc")

    def _do_cancel() -> None:
        if callable(cancel_fn):
            try:
                cancel_fn()
            except Exception:
                pass
        if proc is not None:
            terminate_process_tree(proc, timeout=3.0)

    threading.Thread(target=_do_cancel, daemon=True, name=f"agy-kill-{run_id[:6]}").start()
    return True


def _run_log_path(run_id: str) -> Path | None:
    if not re.match(r"^[a-zA-Z0-9_-]{6,64}$", run_id):
        return None
    try:
        runs_dir = get_config().runs_dir
        runs_dir.mkdir(parents=True, exist_ok=True)
        return runs_dir / f"{run_id}.jsonl"
    except Exception:
        return None


def prune_old_chat_runs() -> None:
    now = time.time()
    with CHAT_RUNS_LOCK:
        stale = [
            rid for rid, rec in CHAT_RUNS.items()
            if rec.get("done") and (now - float(rec.get("finished_at") or now) > CHAT_RUN_TTL_SECONDS)
        ]
        for rid in stale:
            CHAT_RUNS.pop(rid, None)
    try:
        runs_dir = get_config().runs_dir
        if runs_dir.exists():
            files = sorted(runs_dir.glob("*.jsonl"), key=lambda p: p.stat().st_mtime, reverse=True)
            for old_f in files[MAX_PERSISTED_RUN_LOGS:]:
                try:
                    old_f.unlink()
                except Exception:
                    pass
    except Exception:
        pass


def append_chat_run_event(run_rec: dict[str, Any], event_name: str, payload: dict[str, Any]) -> int:
    cond: threading.Condition = run_rec["cond"]
    with cond:
        seq = int(run_rec["next_seq"])
        run_rec["next_seq"] = seq + 1
        data = dict(payload)
        data["_seq"] = seq
        run_rec["events"].append((seq, event_name, data))
        if len(run_rec["events"]) > 4000:
            run_rec["events"] = run_rec["events"][-3500:]
        if log_path := _run_log_path(str(run_rec.get("run_id") or "")):
            try:
                line = json.dumps({"seq": seq, "event": event_name, "data": data}, ensure_ascii=False)
                with log_path.open("a", encoding="utf-8") as f:
                    f.write(line + "\n")
            except Exception:
                pass
        cond.notify_all()
        return seq


def load_persisted_run(run_id: str) -> dict[str, Any] | None:
    log_path = _run_log_path(run_id)
    if log_path is None or not log_path.is_file():
        return None
    events: list[tuple[int, str, dict[str, Any]]] = []
    conv_id, project, max_seq = "", "(workspace)", 0
    try:
        for raw in log_path.read_text(encoding="utf-8", errors="replace").splitlines():
            raw = raw.strip()
            if not raw:
                continue
            try:
                rec = json.loads(raw)
            except Exception:
                continue
            seq = int(rec.get("seq") or 0)
            ev_name = str(rec.get("event") or "raw")
            data = rec.get("data") if isinstance(rec.get("data"), dict) else {}
            max_seq = max(max_seq, seq)
            if ev_name == "run_started":
                project = str(data.get("project") or project)
            if data.get("conversation_id"):
                conv_id = str(data["conversation_id"])
            events.append((seq, ev_name, data))
    except Exception:
        return None
    if not events:
        return None
    mtime = log_path.stat().st_mtime
    return {
        "run_id": run_id, "conversation_id": conv_id, "project": project,
        "cond": threading.Condition(), "events": events, "next_seq": max_seq + 1,
        "done": True, "created_at": mtime, "finished_at": mtime, "from_disk": True,
    }


def list_recent_runs(limit: int = MAX_PERSISTED_RUN_LOGS) -> list[dict[str, Any]]:
    by_id: dict[str, dict[str, Any]] = {}
    with CHAT_RUNS_LOCK:
        for rid, rec in CHAT_RUNS.items():
            last_ev = rec["events"][-1] if rec.get("events") else None
            exit_code = last_ev[2].get("exit_code") if last_ev and last_ev[1] == "done" else None
            by_id[rid] = {
                "run_id": rid,
                "conversation_id": rec.get("conversation_id") or "",
                "project": rec.get("project") or "(workspace)",
                "done": bool(rec.get("done")),
                "exit_code": exit_code,
                "events_count": len(rec.get("events") or []),
                "last_seq": max(0, int(rec.get("next_seq") or 1) - 1),
                "created_at": float(rec.get("created_at") or 0.0),
                "finished_at": float(rec.get("finished_at") or 0.0),
                "persisted": True,
                "pending_permission": rec.get("pending_permission"),
                "pending_elicitation": rec.get("pending_elicitation"),
            }
    try:
        runs_dir = get_config().runs_dir
        if runs_dir.exists():
            for fpath in sorted(runs_dir.glob("*.jsonl"), key=lambda p: p.stat().st_mtime, reverse=True)[:limit]:
                rid = fpath.stem
                if rid in by_id or not (rec := load_persisted_run(rid)):
                    continue
                exit_code = next((d.get("exit_code") for _, e, d in reversed(rec["events"]) if e == "done"), None)
                by_id[rid] = {
                    "run_id": rid, "conversation_id": rec.get("conversation_id") or "",
                    "project": rec.get("project") or "(workspace)", "done": True,
                    "exit_code": exit_code, "events_count": len(rec["events"]),
                    "created_at": float(rec.get("created_at") or 0.0),
                    "finished_at": float(rec.get("finished_at") or 0.0), "persisted": True,
                }
    except Exception:
        pass
    return sorted(by_id.values(), key=lambda x: x["created_at"], reverse=True)[:limit]


# ---------------------------------------------------------------------------
# Interactive ACP Permission Approval Hub (Server <-> Mobile)
# ---------------------------------------------------------------------------
def create_permission_request(run_rec: dict[str, Any], request_id: str, payload: dict[str, Any]) -> threading.Event:
    ev = threading.Event()
    rec = {
        "request_id": request_id,
        "run_id": run_rec["run_id"],
        "run_rec": run_rec,
        "payload": payload,
        "event": ev,
        "option_id": "",
        "cancelled": False,
        "created_at": time.time(),
    }
    with PERMISSIONS_LOCK:
        PENDING_PERMISSIONS[request_id] = rec
    run_rec["pending_permission"] = payload
    append_chat_run_event(run_rec, "permission_request", payload)
    return ev


def wait_for_permission(request_id: str, timeout: float = 300.0) -> tuple[bool, str]:
    """Wait until phone picks an option or cancels. Returns (selected, option_id)."""
    with PERMISSIONS_LOCK:
        rec = PENDING_PERMISSIONS.get(request_id)
    if not rec:
        return False, ""
    ev: threading.Event = rec["event"]
    signaled = ev.wait(timeout=timeout)
    with PERMISSIONS_LOCK:
        finished = PENDING_PERMISSIONS.pop(request_id, rec)
    run_rec = finished.get("run_rec")
    if isinstance(run_rec, dict) and (run_rec.get("pending_permission") or {}).get("request_id") == request_id:
        run_rec["pending_permission"] = None
    if not signaled or finished.get("cancelled") or not finished.get("option_id"):
        if not signaled and isinstance(run_rec, dict):
            append_chat_run_event(
                run_rec,
                "permission_resolved",
                {"run_id": run_rec["run_id"], "request_id": request_id, "option_id": "", "cancelled": True, "reason": "timeout"},
            )
        return False, ""
    return True, str(finished["option_id"])


def resolve_permission(request_id: str, option_id: str = "", cancelled: bool = False) -> tuple[bool, str]:
    with PERMISSIONS_LOCK:
        rec = PENDING_PERMISSIONS.get(request_id)
        if not rec:
            return False, "该审批请求已处理或已过期"
        valid_ids = {str(o.get("option_id") or "") for o in (rec["payload"].get("options") or [])}
        if not cancelled and valid_ids and option_id not in valid_ids:
            return False, f"无效的审批选项: {option_id}"
        rec["option_id"] = "" if cancelled else option_id
        rec["cancelled"] = bool(cancelled or not option_id)
        run_rec = rec["run_rec"]
        if isinstance(run_rec, dict) and (run_rec.get("pending_permission") or {}).get("request_id") == request_id:
            run_rec["pending_permission"] = None
        rec["event"].set()
    if isinstance(run_rec, dict):
        append_chat_run_event(
            run_rec,
            "permission_resolved",
            {
                "run_id": run_rec["run_id"],
                "request_id": request_id,
                "option_id": "" if cancelled else option_id,
                "cancelled": bool(cancelled or not option_id),
            },
        )
    return True, "已提交审批结果"


def cancel_permissions_for_run(run_id: str) -> None:
    to_cancel: list[str] = []
    with PERMISSIONS_LOCK:
        for req_id, rec in PENDING_PERMISSIONS.items():
            if rec.get("run_id") == run_id:
                to_cancel.append(req_id)
    for req_id in to_cancel:
        resolve_permission(req_id, cancelled=True)


# ---------------------------------------------------------------------------
# Interactive ACP Elicitation Form Hub (ask_question / Server <-> Mobile)
# ---------------------------------------------------------------------------
def create_elicitation_request(run_rec: dict[str, Any], request_id: str, payload: dict[str, Any]) -> threading.Event:
    ev = threading.Event()
    rec = {
        "request_id": request_id,
        "run_id": run_rec["run_id"],
        "run_rec": run_rec,
        "payload": payload,
        "event": ev,
        "action": "cancel",
        "content": None,
        "created_at": time.time(),
    }
    with ELICITATIONS_LOCK:
        PENDING_ELICITATIONS[request_id] = rec
    run_rec["pending_elicitation"] = payload
    append_chat_run_event(run_rec, "elicitation_request", payload)
    return ev


def wait_for_elicitation(request_id: str, timeout: float = 300.0) -> tuple[str, dict[str, Any] | None]:
    """Wait until mobile submits/declines/cancels an interactive form. Returns (action, content)."""
    with ELICITATIONS_LOCK:
        rec = PENDING_ELICITATIONS.get(request_id)
    if not rec:
        return "cancel", None
    ev: threading.Event = rec["event"]
    signaled = ev.wait(timeout=timeout)
    with ELICITATIONS_LOCK:
        finished = PENDING_ELICITATIONS.pop(request_id, rec)
    run_rec = finished.get("run_rec")
    if isinstance(run_rec, dict) and (run_rec.get("pending_elicitation") or {}).get("request_id") == request_id:
        run_rec["pending_elicitation"] = None
    if not signaled:
        if isinstance(run_rec, dict):
            append_chat_run_event(
                run_rec,
                "elicitation_resolved",
                {"run_id": run_rec["run_id"], "request_id": request_id, "action": "cancel", "reason": "timeout"},
            )
        return "cancel", None
    action = str(finished.get("action") or "cancel")
    content = finished.get("content") if isinstance(finished.get("content"), dict) else None
    return action, content


def resolve_elicitation(
    request_id: str,
    action: str = "accept",
    content: dict[str, Any] | None = None,
) -> tuple[bool, str]:
    norm_action = (action or "accept").strip().lower()
    if norm_action not in ("accept", "decline", "cancel"):
        return False, f"无效的交互操作: {action}"
    with ELICITATIONS_LOCK:
        rec = PENDING_ELICITATIONS.get(request_id)
        if not rec:
            return False, "该提问卡片已处理或已过期"
        rec["action"] = norm_action
        rec["content"] = dict(content) if (norm_action == "accept" and isinstance(content, dict)) else None
        run_rec = rec["run_rec"]
        if isinstance(run_rec, dict) and (run_rec.get("pending_elicitation") or {}).get("request_id") == request_id:
            run_rec["pending_elicitation"] = None
        rec["event"].set()
    if isinstance(run_rec, dict):
        append_chat_run_event(
            run_rec,
            "elicitation_resolved",
            {
                "run_id": run_rec["run_id"],
                "request_id": request_id,
                "action": norm_action,
            },
        )
    return True, "已提交选择结果"


def cancel_elicitations_for_run(run_id: str) -> None:
    to_cancel: list[str] = []
    with ELICITATIONS_LOCK:
        for req_id, rec in PENDING_ELICITATIONS.items():
            if rec.get("run_id") == run_id:
                to_cancel.append(req_id)
    for req_id in to_cancel:
        resolve_elicitation(req_id, action="cancel")

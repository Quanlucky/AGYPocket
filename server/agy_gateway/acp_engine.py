from __future__ import annotations

import json
import secrets
import subprocess
import threading
import time
from pathlib import Path
from typing import Any, Callable

from .config import spawn_process_group_kwargs, terminate_process_tree
from .conversations import TitleTagStreamFilter
from .runs import (
    append_chat_run_event,
    cancel_elicitations_for_run,
    cancel_permissions_for_run,
    create_elicitation_request,
    create_permission_request,
    register_active_run,
    wait_for_elicitation,
    wait_for_permission,
)


def _flatten_config_options(options: Any) -> list[dict[str, Any]]:
    flat: list[dict[str, Any]] = []
    if not isinstance(options, list):
        return flat
    for item in options:
        if not isinstance(item, dict):
            continue
        if isinstance(item.get("options"), list):
            flat.extend(_flatten_config_options(item["options"]))
        elif "value" in item:
            flat.append(item)
    return flat


def _extract_acp_text(content: Any) -> str:
    if isinstance(content, str):
        return content
    if isinstance(content, dict):
        if content.get("type") == "text":
            return str(content.get("text") or "")
        if content.get("type") == "content" and isinstance(content.get("content"), dict):
            return _extract_acp_text(content["content"])
        return str(content.get("text") or "")
    if isinstance(content, list):
        parts = [_extract_acp_text(c) for c in content]
        return "\n".join(p for p in parts if p)
    return ""


def _extract_acp_diff_params(content: Any) -> dict[str, Any]:
    if not isinstance(content, list):
        return {}
    for item in content:
        if isinstance(item, dict) and item.get("type") == "diff":
            return {
                "Path": str(item.get("path") or ""),
                "Target": str(item.get("oldText") or ""),
                "Replacement": str(item.get("newText") or ""),
            }
    return {}


def _normalize_tool_params(raw_input: Any, locations: Any, content: Any) -> dict[str, Any]:
    params: dict[str, Any] = dict(raw_input) if isinstance(raw_input, dict) else {}
    if diff_p := _extract_acp_diff_params(content):
        for k, v in diff_p.items():
            if v and k not in params:
                params[k] = v
    if "CommandLine" not in params:
        for k in ("command", "cmd", "command_line", "commandLine"):
            if params.get(k):
                params["CommandLine"] = str(params[k])
                break
    if "Path" not in params:
        for k in ("path", "file_path", "filePath", "target_file", "TargetFile"):
            if params.get(k):
                params["Path"] = str(params[k])
                break
        if "Path" not in params and isinstance(locations, list) and locations:
            first = locations[0]
            if isinstance(first, dict) and first.get("path"):
                params["Path"] = str(first["path"])
    return params


def _friendly_option_label(kind: str, raw_name: str) -> str:
    k = (kind or "").lower()
    if raw_name and any("\u4e00" <= ch <= "\u9fff" for ch in raw_name):
        return raw_name
    return {
        "allow_once": "允许本次",
        "allow_always": "始终允许",
        "reject_once": "拒绝",
        "reject_always": "始终拒绝",
    }.get(k, raw_name or k or "确认")


def _extract_choice_options(spec: dict[str, Any]) -> tuple[list[dict[str, Any]], bool]:
    """Extract normalized option entries and whether free-text custom input is permitted by schema."""
    options: list[dict[str, Any]] = []
    allow_custom = False

    for list_key in ("oneOf", "anyOf"):
        raw_list = spec.get(list_key)
        if not isinstance(raw_list, list):
            continue
        for item in raw_list:
            if not isinstance(item, dict):
                continue
            if "const" in item:
                val = str(item["const"])
                label = str(item.get("title") or val).strip()
                desc = str(item.get("description") or "").strip()
                options.append({
                    "value": val,
                    "label": label,
                    "description": desc,
                    "recommended": "(recommended)" in label.lower() or "推荐" in label,
                })
            elif str(item.get("type") or "").lower() == "string" and "enum" not in item:
                allow_custom = True

    if not options and isinstance(spec.get("enum"), list):
        enum_vals = spec["enum"]
        enum_names = spec.get("enumNames") if isinstance(spec.get("enumNames"), list) else []
        for idx, raw_val in enumerate(enum_vals):
            val = str(raw_val)
            label = str(enum_names[idx]).strip() if idx < len(enum_names) and enum_names[idx] else val
            options.append({
                "value": val,
                "label": label,
                "description": "",
                "recommended": "(recommended)" in label.lower() or "推荐" in label,
            })

    return options, allow_custom


def _parse_elicitation_schema(requested_schema: Any) -> list[dict[str, Any]]:
    """Convert ACP v1 / MCP form requestedSchema into ordered mobile-friendly fields."""
    if not isinstance(requested_schema, dict):
        return []
    props = requested_schema.get("properties")
    if not isinstance(props, dict):
        return []
    req_raw = requested_schema.get("required")
    required_keys = {str(k) for k in req_raw} if isinstance(req_raw, list) else set()

    fields: list[dict[str, Any]] = []
    for raw_key, prop in props.items():
        if not isinstance(prop, dict):
            continue
        key = str(raw_key)
        title = str(prop.get("title") or prop.get("description") or key).strip()
        desc = str(prop.get("description") or "").strip()
        if desc == title:
            desc = ""
        ptype = str(prop.get("type") or "").lower()
        default_val = prop.get("default")
        is_required = key in required_keys

        kind = "text"
        options: list[dict[str, Any]] = []
        allow_custom = False

        if ptype == "array":
            items = prop.get("items") if isinstance(prop.get("items"), dict) else {}
            options, allow_custom = _extract_choice_options(items)
            kind = "multi_select" if options else "text"
        elif ptype == "boolean":
            kind = "boolean"
        elif ptype in ("integer", "number"):
            kind = ptype
        else:
            options, allow_custom = _extract_choice_options(prop)
            if options:
                kind = "single_select"
            else:
                kind = "text"
                allow_custom = True

        field_entry: dict[str, Any] = {
            "key": key,
            "title": title,
            "description": desc,
            "kind": kind,
            "required": is_required,
            "allow_custom": allow_custom,
            "options": options,
        }
        if default_val is not None:
            field_entry["default"] = default_val
        fields.append(field_entry)
    return fields


def _coerce_elicitation_content(fields: list[dict[str, Any]], raw_content: dict[str, Any]) -> dict[str, Any]:
    """Coerce submitted mobile values to exact ACP JSON Schema types and omit unanswered fields."""
    if not fields:
        return {k: v for k, v in raw_content.items() if v is not None}
    out: dict[str, Any] = {}
    field_by_key = {f["key"]: f for f in fields}
    for key, val in raw_content.items():
        if val is None:
            continue
        f = field_by_key.get(key)
        if not f:
            out[key] = val
            continue
        kind = f["kind"]
        if kind == "multi_select":
            if isinstance(val, list):
                cleaned = [str(x) for x in val if str(x).strip()]
                if cleaned or f.get("required"):
                    out[key] = cleaned
            elif isinstance(val, str) and val.strip():
                out[key] = [val.strip()]
        elif kind == "boolean":
            if isinstance(val, bool):
                out[key] = val
            elif isinstance(val, str):
                out[key] = val.strip().lower() in ("true", "1", "yes", "on")
            else:
                out[key] = bool(val)
        elif kind == "integer":
            try:
                out[key] = int(val)
            except Exception:
                pass
        elif kind == "number":
            try:
                out[key] = float(val)
            except Exception:
                pass
        else:
            s = str(val).strip()
            if s:
                out[key] = s
    return out


class AcpTurnRunner:
    """Bidirectional JSON-RPC 2.0 client for `agy acp` with real-time mobile permission approval."""

    def __init__(
        self,
        agy_path: str,
        cwd: Path,
        env: dict[str, str],
        run_rec: dict[str, Any],
        skip_permissions: bool,
        title_filter: TitleTagStreamFilter | None,
        on_session_id: Callable[[str], None] | None = None,
    ) -> None:
        self.agy_path = agy_path
        self.cwd = cwd
        self.env = env
        self.run_rec = run_rec
        self.run_id = str(run_rec["run_id"])
        self.skip_permissions = skip_permissions
        self.title_filter = title_filter
        self.on_session_id = on_session_id

        self.proc: subprocess.Popen[str] | None = None
        self._write_lock = threading.Lock()
        self._rpc_lock = threading.Lock()
        self._next_id = 1
        self._pending_rpcs: dict[int, dict[str, Any]] = {}
        self._cancelled = False
        self._replaying_history = False

        self.session_id = ""
        self.stderr_lines: list[str] = []
        self.response_chunks: list[str] = []
        self.captured_tools: list[str] = []
        self.extracted_title = ""
        self._last_used_tokens = 0
        self._started_at = time.time()
        self._tool_cache: dict[str, dict[str, Any]] = {}
        self._tool_step_ids: dict[str, int] = {}
        self._next_step_idx = 1
        self._perm_threads: list[threading.Thread] = []

    def _send_json(self, obj: dict[str, Any]) -> bool:
        proc = self.proc
        if proc is None or proc.stdin is None or proc.poll() is not None:
            return False
        line = json.dumps(obj, ensure_ascii=False) + "\n"
        with self._write_lock:
            try:
                proc.stdin.write(line)
                proc.stdin.flush()
                return True
            except Exception:
                return False

    def _call_rpc(self, method: str, params: dict[str, Any], timeout: float = 30.0) -> tuple[bool, Any]:
        with self._rpc_lock:
            rid = self._next_id
            self._next_id += 1
            waiter: dict[str, Any] = {"event": threading.Event(), "ok": False, "result": None, "error": None}
            self._pending_rpcs[rid] = waiter
        if not self._send_json({"jsonrpc": "2.0", "id": rid, "method": method, "params": params}):
            with self._rpc_lock:
                self._pending_rpcs.pop(rid, None)
            return False, "ACP 进程 stdin 不可写"
        signaled = waiter["event"].wait(timeout=timeout)
        with self._rpc_lock:
            self._pending_rpcs.pop(rid, None)
        if not signaled:
            return False, f"ACP 调用 {method} 超时"
        if not waiter["ok"]:
            return False, waiter["error"]
        return True, waiter["result"]

    def _fail_all_pending(self, reason: str) -> None:
        with self._rpc_lock:
            waiters = list(self._pending_rpcs.values())
            self._pending_rpcs.clear()
        for w in waiters:
            w["ok"] = False
            w["error"] = reason
            w["event"].set()

    def cancel(self) -> None:
        self._cancelled = True
        cancel_permissions_for_run(self.run_id)
        cancel_elicitations_for_run(self.run_id)
        if self.session_id:
            self._send_json({"jsonrpc": "2.0", "method": "session/cancel", "params": {"sessionId": self.session_id}})
        if self.proc is not None:
            threading.Timer(1.5, lambda: terminate_process_tree(self.proc, timeout=2.0)).start()

    def _flush_title_filter(self) -> None:
        if not self.title_filter:
            return
        flushed = self.title_filter.flush()
        if self.title_filter.extracted_title:
            self.extracted_title = self.title_filter.extracted_title
        if flushed:
            self.response_chunks.append(flushed)
            append_chat_run_event(
                self.run_rec,
                "agy",
                {"event": "step_update", "step_update": {"step_type": "agent_response", "text_delta": flushed}},
            )

    def _handle_session_update(self, update: dict[str, Any]) -> None:
        if self._replaying_history:
            return
        kind = str(update.get("sessionUpdate") or "")
        if kind == "agent_message_chunk":
            delta = _extract_acp_text(update.get("content"))
            if not delta:
                return
            if self.title_filter is not None:
                safe = self.title_filter.feed(delta)
                if self.title_filter.extracted_title:
                    self.extracted_title = self.title_filter.extracted_title
                if not safe:
                    return
                delta = safe
            self.response_chunks.append(delta)
            append_chat_run_event(
                self.run_rec,
                "agy",
                {"event": "step_update", "step_update": {"step_type": "agent_response", "text_delta": delta}},
            )
            return

        if kind in ("tool_call", "tool_call_update"):
            self._flush_title_filter()
            tc_id = str(update.get("toolCallId") or f"tc_{self._next_step_idx}")
            merged = dict(self._tool_cache.get(tc_id) or {})
            for k in ("title", "name", "kind", "status", "rawInput", "rawOutput", "locations", "content"):
                if k in update and update[k] is not None:
                    merged[k] = update[k]
            self._tool_cache[tc_id] = merged

            step_idx = self._tool_step_ids.setdefault(tc_id, self._next_step_idx)
            if step_idx == self._next_step_idx:
                self._next_step_idx += 1

            raw_status = str(merged.get("status") or "in_progress").lower()
            state = "DONE" if raw_status in ("completed", "failed", "cancelled", "done") else "ACTIVE"
            tname = str(merged.get("name") or merged.get("kind") or "tool")
            params = _normalize_tool_params(merged.get("rawInput"), merged.get("locations"), merged.get("content"))
            if merged.get("title") and "toolSummary" not in params:
                params["toolSummary"] = str(merged["title"])[:100]

            out_text = _extract_acp_text(merged.get("content"))
            if not out_text and merged.get("rawOutput") is not None:
                out_text = (
                    merged["rawOutput"]
                    if isinstance(merged["rawOutput"], str)
                    else json.dumps(merged["rawOutput"], ensure_ascii=False)[:2000]
                )

            tool_info: dict[str, Any] = {"name": tname, "parameters": params, "output": out_text[:4000]}
            if raw_status == "failed":
                tool_info["error"] = {"message": out_text[:500] or "工具执行失败"}

            if state == "DONE":
                detail = params.get("Path") or params.get("CommandLine") or merged.get("title") or ""
                rec_str = f"{tname}: {str(detail)[:70]}" if detail else tname
                if not self.captured_tools or self.captured_tools[-1] != rec_str:
                    self.captured_tools.append(rec_str)

            append_chat_run_event(
                self.run_rec,
                "agy",
                {
                    "event": "step_update",
                    "step_update": {
                        "conversation_id": self.session_id,
                        "step_index": step_idx,
                        "step_type": "tool",
                        "state": state,
                        "tool_name": tname,
                        "tool_info": tool_info,
                    },
                },
            )
            return

        if kind == "usage_update":
            used = int(update.get("used") or 0)
            if used > 0:
                self._last_used_tokens = max(self._last_used_tokens, used)
                append_chat_run_event(
                    self.run_rec,
                    "agy",
                    {
                        "event": "step_update",
                        "step_update": {
                            "conversation_id": self.session_id,
                            "step_type": "usage",
                            "usage": {"total_tokens": used},
                        },
                    },
                )

    def _handle_permission_request(self, rpc_id: Any, params: dict[str, Any]) -> None:
        tc_raw = params.get("toolCall") if isinstance(params.get("toolCall"), dict) else {}
        tc_id = str(tc_raw.get("toolCallId") or "")
        cached = self._tool_cache.get(tc_id) or {}
        merged_tc = {**cached, **{k: v for k, v in tc_raw.items() if v is not None}}

        tool_name = str(merged_tc.get("name") or merged_tc.get("kind") or "command")
        tool_kind = str(merged_tc.get("kind") or "execute")
        title = str(merged_tc.get("title") or f"请求执行 {tool_name}")
        norm_params = _normalize_tool_params(merged_tc.get("rawInput"), merged_tc.get("locations"), merged_tc.get("content"))
        command_line = str(norm_params.get("CommandLine") or "")
        target_path = str(norm_params.get("Path") or "")
        detail = _extract_acp_text(merged_tc.get("content"))
        if not detail and norm_params:
            preview_dict = {k: v for k, v in norm_params.items() if k not in ("toolSummary",)}
            if preview_dict:
                detail = json.dumps(preview_dict, ensure_ascii=False, indent=2)[:1200]

        raw_opts = params.get("options") if isinstance(params.get("options"), list) else []
        options = [
            {
                "option_id": str(o.get("optionId") or ""),
                "name": _friendly_option_label(str(o.get("kind") or ""), str(o.get("name") or "")),
                "raw_name": str(o.get("name") or ""),
                "kind": str(o.get("kind") or ""),
            }
            for o in raw_opts
            if isinstance(o, dict) and o.get("optionId")
        ]

        request_id = f"perm_{secrets.token_hex(6)}"
        payload = {
            "run_id": self.run_id,
            "request_id": request_id,
            "session_id": self.session_id,
            "tool_call_id": tc_id,
            "tool_name": tool_name,
            "kind": tool_kind,
            "title": title,
            "command": command_line,
            "target_path": target_path,
            "detail": detail[:1200],
            "options": options,
        }
        create_permission_request(self.run_rec, request_id, payload)
        selected, chosen_id = wait_for_permission(request_id, timeout=300.0)
        if selected and chosen_id and not self._cancelled:
            outcome: dict[str, Any] = {"outcome": "selected", "optionId": chosen_id}
        else:
            outcome = {"outcome": "cancelled"}
        self._send_json({"jsonrpc": "2.0", "id": rpc_id, "result": {"outcome": outcome}})

    def _handle_elicitation_request(self, rpc_id: Any, params: dict[str, Any]) -> None:
        self._flush_title_filter()
        mode = str(params.get("mode") or "form").strip().lower()
        if mode != "form":
            self._send_json({
                "jsonrpc": "2.0",
                "id": rpc_id,
                "error": {"code": -32602, "message": f"Unsupported elicitation mode: {mode}"},
            })
            return

        message = str(params.get("message") or "").strip()
        req_schema = params.get("requestedSchema")
        fields = _parse_elicitation_schema(req_schema)
        if not fields and not message:
            self._send_json({
                "jsonrpc": "2.0",
                "id": rpc_id,
                "error": {"code": -32602, "message": "Empty elicitation request"},
            })
            return

        request_id = f"elic_{secrets.token_hex(6)}"
        payload = {
            "run_id": self.run_id,
            "request_id": request_id,
            "session_id": self.session_id,
            "tool_call_id": str(params.get("toolCallId") or ""),
            "message": message,
            "fields": fields,
        }
        create_elicitation_request(self.run_rec, request_id, payload)
        action, content = wait_for_elicitation(request_id, timeout=300.0)
        if self._cancelled:
            action, content = "cancel", None
        result: dict[str, Any] = {"action": action}
        if action == "accept":
            result["content"] = _coerce_elicitation_content(fields, content or {})
        self._send_json({"jsonrpc": "2.0", "id": rpc_id, "result": result})

    def _read_stdout_loop(self) -> None:
        assert self.proc is not None and self.proc.stdout is not None
        for raw_line in self.proc.stdout:
            line = raw_line.strip()
            if not line:
                continue
            try:
                msg = json.loads(line)
            except json.JSONDecodeError:
                continue
            if not isinstance(msg, dict):
                continue

            # 1. Response to one of our JSON-RPC requests
            if "id" in msg and "method" not in msg:
                rid = msg["id"]
                with self._rpc_lock:
                    waiter = self._pending_rpcs.get(rid)
                if waiter is not None:
                    if "error" in msg and msg["error"] is not None:
                        err = msg["error"]
                        waiter["ok"] = False
                        waiter["error"] = err.get("message") if isinstance(err, dict) else str(err)
                    else:
                        waiter["ok"] = True
                        waiter["result"] = msg.get("result")
                    waiter["event"].set()
                continue

            method = str(msg.get("method") or "")
            params = msg.get("params") if isinstance(msg.get("params"), dict) else {}

            # 2. Agent -> Client Notification (session/update)
            if "id" not in msg:
                if method == "session/update":
                    upd = params.get("update")
                    if isinstance(upd, dict):
                        self._handle_session_update(upd)
                continue

            # 3. Agent -> Client Request (session/request_permission, elicitation/create, or unsupported)
            rpc_id = msg["id"]
            if method == "session/request_permission":
                t = threading.Thread(
                    target=self._handle_permission_request,
                    args=(rpc_id, params),
                    daemon=True,
                    name=f"acp-perm-{self.run_id[:6]}",
                )
                self._perm_threads.append(t)
                t.start()
            elif method == "elicitation/create":
                t = threading.Thread(
                    target=self._handle_elicitation_request,
                    args=(rpc_id, params),
                    daemon=True,
                    name=f"acp-elic-{self.run_id[:6]}",
                )
                self._perm_threads.append(t)
                t.start()
            else:
                self._send_json({
                    "jsonrpc": "2.0",
                    "id": rpc_id,
                    "error": {"code": -32601, "message": f"Method not supported by gateway: {method}"},
                })

        self._fail_all_pending("ACP 进程已退出")

    def _apply_mode_and_model(self, session_result: dict[str, Any], mode: str, model: str) -> None:
        if not self.session_id:
            return
        # 1. Mode selection
        modes_obj = session_result.get("modes") if isinstance(session_result.get("modes"), dict) else {}
        avail_modes = [str(m.get("id") or "") for m in (modes_obj.get("availableModes") or []) if isinstance(m, dict)]
        if mode and mode in avail_modes and mode != modes_obj.get("currentModeId"):
            self._call_rpc("session/set_mode", {"sessionId": self.session_id, "modeId": mode}, timeout=10.0)

        # 2. Model & optional thought_level selection via configOptions
        if not model or model == "default":
            return
        cfg_opts = session_result.get("configOptions") if isinstance(session_result.get("configOptions"), list) else []
        model_opt = next((c for c in cfg_opts if isinstance(c, dict) and c.get("id") == "model"), None)
        thought_opt = next((c for c in cfg_opts if isinstance(c, dict) and c.get("id") == "thought_level"), None)

        req_low = model.lower().strip()
        effort_suffix = ""
        base_model = req_low
        for suf in ("-xhigh", "-high", "-medium", "-low", "-max", "-none"):
            if req_low.endswith(suf):
                effort_suffix = suf[1:]
                base_model = req_low[: -len(suf)]
                break

        if model_opt:
            flat_models = _flatten_config_options(model_opt.get("options"))
            matched_val = ""
            # Priority 1: exact value match against full id or base id
            for opt in flat_models:
                v = str(opt.get("value") or "").strip()
                if v.lower() in (req_low, base_model):
                    matched_val = v
                    break
            # Priority 2: anchor-aware token matching (handles Orchestrator Neon/Carbon, Helium, versioned Claude/Gemini)
            if not matched_val:
                def _tok_set(s: str) -> set[str]:
                    return {t for t in s.lower().replace("_", "-").replace(".", "-").replace("(", " ").replace(")", " ").replace("-", " ").split() if t}

                req_tokens = _tok_set(base_model)
                anchors = ("orchestrator", "neon", "carbon", "helium", "hydrogen", "opus", "sonnet", "haiku", "flash", "ultra")
                req_anchors = {a for a in anchors if a in req_tokens}
                best_score = 0
                for opt in flat_models:
                    v, n = str(opt.get("value") or ""), str(opt.get("name") or "")
                    cand_tokens = _tok_set(v) | _tok_set(n)
                    if req_anchors and not req_anchors.issubset(cand_tokens):
                        continue
                    score = len(req_tokens & cand_tokens) * 10
                    if base_model in v.lower():
                        score += 20
                    if score > best_score:
                        best_score = score
                        matched_val = v
            if matched_val:
                if matched_val != str(model_opt.get("currentValue") or ""):
                    ok_m, err_m = self._call_rpc(
                        "session/set_config_option",
                        {"sessionId": self.session_id, "configId": "model", "value": matched_val},
                        timeout=10.0,
                    )
                    if not ok_m:
                        append_chat_run_event(
                            self.run_rec,
                            "stderr",
                            {"text": f"[模型切换提示] 切换模型 '{model}' 失败 ({err_m})，已沿用当前模型。"},
                        )
            elif flat_models:
                append_chat_run_event(
                    self.run_rec,
                    "stderr",
                    {"text": f"[模型切换提示] 未能在当前 ACP 会话匹配模型 '{model}'，已沿用服务端默认模型。"},
                )

        if effort_suffix and thought_opt:
            flat_eff = _flatten_config_options(thought_opt.get("options"))
            aliases = {
                "xhigh": ("xhigh", "extra", "max"),
                "high": ("high",),
                "medium": ("medium",),
                "low": ("low",),
                "max": ("max", "extra"),
                "none": ("none", "off"),
            }.get(effort_suffix, (effort_suffix,))
            matched_eff = ""
            for opt in flat_eff:
                v, n = str(opt.get("value") or "").lower(), str(opt.get("name") or "").lower()
                if any(a == v or a == n or a in v for a in aliases):
                    matched_eff = str(opt.get("value") or "")
                    break
            if matched_eff and matched_eff != str(thought_opt.get("currentValue") or ""):
                self._call_rpc(
                    "session/set_config_option",
                    {"sessionId": self.session_id, "configId": "thought_level", "value": matched_eff},
                    timeout=10.0,
                )

    def run(
        self,
        prompt_text: str,
        cli_conv_id: str,
        bridge_prompt_if_new: str,
        mode: str,
        model: str,
    ) -> dict[str, Any]:
        cmd = [self.agy_path, "acp"]
        if self.skip_permissions:
            cmd.append("--dangerously-skip-permissions")

        self.proc = subprocess.Popen(
            cmd,
            cwd=str(self.cwd),
            env=self.env,
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            encoding="utf-8",
            errors="replace",
            bufsize=1,
            **spawn_process_group_kwargs(),
        )
        register_active_run(self.run_id, proc=self.proc, cancel_fn=self.cancel)

        def _pump_stderr() -> None:
            assert self.proc is not None and self.proc.stderr is not None
            for line in self.proc.stderr:
                clean = line.rstrip("\r\n")
                if clean:
                    self.stderr_lines.append(clean)

        t_out = threading.Thread(target=self._read_stdout_loop, daemon=True, name=f"acp-out-{self.run_id[:6]}")
        t_err = threading.Thread(target=_pump_stderr, daemon=True, name=f"acp-err-{self.run_id[:6]}")
        t_out.start()
        t_err.start()

        try:
            ok_init, init_res = self._call_rpc(
                "initialize",
                {
                    "protocolVersion": 1,
                    "clientCapabilities": {
                        "elicitation": {
                            "form": {},
                        },
                    },
                    "clientInfo": {"name": "agy-pocket", "title": "AGY Pocket", "version": "5.1.0"},
                },
                timeout=20.0,
            )
            if not ok_init:
                return {"fallback": True, "error": f"ACP initialize 失败: {init_res}"}

            session_res: dict[str, Any] = {}
            used_existing = False
            if cli_conv_id:
                ok_res, res_data = self._call_rpc(
                    "session/resume",
                    {"sessionId": cli_conv_id, "cwd": str(self.cwd), "mcpServers": []},
                    timeout=20.0,
                )
                if ok_res and isinstance(res_data, dict):
                    self.session_id = str(res_data.get("sessionId") or cli_conv_id)
                    session_res = res_data
                    used_existing = True
                else:
                    self._replaying_history = True
                    ok_load, load_data = self._call_rpc(
                        "session/load",
                        {"sessionId": cli_conv_id, "cwd": str(self.cwd), "mcpServers": []},
                        timeout=25.0,
                    )
                    self._replaying_history = False
                    if ok_load and isinstance(load_data, dict):
                        self.session_id = str(load_data.get("sessionId") or cli_conv_id)
                        session_res = load_data
                        used_existing = True

            if not used_existing:
                ok_new, new_data = self._call_rpc(
                    "session/new",
                    {"cwd": str(self.cwd), "mcpServers": []},
                    timeout=20.0,
                )
                if not ok_new or not isinstance(new_data, dict):
                    return {"fallback": True, "error": f"ACP session/new 失败: {new_data}"}
                self.session_id = str(new_data.get("sessionId") or "")
                session_res = new_data

            if self.session_id:
                if callable(self.on_session_id):
                    try:
                        self.on_session_id(self.session_id)
                    except Exception:
                        pass
                append_chat_run_event(
                    self.run_rec,
                    "agy",
                    {"event": "init", "conversation_id": self.session_id, "init": {"cwd": str(self.cwd), "engine": "acp"}},
                )

            self._apply_mode_and_model(session_res, mode=mode, model=model)
            final_prompt = prompt_text if used_existing else (bridge_prompt_if_new or prompt_text)

            ok_prompt, prompt_res = self._call_rpc(
                "session/prompt",
                {"sessionId": self.session_id, "prompt": [{"type": "text", "text": final_prompt}]},
                timeout=1800.0,
            )
            self._flush_title_filter()
            full_text = "".join(self.response_chunks).strip()
            if not ok_prompt:
                if self._cancelled:
                    return {
                        "fallback": False, "exit_code": 130, "status": "CANCELLED",
                        "conversation_id": self.session_id, "response": full_text,
                        "tools": self.captured_tools, "extracted_title": self.extracted_title,
                        "stderr_lines": self.stderr_lines,
                    }
                if not full_text and not self.captured_tools:
                    return {"fallback": True, "error": f"ACP session/prompt 失败: {prompt_res}"}
                self.stderr_lines.append(str(prompt_res))
                return {
                    "fallback": False, "exit_code": 1, "status": "ERROR",
                    "conversation_id": self.session_id, "response": full_text,
                    "tools": self.captured_tools, "extracted_title": self.extracted_title,
                    "stderr_lines": self.stderr_lines,
                }

            stop_reason = str((prompt_res or {}).get("stopReason") or "end_turn") if isinstance(prompt_res, dict) else "end_turn"
            status = "CANCELLED" if (self._cancelled or stop_reason == "cancelled") else "SUCCESS"
            exit_code = 130 if status == "CANCELLED" else 0
            append_chat_run_event(
                self.run_rec,
                "agy",
                {
                    "event": "result",
                    "result": {
                        "conversation_id": self.session_id,
                        "status": status,
                        "response": full_text,
                        "stop_reason": stop_reason,
                        "duration_seconds": round(max(0.0, time.time() - self._started_at), 2),
                        **({"usage": {"total_tokens": self._last_used_tokens}} if self._last_used_tokens > 0 else {}),
                    },
                },
            )
            return {
                "fallback": False, "exit_code": exit_code, "status": status,
                "conversation_id": self.session_id, "response": full_text,
                "tools": self.captured_tools, "extracted_title": self.extracted_title,
                "stderr_lines": self.stderr_lines,
            }
        finally:
            cancel_permissions_for_run(self.run_id)
            cancel_elicitations_for_run(self.run_id)
            if self.proc is not None and self.proc.stdin is not None:
                try:
                    self.proc.stdin.close()
                except Exception:
                    pass
            terminate_process_tree(self.proc, timeout=2.0)
            t_out.join(timeout=1.0)
            t_err.join(timeout=1.0)

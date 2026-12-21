from __future__ import annotations

import json
import platform
import secrets
import subprocess
import threading
import time
from pathlib import Path
from typing import Any, Callable

from .accounts import check_acp_supported, get_active_cli_app_dir, get_agy_env, resolve_agy_binary
from .acp_engine import AcpTurnRunner
from .config import get_config, spawn_process_group_kwargs, terminate_process_tree
from .conversations import (
    AUTO_TITLE_PROMPT_SUFFIX,
    MIXED_PROMPT_PREFIX,
    PLAN_MODE_PROMPT_PREFIX,
    TitleTagStreamFilter,
    append_cloud_handoff_markdown,
    clean_prompt_for_preview,
    extract_and_strip_auto_title,
    fallback_derive_title,
    is_boilerplate_prompt,
    is_default_branch_placeholder,
    load_all_conversations,
    load_branch_context_messages,
    load_branches_index,
    load_conversation_messages,
    save_branch_context_messages,
    upsert_branch_record,
    upsert_conversation,
)
from .runs import (
    CHAT_RUNS,
    CHAT_RUNS_LOCK,
    append_chat_run_event,
    cancel_elicitations_for_run,
    cancel_permissions_for_run,
    prune_old_chat_runs,
    register_active_run,
    unregister_active_run,
)
from .workspace import create_git_checkpoint, safe_project_path

_AUDIO_EXTS = (".m4a", ".mp3", ".wav", ".ogg", ".aac", ".opus", ".flac", ".webm")


def _run_headless_fallback(
    agy_path: str,
    cwd: Path,
    env: dict[str, str],
    run_rec: dict[str, Any],
    effective_prompt: str,
    cli_conv_id: str,
    model: str,
    mode: str,
    skip_permissions: bool,
    need_auto_title: bool,
    title_filter: TitleTagStreamFilter | None,
    on_session_id: Callable[[str], None] | None = None,
) -> dict[str, Any]:
    """Fallback single-turn runner via `agy -p --output-format stream-json` for legacy CLI versions."""
    run_id = str(run_rec["run_id"])
    cmd = [agy_path, "-p", effective_prompt, "--output-format", "stream-json"]
    if cli_conv_id:
        cmd.extend(["--conversation", cli_conv_id])
    if model and model != "default":
        cmd.extend(["--model", model])
    if skip_permissions:
        cmd.append("--dangerously-skip-permissions")
    elif mode == "plan":
        cmd.extend(["--mode", "auto"])
    elif mode in ("auto", "accept-edits"):
        cmd.extend(["--mode", mode])

    captured_conv_id, captured_response, captured_status, extracted_title = cli_conv_id, "", "SUCCESS", ""
    captured_tools: list[str] = []
    stderr_lines: list[str] = []

    def _flush() -> None:
        nonlocal extracted_title
        if not title_filter:
            return
        flushed = title_filter.flush()
        extracted_title = title_filter.extracted_title or extracted_title
        if flushed:
            append_chat_run_event(run_rec, "agy", {"event": "step_update", "step_update": {"step_type": "agent_response", "text_delta": flushed}})

    proc = subprocess.Popen(
        cmd, cwd=str(cwd), env=env, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
        text=True, encoding="utf-8", errors="replace", bufsize=1, **spawn_process_group_kwargs(),
    )
    register_active_run(run_id, proc=proc)

    def _pump_err() -> None:
        assert proc.stderr is not None
        for line in proc.stderr:
            if clean := line.rstrip("\r\n"):
                stderr_lines.append(clean)
                append_chat_run_event(run_rec, "stderr", {"text": clean})

    t_err = threading.Thread(target=_pump_err, daemon=True)
    t_err.start()
    try:
        assert proc.stdout is not None
        for raw in proc.stdout:
            if not (line := raw.strip()):
                continue
            try:
                ev = json.loads(line)
            except json.JSONDecodeError:
                append_chat_run_event(run_rec, "raw", {"text": line})
                continue
            ev_type = ev.get("event", "")
            if ev_type == "init":
                captured_conv_id = ev.get("conversation_id") or (ev.get("init") or {}).get("conversation_id") or captured_conv_id
                if captured_conv_id and callable(on_session_id):
                    try:
                        on_session_id(captured_conv_id)
                    except Exception:
                        pass
            elif ev_type == "step_update":
                su = ev.get("step_update") or {}
                captured_conv_id = su.get("conversation_id") or captured_conv_id
                if su.get("step_type") == "agent_response" and title_filter is not None:
                    if raw_d := su.get("text_delta") or "":
                        safe_d = title_filter.feed(raw_d)
                        extracted_title = title_filter.extracted_title or extracted_title
                        su["text_delta"] = safe_d
                        if not safe_d:
                            continue
                else:
                    _flush()
                if su.get("step_type") == "tool" and su.get("state") == "DONE":
                    tname = su.get("tool_name") or "tool"
                    tparams = (su.get("tool_info") or {}).get("parameters") or {}
                    detail = tparams.get("Path") or tparams.get("CommandLine") or ""
                    captured_tools.append(f"{tname}: {str(detail)[:70]}" if detail else str(tname))
            elif ev_type == "result":
                _flush()
                res_obj = ev.get("result") or {}
                captured_conv_id = res_obj.get("conversation_id") or captured_conv_id
                raw_resp = res_obj.get("response") or ""
                if need_auto_title or "<!--" in raw_resp:
                    clean_resp, res_t = extract_and_strip_auto_title(raw_resp)
                    extracted_title = res_t or extracted_title
                    res_obj["response"] = clean_resp
                    captured_response = clean_resp
                else:
                    captured_response = raw_resp
                captured_status = res_obj.get("status") or "SUCCESS"
            append_chat_run_event(run_rec, "agy", ev)

        _flush()
        t_err.join(timeout=2)
        return {
            "exit_code": proc.wait(), "status": captured_status, "conversation_id": captured_conv_id,
            "response": captured_response, "tools": captured_tools, "extracted_title": extracted_title,
            "stderr_lines": stderr_lines,
        }
    finally:
        terminate_process_tree(proc, timeout=3.0)


def prepare_and_launch_chat_run(body: dict[str, Any]) -> tuple[int, dict[str, Any] | None, dict[str, Any] | None]:
    """Validate chat request, prepare attachments/checkpoints/context bridge, and spawn background worker."""
    cfg = get_config()
    raw_user_prompt = (body.get("prompt") or "").strip()
    if is_boilerplate_prompt(raw_user_prompt):
        raw_user_prompt = ""
    prompt = raw_user_prompt
    project_name = (body.get("project") or "").strip()
    conversation_id = (body.get("conversation_id") or "").strip()
    model = (body.get("model") or "").strip()
    mode = (body.get("mode") or cfg.default_mode or "auto").strip()
    raw_skip = body.get("skip_permissions")
    skip_permissions = cfg.default_skip_permissions if raw_skip is None else bool(raw_skip)

    attachments = body.get("attachments") or []
    att_list = [str(p).strip() for p in attachments[:5] if str(p).strip()] if isinstance(attachments, list) else []
    if not prompt and not att_list:
        return 400, {"error": "prompt 不能为空"}, None

    has_any_att = bool(att_list)
    has_audio_att = any(p.lower().endswith(_AUDIO_EXTS) for p in att_list)
    has_non_audio_att = any(not p.lower().endswith(_AUDIO_EXTS) for p in att_list)
    if att_list:
        att_lines = "\n".join(f"- {p}" for p in att_list)
        if has_audio_att and has_non_audio_att:
            base_q = prompt or "请先查看/分析附带的图片或文件，并直接收听这段语音，严格按我在语音里说的要求回答或执行。"
            prompt = f"{MIXED_PROMPT_PREFIX}（图片/文档/代码等），请先用读取文件工具全部读取/收听以下所有附件内容再响应：\n{att_lines}\n\n补充文字说明：\n{base_q}"
        elif has_audio_att:
            base_q = prompt or "请直接收听这段语音，并严格按我在语音里说的要求回答或执行。"
            prompt = f"用户通过手机录制并上传了以下语音附件，请先直接读取/收听音频文件内容再响应：\n{att_lines}\n\n补充文字说明：\n{base_q}"
        else:
            base_q = prompt or "请查看并分析这个附件的内容。"
            prompt = f"用户通过手机上传了以下附件（可能是图片、文档、代码或音频），请先用读取文件工具查看/分析附件内容再回答：\n{att_lines}\n\n用户问题：\n{base_q}"

    if project_name:
        try:
            cand = safe_project_path(project_name)
            cwd = cand if cand.exists() else cfg.workspace_root
        except ValueError as e:
            return 400, {"error": str(e)}, None
    else:
        cwd = cfg.workspace_root

    agy_path = resolve_agy_binary()
    if not agy_path:
        return 500, {"error": "服务器未检测到 agy CLI，请先安装并登录"}, None

    cli_conv_id, bridge_prompt, parent_for_branch = conversation_id, "", ""
    inherited_parent_id, inherited_title = "", ""
    branch_record = next((b for b in load_branches_index() if b.get("conversation_id") == conversation_id), None)
    need_auto_title = False
    active_cli_dir = get_active_cli_app_dir()

    def _build_bridge(msgs: list[dict[str, Any]], header: str) -> str:
        lines = [
            f"- **{'用户' if m.get('is_user') else 'AI'}**：{txt}"
            for m in msgs[-8:]
            if not str(m.get("id", "")).startswith("fork-") and (txt := str(m.get("text") or "").strip()[:450])
        ]
        return f"{header}\n" + "\n".join(lines) + f"\n\n请基于以上上下文继续回答我的新消息：\n{prompt}" if lines else prompt

    if branch_record:
        need_auto_title = bool(branch_record.get("auto_title")) or (
            "auto_title" not in branch_record and is_default_branch_placeholder(str(branch_record.get("title") or ""))
        )
        parent_for_branch = str(branch_record.get("parent_conversation_id") or "")
        saved_cli = str(branch_record.get("cli_conversation_id") or "")
        if saved_cli and (active_cli_dir / "brain" / saved_cli).exists():
            cli_conv_id = saved_cli
        else:
            cli_conv_id = ""
            branch_msgs = load_branch_context_messages(conversation_id)
            if branch_msgs:
                bridge_prompt = _build_bridge(branch_msgs, "这是从原对话分叉出来的独立会话，以下是之前的上下文摘要：")
            elif parent_for_branch:
                # Clean Desktop-style sub-branch: zero duplicated messages stored on disk;
                # dynamically pull parent's recent turns on the fly for the very first prompt!
                _, parent_hist = load_conversation_messages(parent_for_branch, max_messages=10)
                if parent_hist:
                    bridge_prompt = _build_bridge(parent_hist, "这是从主对话开启的子分支对话（旁支探索），以下是主对话最近的上下文摘要：")
    elif conversation_id:
        if not (active_cli_dir / "brain" / conversation_id).exists():
            # Preserve parent relationship & title when bridging a Desktop-synced conversation or Desktop branch!
            orig_meta = next((c for c in load_all_conversations() if c.get("conversation_id") == conversation_id), None)
            if orig_meta:
                inherited_parent_id = str(orig_meta.get("parent_conversation_id") or "")
                inherited_title = str(orig_meta.get("title") or "").strip()
            _, hist_msgs = load_conversation_messages(conversation_id, max_messages=10)
            cli_conv_id = ""
            if not inherited_title or is_boilerplate_prompt(inherited_title):
                need_auto_title = True
            if hist_msgs:
                bridge_prompt = _build_bridge(hist_msgs, "这是我从电脑端/其他账号同步过来的既有对话，以下是最近的聊天记录摘要：")
    else:
        need_auto_title = True

    def _decorate(p: str) -> str:
        out = f"{PLAN_MODE_PROMPT_PREFIX}{p}" if mode == "plan" else p
        return f"{out}{AUTO_TITLE_PROMPT_SUFFIX}" if need_auto_title else out

    effective_prompt, direct_prompt = _decorate(bridge_prompt or prompt), _decorate(prompt)
    ckpt = create_git_checkpoint(cwd) if (mode != "plan" and project_name and cwd != cfg.workspace_root and (cwd / ".git").exists()) else {}
    ckpt_ref, ckpt_kind = ckpt.get("ref", ""), ckpt.get("kind", "")

    use_acp = cfg.prefer_acp and check_acp_supported(agy_path)
    run_id = secrets.token_hex(8)
    prune_old_chat_runs()
    run_rec: dict[str, Any] = {
        "run_id": run_id, "conversation_id": conversation_id, "project": project_name or "(workspace)",
        "cond": threading.Condition(), "events": [], "next_seq": 1, "done": False,
        "created_at": time.time(), "finished_at": 0.0,
        "pending_permission": None, "pending_elicitation": None,
    }
    append_chat_run_event(run_rec, "run_started", {
        "run_id": run_id, "project": project_name or "(workspace)", "engine": "acp" if use_acp else "headless",
        "mode": mode or "auto", "plan_soft_guard": bool(mode == "plan" and skip_permissions),
        "checkpoint_ref": ckpt_ref, "checkpoint_kind": ckpt_kind, "checkpoint_project": project_name if ckpt_ref else "",
    })
    with CHAT_RUNS_LOCK:
        CHAT_RUNS[run_id] = run_rec

    def _worker() -> None:
        env = get_agy_env()
        title_filter = TitleTagStreamFilter() if need_auto_title else None

        def _bind_branch_cli_session(new_cli_id: str) -> None:
            """Immediately record session_id for live run reattachment and branch deduplication."""
            if not new_cli_id:
                return
            if branch_record:
                if new_cli_id != branch_record.get("cli_conversation_id"):
                    branch_record["cli_conversation_id"] = new_cli_id
                    upsert_branch_record({
                        "conversation_id": conversation_id,
                        "cli_conversation_id": new_cli_id,
                    })
            else:
                run_rec["conversation_id"] = new_cli_id

        try:
            outcome: dict[str, Any] | None = None
            if use_acp:
                runner = AcpTurnRunner(
                    agy_path=agy_path, cwd=cwd, env=env, run_rec=run_rec,
                    skip_permissions=skip_permissions, title_filter=title_filter,
                    on_session_id=_bind_branch_cli_session,
                )
                acp_res = runner.run(prompt_text=direct_prompt, cli_conv_id=cli_conv_id, bridge_prompt_if_new=effective_prompt, mode=mode, model=model)
                if not acp_res.get("fallback"):
                    outcome = acp_res
                else:
                    append_chat_run_event(run_rec, "stderr", {"text": f"[ACP 回退提示] {acp_res.get('error', '')}，自动切换标准模式..."})
                    title_filter = TitleTagStreamFilter() if need_auto_title else None

            if outcome is None:
                outcome = _run_headless_fallback(
                    agy_path=agy_path, cwd=cwd, env=env, run_rec=run_rec,
                    effective_prompt=effective_prompt, cli_conv_id=cli_conv_id,
                    model=model, mode=mode, skip_permissions=skip_permissions,
                    need_auto_title=need_auto_title, title_filter=title_filter,
                    on_session_id=_bind_branch_cli_session,
                )

            exit_code = int(outcome.get("exit_code", 0))
            captured_conv_id = str(outcome.get("conversation_id") or conversation_id)
            captured_response = str(outcome.get("response") or "")
            captured_status = str(outcome.get("status") or "SUCCESS")
            captured_tools = list(outcome.get("tools") or [])
            extracted_title = str(outcome.get("extracted_title") or "")
            stderr_lines = list(outcome.get("stderr_lines") or [])

            preview_prompt = clean_prompt_for_preview(prompt, raw_user_prompt, has_audio_att, has_any_att, has_non_audio_att)
            resolved_title = (
                extracted_title or fallback_derive_title(raw_user_prompt, captured_response)
                if (need_auto_title and exit_code == 0 and (extracted_title or captured_response))
                else ""
            )

            if branch_record:
                now_ms = int(time.time() * 1000)
                existing_bmsgs = load_branch_context_messages(conversation_id)
                b_user: dict[str, Any] = {
                    "id": f"bu-{now_ms}", "is_user": True, "text": raw_user_prompt if has_any_att else prompt,
                    "tools": [], "meta": "", "timestamp": now_ms,
                }
                if att_list:
                    b_user["attachments"] = [{"name": p.replace("\\", "/").rsplit("/", 1)[-1] or p, "path": p} for p in att_list]
                existing_bmsgs.append(b_user)
                if captured_response:
                    existing_bmsgs.append({"id": f"ba-{now_ms}", "is_user": False, "text": captured_response, "tools": [], "meta": model, "timestamp": now_ms})
                save_branch_context_messages(
                    conversation_id,
                    parent_for_branch,
                    existing_bmsgs,
                    cli_conversation_id=captured_conv_id or str(branch_record.get("cli_conversation_id") or ""),
                    title=resolved_title or str(branch_record.get("title") or ""),
                    project=project_name or str(branch_record.get("project") or "(workspace)"),
                )
                b_upd: dict[str, Any] = {
                    "conversation_id": conversation_id,
                    "cli_conversation_id": captured_conv_id or branch_record.get("cli_conversation_id", ""),
                    "last_prompt": preview_prompt[:80], "last_response": captured_response[:120],
                    "updated_at": now_ms, "turns": int(branch_record.get("turns", 1)) + 1,
                }
                if resolved_title:
                    b_upd.update(title=resolved_title, auto_title=False)
                upsert_branch_record(b_upd)
                captured_conv_id = conversation_id
            elif captured_conv_id:
                upsert_conversation(
                    conversation_id=captured_conv_id, project=project_name or "(workspace)",
                    last_prompt=preview_prompt, last_response=captured_response, model=model,
                    status=captured_status if exit_code == 0 else "ERROR",
                    title=resolved_title or inherited_title,
                    parent_conversation_id=inherited_parent_id,
                )
            if captured_conv_id and platform.system() != "Windows":
                append_cloud_handoff_markdown(
                    project=project_name or "(workspace)", conversation_id=captured_conv_id,
                    prompt=preview_prompt, response=captured_response, tools_used=captured_tools, model=model,
                )

            append_chat_run_event(run_rec, "done", {
                "run_id": run_id, "exit_code": exit_code, "conversation_id": captured_conv_id,
                "title": resolved_title, "stderr_summary": "\n".join(stderr_lines[-5:]),
                "checkpoint_ref": ckpt_ref, "checkpoint_kind": ckpt_kind, "checkpoint_project": project_name if ckpt_ref else "",
            })
        except Exception as e:
            append_chat_run_event(run_rec, "error", {"message": str(e)})
        finally:
            unregister_active_run(run_id)
            cancel_permissions_for_run(run_id)
            cancel_elicitations_for_run(run_id)
            cond: threading.Condition = run_rec["cond"]
            with cond:
                run_rec["done"] = True
                run_rec["finished_at"] = time.time()
                cond.notify_all()

    threading.Thread(target=_worker, daemon=True, name=f"agy-run-{run_id[:6]}").start()
    return 200, None, run_rec

#!/usr/bin/env python3
"""
Incremental, lock-safe exporter for Windows Antigravity Desktop conversations AND side-branch conversations.
Writes a compact read-only mirror into <workspace>/.agy-sync/desktop_mirror
so Syncthing automatically syncs all Desktop main + branch conversations to your Linux server.
Never touches any Git repository!
"""

from __future__ import annotations

import argparse
import datetime
import json
import os
import pathlib
import shutil
import sqlite3
import time
from typing import Iterator


def _iter_proto_fields(data: bytes) -> Iterator[tuple[int, int, int | bytes]]:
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


def extract_branch_titles_from_raw(raw: bytes | None) -> dict[str, str]:
    """Extract Antigravity Desktop side-branch titles from raw_summary protobuf (field 15 -> repeated field 18)."""
    titles: dict[str, str] = {}
    if not raw:
        return titles
    try:
        for f, wt, val in _iter_proto_fields(bytes(raw)):
            if f == 15 and wt == 2 and isinstance(val, (bytes, bytearray)):
                for sf, swt, sval in _iter_proto_fields(val):
                    if sf == 18 and swt == 2 and isinstance(sval, (bytes, bytearray)):
                        bid = ""
                        btitle = ""
                        for bf, bwt, bval in _iter_proto_fields(sval):
                            if bf == 1 and bwt == 2 and isinstance(bval, (bytes, bytearray)):
                                bid = bval.decode("utf-8", errors="ignore").strip()
                            elif bf == 2 and bwt == 2 and isinstance(bval, (bytes, bytearray)):
                                btitle = bval.decode("utf-8", errors="ignore").strip()
                        if bid:
                            titles[bid] = btitle
    except Exception:
        pass
    return titles


def export_mirror(workspace_root: pathlib.Path, force: bool = False) -> tuple[bool, int, int, int]:
    desktop_dir = pathlib.Path.home() / ".gemini" / "antigravity"
    src_db = desktop_dir / "conversation_summaries.db"
    if not src_db.exists():
        return False, 0, 0, 0

    mirror_dir = workspace_root / ".agy-sync" / "desktop_mirror"
    mirror_dir.mkdir(parents=True, exist_ok=True)
    state_file = mirror_dir / ".export_state.json"

    # Compute latest mtime across db and wal
    latest_mtime = src_db.stat().st_mtime
    wal = desktop_dir / "conversation_summaries.db-wal"
    if wal.exists():
        latest_mtime = max(latest_mtime, wal.stat().st_mtime)

    prev_mtime = 0.0
    if state_file.exists() and not force:
        try:
            prev_mtime = float(json.loads(state_file.read_text(encoding="utf-8")).get("db_mtime", 0.0))
        except Exception:
            prev_mtime = 0.0

    dst_db = mirror_dir / "conversation_summaries.db"
    tmp_db = mirror_dir / "conversation_summaries.db.tmp"
    brain_src = desktop_dir / "brain"

    src_conn = sqlite3.connect(f"file:{src_db.as_posix()}?mode=ro", uri=True, timeout=5.0)
    try:
        cols = {r[1] for r in src_conn.execute("PRAGMA table_info(conversation_summaries)").fetchall()}
        has_raw = "raw_summary" in cols
        if has_raw:
            raw_rows = src_conn.execute(
                """
                SELECT conversation_id, title, preview, step_count, last_modified_time,
                       workspace_uris, status, source, project_id, parent_conversation_id, killed, raw_summary
                FROM conversation_summaries
                WHERE (agent_name = '' OR agent_name IS NULL)
                  AND (title != '' OR preview != '')
                  AND (killed = 0 OR killed IS NULL)
                """
            ).fetchall()
        else:
            raw_rows = [
                (*r, None)
                for r in src_conn.execute(
                    """
                    SELECT conversation_id, title, preview, step_count, last_modified_time,
                           workspace_uris, status, source, project_id, parent_conversation_id, killed
                    FROM conversation_summaries
                    WHERE (agent_name = '' OR agent_name IS NULL)
                      AND (title != '' OR preview != '')
                      AND (killed = 0 OR killed IS NULL)
                    """
                ).fetchall()
            ]

        branch_titles: dict[str, str] = {}
        parent_map: dict[str, tuple] = {}
        export_rows: list[tuple] = []
        existing_ids: set[str] = set()

        for r in raw_rows:
            cid = str(r[0] or "")
            if not cid:
                continue
            existing_ids.add(cid)
            base_tuple = r[:11]
            parent_map[cid] = base_tuple
            export_rows.append(base_tuple)
            if r[11]:
                branch_titles.update(extract_branch_titles_from_raw(r[11]))

        # Also extract ALL Desktop side-branch conversations from `conversation_parents`!
        branch_count = 0
        try:
            cp_rows = src_conn.execute("SELECT conversation_id, parent_id FROM conversation_parents").fetchall()
        except Exception:
            cp_rows = []

        for bid, pid in cp_rows:
            bid_s = str(bid or "")
            pid_s = str(pid or "")
            if not bid_s or not pid_s or bid_s in existing_ids:
                continue
            parent_row = parent_map.get(pid_s)
            if parent_row is None:
                continue
            existing_ids.add(bid_s)
            btitle = branch_titles.get(bid_s) or f"分支对话 ({bid_s[:6]})"
            # Determine branch modified time & line count from transcript if present
            bmtime = parent_row[4]
            bsteps = 4
            t_path = brain_src / bid_s / ".system_generated" / "logs" / "transcript.jsonl"
            if t_path.is_file():
                try:
                    st = t_path.stat()
                    bmtime = datetime.datetime.fromtimestamp(st.st_mtime, tz=datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
                    bsteps = max(2, sum(1 for _ in t_path.open("rb")))
                except Exception:
                    pass
            export_rows.append(
                (
                    bid_s,
                    btitle,
                    f"分支自 {parent_row[1]}",
                    bsteps,
                    bmtime,
                    parent_row[5],  # inherit parent workspace_uris!
                    "IDLE",
                    "desktop_branch",
                    parent_row[8],
                    pid_s,  # parent_conversation_id!
                    0,
                )
            )
            branch_count += 1
    finally:
        src_conn.close()

    valid_ids = {str(r[0]) for r in export_rows if r[0]}
    db_updated = force or (latest_mtime > prev_mtime) or (not dst_db.exists())
    if db_updated:
        if tmp_db.exists():
            tmp_db.unlink()
        dst_conn = sqlite3.connect(str(tmp_db))
        try:
            dst_conn.execute(
                """
                CREATE TABLE conversation_summaries (
                    conversation_id TEXT PRIMARY KEY,
                    title TEXT NOT NULL DEFAULT '',
                    preview TEXT NOT NULL DEFAULT '',
                    step_count INTEGER NOT NULL DEFAULT 0,
                    last_modified_time TEXT NOT NULL DEFAULT '',
                    workspace_uris TEXT NOT NULL DEFAULT '',
                    status TEXT NOT NULL DEFAULT '',
                    source TEXT NOT NULL DEFAULT '',
                    project_id TEXT NOT NULL DEFAULT '',
                    parent_conversation_id TEXT NOT NULL DEFAULT '',
                    killed INTEGER NOT NULL DEFAULT 0
                )
                """
            )
            dst_conn.executemany(
                "INSERT OR REPLACE INTO conversation_summaries VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                export_rows,
            )
            dst_conn.commit()
        finally:
            dst_conn.close()
        os.replace(tmp_db, dst_db)

    # Incrementally mirror only changed transcript.jsonl files (main + ALL side branches!)
    brain_dst = mirror_dir / "brain"
    copied_transcripts = 0
    if brain_src.exists():
        for cid in valid_ids:
            src_t = brain_src / cid / ".system_generated" / "logs" / "transcript.jsonl"
            if not src_t.is_file():
                continue
            dst_t = brain_dst / cid / ".system_generated" / "logs" / "transcript.jsonl"
            if force or (not dst_t.exists()) or (src_t.stat().st_mtime > dst_t.stat().st_mtime + 0.5) or (src_t.stat().st_size != dst_t.stat().st_size):
                dst_t.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(src_t, dst_t)
                copied_transcripts += 1

    if db_updated or copied_transcripts > 0:
        state_file.write_text(
            json.dumps(
                {
                    "db_mtime": latest_mtime,
                    "exported_at": int(time.time() * 1000),
                    "conversation_count": len(export_rows),
                    "branch_count": branch_count,
                    "copied_transcripts": copied_transcripts,
                },
                indent=2,
            ),
            encoding="utf-8",
        )
    return (db_updated or copied_transcripts > 0), len(export_rows), branch_count, copied_transcripts


def main() -> None:
    parser = argparse.ArgumentParser(description="导出 Antigravity 桌面端主对话与分支对话只读镜像供 Syncthing 自动同步")
    parser.add_argument("--workspace", default=os.environ.get("AGY_WORKSPACE_ROOT", str(pathlib.Path.home() / "projects")))
    parser.add_argument("--force", action="store_true")
    args = parser.parse_args()

    changed, convs, branches, copied = export_mirror(pathlib.Path(args.workspace), force=args.force)
    if changed:
        print(f"镜像已更新：共 {convs} 条对话（含 {branches} 条桌面端分支），本次同步 {copied} 份聊天记录 -> {args.workspace}\\.agy-sync\\desktop_mirror")
    else:
        print(f"无新变化（已同步 {convs} 条对话，含 {branches} 条桌面端分支）")


if __name__ == "__main__":
    main()

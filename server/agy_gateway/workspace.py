from __future__ import annotations

import mimetypes
import os
import re
import subprocess
import time
from pathlib import Path
from typing import Any
from urllib.parse import unquote, urlparse

from .accounts import iter_cli_app_dirs
from .config import get_config

_WIN_DRIVE_RE = re.compile(r"^[A-Za-z]:/")
_LINE_SUFFIX_RE = re.compile(r"^(.*?):(\d+(?:-\d+|:\d+)?)$")
_WORKSPACE_MARKERS = ("/projects/", "/antigravityprojects/")

IGNORE_DIRS = {".git", "node_modules", "build", ".gradle", "__pycache__", ".idea", ".vscode", "obj_dir"}

_EXTRA_MIME_TYPES: dict[str, str] = {
    ".m4a": "audio/mp4", ".mp3": "audio/mpeg", ".wav": "audio/wav", ".ogg": "audio/ogg",
    ".opus": "audio/opus", ".aac": "audio/aac", ".flac": "audio/flac", ".webm": "audio/webm",
    ".jpg": "image/jpeg", ".jpeg": "image/jpeg", ".png": "image/png", ".webp": "image/webp",
    ".gif": "image/gif", ".bmp": "image/bmp", ".svg": "image/svg+xml",
    ".pdf": "application/pdf",
    ".ppt": "application/vnd.ms-powerpoint",
    ".pptx": "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    ".doc": "application/msword",
    ".docx": "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    ".xls": "application/vnd.ms-excel",
    ".xlsx": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    ".mp4": "video/mp4", ".mov": "video/quicktime", ".mkv": "video/x-matroska",
    ".zip": "application/zip", ".tar": "application/x-tar", ".gz": "application/gzip",
    ".md": "text/markdown; charset=utf-8", ".txt": "text/plain; charset=utf-8",
    ".json": "application/json; charset=utf-8", ".csv": "text/csv; charset=utf-8",
    ".apk": "application/vnd.android.package-archive",
}
_BLOCKED_NAMES = {"config.json", ".env", "id_rsa", "id_ed25519", "id_ecdsa", "authorized_keys"}
_BLOCKED_EXTS = {".pem", ".key", ".p12", ".pfx", ".jks", ".keystore"}
MAX_RAW_DOWNLOAD_BYTES = 50 * 1024 * 1024


def safe_project_path(project_name: str) -> Path:
    if not project_name or "/" in project_name or "\\" in project_name or project_name in (".", ".."):
        raise ValueError("非法的项目名称")
    ws = get_config().workspace_root
    target = (ws / project_name).resolve()
    try:
        target.relative_to(ws)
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


def is_sync_artifact_path(rel_path: str) -> bool:
    norm = (rel_path or "").replace("\\", "/").strip()
    if not norm:
        return False
    return (
        any(p in (".agy-sync", ".agy-pocket", ".stfolder") for p in norm.split("/"))
        or ".sync-conflict-" in norm
        or norm.endswith(".tmp")
    )


def inspect_project(project_dir: Path) -> dict[str, Any]:
    is_git = (project_dir / ".git").exists()
    branch, dirty_count = "", 0
    if is_git:
        rc, out, _ = run_git(project_dir, ["rev-parse", "--abbrev-ref", "HEAD"], timeout=5)
        if rc == 0:
            branch = out.strip()
        rc, out, _ = run_git(project_dir, ["status", "--porcelain"], timeout=5)
        if rc == 0:
            dirty_count = sum(1 for ln in out.splitlines() if ln.strip())

    hdl_count = 0
    try:
        for _, dirs, files in os.walk(project_dir):
            dirs[:] = [d for d in dirs if d not in (".git", "node_modules", "build", ".gradle", "__pycache__")]
            hdl_count += sum(1 for fn in files if fn.endswith((".v", ".sv", ".vh", ".svh")))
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


def list_directory_entries(project_dir: Path, rel_dir: str = "") -> tuple[str, list[dict[str, Any]]]:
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
        if child.name in IGNORE_DIRS:
            continue
        rel_path = child.relative_to(project_dir).as_posix()
        if child.is_dir():
            try:
                cnt = sum(1 for c in child.iterdir() if c.name not in IGNORE_DIRS)
            except Exception:
                cnt = 0
            folders.append({"name": child.name, "path": rel_path, "is_dir": True, "size": 0, "item_count": cnt})
        elif child.is_file():
            try:
                sz = child.stat().st_size
            except Exception:
                sz = 0
            files.append({"name": child.name, "path": rel_path, "is_dir": False, "size": sz, "item_count": 0})
    folders.sort(key=lambda x: x["name"].lower())
    files.sort(key=lambda x: x["name"].lower())
    return clean_rel, folders + files


def list_project_files(project_dir: Path, max_files: int = 300) -> list[dict[str, Any]]:
    result: list[dict[str, Any]] = []
    for root, dirs, files in os.walk(project_dir):
        dirs[:] = sorted(d for d in dirs if d not in IGNORE_DIRS)
        for fn in sorted(files):
            full = Path(root) / fn
            try:
                size = full.stat().st_size
            except Exception:
                size = 0
            result.append({"path": full.relative_to(project_dir).as_posix(), "size": size})
            if len(result) >= max_files:
                return result
    return result


def _is_windows_abs_path(posix_path: str) -> bool:
    return bool(_WIN_DRIVE_RE.match(posix_path))


def _strip_dot_slash(posix_path: str) -> str:
    s = posix_path
    while s.startswith("./"):
        s = s[2:]
    return s


def _normalize_requested_file_path(raw_path: str) -> str:
    s = (raw_path or "").strip().strip('"').strip("'")
    if not s:
        return ""
    if s.lower().startswith("file://"):
        parsed = urlparse(s.replace("\\", "/"))
        p = unquote(parsed.path or "")
        netloc = unquote(parsed.netloc or "")
        if re.match(r"^[A-Za-z]:$", netloc):
            p = f"{netloc}{p}"
        elif netloc and netloc.lower() != "localhost" and not p.startswith(f"/{netloc}"):
            p = f"/{netloc}{p}"
        if re.match(r"^/[A-Za-z]:/", p):
            p = p[1:]
        s = p
    else:
        s = s.split("#", 1)[0]
        s = unquote(s).replace("\\", "/")
    m = _LINE_SUFFIX_RE.match(s)
    if m and len(m.group(1)) > 2:
        s = m.group(1)
    s = s.strip()
    if s.startswith("~/"):
        try:
            s = Path(s).expanduser().as_posix()
        except Exception:
            pass
    return s


def _resolve_case_insensitive_under(root: Path, rel_posix: str) -> Path | None:
    rel_clean = _strip_dot_slash(rel_posix).lstrip("/")
    if not rel_clean:
        return None
    parts = [seg for seg in rel_clean.split("/") if seg and seg != "."]
    if not parts or any(seg == ".." for seg in parts) or len(parts) > 24:
        return None
    root_resolved = root.resolve()
    direct = root_resolved.joinpath(*parts)
    try:
        direct_resolved = direct.resolve()
        direct_resolved.relative_to(root_resolved)
        if direct_resolved.is_file():
            return direct_resolved
    except Exception:
        pass

    cur = root_resolved
    for idx, seg in enumerate(parts):
        nxt = cur / seg
        if nxt.exists():
            cur = nxt
            continue
        if not cur.is_dir():
            return None
        seg_lower = seg.lower()
        match: Path | None = None
        try:
            for child in cur.iterdir():
                if child.name.lower() == seg_lower:
                    match = child
                    break
        except Exception:
            return None
        if match is None:
            return None
        cur = match
        if idx < len(parts) - 1 and not cur.is_dir():
            return None
    try:
        resolved = cur.resolve()
        resolved.relative_to(root_resolved)
        return resolved if resolved.is_file() else None
    except Exception:
        return None


def _extract_workspace_subpaths(posix_clean: str, ws_root: Path) -> list[str]:
    candidates: list[str] = []
    seen: set[str] = set()

    def _add(sub: str) -> None:
        cleaned = _strip_dot_slash(sub).lstrip("/")
        if cleaned and cleaned not in seen:
            seen.add(cleaned)
            candidates.append(cleaned)

    lower = posix_clean.lower()
    markers: list[str] = []
    if ws_root.name:
        markers.append(f"/{ws_root.name.lower()}/")
    for m in _WORKSPACE_MARKERS:
        if m not in markers:
            markers.append(m)

    for marker in markers:
        start = 0
        while True:
            idx = lower.find(marker, start)
            if idx < 0:
                break
            _add(posix_clean[idx + len(marker) :])
            start = idx + 1

    parts = [seg for seg in posix_clean.split("/") if seg]
    if len(parts) >= 2 and ws_root.is_dir():
        proj_map: dict[str, str] = {}
        try:
            for child in ws_root.iterdir():
                if child.is_dir() and not child.name.startswith("."):
                    proj_map[child.name.lower()] = child.name
        except Exception:
            proj_map = {}
        for idx, seg in enumerate(parts[:-1]):
            actual = proj_map.get(seg.lower())
            if actual:
                _add("/".join([actual, *parts[idx + 1 :]]))
    return candidates


def resolve_project_file_smart(pdir: Path, rel: str) -> tuple[Path | None, str]:
    clean = _normalize_requested_file_path(rel)
    if not clean:
        return None, ""
    pdir_resolved = pdir.resolve()
    posix_clean = clean.replace("\\", "/")
    is_abs_like = Path(clean).is_absolute() or posix_clean.startswith("/") or _is_windows_abs_path(posix_clean)

    # 1. Native absolute path that already lives inside pdir
    if Path(clean).is_absolute():
        try:
            direct = Path(clean).resolve()
            rel_direct = direct.relative_to(pdir_resolved)
            if direct.is_file():
                return direct, rel_direct.as_posix()
        except Exception:
            pass

    # 2. Cross-platform workspace / project-prefix extraction
    try:
        ws_root = get_config().workspace_root.resolve()
    except RuntimeError:
        ws_root = pdir_resolved.parent.resolve()

    explicit_other_project = False
    pdir_name_lower = pdir_resolved.name.lower()
    for sub in _extract_workspace_subpaths(posix_clean, ws_root):
        sub_parts = sub.split("/", 1)
        if len(sub_parts) == 2:
            head, tail = sub_parts
            if head.lower() == pdir_name_lower:
                cand = _resolve_case_insensitive_under(pdir_resolved, tail)
                if cand is not None:
                    return cand, cand.relative_to(pdir_resolved).as_posix()
            elif (ws_root / head).is_dir():
                explicit_other_project = True

    if explicit_other_project:
        return None, ""

    # 3. Direct relative path inside pdir (also handles "<pdir.name>/<subpath>")
    rel_clean = _strip_dot_slash(posix_clean)
    if not is_abs_like:
        if rel_clean.lower().startswith(pdir_name_lower + "/"):
            stripped = rel_clean[len(pdir_resolved.name) + 1 :]
            cand = _resolve_case_insensitive_under(pdir_resolved, stripped)
            if cand is not None:
                return cand, cand.relative_to(pdir_resolved).as_posix()
        cand = _resolve_case_insensitive_under(pdir_resolved, rel_clean)
        if cand is not None:
            return cand, cand.relative_to(pdir_resolved).as_posix()

    # Reject path traversal outside pdir
    if any(seg == ".." for seg in rel_clean.split("/")):
        return None, ""

    # 4. Bounded walk inside pdir for suffix / basename matching
    search_targets: list[str] = []
    if not is_abs_like:
        search_targets.append(rel_clean.lstrip("/"))
    else:
        parts = [seg for seg in posix_clean.split("/") if seg and not re.match(r"^[A-Za-z]:$", seg)]
        if len(parts) >= 2:
            search_targets.append("/".join(parts[-2:]))

    checked = 0
    for root, dirs, files in os.walk(pdir_resolved):
        dirs[:] = sorted(d for d in dirs if d not in IGNORE_DIRS)
        for fn in sorted(files):
            checked += 1
            if checked > 2000:
                return None, ""
            full = Path(root) / fn
            rel_posix = full.relative_to(pdir_resolved).as_posix()
            for tgt in search_targets:
                if rel_posix == tgt or rel_posix.endswith("/" + tgt) or fn == tgt:
                    return full, rel_posix
    return None, ""


# ---------------------------------------------------------------------------
# Safe Binary File Download Resolution (/api/file/raw)
# ---------------------------------------------------------------------------
def guess_mime_type(path: Path) -> str:
    ext = path.suffix.lower()
    if ext in _EXTRA_MIME_TYPES:
        return _EXTRA_MIME_TYPES[ext]
    guessed, _ = mimetypes.guess_type(str(path))
    return guessed or "application/octet-stream"


def _iter_allowed_brain_roots() -> list[Path]:
    cfg = get_config()
    roots: list[Path] = []
    seen: set[str] = set()
    candidates = [
        cfg.desktop_mirror_dir / "brain",
        Path.home() / ".gemini" / "antigravity" / "brain",
        Path.home() / ".gemini" / "antigravity-cli" / "brain",
    ]
    try:
        for app_dir in iter_cli_app_dirs():
            candidates.append(app_dir / "brain")
    except Exception:
        pass
    for c in candidates:
        try:
            if c.is_dir():
                r = c.resolve()
                key = str(r)
                if key not in seen:
                    seen.add(key)
                    roots.append(r)
        except Exception:
            continue
    return roots


def _is_safe_download_target(candidate: Path) -> bool:
    cfg = get_config()
    try:
        resolved = candidate.resolve()
        if not resolved.is_file():
            return False
        name_lower = resolved.name.lower()
        if name_lower in _BLOCKED_NAMES or resolved.suffix.lower() in _BLOCKED_EXTS:
            return False
        parts_lower = [p.lower() for p in resolved.parts]
        if ".ssh" in parts_lower or (".git" in parts_lower and name_lower == "config"):
            return False
        allowed_roots = [
            cfg.workspace_root.resolve(),
            cfg.sync_dir.resolve(),
            cfg.uploads_dir.resolve(),
            *_iter_allowed_brain_roots(),
        ]
        for root in allowed_roots:
            try:
                resolved.relative_to(root)
                return True
            except ValueError:
                continue
        return False
    except Exception:
        return False


def _format_download_rel(resolved: Path, ws_root: Path) -> str:
    try:
        return resolved.relative_to(ws_root).as_posix()
    except ValueError:
        return resolved.name


def resolve_downloadable_file(raw_path: str, project_name: str = "") -> tuple[Path | None, str]:
    cfg = get_config()
    clean = _normalize_requested_file_path(raw_path)
    if not clean:
        return None, ""
    posix_clean = clean.replace("\\", "/")
    posix_lower = posix_clean.lower()
    ws_root = cfg.workspace_root.resolve()
    is_abs_like = Path(clean).is_absolute() or posix_clean.startswith("/") or _is_windows_abs_path(posix_clean)

    # 1. Direct native absolute path
    p_obj = Path(clean)
    if p_obj.is_absolute() and _is_safe_download_target(p_obj):
        resolved = p_obj.resolve()
        return resolved, _format_download_rel(resolved, ws_root)

    # 2. Cross-platform .agy-sync/uploads/, .agy-sync/, and .gemini/.../brain/ mappings
    if "/.agy-sync/uploads/" in posix_lower or posix_lower.startswith(".agy-sync/uploads/"):
        fname = posix_clean.rsplit("/", 1)[-1]
        cand = _resolve_case_insensitive_under(cfg.uploads_dir, fname)
        if cand is not None and _is_safe_download_target(cand):
            return cand, f".agy-sync/uploads/{cand.name}"

    sync_idx = posix_lower.find("/.agy-sync/")
    if sync_idx >= 0 or posix_lower.startswith(".agy-sync/"):
        sub = posix_clean[sync_idx + len("/.agy-sync/") :] if sync_idx >= 0 else posix_clean[len(".agy-sync/") :]
        cand = _resolve_case_insensitive_under(cfg.sync_dir, sub)
        if cand is not None and _is_safe_download_target(cand):
            return cand, _format_download_rel(cand, ws_root)

    if "/brain/" in posix_lower and ("/.gemini/" in posix_lower or "/desktop_mirror/" in posix_lower):
        brain_sub = posix_clean[posix_lower.find("/brain/") + len("/brain/") :].lstrip("/")
        for brain_root in _iter_allowed_brain_roots():
            cand = _resolve_case_insensitive_under(brain_root, brain_sub)
            if cand is not None and _is_safe_download_target(cand):
                return cand, cand.name

    # 3. Cross-platform workspace mapping (handles Windows D:/AntigravityProjects/... on Linux & vice versa)
    explicit_existing_project = False
    for sub in _extract_workspace_subpaths(posix_clean, ws_root):
        sub_head = sub.split("/", 1)[0]
        if sub_head and (ws_root / sub_head).is_dir():
            explicit_existing_project = True
        cand = _resolve_case_insensitive_under(ws_root, sub)
        if cand is not None and _is_safe_download_target(cand):
            return cand, _format_download_rel(cand, ws_root)

    # 4. Direct relative to workspace_root
    rel_clean = _strip_dot_slash(posix_clean).lstrip("/")
    if rel_clean and not _is_windows_abs_path(rel_clean):
        cand = _resolve_case_insensitive_under(ws_root, rel_clean)
        if cand is not None and _is_safe_download_target(cand):
            return cand, _format_download_rel(cand, ws_root)

    # 5. Active project smart lookup
    if project_name:
        try:
            pdir = safe_project_path(project_name)
            if pdir.is_dir():
                target, resolved_rel = resolve_project_file_smart(pdir, raw_path)
                if target is not None and _is_safe_download_target(target):
                    resolved = target.resolve()
                    return resolved, _format_download_rel(resolved, ws_root)
        except ValueError:
            pass

    # 6. Exact filename in uploads_dir
    base_name = rel_clean.rsplit("/", 1)[-1]
    if base_name and not re.match(r"^[A-Za-z]:$", base_name):
        up_cand = _resolve_case_insensitive_under(cfg.uploads_dir, base_name)
        if up_cand is not None and _is_safe_download_target(up_cand):
            return up_cand, f".agy-sync/uploads/{up_cand.name}"

    # 7. Cross-project lookup across sibling projects in workspace_root
    # Skip if the path explicitly targeted an existing project directory under ws_root (avoid returning wrong project's file)
    if ws_root.is_dir() and not explicit_existing_project:
        proj_dirs = sorted(
            (d for d in ws_root.iterdir() if d.is_dir() and not d.name.startswith(".") and d.name != project_name),
            key=lambda x: x.name.lower(),
        )
        # Fast direct check for relative paths (e.g. "docs/12月22日.pptx" clicked from another active project)
        if not is_abs_like and rel_clean:
            for other_dir in proj_dirs:
                cand = _resolve_case_insensitive_under(other_dir, rel_clean)
                if cand is not None and _is_safe_download_target(cand):
                    return cand, _format_download_rel(cand, ws_root)

        # Bounded suffix/basename search across projects:
        # - For relative paths: allow both subpath suffix and exact filename match.
        # - For explicit absolute paths: only allow >=2-segment suffix match (avoid matching a generic filename from an unrelated project).
        path_parts = [seg for seg in posix_clean.split("/") if seg and not re.match(r"^[A-Za-z]:$", seg)]
        suffix_target = "/".join(path_parts[-2:]).lower() if len(path_parts) >= 2 else ""
        allow_basename_only = (not is_abs_like) and ("/" not in rel_clean) and bool(base_name)
        if suffix_target or allow_basename_only:
            suffix_matches: list[Path] = []
            base_matches: list[Path] = []
            checked = 0
            for other_dir in proj_dirs:
                if checked > 4000:
                    break
                for root, dirs, files in os.walk(other_dir):
                    dirs[:] = sorted(d for d in dirs if d not in IGNORE_DIRS)
                    for fn in sorted(files):
                        checked += 1
                        if checked > 4000:
                            break
                        full = Path(root) / fn
                        rel_lower = full.relative_to(other_dir).as_posix().lower()
                        if suffix_target and (rel_lower == suffix_target or rel_lower.endswith("/" + suffix_target)):
                            suffix_matches.append(full)
                        elif allow_basename_only and fn.lower() == base_name.lower():
                            base_matches.append(full)
                    if checked > 4000:
                        break
            for bucket in (suffix_matches, base_matches):
                if bucket:
                    bucket.sort(key=lambda x: x.stat().st_mtime, reverse=True)
                    for cand in bucket:
                        if _is_safe_download_target(cand):
                            resolved = cand.resolve()
                            return resolved, _format_download_rel(resolved, ws_root)

    # 8. Timestamp-prefixed uploads suffix match
    if base_name and cfg.uploads_dir.is_dir():
        try:
            matches = sorted(
                (f for f in cfg.uploads_dir.iterdir() if f.is_file() and f.name.endswith(base_name)),
                key=lambda x: x.stat().st_mtime,
                reverse=True,
            )
            for cand in matches:
                if _is_safe_download_target(cand):
                    return cand.resolve(), f".agy-sync/uploads/{cand.name}"
        except Exception:
            pass
    return None, ""


# ---------------------------------------------------------------------------
# Manual Server Cache Inspection & Cleanup (NO automatic deletion!)
# ---------------------------------------------------------------------------

_UPLOAD_TS_RE = re.compile(r"^(\d{9,11})_")
_CACHE_BUCKET_DAYS = (0, 7, 30, 90)


def _iter_server_cache_entries(active_run_ids: set[str] | None = None) -> list[tuple[str, Path, int, float]]:
    """Return (kind, path, size_bytes, created_ts) for cleanable server cache files.

    Covers:
    - 'uploads': phone-uploaded attachments in `.agy-sync/uploads/`
    - 'runs': finished task stream `.jsonl` logs in `.agy-pocket/runs/`
    Never touches active runs, dotfiles, symlinks, conversations, projects, or cloud_notes.
    """
    cfg = get_config()
    active_ids = active_run_ids or set()
    entries: list[tuple[str, Path, int, float]] = []

    if cfg.uploads_dir.is_dir():
        for f in cfg.uploads_dir.iterdir():
            try:
                if f.name.startswith(".") or not f.is_file() or f.is_symlink():
                    continue
                st = f.stat()
                m = _UPLOAD_TS_RE.match(f.name)
                created = float(int(m.group(1))) if m else float(st.st_mtime)
                entries.append(("uploads", f, int(st.st_size), created))
            except OSError:
                continue

    if cfg.runs_dir.is_dir():
        for f in cfg.runs_dir.glob("*.jsonl"):
            try:
                if f.name.startswith(".") or not f.is_file() or f.is_symlink():
                    continue
                if f.stem in active_ids:
                    continue
                st = f.stat()
                entries.append(("runs", f, int(st.st_size), float(st.st_mtime)))
            except OSError:
                continue

    return entries


def inspect_server_cache(active_run_ids: set[str] | None = None) -> dict[str, Any]:
    now = time.time()
    entries = _iter_server_cache_entries(active_run_ids)
    uploads_count = 0
    uploads_bytes = 0
    runs_count = 0
    runs_bytes = 0
    buckets: dict[str, dict[str, int]] = {
        str(d): {"count": 0, "bytes": 0} for d in _CACHE_BUCKET_DAYS
    }

    for kind, _path, size, created in entries:
        if kind == "uploads":
            uploads_count += 1
            uploads_bytes += size
        else:
            runs_count += 1
            runs_bytes += size
        for d in _CACHE_BUCKET_DAYS:
            if d == 0 or created < (now - d * 86400):
                b = buckets[str(d)]
                b["count"] += 1
                b["bytes"] += size

    return {
        "ok": True,
        "uploads_count": uploads_count,
        "uploads_bytes": uploads_bytes,
        "runs_count": runs_count,
        "runs_bytes": runs_bytes,
        "total_count": uploads_count + runs_count,
        "total_bytes": uploads_bytes + runs_bytes,
        "buckets": buckets,
    }


def cleanup_server_cache(
    older_than_days: int = 30,
    active_run_ids: set[str] | None = None,
) -> dict[str, Any]:
    days = max(0, int(older_than_days))
    now = time.time()
    cutoff = now - days * 86400
    entries = _iter_server_cache_entries(active_run_ids)
    uploads_deleted = 0
    runs_deleted = 0
    freed_bytes = 0

    for kind, path, size, created in entries:
        if days > 0 and created >= cutoff:
            continue
        try:
            path.unlink()
            freed_bytes += size
            if kind == "uploads":
                uploads_deleted += 1
            else:
                runs_deleted += 1
        except OSError:
            continue

    deleted_count = uploads_deleted + runs_deleted
    return {
        "ok": True,
        "older_than_days": days,
        "deleted_count": deleted_count,
        "uploads_deleted": uploads_deleted,
        "runs_deleted": runs_deleted,
        "freed_bytes": freed_bytes,
        "stats": inspect_server_cache(active_run_ids),
    }


# ---------------------------------------------------------------------------
# Git Operations & Turn-Level Checkpoints
# ---------------------------------------------------------------------------
def list_git_changes(project_dir: Path) -> list[dict[str, Any]]:
    if not (project_dir / ".git").exists():
        return []
    rc, out, _ = run_git(project_dir, ["status", "--porcelain", "-uall"])
    if rc != 0:
        return []
    items: list[dict[str, Any]] = []
    for raw_line in out.splitlines():
        if len(raw_line) < 4:
            continue
        code, path_part = raw_line[:2], raw_line[3:].strip()
        if " -> " in path_part:
            path_part = path_part.split(" -> ", 1)[1].strip()
        path_part = path_part.strip('"')
        is_sync = is_sync_artifact_path(path_part)
        items.append({"path": path_part, "status": code.strip() or "M", "ignored_sync_file": is_sync, "selected_default": not is_sync})
    return items


def git_status_info(pdir: Path) -> dict[str, Any]:
    if not (pdir / ".git").exists():
        return {"is_git": False, "branch": "", "status": "", "commits": []}
    _, branch, _ = run_git(pdir, ["rev-parse", "--abbrev-ref", "HEAD"])
    _, status_out, _ = run_git(pdir, ["status", "--short", "--branch"])
    _, log_out, _ = run_git(pdir, ["log", "-n", "10", "--pretty=format:%h|%s|%cr"])
    commits = [
        {"hash": p[0], "message": p[1], "time": p[2]}
        for line in log_out.splitlines()
        if len(p := line.split("|", 2)) == 3
    ]
    return {"is_git": True, "branch": branch.strip(), "status": status_out, "commits": commits}


def git_diff_text(pdir: Path) -> dict[str, Any]:
    if not (pdir / ".git").exists():
        return {"diff": "", "error": "当前项目不是 Git 仓库"}
    _, unstaged, _ = run_git(pdir, ["diff", "--stat", "-p"])
    _, staged, _ = run_git(pdir, ["diff", "--cached", "--stat", "-p"])
    _, untracked, _ = run_git(pdir, ["ls-files", "--others", "--exclude-standard"])
    parts = [
        *(["=== 已暂存改动 (Staged) ===\n" + staged] if staged.strip() else []),
        *(["=== 工作区改动 (Unstaged) ===\n" + unstaged] if unstaged.strip() else []),
        *(["=== 新增未跟踪文件 (Untracked) ===\n" + untracked] if untracked.strip() else []),
    ]
    combined = "\n".join(parts)
    if len(combined) > 120_000:
        combined = combined[:120_000] + "\n... (Diff 过长已截断) ..."
    return {"diff": combined or "当前工作区干净，没有未提交的修改。"}


def git_branches_info(pdir: Path) -> dict[str, Any]:
    if not (pdir / ".git").exists():
        return {"is_git": False, "current": "", "local": [], "remote": []}
    _, cur, _ = run_git(pdir, ["rev-parse", "--abbrev-ref", "HEAD"])
    _, loc, _ = run_git(pdir, ["for-each-ref", "--format=%(refname:short)", "refs/heads/"])
    _, rem, _ = run_git(pdir, ["for-each-ref", "--format=%(refname:short)", "refs/remotes/"])
    return {
        "is_git": True,
        "current": cur.strip(),
        "local": [b.strip() for b in loc.splitlines() if b.strip()],
        "remote": [b.strip() for b in rem.splitlines() if b.strip() and not b.strip().endswith("/HEAD")],
    }


def git_push_selective(pdir: Path, message: str, branch: str = "", raw_files: Any = None) -> tuple[int, dict[str, Any]]:
    if not get_config().allow_git_push:
        return 403, {"ok": False, "error": "服务端已锁定 Git Push（请在 config.json 设置 allow_git_push: true 或启动加 --allow-git-push 后重启）"}
    msg = (message or "").strip() or f"AGY Pocket update ({time.strftime('%Y-%m-%d %H:%M')})"
    logs: list[str] = []
    if isinstance(raw_files, list):
        selected: list[str] = []
        for item in raw_files:
            rel = str(item or "").strip().replace("\\", "/")
            if not rel or rel.startswith("/") or ".." in Path(rel).parts or ".git" in Path(rel).parts:
                return 400, {"ok": False, "error": f"非法文件路径: {rel}"}
            selected.append(rel)
        if selected:
            rc_a, o1, e1 = run_git(pdir, ["add", "--", *selected])
            if o1 or e1:
                logs.append((o1 + "\n" + e1).strip())
            if rc_a != 0:
                return 200, {"ok": False, "output": "\n".join(logs)}
    else:
        _, o1, e1 = run_git(pdir, ["add", "-A", "--", ".", ":(exclude).agy-sync", ":(exclude).agy-pocket", ":(exclude)*sync-conflict*"])
        if o1 or e1:
            logs.append((o1 + "\n" + e1).strip())

    _, staged_out, _ = run_git(pdir, ["diff", "--cached", "--name-only"])
    if staged_out.strip():
        rc_c, o2, e2 = run_git(pdir, ["commit", "-m", msg])
        logs.append((o2 + "\n" + e2).strip())
        if rc_c != 0:
            return 200, {"ok": False, "output": "\n".join(logs)}
    else:
        logs.append("没有已暂存的新改动需要 commit，尝试直接 push...")

    push_args = ["push", "-u", "origin", branch] if branch else ["push"]
    if not branch:
        rc_u, _, _ = run_git(pdir, ["rev-parse", "--abbrev-ref", "--symbolic-full-name", "@{u}"])
        if rc_u != 0:
            rc_b, cur_b, _ = run_git(pdir, ["rev-parse", "--abbrev-ref", "HEAD"])
            if rc_b == 0 and cur_b.strip() and cur_b.strip() != "HEAD":
                push_args = ["push", "-u", "origin", cur_b.strip()]
    rc_p, o3, e3 = run_git(pdir, push_args, timeout=60)
    logs.append((o3 + "\n" + e3).strip())
    return 200, {"ok": rc_p == 0, "code": rc_p, "output": "\n".join(l for l in logs if l)}


def create_git_checkpoint(project_dir: Path) -> dict[str, str]:
    if not (project_dir / ".git").exists():
        return {}
    rc_h, head_out, _ = run_git(project_dir, ["rev-parse", "--verify", "HEAD"])
    if rc_h != 0:
        return {}
    head_sha = head_out.strip()
    rc_s, stash_out, _ = run_git(project_dir, ["stash", "create", "agy-pocket-checkpoint"])
    stash_ref = stash_out.strip() if rc_s == 0 else ""
    return {"ref": stash_ref or head_sha, "kind": "stash" if stash_ref else "head", "head": head_sha}


def restore_git_checkpoint(project_dir: Path, ref: str, kind: str = "stash") -> dict[str, Any]:
    if not (project_dir / ".git").exists():
        return {"ok": False, "error": "当前项目不是 Git 仓库"}
    clean_ref = (ref or "").strip()
    if not re.fullmatch(r"[0-9a-fA-F]{7,40}", clean_ref):
        return {"ok": False, "error": "无效的 Checkpoint 引用"}
    rc_chk, _, err_chk = run_git(project_dir, ["cat-file", "-e", f"{clean_ref}^{{commit}}"])
    if rc_chk != 0:
        return {"ok": False, "error": f"快照已不存在或已过期: {err_chk.strip() or clean_ref}"}

    backup_ref = create_git_checkpoint(project_dir).get("ref", "")
    if kind == "stash":
        rc_base, base_out, err_base = run_git(project_dir, ["rev-parse", "--verify", f"{clean_ref}^1"])
        if rc_base != 0:
            return {"ok": False, "error": f"无法解析快照基线: {err_base.strip()}"}
        base_sha = base_out.strip()
        for args, err_label in (
            (["reset", "--hard", base_sha], "git reset 失败"),
            (["read-tree", "--reset", "-u", clean_ref], "恢复快照文件失败"),
        ):
            rc, out, err = run_git(project_dir, args)
            if rc != 0:
                return {"ok": False, "backup_ref": backup_ref, "error": (out + "\n" + err).strip() or err_label}
        run_git(project_dir, ["reset", "--mixed", base_sha])
    else:
        rc, out, err = run_git(project_dir, ["reset", "--hard", clean_ref])
        if rc != 0:
            return {"ok": False, "backup_ref": backup_ref, "error": (out + "\n" + err).strip() or "git reset 失败"}

    _, untracked_out, _ = run_git(project_dir, ["ls-files", "--others", "--exclude-standard"])
    untracked = [u.strip() for u in untracked_out.splitlines() if u.strip() and not is_sync_artifact_path(u.strip())]
    msg = f"已恢复到快照 {clean_ref[:8]}" + (f"（保留了 {len(untracked)} 个未跟踪新文件，未自动删除）" if untracked else "")
    return {"ok": True, "backup_ref": backup_ref, "untracked_remaining": untracked[:30], "output": msg}


# ---------------------------------------------------------------------------
# Fast IEEE 1364 VCD Waveform Parser
# ---------------------------------------------------------------------------
def parse_vcd_file(vcd_path: Path, max_signals: int = 48, max_changes_per_sig: int = 2500) -> dict[str, Any]:
    timescale, scopes = "1ns", []
    sym_to_idx: dict[str, int] = {}
    signals: list[dict[str, Any]] = []
    min_time: int | None = None
    max_time = cur_time = bytes_read = 0
    in_header, expect_ts, truncated = True, False, False

    with vcd_path.open("r", encoding="utf-8", errors="replace") as f:
        for raw_line in f:
            bytes_read += len(raw_line)
            if bytes_read > 25 * 1024 * 1024:
                truncated = True
                break
            line = raw_line.strip()
            if not line:
                continue
            if in_header:
                if expect_ts:
                    ts_part = line.replace("$end", "").strip()
                    if ts_part:
                        timescale = ts_part
                    expect_ts = "$end" not in line
                elif line.startswith("$timescale"):
                    rest = line[10:].replace("$end", "").strip()
                    if rest:
                        timescale = rest
                    else:
                        expect_ts = True
                elif line.startswith("$scope"):
                    parts = line.split()
                    if len(parts) >= 3:
                        scopes.append(parts[2])
                elif line.startswith("$upscope") and scopes:
                    scopes.pop()
                elif line.startswith("$var"):
                    parts = line.split()
                    if len(parts) >= 5 and parts[3] not in sym_to_idx and len(signals) < max_signals:
                        width = int(parts[2]) if parts[2].isdigit() else 1
                        sym_to_idx[parts[3]] = len(signals)
                        signals.append({"id": parts[3], "name": parts[4], "scope": ".".join(scopes[-2:]), "width": max(1, width), "changes": []})
                elif line.startswith("$enddefinitions"):
                    in_header = False
                continue

            c0 = line[0]
            if c0 == "#":
                try:
                    cur_time = int(line[1:].split()[0])
                    min_time = cur_time if min_time is None else min_time
                    max_time = max(max_time, cur_time)
                except ValueError:
                    pass
            elif c0 in "01xXzZ":
                idx = sym_to_idx.get(line[1:].strip())
                if idx is not None:
                    ch = signals[idx]["changes"]
                    if len(ch) < max_changes_per_sig and (not ch or ch[-1][1] != c0.lower()):
                        ch.append([cur_time, c0.lower()])
                        min_time = cur_time if min_time is None else min_time
            elif c0 in "bBrR":
                parts = line.split()
                if len(parts) >= 2 and (idx := sym_to_idx.get(parts[1])) is not None:
                    raw_val = parts[0][1:].lower()
                    ch = signals[idx]["changes"]
                    if len(ch) < max_changes_per_sig:
                        if c0 in "bB" and raw_val and all(b in "01" for b in raw_val):
                            fmt_val = "0x" + format(int(raw_val, 2), f"0{max(1, (signals[idx]['width'] + 3) // 4)}X")
                        else:
                            fmt_val = raw_val
                        if not ch or ch[-1][1] != fmt_val:
                            ch.append([cur_time, fmt_val])
                            min_time = cur_time if min_time is None else min_time

    min_time = 0 if min_time is None else min_time
    max_time = max(max_time, min_time + 100)
    active = [s for s in signals if s["changes"]] or signals[:24]
    return {
        "ok": True, "path": vcd_path.name, "timescale": timescale,
        "min_time": min_time, "max_time": max_time, "signal_count": len(active),
        "truncated": truncated, "signals": active,
    }

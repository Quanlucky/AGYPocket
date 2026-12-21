from __future__ import annotations

import json
import os
import platform
import re
import secrets
import shutil
import subprocess
import threading
import time
from pathlib import Path
from typing import Any

from .config import STATE_LOCK, get_config, read_json_file, write_json_file

_CACHE_LOCK = threading.Lock()
_LOGIN_LOCK = threading.Lock()
_USAGE_LOCK = threading.Lock()
_MODELS_LOCK = threading.Lock()
_USAGE_CACHE: dict[str, Any] = {"ts": 0.0, "data": None}
_LOGIN_CACHE: dict[str, Any] = {"ts": 0.0, "logged_in": False, "email": ""}
_MODELS_CACHE: dict[str, Any] = {"ts": 0.0, "profile": "", "models": None, "raw": ""}
_MODELS_REFRESHING = False
_ACP_SUPPORT_CACHE: dict[str, tuple[float, bool]] = {}

_LOGIN_SESSIONS: dict[str, dict[str, Any]] = {}
_LOGIN_SESSIONS_LOCK = threading.Lock()


def invalidate_usage_cache() -> None:
    with _CACHE_LOCK:
        _USAGE_CACHE.update(ts=0.0, data=None)
        _LOGIN_CACHE["ts"] = 0.0
        _MODELS_CACHE.update(ts=0.0, profile="", models=None)


def resolve_agy_binary() -> str | None:
    cfg = get_config()
    if cfg.agy_bin and os.path.isabs(cfg.agy_bin) and os.path.exists(cfg.agy_bin):
        return cfg.agy_bin
    if found := shutil.which(cfg.agy_bin or "agy"):
        return found
    candidates = [
        Path.home() / ".local/bin/agy",
        Path.home() / ".local/bin/agy.exe",
        Path.home() / ".antigravity/bin/agy",
        Path.home() / ".antigravity/bin/agy.exe",
        Path("/usr/local/bin/agy"),
        Path.home() / "AppData/Local/agy/bin/agy.exe",
        Path.home() / "AppData/Local/Programs/Antigravity/agy.exe",
        Path.home() / "AppData/Local/Antigravity/agy.exe",
    ]
    for c in candidates:
        if c.exists():
            return str(c)
    return None


def check_acp_supported(agy_path: str | None) -> bool:
    if not agy_path:
        return False
    now = time.time()
    with _CACHE_LOCK:
        cached = _ACP_SUPPORT_CACHE.get(agy_path)
        if cached and (now - cached[0] < 600):
            return cached[1]
    ok = False
    try:
        res = subprocess.run(
            [agy_path, "acp", "--help"],
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=6,
        )
        ok = res.returncode == 0
    except Exception:
        ok = False
    with _CACHE_LOCK:
        _ACP_SUPPORT_CACHE[agy_path] = (now, ok)
    return ok


def load_accounts_state() -> dict[str, Any]:
    cfg = get_config()
    with STATE_LOCK:
        if platform.system() == "Windows":
            data = read_json_file(cfg.accounts_file, None)
            if isinstance(data, dict) and isinstance(data.get("profiles"), list):
                clean = [p for p in data["profiles"] if p.get("id") == "default"]
                if clean:
                    clean[0]["home"] = ""
                    return {"active": "default", "profiles": clean}
            return {"active": "default", "profiles": [{"id": "default", "label": "本机 Windows 账号", "email": "", "home": ""}]}

        # One-time safe migration from legacy synced accounts.json on Linux
        if not cfg.accounts_file.exists() and cfg.legacy_accounts_file.exists():
            legacy = read_json_file(cfg.legacy_accounts_file, None)
            if isinstance(legacy, dict) and isinstance(legacy.get("profiles"), list):
                valid = []
                for p in legacy["profiles"]:
                    pid, phome = str(p.get("id") or ""), str(p.get("home") or "")
                    if pid == "default":
                        valid.append({"id": "default", "label": "默认系统账号", "email": "", "home": ""})
                    elif pid and phome.startswith("/") and Path(phome).exists():
                        valid.append({"id": pid, "label": p.get("label") or pid, "email": "", "home": phome})
                if valid:
                    active = legacy.get("active", "default")
                    if not any(p["id"] == active for p in valid):
                        active = "default"
                    write_json_file(cfg.accounts_file, {"active": active, "profiles": valid})

        data = read_json_file(cfg.accounts_file, None)
        if isinstance(data, dict) and isinstance(data.get("profiles"), list):
            return data
        return {"active": "default", "profiles": [{"id": "default", "label": "默认系统账号", "email": "", "home": ""}]}


def save_accounts_state(data: dict[str, Any]) -> None:
    with STATE_LOCK:
        write_json_file(get_config().accounts_file, data)


def _prepare_profile_home(profile_home: Path) -> None:
    profile_home.mkdir(parents=True, exist_ok=True)
    if platform.system() != "Windows":
        real_home = Path.home()
        for name in (".local", ".ssh", ".gitconfig"):
            src, dst = real_home / name, profile_home / name
            if src.exists() and not dst.exists() and not dst.is_symlink():
                try:
                    os.symlink(str(src), str(dst))
                except Exception:
                    pass


def get_agy_env(profile_id: str | None = None) -> dict[str, str]:
    env = os.environ.copy()
    if platform.system() == "Windows":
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
        env["XDG_DATA_HOME"] = str(p_home / ".local/share")
    return env


def get_active_cli_app_dir() -> Path:
    if platform.system() != "Windows":
        try:
            st = load_accounts_state()
            prof = next((p for p in st.get("profiles", []) if p.get("id") == st.get("active", "default")), None)
            if prof and prof.get("home"):
                return Path(prof["home"]) / ".gemini/antigravity-cli"
        except Exception:
            pass
    return Path.home() / ".gemini/antigravity-cli"


def iter_cli_app_dirs() -> list[Path]:
    candidates: list[Path] = []
    seen: set[str] = set()

    def _add(p: Path) -> None:
        try:
            key = str(p.expanduser().resolve())
        except Exception:
            key = str(p)
        if key not in seen:
            seen.add(key)
            candidates.append(p)

    _add(get_active_cli_app_dir())
    _add(Path.home() / ".gemini/antigravity-cli")
    if platform.system() != "Windows":
        try:
            for prof in load_accounts_state().get("profiles", []):
                if h := str(prof.get("home") or "").strip():
                    _add(Path(h) / ".gemini/antigravity-cli")
            acc_dir = get_config().accounts_dir
            if acc_dir.is_dir():
                for child in sorted(acc_dir.iterdir()):
                    cand = child / ".gemini/antigravity-cli"
                    if cand.is_dir():
                        _add(cand)
        except Exception:
            pass
    return candidates


def check_agy_login(agy_path: str | None, env_override: dict[str, str] | None = None) -> tuple[bool, str]:
    if not agy_path:
        return False, ""
    if env_override is None:
        with _CACHE_LOCK:
            if _LOGIN_CACHE["ts"] > 0 and (time.time() - _LOGIN_CACHE["ts"] < 60):
                return bool(_LOGIN_CACHE["logged_in"]), str(_LOGIN_CACHE["email"])
    try:
        with _LOGIN_LOCK:
            if env_override is None:
                with _CACHE_LOCK:
                    if _LOGIN_CACHE["ts"] > 0 and (time.time() - _LOGIN_CACHE["ts"] < 60):
                        return bool(_LOGIN_CACHE["logged_in"]), str(_LOGIN_CACHE["email"])
            res = subprocess.run(
                [agy_path, "login", "--status"],
                capture_output=True, text=True, encoding="utf-8", errors="replace",
                env=env_override or get_agy_env(), timeout=8,
            )
        m = re.search(r"Signed in as\s+([^\s(]+)", (res.stdout or "").strip())
        ok, email = (res.returncode == 0), (m.group(1) if m else "")
        if env_override is None:
            with _CACHE_LOCK:
                _LOGIN_CACHE.update(ts=time.time(), logged_in=ok, email=email)
        return ok, email
    except Exception:
        return False, ""


def fetch_agy_usage(agy_path: str | None, force_refresh: bool = False) -> dict[str, Any]:
    if not agy_path:
        return {"ok": False, "error": "服务器未安装 agy CLI", "groups": []}
    with _CACHE_LOCK:
        if not force_refresh and _USAGE_CACHE["data"] is not None and (time.time() - _USAGE_CACHE["ts"] < 90):
            return _USAGE_CACHE["data"]
    logged_in, account_email = check_agy_login(agy_path)
    if not logged_in:
        return {"ok": False, "error": "agy 尚未登录账号", "account": "", "groups": []}
    try:
        with _USAGE_LOCK:
            if not force_refresh:
                with _CACHE_LOCK:
                    if _USAGE_CACHE["data"] is not None and (time.time() - _USAGE_CACHE["ts"] < 90):
                        return _USAGE_CACHE["data"]
            res = subprocess.run(
                [agy_path, "usage", "--json"],
                capture_output=True, text=True, encoding="utf-8", errors="replace",
                env=get_agy_env(), timeout=25,
            )
        stdout = (res.stdout or "").strip()
        if res.returncode != 0 or not stdout:
            return {"ok": False, "account": account_email, "error": (res.stderr or stdout or "获取额度失败").strip()[:300], "groups": []}
        parsed = json.loads(stdout)
        cmd_data = (parsed.get("command") or {}).get("data") or {}
        result = {
            "ok": True, "account": account_email,
            "description": cmd_data.get("description") or "",
            "groups": cmd_data.get("groups") or [],
            "raw_response": parsed.get("response") or "",
            "fetched_at": int(time.time() * 1000),
        }
        with _CACHE_LOCK:
            _USAGE_CACHE.update(ts=time.time(), data=result)
        return result
    except Exception as e:
        return {"ok": False, "account": account_email, "error": str(e), "groups": []}


def _models_cache_file() -> Path:
    return get_config().data_dir / "models_cache.json"


def _active_profile_id() -> str:
    try:
        return str(load_accounts_state().get("active") or "default")
    except Exception:
        return "default"


def _load_disk_models_cache(profile_id: str) -> tuple[float, list[str], str] | None:
    try:
        data = read_json_file(_models_cache_file(), {})
        if not isinstance(data, dict):
            return None
        by_prof = data.get("by_profile") if isinstance(data.get("by_profile"), dict) else {}
        entry = by_prof.get(profile_id)
        if not isinstance(entry, dict):
            return None
        models = entry.get("models")
        raw = str(entry.get("raw") or "")
        ts = float(entry.get("ts") or 0.0)
        if isinstance(models, list) and models and models != ["default"]:
            return ts, [str(m) for m in models], raw
    except Exception:
        pass
    return None


def _save_disk_models_cache(profile_id: str, models: list[str], raw: str, ts: float) -> None:
    try:
        path = _models_cache_file()
        data = read_json_file(path, {})
        if not isinstance(data, dict):
            data = {}
        by_prof = data.get("by_profile") if isinstance(data.get("by_profile"), dict) else {}
        by_prof[profile_id] = {"ts": ts, "models": models, "raw": raw}
        data["by_profile"] = by_prof
        write_json_file(path, data)
    except Exception:
        pass


def _run_agy_models_cli(agy_path: str, profile_id: str) -> tuple[list[str], str]:
    models: list[str] = []
    raw_out = ""
    with _MODELS_LOCK:
        try:
            res = subprocess.run(
                [agy_path, "models"],
                env=get_agy_env(profile_id),
                capture_output=True,
                text=True,
                encoding="utf-8",
                errors="replace",
                timeout=12,
            )
            raw_out = res.stdout or ""
            for line in raw_out.splitlines():
                cleaned = line.strip()
                if cleaned and not cleaned.lower().startswith(("model", "available", "---", "name", "fetching")):
                    tok = cleaned.split()[0].strip("*•-")
                    if len(tok) > 2:
                        models.append(tok)
        except Exception:
            pass
    if models:
        now = time.time()
        with _CACHE_LOCK:
            if _active_profile_id() == profile_id:
                _MODELS_CACHE.update(ts=now, profile=profile_id, models=models, raw=raw_out)
        _save_disk_models_cache(profile_id, models, raw_out, now)
    return models, raw_out


def _trigger_models_bg_refresh(agy_path: str | None, profile_id: str) -> None:
    global _MODELS_REFRESHING
    if not agy_path:
        return
    with _CACHE_LOCK:
        if _MODELS_REFRESHING:
            return
        _MODELS_REFRESHING = True

    def _bg() -> None:
        global _MODELS_REFRESHING
        try:
            _run_agy_models_cli(agy_path, profile_id)
        finally:
            with _CACHE_LOCK:
                _MODELS_REFRESHING = False

    threading.Thread(target=_bg, daemon=True, name="agy-models-refresh").start()


def fetch_agy_models(agy_path: str | None, force_refresh: bool = False) -> tuple[list[str], str]:
    profile_id = _active_profile_id()
    now = time.time()

    if not force_refresh:
        cached_hit: tuple[list[str], str, float] | None = None
        with _CACHE_LOCK:
            if (
                _MODELS_CACHE["models"] is not None
                and _MODELS_CACHE["profile"] == profile_id
            ):
                cached_hit = (
                    list(_MODELS_CACHE["models"]),
                    str(_MODELS_CACHE["raw"]),
                    now - float(_MODELS_CACHE["ts"]),
                )
        if cached_hit is not None:
            cached_models, cached_raw, age = cached_hit
            if age >= 600:
                _trigger_models_bg_refresh(agy_path, profile_id)
            return cached_models, cached_raw

        # Instant warm hit from disk cache even right after gateway restart!
        disk_hit = _load_disk_models_cache(profile_id)
        if disk_hit is not None:
            disk_ts, disk_models, disk_raw = disk_hit
            with _CACHE_LOCK:
                _MODELS_CACHE.update(ts=disk_ts, profile=profile_id, models=disk_models, raw=disk_raw)
            if now - disk_ts >= 300:
                _trigger_models_bg_refresh(agy_path, profile_id)
            return disk_models, disk_raw

    if agy_path:
        models, raw_out = _run_agy_models_cli(agy_path, profile_id)
        if models:
            return models, raw_out
    return ["default"], ""


def warmup_agy_caches(agy_path: str | None) -> None:
    """Asynchronously pre-warm models & login caches right after gateway startup."""
    if not agy_path:
        return

    def _warm() -> None:
        profile_id = _active_profile_id()
        # Hydrate in-memory models cache from disk immediately, then refresh fresh copy
        disk_hit = _load_disk_models_cache(profile_id)
        if disk_hit is not None:
            disk_ts, disk_models, disk_raw = disk_hit
            with _CACHE_LOCK:
                _MODELS_CACHE.update(ts=disk_ts, profile=profile_id, models=disk_models, raw=disk_raw)
        threading.Thread(target=check_agy_login, args=(agy_path,), daemon=True, name="agy-warm-login").start()
        _trigger_models_bg_refresh(agy_path, profile_id)

    threading.Thread(target=_warm, daemon=True, name="agy-warmup").start()


def start_interactive_agy_login(agy_path: str, mode: str = "new_profile", label: str = "") -> dict[str, Any]:
    cfg = get_config()
    session_id = secrets.token_hex(8)
    profile_id, profile_home_str = "default", ""

    if mode == "new_profile" and platform.system() != "Windows":
        profile_id = f"acc_{secrets.token_hex(4)}"
        profile_home = cfg.accounts_dir / profile_id
        _prepare_profile_home(profile_home)
        profile_home_str = str(profile_home)
        env = get_agy_env("default")
        env.update(
            HOME=profile_home_str,
            XDG_CONFIG_HOME=str(profile_home / ".config"),
            XDG_DATA_HOME=str(profile_home / ".local/share"),
            SSH_CONNECTION="127.0.0.1 0 127.0.0.1 22",
        )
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

    def _capture_text(chunk: str) -> None:
        output_buf.append(chunk)
        m = re.search(r"https://accounts\.google\.com/[^\s\r\n]+", "".join(output_buf))
        if m:
            auth_url_holder["url"] = m.group(0).rstrip(".,;)")

    if platform.system() != "Windows":
        import pty
        master_fd, slave_fd = pty.openpty()
        proc = subprocess.Popen([agy_path, "login", "--no-browser"], stdin=slave_fd, stdout=slave_fd, stderr=slave_fd, env=env, close_fds=True)
        os.close(slave_fd)

        def _reader() -> None:
            while master_fd is not None:
                try:
                    data = os.read(master_fd, 4096)
                    if not data:
                        break
                    _capture_text(data.decode("utf-8", errors="replace"))
                except OSError:
                    break
    else:
        proc = subprocess.Popen(
            [agy_path, "login", "--no-browser"],
            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
            text=True, encoding="utf-8", errors="replace", env=env, bufsize=1,
        )

        def _reader() -> None:
            assert proc.stdout is not None
            for line in proc.stdout:
                _capture_text(line)

    threading.Thread(target=_reader, daemon=True).start()
    deadline = time.time() + 8.0
    while time.time() < deadline and not auth_url_holder["url"] and proc.poll() is None:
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
        return {"ok": False, "error": "未能获取到 Google 登录链接，原始输出：\n" + "".join(output_buf)[-600:]}

    with _LOGIN_SESSIONS_LOCK:
        _LOGIN_SESSIONS[session_id] = {
            "proc": proc, "master_fd": master_fd, "output_buf": output_buf,
            "profile_id": profile_id, "profile_home": profile_home_str, "label": label, "env": env,
            "created_at": time.time(),
        }
    return {"ok": True, "session_id": session_id, "auth_url": auth_url_holder["url"], "profile_id": profile_id}


def submit_interactive_agy_login_code(agy_path: str, session_id: str, code: str) -> dict[str, Any]:
    with _LOGIN_SESSIONS_LOCK:
        sess = _LOGIN_SESSIONS.pop(session_id, None)
    if not sess:
        return {"ok": False, "error": "登录会话已过期，请重新点击「添加/切换账号」"}

    proc, master_fd = sess["proc"], sess["master_fd"]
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

    logged_in, email = check_agy_login(agy_path, env_override=sess["env"])
    if not logged_in:
        return {"ok": False, "error": f"授权未成功 (code={rc})：\n" + "".join(sess["output_buf"])[-500:]}

    st = load_accounts_state()
    profiles: list[dict[str, Any]] = st.get("profiles", [])
    pid = sess["profile_id"]
    existing = next((p for p in profiles if p.get("id") == pid), None)
    if existing:
        existing["email"] = email
        if sess["label"]:
            existing["label"] = sess["label"]
    else:
        profiles.append({"id": pid, "label": sess["label"] or email or pid, "email": email, "home": sess["profile_home"]})
    st.update(profiles=profiles, active=pid)
    save_accounts_state(st)
    invalidate_usage_cache()
    return {"ok": True, "email": email, "active": pid, "profiles": profiles}

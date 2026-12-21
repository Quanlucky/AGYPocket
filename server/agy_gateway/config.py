from __future__ import annotations

import argparse
import ctypes
import hashlib
import ipaddress
import json
import os
import platform
import shutil
import signal
import ssl
import subprocess
import sys
import threading
from pathlib import Path
from typing import Any

STATE_LOCK = threading.Lock()
AGY_META_LOCK = threading.Lock()


def read_json_file(path: Path, default: Any) -> Any:
    if not path.is_file():
        return default
    try:
        return json.loads(path.read_text(encoding="utf-8-sig"))
    except Exception:
        return default


def write_json_file(path: Path, data: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")


def is_proot_or_termux() -> bool:
    """Detect Android Termux / proot-distro where Linux user namespaces are unavailable."""
    if sys.platform != "linux":
        return False
    return bool(
        "proot" in os.environ.get("container", "").lower()
        or os.environ.get("PROOT_L2S_DIR")
        or os.environ.get("PROOT_TMP_DIR")
        or os.environ.get("TERMUX_VERSION")
        or "com.termux" in os.environ.get("PREFIX", "")
        or "proot" in platform.release().lower()
        or Path("/data/data/com.termux").exists()
    )


def spawn_process_group_kwargs() -> dict[str, Any]:
    """Ensure child processes own a process group so cancellation cleans up the entire tree."""
    if platform.system() == "Windows":
        return {"creationflags": getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0x00000200)}
    return {"start_new_session": True}


def terminate_process_tree(proc: subprocess.Popen[Any] | None, timeout: float = 3.0) -> None:
    if proc is None or proc.poll() is not None:
        return
    if platform.system() == "Windows":
        try:
            subprocess.run(
                ["taskkill", "/T", "/F", "/PID", str(proc.pid)],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                timeout=5,
            )
            return
        except Exception:
            for fn in (proc.terminate, proc.kill):
                try:
                    fn()
                    proc.wait(timeout=timeout)
                    return
                except Exception:
                    pass
            return

    pgid: int | None = None
    try:
        cand = os.getpgid(proc.pid)
        if cand != os.getpgrp():
            pgid = cand
    except Exception:
        pass

    def _signal(sig: int) -> None:
        try:
            if pgid is not None:
                os.killpg(pgid, sig)
            else:
                proc.send_signal(sig)
        except ProcessLookupError:
            pass
        except Exception:
            try:
                proc.kill() if sig == signal.SIGKILL else proc.terminate()
            except Exception:
                pass

    _signal(signal.SIGTERM)
    try:
        proc.wait(timeout=timeout)
    except subprocess.TimeoutExpired:
        _signal(signal.SIGKILL)
        try:
            proc.wait(timeout=1.0)
        except Exception:
            pass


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
        allow_git_push: bool = False,
        allow_query_token: bool = False,
        prefer_acp: bool = True,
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
        self.allow_git_push = allow_git_push
        self.allow_query_token = allow_query_token
        self.prefer_acp = prefer_acp
        self.tls_enabled = tls_enabled
        self.tls_cert = str(Path(tls_cert).expanduser().resolve()) if tls_cert else ""
        self.tls_key = str(Path(tls_key).expanduser().resolve()) if tls_key else ""
        self.data_dir = Path(data_dir).expanduser().resolve() if data_dir else (self.workspace_root / ".agy-pocket")
        self.runs_dir = self.data_dir / "runs"
        self.history_file = self.data_dir / "conversations.json"
        self.hidden_file = self.data_dir / "hidden_conversations.json"
        # Machine-local accounts directory (NEVER synced across devices via Syncthing)
        self.accounts_dir = Path.home() / ".agy-pocket-accounts"
        self.accounts_file = self.accounts_dir / "accounts.json"
        self.legacy_accounts_file = self.data_dir / "accounts.json"
        self.sync_dir = self.workspace_root / ".agy-sync"
        self.desktop_mirror_dir = self.sync_dir / "desktop_mirror"
        self.cloud_notes_dir = self.sync_dir / "cloud_notes"
        self.branches_dir = self.sync_dir / "branches"
        self.uploads_dir = self.sync_dir / "uploads"
        self.branches_index_file = self.branches_dir / "branches.json"
        for d in (
            self.workspace_root,
            self.data_dir,
            self.runs_dir,
            self.accounts_dir,
            self.cloud_notes_dir,
            self.branches_dir,
            self.uploads_dir,
        ):
            d.mkdir(parents=True, exist_ok=True)


_CONFIG: GatewayConfig | None = None


def set_config(cfg: GatewayConfig) -> GatewayConfig:
    global _CONFIG
    _CONFIG = cfg
    return cfg


def get_config() -> GatewayConfig:
    if _CONFIG is None:
        raise RuntimeError("GatewayConfig has not been initialized")
    return _CONFIG


def get_cert_sha256_fingerprint(cert_path: str) -> str:
    if not cert_path:
        return ""
    p = Path(cert_path)
    if not p.is_file():
        return ""
    try:
        der = ssl.PEM_cert_to_DER_cert(p.read_text(encoding="utf-8", errors="ignore"))
        digest = hashlib.sha256(der).hexdigest().upper()
        return ":".join(digest[i : i + 2] for i in range(0, len(digest), 2))
    except Exception:
        return ""


def init_self_signed_tls(config_path: str, san_host: str) -> tuple[str, str, str]:
    cfg_file = Path(config_path).expanduser().resolve() if config_path else Path("/opt/agy-pocket/config.json")
    tls_dir = cfg_file.parent / "tls"
    tls_dir.mkdir(parents=True, exist_ok=True)
    cert_file, key_file = tls_dir / "cert.pem", tls_dir / "key.pem"

    san_entries = ["DNS:localhost", "IP:127.0.0.1"]
    target = (san_host or "").strip()
    if target:
        try:
            ipaddress.ip_address(target)
            san_entries.insert(0, f"IP:{target}")
        except ValueError:
            san_entries.insert(0, f"DNS:{target}")

    cmd = [
        "openssl", "req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:prime256v1",
        "-nodes", "-days", "3650", "-keyout", str(key_file), "-out", str(cert_file),
        "-subj", f"/CN={target or 'agy-pocket'}", "-addext", "subjectAltName=" + ",".join(san_entries),
    ]
    res = subprocess.run(cmd, capture_output=True, text=True, timeout=20)
    if res.returncode != 0:
        raise RuntimeError(f"openssl 生成自签证书失败: {(res.stderr or res.stdout).strip()}")
    try:
        os.chmod(key_file, 0o600)
    except Exception:
        pass

    # Restore non-root ownership when invoked via sudo
    if hasattr(os, "chown"):
        try:
            uid = cfg_file.stat().st_uid if cfg_file.exists() and cfg_file.stat().st_uid != 0 else int(os.environ.get("SUDO_UID", -1))
            gid = cfg_file.stat().st_gid if cfg_file.exists() and cfg_file.stat().st_uid != 0 else int(os.environ.get("SUDO_GID", uid))
            if uid >= 0:
                for p in (tls_dir, cert_file, key_file):
                    os.chown(p, uid, gid)
        except Exception:
            pass

    data = read_json_file(cfg_file, {})
    if not isinstance(data, dict):
        data = {}
    data.update({"tls_enabled": True, "tls_cert": str(cert_file), "tls_key": str(key_file)})
    write_json_file(cfg_file, data)
    if hasattr(os, "chown") and os.environ.get("SUDO_UID"):
        try:
            suid = int(os.environ["SUDO_UID"])
            os.chown(cfg_file, suid, int(os.environ.get("SUDO_GID", suid)))
        except Exception:
            pass
    return str(cert_file), str(key_file), get_cert_sha256_fingerprint(str(cert_file))


def get_memory_stats() -> dict[str, Any]:
    stats: dict[str, Any] = {"ram_total_mb": None, "ram_used_mb": None, "swap_total_mb": None, "swap_used_mb": None}
    meminfo = Path("/proc/meminfo")
    if meminfo.exists():
        try:
            vals = {
                parts[0].strip(): int(parts[1].strip().split()[0])
                for line in meminfo.read_text(encoding="utf-8").splitlines()
                if len(parts := line.split(":")) == 2 and parts[1].strip().split()[0].isdigit()
            }
            mt, ma = vals.get("MemTotal", 0), vals.get("MemAvailable", vals.get("MemFree", 0))
            st, sf = vals.get("SwapTotal", 0), vals.get("SwapFree", 0)
            stats.update(
                ram_total_mb=round(mt / 1024, 1),
                ram_used_mb=round((mt - ma) / 1024, 1),
                swap_total_mb=round(st / 1024, 1),
                swap_used_mb=round((st - sf) / 1024, 1),
            )
        except Exception:
            pass
    elif platform.system() == "Windows":
        try:
            class MEMORYSTATUSEX(ctypes.Structure):
                _fields_ = [
                    ("dwLength", ctypes.c_ulong), ("dwMemoryLoad", ctypes.c_ulong),
                    ("ullTotalPhys", ctypes.c_ulonglong), ("ullAvailPhys", ctypes.c_ulonglong),
                    ("ullTotalPageFile", ctypes.c_ulonglong), ("ullAvailPageFile", ctypes.c_ulonglong),
                    ("ullTotalVirtual", ctypes.c_ulonglong), ("ullAvailVirtual", ctypes.c_ulonglong),
                    ("sullAvailExtendedVirtual", ctypes.c_ulonglong),
                ]
            ms = MEMORYSTATUSEX(dwLength=ctypes.sizeof(MEMORYSTATUSEX))
            if ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(ms)):
                mb = 1024 * 1024
                tot, avail = ms.ullTotalPhys / mb, ms.ullAvailPhys / mb
                stats["ram_total_mb"], stats["ram_used_mb"] = round(tot, 1), round(tot - avail, 1)
                sw_tot = max(0.0, (ms.ullTotalPageFile - ms.ullTotalPhys) / mb)
                sw_av = max(0.0, (ms.ullAvailPageFile - ms.ullAvailPhys) / mb)
                if sw_tot > 0:
                    stats["swap_total_mb"], stats["swap_used_mb"] = round(sw_tot, 1), round(max(0.0, sw_tot - sw_av), 1)
        except Exception:
            pass
    return stats


def get_disk_stats() -> dict[str, Any]:
    try:
        u = shutil.disk_usage(get_config().workspace_root)
        return {"disk_total_gb": round(u.total / (1024**3), 2), "disk_free_gb": round(u.free / (1024**3), 2)}
    except Exception:
        return {"disk_total_gb": None, "disk_free_gb": None}


def _resolve_bool_flag(cli_flag: bool, env_name: str, cfg: dict[str, Any], cfg_key: str, default: bool) -> bool:
    if cli_flag:
        return True
    env_val = os.environ.get(env_name)
    if env_val is not None and env_val.strip():
        return env_val.strip().lower() in ("1", "true", "yes", "on")
    if cfg_key in cfg:
        return bool(cfg[cfg_key])
    return default


def load_config(config_path: str | None, args: argparse.Namespace) -> GatewayConfig:
    file_cfg = read_json_file(Path(config_path), {}) if config_path else {}
    if not isinstance(file_cfg, dict):
        file_cfg = {}

    cfg = GatewayConfig(
        host=args.host or os.environ.get("AGY_GATEWAY_HOST") or file_cfg.get("host", "0.0.0.0"),
        port=int(args.port or os.environ.get("AGY_GATEWAY_PORT") or file_cfg.get("port", 8765)),
        token=args.token or os.environ.get("AGY_GATEWAY_TOKEN") or file_cfg.get("token", ""),
        workspace_root=(
            args.workspace
            or os.environ.get("AGY_WORKSPACE_ROOT")
            or file_cfg.get("workspace_root")
            or str(Path.home() / "projects")
        ),
        agy_bin=args.agy_bin or os.environ.get("AGY_BIN") or file_cfg.get("agy_bin", "agy"),
        default_mode=args.mode or os.environ.get("AGY_DEFAULT_MODE") or file_cfg.get("default_mode", "auto"),
        default_skip_permissions=_resolve_bool_flag(
            getattr(args, "skip_permissions", False),
            "AGY_SKIP_PERMISSIONS",
            file_cfg,
            "skip_permissions",
            is_proot_or_termux(),
        ),
        allow_git_push=_resolve_bool_flag(
            getattr(args, "allow_git_push", False),
            "AGY_ALLOW_GIT_PUSH",
            file_cfg,
            "allow_git_push",
            False,
        ),
        allow_query_token=_resolve_bool_flag(
            getattr(args, "allow_query_token", False),
            "AGY_ALLOW_QUERY_TOKEN",
            file_cfg,
            "allow_query_token",
            False,
        ),
        prefer_acp=not bool(getattr(args, "disable_acp", False)) and bool(file_cfg.get("prefer_acp", True)),
        data_dir=file_cfg.get("data_dir", ""),
        tls_enabled=bool(getattr(args, "tls", False) or file_cfg.get("tls_enabled", False)),
        tls_cert=getattr(args, "tls_cert", "") or os.environ.get("AGY_TLS_CERT") or file_cfg.get("tls_cert", ""),
        tls_key=getattr(args, "tls_key", "") or os.environ.get("AGY_TLS_KEY") or file_cfg.get("tls_key", ""),
    )
    return set_config(cfg)

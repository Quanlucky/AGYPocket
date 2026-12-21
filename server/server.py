#!/usr/bin/env python3
"""
AGY Pocket Gateway Server — Modular Entrypoint
All domain logic lives in `agy_gateway/`:
  - config.py         : configuration, TLS, process-tree cleanup, host stats
  - accounts.py       : multi-account profiles, login flow, usage/models cache, ACP probe
  - workspace.py      : projects, file tree, safe binary downloads, Git ops/checkpoints, VCD parser
  - conversations.py  : CLI/Desktop/Branch history, transcript/attachments parser, search, handoff notes
  - runs.py           : buffered SSE runs, JSONL persistence, interactive permission approval hub
  - acp_engine.py     : bidirectional `agy acp` JSON-RPC runner with live mobile permission approval
  - http_server.py    : compact REST/SSE router & `/deploy/bundle.tar.gz` packager
"""

from __future__ import annotations

import os
import sys
from pathlib import Path

_THIS_DIR = Path(__file__).resolve().parent
if str(_THIS_DIR) not in sys.path:
    sys.path.insert(0, str(_THIS_DIR))

# Safety fallback: if server.py was copied standalone to /opt/agy-pocket without agy_gateway/,
# try locating agy_gateway inside ~/projects/AGYPocket/server automatically.
if not (_THIS_DIR / "agy_gateway").is_dir():
    _fallback_dir = Path.home() / "projects" / "AGYPocket" / "server"
    if (_fallback_dir / "agy_gateway").is_dir():
        sys.path.insert(0, str(_fallback_dir))

from agy_gateway import VERSION  # noqa: E402
from agy_gateway.http_server import GatewayHandler, main  # noqa: E402

__all__ = ["VERSION", "GatewayHandler", "main"]


if __name__ == "__main__":
    main()

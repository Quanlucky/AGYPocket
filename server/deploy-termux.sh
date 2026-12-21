#!/data/data/com.termux/files/usr/bin/bash
# ==============================================================================
# AGY Pocket — Android Termux 本机高算力 Linux 节点一键部署 / 极速更新脚本
# 作用：
#   - 首次运行：完整安装 Termux + proot Ubuntu + agy CLI + 本机网关 (127.0.0.1:8765)
#   - 再次运行：自动识别已部署环境，跳过耗时的镜像测速与环境重装，2 秒拉取最新
#               server.py、安全停掉旧进程并自动重启新网关（保留全部配置与登录态）
# 参数：
#   --full    强制重新执行完整 5 步检查（仍保留 config.json 与已有 Ubuntu 容器）
# ==============================================================================
set -euo pipefail

# server.py 下载源（通过网关 /deploy/termux.sh 下载时会自动填入正确的 http/https 网关地址）
AGY_POCKET_BASE="${AGY_POCKET_BASE:-}"
FULL_MODE=0
if [ "${1:-}" = "--full" ]; then
  FULL_MODE=1
fi

if [ -z "${PREFIX:-}" ] || [[ "$PREFIX" != *"com.termux"* ]]; then
  echo "[!] 请在 Android Termux 应用内运行本脚本。"
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
mkdir -p "$HOME/projects" "$HOME/agy-pocket"

fetch_latest_server_py() {
  local tmp_tar="$HOME/agy-pocket/bundle.tar.gz.tmp"
  local tmp_dir="$HOME/agy-pocket/.bundle_stage"
  local tmp_file="$HOME/agy-pocket/server.py.tmp"
  rm -rf "$tmp_tar" "$tmp_dir" "$tmp_file"

  if [ -n "$AGY_POCKET_BASE" ]; then
    echo "  -> 正在从网关 $AGY_POCKET_BASE 拉取最新模块化网关包..."
    local base_url="$AGY_POCKET_BASE"
    local got_bundle=0
    if curl -fsSLk "$base_url/deploy/bundle.tar.gz" -o "$tmp_tar" 2>/dev/null; then
      got_bundle=1
    else
      local alt_base=""
      if [[ "$base_url" == http://* ]]; then
        alt_base="https://${base_url#http://}"
      elif [[ "$base_url" == https://* ]]; then
        alt_base="http://${base_url#https://}"
      fi
      if [ -n "$alt_base" ] && curl -fsSLk "$alt_base/deploy/bundle.tar.gz" -o "$tmp_tar" 2>/dev/null; then
        base_url="$alt_base"
        got_bundle=1
      fi
    fi

    if [ "$got_bundle" -eq 1 ] && [ -s "$tmp_tar" ]; then
      mkdir -p "$tmp_dir"
      if tar -xzf "$tmp_tar" -C "$tmp_dir" && [ -f "$tmp_dir/server.py" ] && [ -d "$tmp_dir/agy_gateway" ]; then
        if command -v python3 >/dev/null 2>&1; then
          python3 -m compileall -q "$tmp_dir/server.py" "$tmp_dir/agy_gateway"
        fi
        rm -rf "$HOME/agy-pocket/agy_gateway"
        mv -f "$tmp_dir/agy_gateway" "$HOME/agy-pocket/agy_gateway"
        mv -f "$tmp_dir/server.py" "$HOME/agy-pocket/server.py"
        chmod +x "$HOME/agy-pocket/server.py"
        rm -rf "$tmp_tar" "$tmp_dir"
        return 0
      fi
      rm -rf "$tmp_tar" "$tmp_dir"
    fi

    # 兼容旧版单文件网关回退
    echo "  -> 尝试兼容拉取单文件 server.py..."
    curl -fsSLk "$base_url/deploy/server.py" -o "$tmp_file"
  elif [ -f "$SCRIPT_DIR/server.py" ]; then
    cp "$SCRIPT_DIR/server.py" "$tmp_file"
    if [ -d "$SCRIPT_DIR/agy_gateway" ]; then
      rm -rf "$HOME/agy-pocket/agy_gateway"
      cp -r "$SCRIPT_DIR/agy_gateway" "$HOME/agy-pocket/agy_gateway"
    fi
  else
    echo "  -> 本地未找到 server.py，尝试从 GitHub 拉取..."
    if ! curl -fsSL "https://raw.githubusercontent.com/Quanlucky/AGYPocket/main/server/server.py" -o "$tmp_file"; then
      echo "[!] 无法自动下载 server.py（仓库可能为私有或网络受限）。"
      echo "    请通过已部署网关下载："
      echo "    AGY_POCKET_BASE=https://<服务器IP>:8765 bash deploy-termux.sh"
      rm -f "$tmp_file"
      return 1
    fi
  fi

  if [ ! -s "$tmp_file" ] || ! grep -q "AGY Pocket" "$tmp_file"; then
    echo "[!] 下载的 server.py 内容异常，已中止覆盖。"
    rm -f "$tmp_file"
    return 1
  fi
  if command -v python3 >/dev/null 2>&1; then
    python3 -m py_compile "$tmp_file"
  fi
  mv -f "$tmp_file" "$HOME/agy-pocket/server.py"
  chmod +x "$HOME/agy-pocket/server.py"
}

install_shortcuts() {
  cat > "$PREFIX/bin/agy-pocket-start" <<'EOF'
#!/data/data/com.termux/files/usr/bin/bash
termux-wake-lock 2>/dev/null || true
echo ">>> 启动 AGY Pocket 本机高算力节点 (http://127.0.0.1:8765)..."
echo ">>> 按 Ctrl+C 停止（提示：切后台请保持 Termux 通知栏常驻并关闭省电限制）"
exec proot-distro login ubuntu \
  --shared-tmp \
  --bind "$HOME/projects:/root/projects" \
  --bind "$HOME/agy-pocket:/root/agy-pocket" \
  -- bash -lc 'HOST_TZ="$(getprop persist.sys.timezone 2>/dev/null || /system/bin/getprop persist.sys.timezone 2>/dev/null || true)"; export TZ="${HOST_TZ:-Asia/Shanghai}" PATH="$HOME/.local/bin:$PATH"; python3 /root/agy-pocket/server.py --config /root/agy-pocket/config.json'
EOF
  chmod +x "$PREFIX/bin/agy-pocket-start"

  cat > "$PREFIX/bin/agy-pocket-login" <<'EOF'
#!/data/data/com.termux/files/usr/bin/bash
exec proot-distro login ubuntu \
  --shared-tmp \
  --bind "$HOME/projects:/root/projects" \
  --bind "$HOME/agy-pocket:/root/agy-pocket" \
  -- bash -lc 'export PATH="$HOME/.local/bin:$PATH"; agy login --no-browser'
EOF
  chmod +x "$PREFIX/bin/agy-pocket-login"

  cat > "$PREFIX/bin/agy-pocket-info" <<'EOF'
#!/data/data/com.termux/files/usr/bin/bash
TOKEN=$(python3 -c "import json; print(json.load(open('$HOME/agy-pocket/config.json')).get('token',''))")
echo "============================================================"
echo " AGY Pocket 本机节点配置（填入手机 App 节点页）"
echo " 地址  : http://127.0.0.1:8765"
echo " Token : $TOKEN"
echo " 工作区: $HOME/projects"
echo "============================================================"
EOF
  chmod +x "$PREFIX/bin/agy-pocket-info"
}

stop_old_gateway() {
  if command -v pkill >/dev/null 2>&1; then
    pkill -f "agy-pocket/server.py" 2>/dev/null || true
  fi
  if command -v python3 >/dev/null 2>&1; then
    python3 - <<'PYEOF' || true
import os, signal, socket, time

my_pid = os.getpid()
ppid = os.getppid()
killed = []
for entry in os.listdir("/proc"):
    if not entry.isdigit():
        continue
    pid = int(entry)
    if pid in (my_pid, ppid):
        continue
    try:
        raw = open(f"/proc/{pid}/cmdline", "rb").read()
        cmd = raw.replace(b"\x00", b" ").decode("utf-8", "ignore")
    except Exception:
        continue
    if "agy-pocket/server.py" in cmd or ("proot" in cmd and "agy-pocket/server.py" in cmd):
        try:
            os.kill(pid, signal.SIGTERM)
            killed.append(pid)
        except Exception:
            pass

if killed:
    deadline = time.time() + 2.5
    while time.time() < deadline:
        alive = []
        for pid in killed:
            try:
                os.kill(pid, 0)
                alive.append(pid)
            except OSError:
                pass
        if not alive:
            break
        time.sleep(0.2)
    for pid in killed:
        try:
            os.kill(pid, signal.SIGKILL)
        except OSError:
            pass

# Wait briefly for port 8765 to release
deadline = time.time() + 2.0
while time.time() < deadline:
    s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    try:
        s.settimeout(0.2)
        if s.connect_ex(("127.0.0.1", 8765)) != 0:
            break
    finally:
        s.close()
    time.sleep(0.2)
PYEOF
  fi
}

ubuntu_installed() {
  [ -d "$PREFIX/var/lib/proot-distro/installed-rootfs/ubuntu" ] && return 0
  if command -v proot-distro >/dev/null 2>&1; then
    proot-distro login ubuntu -- true >/dev/null 2>&1 && return 0
  fi
  return 1
}

# ==============================================================================
# 智能极速更新模式：检测到已部署环境时，跳过 5 步重装，自动更新 + 停旧进程 + 启动！
# ==============================================================================
if [ "$FULL_MODE" -eq 0 ] && [ -f "$HOME/agy-pocket/config.json" ] && ubuntu_installed; then
  echo "============================================================"
  echo " ⚡ AGY Pocket — 本机 Termux 节点极速更新"
  echo "   （已保留原 Token、项目目录、Ubuntu 环境与账号登录态）"
  echo "============================================================"
  echo "[1/3] 拉取最新版网关程序 server.py..."
  fetch_latest_server_py
  echo "[2/3] 刷新快捷命令并停止旧网关进程..."
  install_shortcuts
  stop_old_gateway
  echo "[3/3] ✅ 极速更新完成，正在自动启动新版网关..."
  echo ""
  exec "$PREFIX/bin/agy-pocket-start"
fi

# ==============================================================================
# 首次全新部署模式（或显式传入 --full）
# ==============================================================================
echo "============================================================"
echo " AGY Pocket — 本机 Termux 高算力节点部署向导"
echo "============================================================"

echo "[1/5] 安装 Termux 基础工具 (python / git / proot-distro / curl)..."
pkg update -y
pkg install -y python git proot-distro curl openssl-tool

echo "[2/5] 准备共享工作区目录 ~/projects 与网关配置 ~/agy-pocket..."
fetch_latest_server_py

CONFIG_FILE="$HOME/agy-pocket/config.json"
if [ ! -f "$CONFIG_FILE" ]; then
  TOKEN=$(python3 -c "import secrets; print(secrets.token_urlsafe(24))")
  cat > "$CONFIG_FILE" <<EOF
{
  "host": "127.0.0.1",
  "port": 8765,
  "token": "$TOKEN",
  "workspace_root": "/root/projects",
  "agy_bin": "agy",
  "default_mode": "auto"
}
EOF
  chmod 600 "$CONFIG_FILE"
else
  TOKEN=$(python3 -c "import json; print(json.load(open('$CONFIG_FILE')).get('token',''))")
fi

echo "[3/5] 安装并初始化 proot-distro Ubuntu ARM64（用于运行 Linux ARM64 版 agy 与编译链）..."
if ! ubuntu_installed; then
  proot-distro install ubuntu
else
  echo "  -> 检测到 Ubuntu 容器已存在，跳过重装（保留原有环境与登录态）。"
fi

echo "[4/5] 在 Ubuntu 环境内安装 Python3、Git、Icarus Verilog 与 Antigravity CLI..."
proot-distro login ubuntu --bind "$HOME/projects:/root/projects" --bind "$HOME/agy-pocket:/root/agy-pocket" -- bash -lc '
  set -e
  export DEBIAN_FRONTEND=noninteractive
  apt-get update -qq
  apt-get install -y -qq python3 git curl ca-certificates tzdata iverilog make g++ >/dev/null
  HOST_TZ="$(getprop persist.sys.timezone 2>/dev/null || /system/bin/getprop persist.sys.timezone 2>/dev/null || true)"
  HOST_TZ="${HOST_TZ:-Asia/Shanghai}"
  if [ -f "/usr/share/zoneinfo/$HOST_TZ" ]; then
    ln -snf "/usr/share/zoneinfo/$HOST_TZ" /etc/localtime
    echo "$HOST_TZ" > /etc/timezone
  fi
  if ! command -v agy >/dev/null 2>&1 && [ ! -x "$HOME/.local/bin/agy" ]; then
    echo "  -> 正在安装 Antigravity CLI (Linux ARM64)..."
    curl -fsSL https://antigravity.google/install.sh | bash || echo "  [提示] 如未自动装上 agy，请稍后运行 agy-pocket-shell 手动安装。"
  fi
'

echo "[5/5] 安装快捷启动命令 (agy-pocket-start / agy-pocket-login / agy-pocket-info)..."
install_shortcuts

echo ""
echo "============================================================"
echo " ✅ 本机 Termux 节点部署完成！"
echo "------------------------------------------------------------"
echo " 1) 首次登录 Google 账号：  agy-pocket-login"
echo " 2) 启动本机高算力网关：    agy-pocket-start"
echo " 3) 查看地址与 Token：      agy-pocket-info"
echo "------------------------------------------------------------"
echo " 地址  : http://127.0.0.1:8765"
echo " Token : $TOKEN"
echo "============================================================"
echo " 提示：以后更新只需再次运行同一条一键命令，会自动 2 秒极速更新并重启！"
echo "============================================================"

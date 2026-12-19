#!/data/data/com.termux/files/usr/bin/bash
# ==============================================================================
# AGY Pocket — Android Termux 本机高算力 Linux 节点一键部署脚本
# 作用：把你的安卓手机变成 127.0.0.1:8765 本地零延迟 Antigravity + Python/Verilog
#       工作站，充分利用手机大内存进行本地编译与仿真！
# 用法（在 Termux 中执行，任选其一）：
#   1) 从已部署的云端网关下载（无需访问 GitHub）：
#      curl -fsSLk https://<服务器IP>:8765/deploy/termux.sh -o deploy-termux.sh && bash deploy-termux.sh
#   2) 直接从 GitHub 下载（公开仓库）：
#      curl -fsSL https://raw.githubusercontent.com/Quanlucky/AGYPocket/main/server/deploy-termux.sh -o deploy-termux.sh && bash deploy-termux.sh
#   3) 将 server/ 目录下的 deploy-termux.sh 与 server.py 放在同目录直接运行：
#      bash deploy-termux.sh
# ==============================================================================
set -euo pipefail

# server.py 下载源（通过网关 /deploy/termux.sh 下载时会自动填入网关地址）
AGY_POCKET_BASE="${AGY_POCKET_BASE:-}"

if [ -z "${PREFIX:-}" ] || [[ "$PREFIX" != *"com.termux"* ]]; then
  echo "[!] 请在 Android Termux 应用内运行本脚本。"
  exit 1
fi

echo "============================================================"
echo " AGY Pocket — 本机 Termux 高算力节点部署向导"
echo "============================================================"

echo "[1/5] 安装 Termux 基础工具 (python / git / proot-distro / curl)..."
pkg update -y
pkg install -y python git proot-distro curl openssl-tool

echo "[2/5] 准备共享工作区目录 ~/projects 与网关配置 ~/agy-pocket..."
mkdir -p "$HOME/projects" "$HOME/agy-pocket"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
if [ -f "$SCRIPT_DIR/server.py" ]; then
  cp "$SCRIPT_DIR/server.py" "$HOME/agy-pocket/server.py"
elif [ -n "$AGY_POCKET_BASE" ]; then
  echo "  -> 本地未找到 server.py，从 $AGY_POCKET_BASE 拉取..."
  curl -fsSLk "$AGY_POCKET_BASE/deploy/server.py" -o "$HOME/agy-pocket/server.py"
else
  echo "  -> 本地未找到 server.py，尝试从 GitHub 拉取..."
  if ! curl -fsSL "https://raw.githubusercontent.com/Quanlucky/AGYPocket/main/server/server.py" -o "$HOME/agy-pocket/server.py"; then
    echo "[!] 无法自动下载 server.py（仓库可能为私有或网络受限）。"
    echo "    请将 server.py 放到本脚本同一目录，或通过已部署网关下载："
    echo "    AGY_POCKET_BASE=https://<服务器IP>:8765 bash deploy-termux.sh"
    exit 1
  fi
fi
chmod +x "$HOME/agy-pocket/server.py"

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
if [ ! -d "$PREFIX/var/lib/proot-distro/installed-rootfs/ubuntu" ]; then
  proot-distro install ubuntu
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
echo " 提示：如需在手机本机跑 Verilator，可在 Ubuntu 内执行："
echo "   proot-distro login ubuntu -- apt-get install -y verilator"
echo "============================================================"

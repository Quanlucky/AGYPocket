#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# AGY Pocket Ubuntu / Debian 一键部署脚本
# 适用于 1GB RAM + 2GB Swap 的轻量云服务器 / 自建 Linux 主机（带内存保护）
# ==============================================================================

PORT="${AGY_GATEWAY_PORT:-8765}"
INSTALL_DIR="/opt/agy-pocket"
RUN_USER="${SUDO_USER:-$(whoami)}"
RUN_HOME="$(eval echo "~${RUN_USER}")"
WORKSPACE_DIR="${AGY_WORKSPACE_ROOT:-${RUN_HOME}/projects}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if [[ "${EUID}" -eq 0 ]]; then
  SUDO=""
else
  SUDO="sudo"
fi

echo "============================================================"
echo "  AGY Pocket 轻量网关 — Ubuntu 一键部署"
echo "  运行用户 : ${RUN_USER}"
echo "  工作目录 : ${WORKSPACE_DIR}"
echo "  监听端口 : ${PORT}"
echo "============================================================"

echo ""
echo "[1/6] 检查基础依赖 (python3, git, curl)..."
${SUDO} apt-get update -qq
${SUDO} apt-get install -y -qq python3 git curl ca-certificates

echo ""
echo "[2/6] 检查 Swap 虚拟内存..."
SWAP_MB=$(free -m | awk '/^Swap:/ {print $2}')
echo "  当前 Swap 大小: ${SWAP_MB} MB"
if [[ "${SWAP_MB}" -lt 1024 ]]; then
  echo "  检测到 Swap 小于 1GB，正在自动创建 2GB Swap (/swapfile_agy)..."
  ${SUDO} fallocate -l 2G /swapfile_agy || ${SUDO} dd if=/dev/zero of=/swapfile_agy bs=1M count=2048
  ${SUDO} chmod 600 /swapfile_agy
  ${SUDO} mkswap /swapfile_agy
  ${SUDO} swapon /swapfile_agy
  if ! grep -q "/swapfile_agy" /etc/fstab; then
    echo "/swapfile_agy none swap sw 0 0" | ${SUDO} tee -a /etc/fstab >/dev/null
  fi
  echo "  2GB Swap 已启用。"
else
  echo "  Swap 已满足要求，保持不变。"
fi

echo ""
echo "[3/6] 可选安装轻量 Verilog 仿真工具 (iverilog)..."
if ! command -v iverilog >/dev/null 2>&1; then
  ${SUDO} apt-get install -y -qq iverilog || echo "  [提示] iverilog 安装跳过，可稍后手动 apt install iverilog"
else
  echo "  iverilog 已安装: $(command -v iverilog)"
fi

echo ""
echo "[4/6] 安装官方 Antigravity CLI (agy)..."
AGY_BIN=""
if [[ "${RUN_USER}" == "$(whoami)" ]]; then
  if ! command -v agy >/dev/null 2>&1; then
    curl -fsSL https://antigravity.google/install.sh | bash || curl -fsSL https://antigravity.google/cli/install.sh | bash
  fi
  AGY_BIN="$(command -v agy || echo "${RUN_HOME}/.local/bin/agy")"
else
  su - "${RUN_USER}" -c 'command -v agy >/dev/null 2>&1 || (curl -fsSL https://antigravity.google/install.sh | bash || curl -fsSL https://antigravity.google/cli/install.sh | bash)'
  AGY_BIN="$(su - "${RUN_USER}" -c 'command -v agy || echo "$HOME/.local/bin/agy"')"
fi
echo "  agy CLI 路径: ${AGY_BIN}"

echo ""
echo "[5/6] 安装 AGY Pocket 网关到 ${INSTALL_DIR}..."
${SUDO} mkdir -p "${INSTALL_DIR}" "${WORKSPACE_DIR}"
${SUDO} cp "${SCRIPT_DIR}/server.py" "${INSTALL_DIR}/server.py"
${SUDO} chmod +x "${INSTALL_DIR}/server.py"
if [[ -d "${SCRIPT_DIR}/agy_gateway" ]]; then
  ${SUDO} rm -rf "${INSTALL_DIR}/agy_gateway"
  ${SUDO} cp -r "${SCRIPT_DIR}/agy_gateway" "${INSTALL_DIR}/agy_gateway"
fi
if [[ -f "${SCRIPT_DIR}/deploy-termux.sh" ]]; then
  ${SUDO} cp "${SCRIPT_DIR}/deploy-termux.sh" "${INSTALL_DIR}/deploy-termux.sh"
  ${SUDO} chmod +x "${INSTALL_DIR}/deploy-termux.sh"
fi

CONFIG_FILE="${INSTALL_DIR}/config.json"
if [[ ! -f "${CONFIG_FILE}" ]]; then
  TOKEN=$(python3 -c "import secrets; print(secrets.token_urlsafe(24))")
  ${SUDO} tee "${CONFIG_FILE}" >/dev/null <<EOF
{
  "host": "0.0.0.0",
  "port": ${PORT},
  "token": "${TOKEN}",
  "workspace_root": "${WORKSPACE_DIR}",
  "agy_bin": "${AGY_BIN}",
  "default_mode": "auto"
}
EOF
  ${SUDO} chmod 600 "${CONFIG_FILE}"
  echo "  已生成新的随机访问密钥。"
else
  TOKEN=$(${SUDO} python3 -c "import json; print(json.load(open('${CONFIG_FILE}'))['token'])")
  echo "  保留已有配置文件: ${CONFIG_FILE}"
fi
${SUDO} chown -R "${RUN_USER}:${RUN_USER}" "${INSTALL_DIR}" "${WORKSPACE_DIR}"

echo ""
echo "[6/6] 配置 systemd 守护进程（带低优先级与内存保护）..."
RUN_UID="$(id -u "${RUN_USER}")"
${SUDO} loginctl enable-linger "${RUN_USER}" 2>/dev/null || true

SERVICE_FILE="/etc/systemd/system/agy-pocket.service"
${SUDO} tee "${SERVICE_FILE}" >/dev/null <<EOF
[Unit]
Description=AGY Pocket Lightweight Antigravity Gateway
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
User=${RUN_USER}
WorkingDirectory=${WORKSPACE_DIR}
Environment="HOME=${RUN_HOME}"
Environment="USER=${RUN_USER}"
Environment="LOGNAME=${RUN_USER}"
Environment="XDG_RUNTIME_DIR=/run/user/${RUN_UID}"
Environment="DBUS_SESSION_BUS_ADDRESS=unix:path=/run/user/${RUN_UID}/bus"
Environment="SSH_CONNECTION=127.0.0.1 0 127.0.0.1 22"
Environment="PATH=${RUN_HOME}/.local/bin:${RUN_HOME}/.antigravity/bin:/usr/local/bin:/usr/bin:/bin"
ExecStart=/usr/bin/python3 ${INSTALL_DIR}/server.py --config ${CONFIG_FILE}
Restart=on-failure
RestartSec=3

# 资源与稳定性保护：避免在 1GB 轻量主机上拖慢其他常驻服务
Nice=10
CPUQuota=80%
MemoryHigh=550M
OOMScoreAdjust=500

[Install]
WantedBy=multi-user.target
EOF

${SUDO} systemctl daemon-reload
${SUDO} systemctl enable agy-pocket.service
${SUDO} systemctl restart agy-pocket.service

if command -v ufw >/dev/null 2>&1 && ${SUDO} ufw status | grep -q "Status: active"; then
  echo "  检测到 UFW 防火墙已开启，正在放行 TCP ${PORT}..."
  ${SUDO} ufw allow "${PORT}/tcp" >/dev/null || true
fi

PUBLIC_IP=$(curl -fsS --max-time 4 https://api.ipify.org 2>/dev/null || echo "<YOUR_SERVER_IP>")

echo ""
echo "============================================================"
echo "  ✅ AGY Pocket 网关部署完成！"
echo "============================================================"
echo "  服务状态   : sudo systemctl status agy-pocket"
echo "  实时日志   : sudo journalctl -u agy-pocket -f"
echo "  服务器地址 : http://${PUBLIC_IP}:${PORT}"
echo "  访问密钥   : ${TOKEN}"
echo "============================================================"
echo ""
echo "  ⚠️ 最后还差 2 步（只需做一次）："
echo "  1. 登录你的 Antigravity 账号（刷现有月卡额度，免 API Key）："
echo "       agy login --no-browser"
echo "     按提示把链接复制到电脑浏览器登录，贴回授权码即可。"
echo "  2. 在云服务器防火墙 / 安全组入站规则中，放行 TCP 端口 ${PORT}。"
echo ""
echo "  完成后，打开手机上的 AGY Pocket App，填入上面的地址和密钥即可开控！"
echo "============================================================"

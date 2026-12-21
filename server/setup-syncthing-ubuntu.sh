#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# AGY Pocket — Linux 云端服务器 Syncthing 一键部署脚本
# 针对 1GB RAM + 2GB Swap 优化（Nice=15 + 内存保护，不影响其他服务）
# 用法：./setup-syncthing-ubuntu.sh <YOUR_PC_SYNCTHING_DEVICE_ID>
# ==============================================================================

WIN_DEVICE_ID="${1:-${SYNCTHING_PEER_ID:-}}"
if [[ -z "${WIN_DEVICE_ID}" ]]; then
  echo "[!] 请传入电脑端 Syncthing 设备 ID，例如："
  echo "    bash setup-syncthing-ubuntu.sh XXXXXXX-XXXXXXX-XXXXXXX-XXXXXXX-XXXXXXX-XXXXXXX-XXXXXXX-XXXXXXX"
  echo "    或先设置环境变量 SYNCTHING_PEER_ID 后再运行。"
  exit 1
fi
RUN_USER="${SUDO_USER:-$(whoami)}"
RUN_HOME="$(eval echo "~${RUN_USER}")"
PROJECTS_DIR="${RUN_HOME}/projects"
ST_CONFIG_DIR="${RUN_HOME}/.config/syncthing"

if [[ "${EUID}" -eq 0 ]]; then SUDO=""; else SUDO="sudo"; fi

echo "============================================================"
echo "  AGY Pocket — 安装并配置 Syncthing 自动双向同步"
echo "  同步目录 : ${PROJECTS_DIR}"
echo "  自动配对 : Windows PC (${WIN_DEVICE_ID})"
echo "============================================================"

echo "[1/5] 安装 Syncthing..."
if ! command -v syncthing >/dev/null 2>&1; then
  ${SUDO} apt-get update -qq
  ${SUDO} DEBIAN_FRONTEND=noninteractive NEEDRESTART_MODE=a apt-get install -y -qq syncthing
fi
syncthing --version

echo "[2/5] 初始化目录与 .stignore（排除 .git 与大缓存，绝不碰 GitHub 仓库）..."
mkdir -p "${PROJECTS_DIR}/.agy-sync/cloud_notes" "${PROJECTS_DIR}/.agy-sync/desktop_mirror"
cat > "${PROJECTS_DIR}/.stignore" <<'EOF'
// AGY Pocket Syncthing 忽略规则（双端通用）
/.tools
/.agy-pocket
/.agy-sync/uploads
/AGYPocket/android-app/build
/AGYPocket/android-app/app/build
/AGYPocket/android-app/.gradle
/AGYPocket/android-app/.kotlin
/AGYPocket/server/config.json
/AGYPocket/server/config.windows.json
/AGYPocket/*.apk

// 排除 .git 目录：防止跨系统冲突，保证 Git Push 仅在电脑端操作
**/.git
.git

**/node_modules
**/__pycache__
**/obj_dir
**/*.vcd
**/*.fst
**/*.ghw
**/*.db-wal
**/*.db-shm
EOF
${SUDO} chown -R "${RUN_USER}:${RUN_USER}" "${PROJECTS_DIR}"

echo "[3/5] 初始化 Syncthing 配置并绑定 Windows 电脑..."
su_run() {
  if [[ "${RUN_USER}" == "$(whoami)" ]]; then bash -c "$1"; else su - "${RUN_USER}" -c "$1"; fi
}
ST_MAJOR=$(syncthing --version | grep -oE 'v[0-9]+' | head -n1 | tr -d 'v' || echo "1")
if [[ "${ST_MAJOR}" -ge 2 ]]; then
  su_run "mkdir -p '${ST_CONFIG_DIR}' && ([ -f '${ST_CONFIG_DIR}/config.xml' ] || syncthing generate --home='${ST_CONFIG_DIR}')"
  LINUX_DEVICE_ID=$(su_run "syncthing --home='${ST_CONFIG_DIR}' device-id" | tr -d '\r\n')
  ST_EXEC="/usr/bin/syncthing serve --no-browser --no-restart --home=${ST_CONFIG_DIR}"
else
  su_run "mkdir -p '${ST_CONFIG_DIR}' && ([ -f '${ST_CONFIG_DIR}/config.xml' ] || syncthing -generate='${ST_CONFIG_DIR}')"
  LINUX_DEVICE_ID=$(su_run "syncthing -device-id -home='${ST_CONFIG_DIR}'" | tr -d '\r\n')
  ST_EXEC="/usr/bin/syncthing -no-browser -no-restart -home=${ST_CONFIG_DIR}"
fi

python3 - <<PYEOF
import xml.etree.ElementTree as ET
from pathlib import Path

cfg_path = Path("${ST_CONFIG_DIR}/config.xml")
tree = ET.parse(cfg_path)
root = tree.getroot()

# Remove default ~/Sync folder if present
for f in list(root.findall("folder")):
    if f.get("id") in ("default", "agy-projects"):
        root.remove(f)

# Ensure Windows device exists
win_id = "${WIN_DEVICE_ID}"
linux_id = "${LINUX_DEVICE_ID}"
existing_ids = {d.get("id") for d in root.findall("device")}
if win_id not in existing_ids:
    dev = ET.SubElement(root, "device", {
        "id": win_id,
        "name": "Windows-PC",
        "compression": "metadata",
        "introducer": "false",
        "autoAcceptFolders": "true"
    })
    ET.SubElement(dev, "address").text = "dynamic"

# Add agy-projects folder shared with Windows-PC
folder = ET.SubElement(root, "folder", {
    "id": "agy-projects",
    "label": "AntigravityProjects",
    "path": "${PROJECTS_DIR}",
    "type": "sendreceive",
    "rescanIntervalS": "3600",
    "fsWatcherEnabled": "true",
    "fsWatcherDelayS": "5",
    "ignorePerms": "true"
})
ET.SubElement(folder, "device", {"id": linux_id})
ET.SubElement(folder, "device", {"id": win_id})

# Limit memory/CPU footprint for 1GB VPS
opts = root.find("options")
if opts is not None:
    for tag, val in [
        ("maxFolderConcurrency", "1"),
        ("urAccepted", "-1"),
        ("autoUpgradeIntervalH", "0"),
    ]:
        el = opts.find(tag)
        if el is None:
            el = ET.SubElement(opts, tag)
        el.text = val

tree.write(cfg_path, encoding="utf-8", xml_declaration=True)
print("Configured Syncthing XML successfully.")
PYEOF

${SUDO} chown -R "${RUN_USER}:${RUN_USER}" "${ST_CONFIG_DIR}"

echo "[4/5] 配置低优先级 systemd 服务（保护轻量主机内存）..."
${SUDO} tee /etc/systemd/system/syncthing-agy.service >/dev/null <<EOF
[Unit]
Description=Syncthing Auto-Sync for AGY Pocket
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
User=${RUN_USER}
Environment="HOME=${RUN_HOME}"
Environment="GOMAXPROCS=1"
Environment="GOGC=25"
ExecStart=${ST_EXEC}
Restart=on-failure
RestartSec=5

# 低优先级+低内存保护：将闲置内存控制在 ~40-60MB
Nice=15
CPUQuota=40%
MemoryHigh=80M
MemoryMax=140M
OOMScoreAdjust=600

[Install]
WantedBy=multi-user.target
EOF

${SUDO} systemctl daemon-reload
${SUDO} systemctl enable syncthing-agy.service
${SUDO} systemctl restart syncthing-agy.service

if command -v ufw >/dev/null 2>&1 && ${SUDO} ufw status | grep -q "Status: active"; then
  ${SUDO} ufw allow 22000/tcp >/dev/null || true
  ${SUDO} ufw allow 22000/udp >/dev/null || true
fi

echo ""
echo "============================================================"
echo "  ✅ 云端 Syncthing 已启动！"
echo "  云端服务器设备 ID（复制下面这串回电脑端配对）："
echo ""
echo "    ${LINUX_DEVICE_ID}"
echo ""
echo "  提示：建议在云服务器安全组/防火墙放行 TCP+UDP 22000 端口以获得直连高速同步"
echo "       （不开端口也会自动走 Syncthing 加密中继同步）。"
echo "============================================================"

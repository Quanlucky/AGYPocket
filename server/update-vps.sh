#!/usr/bin/env bash
# 一键同步新版模块化网关（server.py + agy_gateway/ + deploy-termux.sh）到 /opt/agy-pocket 并重启服务
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
INSTALL_DIR="/opt/agy-pocket"
RUN_USER="${SUDO_USER:-$(whoami)}"
SUDO=""
[[ "${EUID}" -ne 0 ]] && SUDO="sudo"

echo ">>> 正在同步 AGY Pocket 模块化网关到 ${INSTALL_DIR}..."
${SUDO} mkdir -p "${INSTALL_DIR}"
${SUDO} cp "${SCRIPT_DIR}/server.py" "${INSTALL_DIR}/server.py"
${SUDO} chmod +x "${INSTALL_DIR}/server.py"
${SUDO} rm -rf "${INSTALL_DIR}/agy_gateway"
${SUDO} cp -r "${SCRIPT_DIR}/agy_gateway" "${INSTALL_DIR}/agy_gateway"
if [[ -f "${SCRIPT_DIR}/deploy-termux.sh" ]]; then
  ${SUDO} cp "${SCRIPT_DIR}/deploy-termux.sh" "${INSTALL_DIR}/deploy-termux.sh"
  ${SUDO} chmod +x "${INSTALL_DIR}/deploy-termux.sh"
fi
${SUDO} chown -R "${RUN_USER}:${RUN_USER}" "${INSTALL_DIR}/server.py" "${INSTALL_DIR}/agy_gateway"
[[ -f "${INSTALL_DIR}/deploy-termux.sh" ]] && ${SUDO} chown "${RUN_USER}:${RUN_USER}" "${INSTALL_DIR}/deploy-termux.sh"

# 确保服务器手动清理附件缓存时不会通过 Syncthing 同步删除电脑端文件
RUN_HOME="$(eval echo "~${RUN_USER}")"
STIGNORE_FILE="${RUN_HOME}/projects/.stignore"
if [[ -f "${STIGNORE_FILE}" ]] && ! grep -qxF '/.agy-sync/uploads' "${STIGNORE_FILE}"; then
  printf '\n/.agy-sync/uploads\n' >> "${STIGNORE_FILE}"
  ${SUDO} chown "${RUN_USER}:${RUN_USER}" "${STIGNORE_FILE}"
fi

echo ">>> 正在校验 Python 语法..."
python3 -m compileall -q "${INSTALL_DIR}/server.py" "${INSTALL_DIR}/agy_gateway"

echo ">>> 正在重启 agy-pocket 服务..."
${SUDO} systemctl restart agy-pocket
sleep 1
${SUDO} systemctl is-active --quiet agy-pocket && echo "✅ agy-pocket v5 (ACP 模块化网关) 已更新并正常运行！"

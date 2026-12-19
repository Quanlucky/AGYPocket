# AGY Pocket

轻量、高刷、端到端加密的 **Google Antigravity CLI (`agy`) 原生 Android 移动控制端** + **零依赖 Python 轻量网关**。

支持连接 **云端/自建 Linux 节点** 以及 **手机本机 Termux 高算力节点**，直接调用你 Antigravity 账号已有的订阅额度（无需额外消耗 API Key 费用）。

---

## 核心特性

* **极简 Liquid Glass 视觉 + 120Hz 高刷**：
  * 全宽无框 Markdown 对话流，自定义跨行统一列宽表格渲染，支持 **浅色液体玻璃 / 深色暗夜玻璃 / 跟随系统** 与多套渐变预设。
  * 原生 Release R8 + ART Baseline Profile 优化，安装包仅 **~1.7 MB**，锁定 120Hz 流畅滚动。
  * 支持系统字体切换、正文字号缩放（85%–125%）以及导入本地 `.ttf` / `.otf` 自定义字体。
* **多节点自由管理 + 本机 Termux 算力引擎 + TLS 证书锁定**：
  * 节点页首屏即可一键切换、固定置顶、编辑、添加或删除任意数量的远程 Linux / 本机节点；内置可折叠的 **本机 Termux 算力节点工具箱**。
  * 网关内置原生 **HTTPS / TLS 1.2+**，支持一键生成 10 年期 ECDSA 自签证书，并在 App 内 **一键提取并锁定 SHA-256 证书指纹（Certificate Pinning）**——无需域名即可防明文泄露与中间人劫持。
* **断网 / 切后台无损续传**：
  * 服务端独立后台运行 + 15 分钟事件环形缓冲，配合 Android 前台保活服务与任务完成通知；切网或锁屏后自动重连续传，不中断、不丢字。
* **智能对话体验与无头 Plan 规划模式**：
  * **分支对话默认折叠、点击展开**：侧边栏项目与全部对话支持分支树，默认收起保持清爽，点主对话或右侧 `[⎇ N]` 胶囊即可展开切换；支持在手机开分支与合并结论回主对话。
  * **分支与新对话自动命名**：首轮回复时流式自动生成简洁中文标题，语音/附件自动清理预览文案，零额外轮次开销。
  * **无头 Plan 只读规划模式**：在云端与 Termux 节点均支持只读规划模式，自由查阅代码与只读命令、禁止改动文件，不触发无头权限报错。
  * **原声多模态语音 & 附件直传**：内置 AAC 录音条，直接把原声发给多模态模型识别；支持相册图片、拍照、代码/PDF 文档上传。
  * **消息长按操作 & 路径直达代码/波形**：长按消息支持编辑重发、重新生成、开分支；AI 回复中的项目文件路径（如 `` `alu.v` ``、`` `server.py` ``、`` `dump.vcd` ``）直接点击即弹出语法高亮查看/编辑器或 120Hz VCD 波形查看器。
* **完整移动端代码、终端与硬件工具链**：
  * **多 Google 账号切换**：按主机隔离凭据目录，手动切换不同账号。
  * **代码块一键复制 & `▶ 运行`**：Shell 代码块一键直达实时流式终端（支持 `Ctrl+C` 中断）。
  * **项目文件浏览、在线轻度编辑、Git Diff 与 Push 安全锁**（默认开启防误推）。
  * **原生 120Hz VCD 数字波形查看器**：支持捏合缩放、信号搜索过滤、Hex/Dec/Bin 进制切换、双游标 `A / B` 测 `Δt` 并一键发给 AI 分析时序。

---

## 目录结构

```text
AGYPocket/
├── android-app/                  # Kotlin + Jetpack Compose 原生 Android 客户端
├── server/
│   ├── server.py                 # 零依赖 Python 3 HTTP/HTTPS + SSE 轻量网关 (~20MB RAM)
│   ├── deploy-ubuntu.sh          # Ubuntu / Debian 一键部署脚本 (systemd + 1GB 轻量主机保护)
│   ├── deploy-termux.sh          # Android Termux 本机高算力 Linux 节点一键部署脚本
│   ├── setup-syncthing-ubuntu.sh # 可选：低内存 Syncthing 双向同步部署脚本
│   ├── export_desktop_mirror.py  # 可选：同步电脑 Antigravity 桌面端历史对话镜像
│   └── config.example.json       # 服务端配置文件模板
├── LICENSE
└── README.md
```

---

## 快速上手（任选其一，或两者同时配置）

### 方式一：部署云端 / 自建 Linux 网关（推荐，24 小时在线）

**环境要求**：任意 Ubuntu / Debian Linux 主机（最低 **1 核 1 GB 内存 + 2 GB Swap** 即可流畅运行，Python 3.10+），且主机可访问 Google Antigravity 服务。

#### 1. 上传并运行一键部署脚本
将仓库中的 `server/` 目录传到你的 Linux 服务器并执行：

```bash
scp -r ./server <user>@<YOUR_SERVER_IP>:~/agy-pocket-src
ssh <user>@<YOUR_SERVER_IP>
chmod +x ~/agy-pocket-src/deploy-ubuntu.sh
~/agy-pocket-src/deploy-ubuntu.sh
```

脚本会自动完成：检查/创建 2GB Swap、安装基础依赖与 `agy` CLI、安装网关到 `/opt/agy-pocket/`、生成随机访问 Token，并注册带内存保护的 `agy-pocket` systemd 服务。

#### 2. 登录你的 Antigravity 账号
```bash
agy login --no-browser
```
按终端提示将授权链接复制到电脑或手机浏览器完成登录，再将回调授权码粘贴回终端即可。

#### 3. 开启 HTTPS / TLS 自签加密（公网强烈推荐）
```bash
sudo python3 /opt/agy-pocket/server.py --config /opt/agy-pocket/config.json --init-tls <YOUR_SERVER_IP>
sudo systemctl restart agy-pocket
```
> 记得在云服务器防火墙 / 安全组放行 **`8765/TCP`** 端口。

#### 4. 在手机 App 连接节点
1. 从 [Releases](https://github.com/Quanlucky/AGYPocket/releases) 下载安装最新版 `AGYPocket-vX.X.apk`；
2. 打开 App → 左上角菜单 → **设置 / 节点** → **`+ 添加节点`**；
3. 填入节点名称、地址（`https://<YOUR_SERVER_IP>:8765`）与脚本生成的 **Token**；
4. 若开启了自签 HTTPS，点击 **「一键提取并锁定证书指纹」**，核对指纹后点 **保存并测试** 即可开始使用。

---

### 方式二：部署手机本机 Termux 高算力节点（零云服务器成本）

适合旗舰大内存安卓手机，直接在本机 `127.0.0.1:8765` 运行 Ubuntu ARM64 容器 + `agy` + 本地编译/仿真工具。

1. 从 **F-Droid** 或 **GitHub** 安装最新版 **Termux**（请勿使用停止维护的 Play Store 旧版）。
2. 在 Termux 中任选以下方式下载并运行部署脚本：
   * **若已部署方式一的云端网关**（无需访问 GitHub）：
     ```bash
     curl -fsSLk https://<YOUR_SERVER_IP>:8765/deploy/termux.sh -o deploy-termux.sh && bash deploy-termux.sh
     ```
   * **直接从公开仓库下载**：
     ```bash
     curl -fsSL https://raw.githubusercontent.com/Quanlucky/AGYPocket/main/server/deploy-termux.sh -o deploy-termux.sh && bash deploy-termux.sh
     ```
   * **本地拷贝运行**：将 `server/deploy-termux.sh` 和 `server/server.py` 放到 Termux 同一目录下执行 `bash deploy-termux.sh`。
3. 部署完成后按提示依次执行：
   ```bash
   agy-pocket-login   # 首次登录 Google Antigravity 账号（国内网络需保持手机代理开启）
   agy-pocket-start   # 启动本机网关 (http://127.0.0.1:8765)
   agy-pocket-info    # 随时查看本机地址与 Token
   ```
4. 打开手机 **AGY Pocket** → **节点与服务器** → 展开底部 **「本机 Termux 算力节点工具」** → 点 **「一键填入本机 127.0.0.1:8765 节点」** 并填入上面显示的 Token 即可连接。

> **Termux 使用小贴士**：
> - `server.py` 会自动检测 Termux/proot 环境并跳过沙箱权限限制，无需额外配置；同时自动同步手机本地时区。
> - 建议在安卓系统电池设置中将 **Termux** 与代理 App 设为「无限制/允许后台运行」，防止锁屏断连。

---

### 可选：与电脑工作区双向同步（Syncthing + 桌面端对话镜像）

如果你希望手机云端改的代码与对话笔记自动同步回电脑（且**排除 `.git` 不干扰本地 Git 仓库**）：

1. 在电脑安装并运行 [Syncthing](https://syncthing.net/)，获取电脑的 **Device ID**。
2. 在 Linux 云服务器上执行：
   ```bash
   chmod +x ~/agy-pocket-src/setup-syncthing-ubuntu.sh
   ~/agy-pocket-src/setup-syncthing-ubuntu.sh <YOUR_PC_SYNCTHING_DEVICE_ID>
   ```
   按输出提示将云端 Device ID 添加回电脑 Syncthing 即可开始双向同步。
3. 如需把电脑 Antigravity 桌面端的历史对话镜像到手机只读查看，可在电脑运行（可配成定时任务）：
   ```bash
   python3 server/export_desktop_mirror.py --workspace "<YOUR_PROJECTS_DIR>"
   ```

---

## 自行编译 Android APK

需要 **JDK 17** 与 **Android SDK (API 36)**：

```bash
cd android-app
# 首次构建需配置 android-app/local.properties（sdk.dir=<Android SDK 路径>）
./gradlew assembleLabRelease
# 产物：android-app/app/build/outputs/apk/lab/release/app-lab-release.apk
```

---

## 常见问题

* **连不上云端节点（Connection timed out）**：请检查云服务器安全组/防火墙是否放行了 `8765/TCP`，并在服务器上执行 `sudo systemctl status agy-pocket` 确认服务处于 `active (running)`。
* **HTTPS 自签证书校验失败**：在 App 的编辑节点页面点击「一键提取并锁定证书指纹」，并与服务器 `--init-tls` 输出的 SHA-256 指纹核对一致。
* **如何更新服务器网关**：将新版 `server/server.py`（及 `deploy-termux.sh`）覆盖到 `/opt/agy-pocket/` 后执行 `sudo systemctl restart agy-pocket` 即可；Termux 节点覆盖到 `~/agy-pocket/server.py` 后重启 `agy-pocket-start`。

---

## License

[MIT License](LICENSE)

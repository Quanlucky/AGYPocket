# AGY Pocket

轻量、高刷、端到端加密的 **Google Antigravity CLI (`agy`) 原生 Android 移动控制端** + **零依赖 Python 轻量网关**。

专为开发者与芯片/嵌入式工程师打造：出门在外用手机随时操控云端或自建 Linux 主机上的 Antigravity Agent，直接调用你账号已有的 Plan 订阅额度（无需额外消耗 API Key 费用）。

---

## 核心特性

* **极简 Liquid Glass 视觉 + 120Hz 高刷**：
  * 全宽无框 Markdown 对话阅读流，支持 **浅色液体玻璃 / 深色暗夜玻璃 / 跟随系统** 与多套渐变主题。
  * 原生 Release R8 + ART Baseline Profile 优化，安装包仅 **~1.7 MB**，锁定 120Hz 丝滑滚动。
  * 支持精选系统字体族切换、正文字号缩放（85%–125%）以及直接导入本地 `.ttf` / `.otf` 字体。
* **多节点自由管理与端到端 TLS 加密**：
  * 自由添加、编辑、删除、固定置顶任意数量的远程 Linux / 本机节点。
  * 网关内置原生 **HTTPS / TLS 1.2+**，支持一键生成 10 年期 ECDSA 自签证书，并在手机端 **一键提取并锁定 SHA-256 证书指纹（Certificate Pinning）**——无需购买域名也能防公网明文泄露与中间人劫持。
* **断网 / 切后台无损续传**：
  * 服务端独立后台运行 + 15 分钟事件环形缓冲，配合 Android 前台保活服务与任务完成通知；进电梯、切 5G/Wi-Fi 或锁屏后自动重连续传，不中断、不丢字。
* **多模态原声语音 & 附件直传**：
  * 内置轻量原生 AAC 录音条，直接把原声语音发给 Gemini 多模态模型听懂（绕过系统语音转文字乱码，专业术语准确识别）；支持相册图片、拍照、代码/PDF 文档与音频上传。
* **完整移动端代码、终端与硬件工具链**：
  * **对话高频效率打磨**：长按消息支持编辑重发、重新生成、从当前步开分支；AI 回复中的代码路径（如 `` `alu.v` ``、`` `PROGRESS.md` ``、`` `dump.vcd` ``）直接点击即弹出代码高亮编辑器或波形查看器。
  * **分支对话**：同步桌面端对话与分支，支持在手机开分支与合并结论回主对话。
  * **多 Google 账号秒切**：按主机隔离存储凭据，额度不足时手机直接切换备用账号。
  * **代码块一键复制 & `▶ 运行`**：Shell 代码块一键直达实时流式终端（支持 `Ctrl+C` 中断）。
  * **文件浏览器 & 轻量编辑器 & Git Diff**：分级浏览项目目录、Verilog/Python/C/Scala 语法高亮、Markdown 渲染、在线轻度编辑保存，以及红绿行高亮 Git Diff 与分支管理（默认开启防误推 Git Push 安全锁）。
  * **原生 120Hz VCD 数字波形查看器**：专为 RISC-V / Verilog 仿真打造，支持捏合缩放、信号搜索过滤、Hex/Dec/Bin 进制切换、双游标 `A / B` 测 `Δt` 并一键发给 AI 查时序。

---

## 目录结构

```text
AGYPocket/
├── android-app/                  # Kotlin + Jetpack Compose 原生 Android 客户端
├── server/
│   ├── server.py                 # 零依赖 Python 3 HTTP/HTTPS + SSE 轻量网关 (~20MB RAM)
│   ├── deploy-ubuntu.sh          # Ubuntu / Debian 一键部署脚本 (systemd + 1GB VPS 内存保护)
│   ├── deploy-termux.sh          # Android Termux 本机高算力 Linux 节点一键部署脚本 (Lab 版)
│   ├── setup-syncthing-ubuntu.sh # 可选：低内存 Syncthing 双向同步部署脚本
│   ├── export_desktop_mirror.py  # 可选：同步电脑 Antigravity 桌面端历史对话镜像
│   └── config.example.json       # 服务端配置文件模板
├── LICENSE
└── README.md
```

---

## 快速部署

### 1. 部署云端 / Linux 网关（仅需 Python 3.10+）

将 `server/` 目录上传到你的 Ubuntu / Debian 服务器（1 核 1 GB 内存 + Swap 即可流畅运行）：

```bash
scp -r ./server <user>@<YOUR_SERVER_IP>:~/agy-pocket-src
ssh <user>@<YOUR_SERVER_IP>
chmod +x ~/agy-pocket-src/deploy-ubuntu.sh
~/agy-pocket-src/deploy-ubuntu.sh
```

登录你的 Antigravity 账号：

```bash
agy login --no-browser
```

### 2. 开启公网 HTTPS / TLS 加密（强烈推荐）

在服务器上执行一行命令即可自动生成自签 ECDSA 证书、写入配置并打印 SHA-256 指纹：

```bash
sudo python3 /opt/agy-pocket/server.py --config /opt/agy-pocket/config.json --init-tls <YOUR_SERVER_IP>
sudo systemctl restart agy-pocket
```

> 记得在云服务器防火墙 / 安全组放行 `8765/TCP` 端口。

### 3. 连接 Android 客户端

1. 从 Releases 下载安装最新版 `AGYPocket-vX.X.apk`（或自行编译）。
2. 打开 App → 侧边栏 **云端节点** → 点击 **`+ 添加节点`**：
   * 填写节点名称、网关地址（如 `https://<YOUR_SERVER_IP>:8765`）以及部署脚本生成的 **Token**；
   * 若使用自签 HTTPS，点击 **「一键提取并锁定证书指纹」** 核对无误后点 **保存并测试** 即可开始使用！

---

## 自行编译 Android APK

需要 **JDK 17** 与 **Android SDK (API 36)**，支持同时构建稳定版（`com.agypocket.app`）与可并存安装的本机 Termux 实验版（`com.agypocket.lab`）：

```bash
cd android-app
./gradlew assembleStableRelease assembleLabRelease
# 稳定版：android-app/app/build/outputs/apk/stable/release/app-stable-release.apk
# Lab 版：android-app/app/build/outputs/apk/lab/release/app-lab-release.apk
```

---

## License

[MIT License](LICENSE)

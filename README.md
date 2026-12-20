# Nova · Android 代理与 AI 管家工具箱

> 轻巧好用的网络管家：基于 **sing-box (libbox)** 的 Android VPN / 代理客户端，带原生 Jetpack Compose 界面、可自定义的主题系统、10 种界面语言，以及一个能调用工具、创造功能、甚至**自己写代码造插件**的 AI 管家。

> 当前版本：**v1.6.0**（versionCode 21，arm64-v8a，minSdk 24 / Android 7.0+）。

> 为保护节点、订阅与账号隐私，本仓库不包含任何真机运行截图或测试配置；界面请在安装 APK 后自行查看。

---

## ✨ 功能一览

### 代理与网络
- **真实 sing-box VPN 服务**：基于 libbox（sing-box）运行，支持导入订阅、分享链接和二维码；兼容 VLESS、VMess、Trojan、Shadowsocks、Hysteria2 / TUIC、AnyTLS 等节点（具体取决于 libbox 能力与节点配置）。
- **节点管理**：搜索、排序、分组、订阅自动更新；节点健康检查。
- **真实连接测速**：测速流量真实经过当前 VPN 节点，分延迟 / 下载 / 上传三段；公共测速源自动回退并记住上次可用源，支持停止与取消。
- **节点快速真实延迟**：对任意协议节点（含 Hysteria2 等 UDP/QUIC 节点）进行基于隧道的 HTTP 延迟测试，自动恢复原节点连接状态。
- **路由**：规则 / 全局 / 直连；可视化路由规则（域名、IP、端口、协议、应用包名、规则集等），支持拖拽排序、AI 辅助调整与撤销。
- **DNS**：本地 / UDP / TCP / TLS / HTTPS / QUIC / FakeIP 等 DNS 服务器与分流规则，可自定义最终 DNS。
- **分应用代理**：关闭 / 代理（仅勾选应用走 VPN）/ 绕过（勾选应用绕过 VPN）；全屏应用选择器，支持搜索、显示系统应用、自动选择常见需要代理的应用、真实图标懒加载。
- **网络工具与杂项**：可配置的连接测试链接、开机自动连接、Partial WakeLock、按流量计费、隐藏最近任务列表、网络变化 / 屏幕唤醒时重置出站连接、清除缓存等。
- **流量与连接状态**：实时上下行速率、累计流量、连接数、运行计时、引擎日志。

### 个性化外观
- 深色 / 浅色 / 跟随系统；多套基础色板与自定义强调色、每日配色刷新。
- **逐页独立自定义**：首页、节点、路由、AI、设置各自可设置背景色/内置渐变/相册背景图、主卡片与次级卡片颜色/图片、深色英雄区颜色、强调色、紧凑/舒适/宽松排版密度。
- 自定义应用内名称与图标（应用内显示；支持导出图标到相册、生成自定义桌面快捷方式）。
- 可收起的引导贴士；AI 管家头像、品牌名称与图标。

### Nova AI 管家
- **多服务商**：内置 DeepSeek、OpenAI、Anthropic、Gemini、xAI Grok、Kimi、通义千问、智谱 GLM、豆包、硅基流动、OpenRouter 等兼容服务商预设（具体模型目录见 `data/ModelCatalog.kt`），也支持自定义 OpenAI 兼容 / Anthropic / Gemini 接口；支持流式回复、思考强度控制、自定义系统提示与头像。
- **工具调用**：AI 可以直接读写 Nova 的节点选择、路由模式与规则、DNS、应用分流、连接设置，启动/停止/重载 VPN，测试真实连通性，修改主题配色/每页排版/品牌名称等；每次修改进入可撤销快照（支持撤销上一步/全部 AI 修改）。
- **标准模式**：只暴露上述 35 个原生工具，专注配置、诊断与外观调整。
- **创造模式**：额外拥有「给自己造功能」的能力：
  - **我的创造（声明式功能）**：AI 把一组已有工具步骤保存为可一键运行的卡片（例如「深蓝舒适模式」一键切换主题、配色和五个页面排版）；
  - **我的插件（真实代码插件）**：AI 用 **HTML + CSS + JavaScript** 写一个完整小应用作为插件源码并持久保存；点击卡片在沙箱 WebView 中渲染独立界面与逻辑，可通过 `Nova.call(tool, args)` 调用 Nova 的 35 个普通工具。插件重启后仍在；脚本异常、未处理 Promise 拒绝或 WebView 渲染进程崩溃会被**自动停用并保存 lastError**，下次打开直接跳过，不会让主程序崩溃。AI 可读取源码与报错后自动修复。
- 自定义 AI 头像、会话历史、停止生成。
- **消息与对话管理（v1.6.0 新增）**：
  - 每条用户消息下方有「复制」「修改」；每条 AI 回答（含错误提示）下方有「复制」，最新一轮回答还有「重新回答」；
  - **修改**：在弹窗里改完点「保存并重新生成」，会保留这条消息之前的历史，只替换这条用户消息，并自动删掉它之后的旧回答与工具调用记录，然后立刻让 AI 重新回答（弹窗会提示后续内容将被移除）；
  - **重新回答**：保留最后一条用户提问，只清掉这一轮旧回答/工具消息，让模型重新生成；不会重复添加用户消息；
  - **对话记录**：点历史记录里每行右侧的红色删除图标，会先弹出确认框，确认后**永久删除**该对话及其全部消息（不是归档）；若删除的是当前对话会自动切到最近的一条，若全删完会保留一条空白新对话。

### 创造模式的安全边界：为什么是 HTML/JS 沙箱，而不是内置 Termux

- **现状是刻意设计的安全沙箱**：AI 写的插件是 HTML/CSS/JS，在独立的 WebView 中运行，只能调用 `Nova.call(tool, args)` 暴露的普通工具。它不能直接读写手机文件、不能联网、不能加载本地原生库、不能修改 Nova 的 APK 或 Kotlin 代码。脚本报错、未处理 Promise 拒绝、渲染进程崩溃都会自动停用插件并保存 `lastError`，所以不会让主程序崩溃。这个边界让 AI 能安全地「给自己造界面和功能」，同时不会拿到整台手机。
- **不把 Termux 内置进主 APK 的原因**：
  1. Termux 是一个独立应用 + 完整 Linux rootfs，内置会明显增大 APK，并引入 GPL/第三方组件与持续安全更新负担；
  2. Android 10+ 对 `targetSdk 35` 的可写数据目录执行 W^X，不能像桌面 Linux 那样直接运行下载到 data 目录的 ELF 二进制，需要 proot / 特殊装载与适配；不同厂商 ROM 的后台限制、架构、存储与电量开销都不可控；
  3. 无限制 shell 等于把本地 API Key、订阅凭据、应用私有配置交给模型生成的命令：误删配置、`rm -rf`、挖矿/常驻进程、供应链投毒等风险无法靠提示词约束；
  4. AI 无法热改正在运行的原生 APK——重新编译、签名、安装需要用户手动完成，开放「自己改自己」也会破坏签名与可验证性。
- **如果你确实需要真实开发环境**：更合理的路线是做成**可选外挂模块**，而不是内置进主 APK：例如单独安装 Termux（用户主动创建共享目录），或未来提供可选的「Nova Lab」独立 APK/按需下载的 rootfs，采用用户显式授权的 proot 沙箱、命令白名单、独立工作目录，默认禁止读取 Nova 私有数据与自动更新自身。默认的普通用户仍使用零配置的 HTML/JS 插件。当前版本**没有**内置 Termux，也没有给 AI 真实 shell。

### 多语言
- 设置页可切换 10 种界面语言：**English、Français、简体中文、繁體中文、日本語、한국어、Русский、فارسی（波斯语）、العربية（阿拉伯语）、Español**；波斯语 / 阿拉伯语启用 RTL 从右到左布局。
- 约 965 条静态界面文案 × 9 种目标语言内置在 `assets/i18n/*.json`；部分运行时动态拼接的长文本仍可能显示中文原文。

### 底部导航
- 选中指示器采用弹簧动画在标签间**平滑滑动并伸缩**，图标颜色渐变、标签淡入淡出；切页带柔和淡入淡出。支持 RTL 镜像。

---

## 🆕 v1.6.0 更新（2026-12-20）

- **AI 消息操作**：复制用户消息 / AI 回答；修改任意用户消息并从该点重新生成；对最新回答点「重新回答」重试；错误提示同样可以复制或重新回答。
- **编辑 / 重试的历史处理**：新增纯函数 `ai/ChatTurnEditing.kt` 截断历史，避免留下孤立的 `tool` 结果或旧回答被发给模型；新增单元测试覆盖编辑、重试、非法编辑拒绝。
- **对话可真正删除**：历史对话每行的删除按钮会先弹出确认框，确认后从本地存储永久移除；删除当前对话自动切换到最近会话，全删后重置为空白新对话；新增「对话已删除」提示。
- **多语言**：新增的 8 条操作文案已补齐 English / Français / 繁體中文 / 日本語 / 한국어 / Русский / فارسی / العربية / Español，9 份语言包各 965 条键。
- **安全边界说明**：README 新增「为什么是 HTML/JS 沙箱而不是内置 Termux」一节；本版不内置 Termux，不开放 AI 对原生 APK 的自我修改。
- 测试：单元测试 **9/9** 通过；release 构建 arm64（versionCode 21 / versionName 1.6.0）。

---

## 📥 下载与安装

- 前往本仓库的 **[Releases](https://github.com/Ceres95373-droid/Nova/releases)** 页面下载：
  - `Nova-v1.6.0-arm64.apk` — 可直接安装的 arm64 版本（使用 Android debug 签名，适合侧载体验）；
  - `libbox.aar` — 编译源码所需的 sing-box 预编译 AAR（见下方「构建」）。
- 系统要求：Android 7.0+（API 24+），arm64-v8a。
- 安装 APK 后首次启动 VPN 需要允许系统的 VPN 连接请求；分应用代理的读取需要应用列表访问权限。

---

## 🛠 构建

### 环境
- JDK 17
- Android SDK Platform 35 + Build-Tools 35（设置 `ANDROID_HOME` 或在 `local.properties` 写 `sdk.dir=`）
- Gradle Wrapper（仓库自带 `gradlew` / `gradlew.bat`，Gradle 8.11.1）
- 网络可访问 Maven Central / Google Maven 以下载 AndroidX、Compose、OkHttp 等依赖

### 准备 libbox.aar
原始 `libbox.aar` 约 114 MB，包含了本项目不需要的 `armeabi-v7a` 与 `x86` 两种 ABI，体积超过普通 Git 仓库的单文件限制，因此本仓库没有把它直接提交。请从 Releases 下载为 Nova 裁剪后的 `libbox.aar`（约 55 MB，保留 **arm64-v8a + x86_64**）并放到：

```
app/libs/libbox.aar
```

> libbox 来自 [SagerNet/sing-box](https://github.com/SagerNet/sing-box) 的 Android 分支 / sing-box-for-android；其许可证与版权归原作者所有，详见 `third_party/sing-box-LICENSE.txt`。如需完全从源码构建核心，请参考上游 sing-box 仓库的 Android / libbox 构建说明。

### 编译
```bash
# 单元测试 + arm64 Debug
./gradlew :app:testDebugUnitTest :app:assembleDebug

# arm64 release（当前 release 复用 debug 签名，仅供个人侧载）
./gradlew :app:assembleRelease

# 同时构建 x86_64（用于模拟器）
./gradlew :app:assembleDebug -PnovaAbis=arm64-v8a,x86_64
```
Windows 下使用 `gradlew.bat`。产物在 `app/build/outputs/apk/`。

> release 构建目前使用 Android debug 签名（`app/build.gradle.kts` 中 `signingConfig = debug`），不适合直接上架应用商店；如需分发请替换为你自己的发布签名。

---

## 🧱 项目结构

```
Nova/
├─ app/
│  ├─ build.gradle.kts
│  ├─ libs/README.md              # libbox.aar 放置说明（AAR 通过 Releases 分发）
│  └─ src/main/
│     ├─ AndroidManifest.xml
│     ├─ assets/i18n/             # 9 份语言包（约 965 条 × 9）
│     ├─ res/                     # 图标、启动页、品牌资源
│     └─ java/com/nova/toolbox/
│        ├─ NovaGraph.kt          # 手写依赖图（repo / engine / tools / ai）
│        ├─ NovaApplication.kt
│        ├─ MainActivity.kt
│        ├─ data/                 # 数据模型、持久化、迁移、AI 服务商目录
│        ├─ engine/               # sing-box VPN 服务、配置生成、引擎控制、网络监控
│        ├─ net/                  # 订阅解析/导入、分享链接、真实测速
│        ├─ ai/                   # AI 协议（OpenAI/Anthropic/Gemini）、工具执行器、对话管理、编辑/重试历史处理
│        └─ ui/
│           ├─ NovaRoot.kt        # 根布局、主题解析、动画底部导航
│           ├─ theme/             # 调色板、主题颜色 token、主题解析
│           ├─ i18n/              # I18n 状态 + Text 包装 + 语言列表
│           ├─ components/        # NovaCard / PillButton / NovaDialog 等公共组件
│           └─ screens/           # 首页、节点、路由、AI、设置、主题工作室、插件运行时等
├─ branding/                      # 图标/旗帜/服务商 logo 生成脚本与素材
├─ third_party/sing-box-LICENSE.txt
├─ LICENSE                        # GNU GPL v3
└─ README.md
```

### 关键模块说明
- **`engine/ConfigBuilder.kt`**：把 Nova 的节点、路由、DNS、分应用等设置转换为 sing-box JSON 配置。
- **`engine/NovaVpnService.kt`**：Android `VpnService`，保持前台服务、启动/重载/停止 sing-box 核心、统计数据、唤醒锁等。
- **`ai/NovaToolExecutor.kt`**：35 个普通工具 + 创造模式的功能/插件工具（`create_feature`、`run_feature`、`create_plugin`、`update_plugin` 等）；所有写操作有参数校验与撤销快照。
- **`ai/AiProtocol.kt`**：三种服务商的请求构造、SSE 流式解析、思考模式适配、DeepSeek 混合模型兼容与网络通道回退。
- **`ui/screens/PluginRuntime.kt`**：AI 自造插件沙箱——WebView + JavaScript 桥 + 错误/崩溃熔断。
- **`ui/i18n/I18n.kt` + `NovaText.kt`**：运行时字符串查表翻译 + RTL。

---

## 🔐 权限与隐私说明

应用在 `AndroidManifest.xml` 中声明的权限及用途：
- `INTERNET`、`ACCESS_NETWORK_STATE`、`CHANGE_NETWORK_STATE`、`ACCESS_WIFI_STATE`：连接节点、订阅与测速，读取网络状态。
- `FOREGROUND_SERVICE`（及 systemExempted 类型）：保持 VPN 前台服务。
- `POST_NOTIFICATIONS`：VPN 状态通知。
- `CAMERA`：仅用于扫描节点分享二维码（可选，不授权也可手动粘贴导入）。
- `QUERY_ALL_PACKAGES`：分应用代理列表需要读取已安装应用名称、图标与包名；应用列表仅在本机使用，不上传。
- `RECEIVE_BOOT_COMPLETED`、`WAKE_LOCK`：可选的自动连接、VPN 运行期间保持唤醒功能。

数据与隐私：
- 节点、订阅、路由、聊天记录、AI 服务商配置（含 API Key）、头像、插件源码与功能均**仅保存在本机应用私有目录**。
- Nova 没有自建服务器、没有账号系统、不收集遥测。AI 请求直接发送到你在设置中配置的服务商接口；测速与连通性测试会访问公共目标（Cloudflare / CacheFly / Hetzner / OVH / httpbingo / httpbin / JSONPlaceholder / gstatic 等，可在设置中修改测试链接）。
- 自造插件运行于沙箱 WebView：禁止直接访问文件/系统 API与外部网络，只能通过 `Nova.call` 调用已有普通工具；故障自动停用。请只运行你信任的 AI 生成插件。
- 请勿把包含 API Key、订阅 Token、私钥等敏感信息的配置文件或截图提交到公开 Issue。

---

## ⚠️ 已知限制

- 仅提供 arm64-v8a 的正式 APK；x86_64 仅用于模拟器调试构建。
- release 构建使用 debug 签名，仅供个人使用与学习交流；请勿将其作为生产级安全产品分发。
- 语言翻译覆盖静态 UI 文案；运行时动态拼接的句子（如「共 N 个节点」、工具返回长文本、AI 自己生成的中文回复、日志）大多仍为中文或原语言。
- AI 自造插件是 WebView 沙箱中的 HTML/CSS/JS，不是任意原生代码或 Linux 终端；能力受 Nova 提供的工具与 JS 桥限制。AI 生成的插件/文案质量取决于模型，可在应用内继续让 AI 修改。
- 不同厂商 ROM 对后台保活、开机自启、分应用列表读取的差异可能影响相关功能，需要用户在系统设置中授予相应权限。

---

## 📄 许可证与致谢

- 本项目以 **GNU General Public License v3.0** 发布，详见 [LICENSE](LICENSE)。
- **sing-box / libbox**：Copyright © SagerNet / sing-box 贡献者，GPLv3；详见 `third_party/sing-box-LICENSE.txt` 与上游仓库。
- Jetpack Compose、AndroidX、OkHttp、Kotlin Serialization、ZXing、CameraX 等依赖遵循各自的开源许可证。
- 感谢所有开源社区作者与测试反馈者。

> 本项目仅供学习、研究与个人网络管理使用；使用、分发或修改请遵守 GPLv3 及所在地法律法规。
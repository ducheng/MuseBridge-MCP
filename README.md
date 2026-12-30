# MuseBridge MCP

**免蓝牙、免云手机，让任何支持 Streamable HTTP MCP 的 AI（如 Muse / Claude / Cursor 等）远程控制 Android 真机。**

包含完整三端源码：**Android 2.2 客户端**（苹果大圆角高饱和 UI + 灵动思考悬浮窗 + 完整输入法打字/手势 + 五重防杀后台）+ **Node.js 轻量中转服务** + **Cloudflare Worker 边缘代理**。

---

## 核心特性

- **实时可视化「AI 思考过程」**：顶部灵动悬浮窗实时显示当前步骤序号、`🧠 AI 思考意图`、执行耗时与历史轨迹；点击屏幕时在目标位置闪现青色定位光环；进入主界面自动隐藏不遮挡标题。
- **9 项完整真机 MCP 工具**（含输入法打字 & 四向真实手势）：
  | 工具名 | 能力说明 |
  | --- | --- |
  | `device_health` | 查询在线状态、授权应用列表、亮屏/锁屏状态、当前前台应用与键盘弹出状态 |
  | `phone_open` | 按应用名或包名启动已授权应用 |
  | `phone_screen` | 扫描当前界面结构化元素（带编号 `#i`、`input/button/text`、文本/hint、中心坐标）与 `ime_visible` |
  | `phone_tap` | 支持按元素编号 `index`（无重名冲突）、文字 `label` 或坐标 `x/y` 点击，自动手势兜底 |
  | `phone_type` | 自动点选搜索框唤起系统输入法键盘，写入文字（`ACTION_SET_TEXT` + 剪贴板粘贴兜底）并可选自动回车/搜索 |
  | `phone_key` | 发送 `search` / `enter` / `clear` / `back` / `home` |
  | `phone_swipe` | `up` / `down` / `left` / `right` 真实手指滑动手势（兼容淘宝/美团等自定义滚动容器） |
  | `phone_back` | 返回上一页（或收起键盘） |
  | `phone_home` | 回到手机桌面 |
- **苹果风格高饱和圆角 UI + 五重防杀后台**：
  - iOS 分组浅灰画布 + 22–26dp 大圆角卡片 + 高饱和渐变英雄状态卡 + 2×2 控制中心权限磁贴；
  - 前台常驻服务（`dataSync` + `stopWithTask=false`）+ `PARTIAL_WAKE_LOCK` + `WifiLock` + 每 25 秒 `AlarmManager.setAndAllowWhileIdle` 心跳探测 + 亮屏/切网/页面活跃自愈重连 + ColorOS/一加防杀直达引导。
- **安全护栏（默认开启）**：
  - 自动过滤并禁止勾选银行、支付、钱包、微信、密码管理器、系统设置等敏感应用；
  - 严格屏蔽密码输入框（`isPassword()`），锁屏期间拒绝点击操作；
  - 拦截「立即支付 / 确认支付 / 转账 / 删除 / 提交订单 / 结算」等高危按钮；
  - 双密钥分离（`PHONE_KEY` 与 `MCP_KEY` 必须不同且 ≥ 48 位），恒定时间比对防时序攻击。

---

## 系统架构

```text
AI 客户端 (Muse / MCP Client)
   │  HTTPS POST /mcp (Bearer MCP_KEY)
   ▼
Cloudflare Worker (可选，提供受信任的 *.workers.dev 域名与 CORS 处理)
   │  HTTPS Proxy
   ▼
自建中转服务 (server/server.cjs, Node.js + ws, systemd + Nginx TLS)
   │  WSS /phone (Bearer PHONE_KEY, 国内直连低延迟)
   ▼
Android 真机 (Muse 单机助手 v2.2, AccessibilityService + KeepAliveService)
```

---

## 目录结构

```text
MuseBridge-MCP/
├── android/              # Android 2.2 客户端源码与命令行编译脚本（无需 Android Studio）
├── server/               # 轻量 Node.js MCP <-> WebSocket 中转服务、Nginx 与 systemd 配置
├── cloudflare-worker/    # Cloudflare Workers 免费边缘反代入口
├── scripts/              # 一键端到端 MCP 测试脚本
├── .env.example          # 密钥与地址配置模板（切勿提交真实 .env）
├── SECURITY.md           # 安全规范与开源注意事项
└── LICENSE               # MIT License
```

---

## 快速部署（3 步跑通）

### 第 1 步：生成双密钥并部署中转服务（Linux VPS）

```bash
# 生成两把不同的 64 位随机十六进制密钥
echo "PHONE_KEY=$(openssl rand -hex 32)" > .env
echo "MCP_KEY=$(openssl rand -hex 32)" >> .env
```

将 `server/` 目录上传至服务器 `/opt/musedive`：

```bash
cd /opt/musedive
npm ci --omit=dev
# 将 .env 放到 /etc/musedive.env (chmod 600 /etc/musedive.env)
sudo cp musedive.service /etc/systemd/system/
sudo systemctl daemon-reload && sudo systemctl enable --now musedive
```

在你的 Nginx HTTPS 站点配置中引入 `server/musedive.conf` 并重载 Nginx，确保 `https://<your-relay-domain>/musedive/status` 可达。

### 第 2 步：（可选）部署 Cloudflare Worker 入口

如果目标 AI 客户端（如 Muse）需要标准受信任域名（不认 `sslip.io` 等动态域名）：

```bash
cd cloudflare-worker
# 编辑 wrangler.jsonc，将 UPSTREAM_BASE 改为你的 https://<your-relay-domain>/musedive
npx wrangler login
npx wrangler deploy
```

部署后会获得 `https://musedive-bridge.<your-subdomain>.workers.dev/mcp`。

### 第 3 步：本地编译 Android APK（密钥按需本地注入）

确保本机已安装 JDK 17+ 与 Android SDK（`build-tools/35.0.0`、`platforms/android-35`），然后：

```bash
cp .env.example .env
# 在 .env 中填入你的 PHONE_KEY 和 MUSE_WS_URL（例如 wss://your-domain/musedive/phone）
cd android
bash build.sh
adb install -r ../dist/Muse-Bridge.apk
```

> **安全提示**：`build.sh` 仅在本地编译时注入 `.env` 中的默认密钥，并已通过 `.gitignore` 屏蔽 `dist/`、`*.apk` 与 `.env`。**切勿将包含个人 `PHONE_KEY` 的编译产物上传至公开仓库或 Release！**

---

## 在 Muse 中配置连接器

进入 `Settings → Connectors → Add Custom Connector`：

| 配置项 | 填写内容 |
| --- | --- |
| Name | `MuseBridge` |
| URL | `https://musedive-bridge.<your-subdomain>.workers.dev/mcp`（或自建域名 `/musedive/mcp`） |
| Transport | `Streamable HTTP` |
| Authentication | `Bearer Token` |
| Token | `.env` 中的 `MCP_KEY` 值（不要加 `Bearer ` 前缀） |

---

## 端到端测试

```bash
source .env
export MCP_URL="https://musedive-bridge.<your-subdomain>.workers.dev/mcp"
bash scripts/test-mcp.sh
```

## License

MIT License — 仅供个人效率提升与技术研究使用，请严格遵守所在平台规则与隐私安全规范。

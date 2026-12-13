# 废弃工具清理核验（2026-11-25）

基线 `257d46c`（3.1-fix-2），改动位于 `dev`，尚未提交。按用户要求下线语音合成、LAN WebUI，
再复核脚本、运行入口、实际资产（含被 Git 忽略的文件）、原生代码、资源和文档引用。
没有仅凭引用数量判定模块是否可删除。

## 清理结果

两轮累计删除 83 个文件：`scripts/` 19 个、随包 assets 7 个，其余为原生实现、布局、图形和源文档。
第二轮追加删除 51 个文件，清理 90 个无引用字符串键（三语言同步）和 38 个无引用 drawable。

| 范围 | 依据与联动处理 |
| --- | --- |
| LAN WebUI | 删除两套 node 代理、Kotlin 代理、关闭接收器、访问码对话框；移除设置、服务恢复、桥设置项、Manifest 接收器和资源，更新 README 与通知/审计文档 |
| 语音合成 | 删除 `say`、系统/Edge TTS 实现及专用 WebSocket 依赖；移除 `/say`、完成播报、测试设置行和服务查询；修正 App 内指令与无障碍边界文档 |
| 旧完整 runtime | 删除旧 app-prefix 构建/压缩/ABI 检查、MANIFEST 与 `.abi`；继续追踪后删除 `RuntimeUpdater`、`RuntimeFeed`、`RuntimeInstaller`、`RuntimeHandler` 和隐藏更新对话框 |
| 旧换树接口 | `/runtime/*` 虽在 feed 查询中声明停用，stage/apply 等路由仍可调用，且活动根目录已经是 Termux 的 `usr`；移除整条链路，启动直接用 `BootstrapInstaller`，重启直接调用监督器。当前 `dsh-update` 不依赖这些端点，保留其引擎层更新与回滚 |
| 旧 planner | 移除只读写旧 tasks 文件的 `/daemon/status`、`/daemon/stop` 路由与实现 |
| 废弃悬浮条 | `TickerBar` 没有创建入口；删除它、仅供它调用的 `SessionTail` 和布局；保留当前 `StatusOverlay`、`ProgressHub`、会话标题读取、完成事件监听和后者需要的 `ZstdTail` |
| 无消费者状态 | 删除只写不读的 `LastAction` 偏好记录，当前浮窗动作行仍由 `StatusOverlay` 维护 |
| 失效工具 | 删除旧 extension catalog 审计、整前缀重打包、重复 android.jar 提取、旧 narrow 插件探针、旧包名/Windows adb 探针、Root 自动启动/冒烟脚本和无部署来源的 full-check-deps 包装器；保留真正的 `.mjs` 审计入口 |
| 当前工具缺陷 | 随包 `webview-cdp.mjs` 的帮助模板曾把 Shell `${TMPDIR:-/tmp}` 当 JS 插值，整个助手无法解析；改为字面量，并实际运行助手帮助确认成功 |
| 孤立资源 | 删除旧扩展商店、菜单和 spinner 布局，并按实际 Kotlin/XML 引用清理字符串与图形；同步移除 i18n 脚本中不再执行的 catalog/MANIFEST 检查 |

## 复核与保留

`rg --files` 会隐藏被 Git 忽略的资产，不能作为最终打包输入清单。
实际文件遍历发现 node-pty JS 适配器虽然参与本地打包，却被 `node_modules/` 规则漏掉版本跟踪。
保留并恢复其运行时部署链，补齐 `.gitignore` 例外，使两份源码出现在待提交文件中；同时验证 APK
内的适配器字节与源码一致。没有将它当废弃代码删除。

保留 `tools/ortshim/`（对应仍部署的 PP-OCR Python 绑定）、`assets/js/share-voice-*.js`
（由 `WebViewJs` 加载，属于输入接入），以及当前引擎构建/依赖审计/补丁/feed 生成链。
浮窗取证解析器与本地嵌入测量仍有实际用途；修正其旧窗口类型说明，明确 Root 专项采样不属于 Normal 验收。
旧版镜像源、Corepack 固定路径、pnpm 不在 PATH、日志路径和固定端点计数等过时说明已修正。

## 升级残留

启动清理旧 LAN/TTS 偏好及 LAN 通知通道，不再部署或启动这些工具。
`RetiredAgentTools` 仅删除指纹匹配的旧 `say`、LAN 代理和两篇 LAN 文档；gate 的解释器/库路径
还原占位符后再比对。用户改写的同名文件、符号链接及符号链接目录保留，不递归清理用户目录。
测试用 `say.fixture` 不进入 APK。移除旧更新器不会主动删除设备上的旧运行时目录或用户数据。

## 验证

- `bash scripts/acceptance.sh`：22 项通过，含工具/实际资产边界新门禁、引擎升级、纪律提醒、文档、i18n、悬浮窗边界、JVM、Release 构建和 APK 断言。
- JVM：40 项，0 失败/错误/跳过；包含 3 项旧工具清理、重复执行、用户替换文件/符号链接保护回归。
- `bash scripts/probes/flicker/selftest.sh`：62 项解析器自检通过，不访问设备。
- APK：不含旧 tools/runtime/extensions 目录、say 或 LAN 文档；DEX 不含已删除的旧更新器、悬浮条、LAN 与 Edge TTS 类；PTY 适配器仍在且与源码一致。
- 新门禁逐个完成 23 个 Python、42 个 Shell、15 个 JS/MJS 语法检查；实际运行 `webview-cdp.mjs`，退出码 0，帮助文本保留正确的 Shell 展开。语法检查不构成真机 PTY/CDP 端到端证明。
- 文档端点门禁：859 处引用、86 条实际路由；23 篇产物文档与仓库副本一致。
- `git diff --check`：通过。
- 当前无连接设备，本次未装机、未执行真机验收，未使用 Root/Shizuku。未评测清理后的 UI 实机行为。

未修改版本号或重发版本；本记录不把历史真机结果作为本次清理后的运行证明。

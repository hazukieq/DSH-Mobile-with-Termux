# 终端 ESC / 双指缩放、内置文档去上游仓库、移除多余能力（2026-12-13）

对应本轮用户要求：`DSH-MOBILE.md` 去掉上游仓库地址；终端修「实体 ESC 退出页面」、
支持双指缩放。（字体方案曾改为随包霞鹜文楷等宽，随后按用户要求撤回，终端仍用系统等宽。）
全程 ADB + 应用 UID，未用 Root / Shizuku。

## 环境

| 项 | 值 |
| --- | --- |
| 设备 | vivo PA2353（OriginOS HD / Android 14 / API 34，2800×1840，外接 vivo Smart Keyboard Air） |
| 应用 | `com.termux` 3.1-fix-2（versionCode 690，本轮未加版本号，沿用未发布状态） |
| 安装 | `adb install -r -d` 覆盖安装，保留数据；`lastUpdateTime=2026-12-13 19:30:41` |
| 构建 | `flock /tmp/dsh-gradle.lock gradle assembleRelease -Pabi=arm64-v8a`；APK 328 MB（新增字体 25 MB） |

## 1. 内置文档去上游仓库

- `assets/agents/DSH-MOBILE.md` 头部只保留本仓库
  `https://github.com/hazukieq/DSH-Mobile-with-Termux`，删掉派生仓库与引擎上游仓库两个链接；两处「fork repo」引用改为随包文档
  （`docs A11Y-SCOPE` / `docs PAYMENT-LINKS`）。文档版本 `v82 → v83`，装机后自动重写。
- 起因是设备上另一次会话的复盘：模型把头部第 5 行的上游仓库当成「项目主页」，
  直接去派生仓库（api.github.com）拉源码。现在文件内不再有第二个仓库地址。

## 2. 实体 ESC 退出终端页

**根因**：`getevent` 抓到的实体 ESC 是 `EV_KEY KEY_ESC`（scan code 1，见
`artifacts/.../getevent-physical-esc.log`），但 Android 9+ 起不少 ROM（vivo 智能键盘官方宣传
「独立 ESC 键一键返回」）在系统层把它当 **BACK** 派发；旧代码对 BACK 走 `onBack()` →
`finish()`，于是按 ESC 就把终端页关掉（本轮在旧包上复现两次）。

**修复**（`TerminalKeys` / `TerminalActivity` / `TerminalView`）：

- `KEYCODE_ESCAPE` 一律写成 `0x1B`；`KEYCODE_BACK` 只有「来自实体键盘（source 含
  `SOURCE_KEYBOARD` 且 `deviceId >= 0`）」才当 ESC，系统注入的 BACK（`deviceId < 0`）仍退出页面；
- 三条入口都覆盖：`TerminalActivity.dispatchKeyEvent`、`TerminalView.onKeyDown/onKeyUp`、
  以及软键盘显示时先于 IME 的 `TerminalView.onKeyPreIme`（Trime 会自己吞硬件键）；
- 终端页显式 `android:enableOnBackInvokedCallback="false"`，BACK 固定走键事件；
- 单测 `TerminalKeysTest`（6 例，含触摸/鼠标/手柄 source 不得误判）通过。

**验证**：终端里跑 `cat -v` 后按实体 ESC，屏幕出现 `^[`（`term_escdeliver.png`），
`topResumedActivity` 仍是 `TerminalActivity`；`adb shell input keyevent 4`
（`deviceId=-1`）仍正常退出，日志 `onBack scrolledBack=false → onDestroy finishing=true`。

## 3. 双指缩放

- `TerminalView.onTouchEvent` 增加 `ACTION_POINTER_DOWN/MOVE/POINTER_UP` 分支：以两指初始
  间距换算字号，手势期间只重绘、不改 PTY 行列，结束时一次性 `resize()` 并落盘
  `term_font_sp`（与菜单 ± 共用偏好，8–26 sp）。
- 换算抽成纯函数 `TerminalZoom.fontPxForPinch`，`TerminalZoomTest`（6 例）覆盖放大/缩小/
  上下限/非法输入；单指滚动与长按菜单在第二根手指落下时被取消，避免误滚。
- 真机：两指外拨后日志 `pinch start span=508.3 px=43.47 → pinch end lastSpan=825.4 px=65 sp=26.0`，
  画面字号变大；杀进程重开后仍是 26sp（`pinch2_persist.png`），证明持久化生效。

## 4. 字体（方案已撤回）

曾加入 `assets/fonts/LXGWWenKaiMono-Regular.ttf`（25 MB，OFL-1.1）与 `TerminalFonts`
加载器、gradle `noCompress`。用户随后要求「去掉霞鹜文楷」，已全部撤回：字体资产/加载器
删除、`TerminalView` 恢复 `Typeface.MONOSPACE`、gradle 去掉 noCompress、
`docs/CREDITS.md` 恢复「海报字体不随包」。终端文档 `docs/TERMINAL_AND_LINUX.md` 与 `.en.md`
保留双指缩放 / ESC 语义说明，已同步到 `assets/docs/`（`check-bundled-docs.py` 通过）。

## 门禁

```text
bash scripts/acceptance.sh --static   → 9 项全 OK
gradle testDebugUnitTest              → 通过（新增 TerminalKeysTest / TerminalZoomTest）
```

## 备注

- 测试缩放曾把该设备终端字号留在上限 26sp（持久化在 `dsh_ui` 的 `term_font_sp`）；
  双指内收或菜单「Font size −」即可调回，默认值仍为 11.5sp。
- 设备上仍装着「文楷字体版」APK；撤回字体后需要重装一次新 APK 才会回到系统等宽。
- ESC 的两条路径（键事件 / preIme）都保留：IME 关闭时走前者，IME 显示时走后者。

## 5. 增量（同日）：移除 PluginCenter 与设备端 Android 编译工具链

用户判断这两类都是多余能力，要求删除：

- **PluginCenter**：删 `engine/PluginCenter.kt`（社区插件清单/一键安装，清单源还指向
  派生仓库）、`bridge/Router.kt` 的 `GET /plugin/list`、`POST /plugin/install`、
  `bridge/SystemHandler.kt` 的 `pluginList/pluginInstall`；`DSH-MOBILE.md`（3 处端点清单，
  `v83 → v84`）、`A11Y-SCOPE.md/.en.md`（仓库版与随包版）同步去掉这两个路由；
  `values*/strings.xml` 里过期的「社区插件中心」注释删除；`PluginRecovery` 注释改为「手动重新
  启用」。插件管理仍由 WebUI 的内置 `dshmarket` 插件负责，能力没有缺失。
- **设备端 Android 编译工具链**：删 `assets/android-stub/android.jar`（5.4 MB）与
  `AndroidOverlay` 里向 `$HOME/android.jar` 暂存的逻辑；`assets/agents/AGENTS.md` 删除
  「Building Android apps on-device」整节（`pkg install aapt apksigner d8 zipalign` +
  javac/d8/aapt 用法）；`docs/CREDITS.md` 去掉 android.jar 条目；`EngineEnvBuilder` /
  `TerminalSession` 里 `ANDROID_DATA` 的注释不再声称供 aapt/apksigner 使用（环境变量本身
  仍保留，部分 Termux 二进制需要它）。
- 门禁：`check-tool-assets.py` 把 `android-stub` 列入「已退役资产目录」（回归即报错），
  `acceptance.sh` 增加 APK 断言「无设备端编译工具链」。

验证：`gradle testDebugUnitTest assembleRelease` 通过；`bash scripts/acceptance.sh --skip-build`
22 项全过（含新断言）；APK 303 MB → 298 MB。

## 6. 增量（同日）：清除上游仓库残留与孤儿代码

**上游仓库字样**（`grep -ri soodok`）：README 三语、`about_author` 字符串与 About 页整行、
CREDITS「上游与分叉」、宣传脚本 banner 文案、QA 记录已全部改写/删除，
当前仓库只剩 `LICENSE` 里的 `Copyright (c) 2026 Soodok`——MIT 要求随分发保留原始版权声明，
删掉会违反许可，故作保留说明（该行不含仓库地址、不参与运行）。

**孤儿代码**（按引用图与编译器警告排查后删除，均有测试/构建兜底）：

- `CodeToast.kt`（无任何引用；访问码提示条随 LAN WebUI 下线）、
  `strings: code_toast_fallback / code_copied_hint / code_copy / code_copied_toast`（三语）；
- `AgentPromptHandler.kt` 与 `AgentBridge.promptHandler`（`/agent/prompt` 路由已不存在，
  整个 handler 无调用方）；
- `CredentialProbe.kt`、`a11y_max_provider` 偏好与 `/settings` 读写项（max+ 模型来源特性的
  最后一个消费者已删，`DshApp.a11yMaxProvider()` 也无人调用）；
- `community-plugins.json`（PluginCenter 的清单，随 PluginCenter 一起失效）；
- `scripts/push-via-api.py`（旧的 GitHub API 推送通道，仓库内无任何引用）；
- 未调用的函数/常量：`DshLog.fileTailJson`、`Framer.hasBaseline`、`IconMatcher.identifyAll`、
  `PageStateDetector.isLoading`、`SessionReader.lastActive`、`TurnWatcher.resetBaseline`、
  `EngineSupervisor.awaitStable`、`AgentPromptHandler.composerTextContains`、
  `DshPrefs.setPageScale/setOrientationMode/orientationMode`、`ShellProfiles.Profile/profiles/specFor/ID_ANDROID`、
  `SplashController.isShowing`、`VisionTracker.matchNcc`、`DshAccessibilityService.canTap`、
  `Calib.mapX/mapY`、`PtyBridge.describe`、`TerminalKeys.bytesForEscape`、
  `TerminalEmulator.keypadApplication/bracketedPaste/atBottom/maxViewportTopRow`、
  `TerminalColorScheme.LIGHT`、`SettingsActivity.KEY_LANDSCAPE`、`PtyBridge.DEFAULT_ROWS/COLS`、
  `EngineConfig.STABLE_WINDOW_MS`、`TermuxDotfiles.CDP_HELPER_MARKER`；
- 遗留 UI 文案：设置页 `settings_section_ext`（Extension Center 的「扩展」分组）→
  `settings_section_tools`（工具 / Tools / Werkzeuge）。

**验证**：`gradle testDebugUnitTest assembleRelease` 通过；`acceptance.sh --static` 9 项、
`--skip-build` 22 项全过；重扫引用图后仅剩框架回调 / JS 接口 / 尾随 lambda 等误报。

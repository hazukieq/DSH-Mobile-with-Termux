# 终端

> DSH Mobile 内置一个真 PTY 终端：多会话、可回滚、CJK 宽字符、真彩，环境与 AI 的 shell
> 工具完全一致。运行时由「Termux bootstrap + 适配版 dsh 引擎」两层组成，`pkg` / `apt` /
> `dpkg` 都是 Termux 官方实现。

## 一、终端

### 入口

- **桌面图标**：`DSH Terminal`（独立于主 App 的第二个 LAUNCHER 入口）
- **设置 → 终端**

### 架构

```
软键盘 / 额外按键条 / 粘贴
        │  sendText / sendKey / sendControlChar
        ▼
   TerminalView  ──Canvas 自绘（等宽字体、256/真彩、光标闪烁）──▶ 屏幕
        │ attach(session)
        ▼
   TerminalSession ── reader 线程 ──▶ TerminalEmulator（VT100/xterm 状态机 + 屏缓冲）
        │ write()/resize()                  │ onChanged 节流
        ▼                                    ▼
   dsh_pty.c（JNI） ── fork/execve + PTY ──▶ 子进程（zsh / bash）
```

- **PTY 层**：`dsh_pty.c` 维护一张 16 槽的会话表。引擎原有的 `Pty.nativeForkPty`
  等符号保持不变（委托到 0 号槽位），引擎侧行为不受影响。
- **VT 模拟器**：GROUND / ESC / CSI / OSC 状态机，增量 UTF-8 解码（跨 chunk 生效），
  替代屏（DECSET 1049，vim/top 必需）、滚动区（DECSTBM）、插入/删除行列、
  自动换行与延迟换行、光标保存恢复、OSC 0/2 标题、BEL。
  颜色支持 16 / 256（`38;5;n`）/ 真彩（`38;2;r;g;b`）。
- **CJK 宽字符**：按 wcwidth 规则占 2 格，第二格标记为延续；末列宽字符换行而非溢出。
- **回滚**：主屏 5000 行；回看时新输出**不会**把视图拽回底部（只有本来就在底部才跟随）。
- **会话**：多会话并存，顶部标签条切换，长按标签关闭；旋转/改字号不重建进程。
  App 内最多 7 个终端，引擎侧（WebUI 侧边栏）另限 6 个。

### 交互

| 操作 | 位置 |
|---|---|
| Esc / Tab / ^C / ^D / ^L / ^Z / Home / End / PgUp / PgDn / 方向键 | 屏幕底部额外按键条（可横向滑动） |
| 字号 ± | 菜单 ⋮ → Font size ±（8–26sp，持久化） |
| 双指缩放字号 | 终端区域内两指开合（8–26sp；手势结束时一次性 `resize()` 并写入偏好） |
| 复制全部输出 | 菜单 ⋮ → Copy all output（回滚 + 当前屏，末尾连续空行折叠） |
| 粘贴 | 菜单 ⋮ → Paste（走系统剪贴板，不经过 IME） |
| 滚动回看 | 手指**下滑** = 看更早的输出，**上滑** = 回到更新输出；回看时右上角显示 `↓ 行数` |
| 回到底部 | 菜单 ⋮ → Scroll to bottom |
| 新会话 | 顶栏 ＋ |

- **返回键 / 顶栏 ←**：正在回看历史时先回到底部，再按一次才退出终端。
- **实体键盘 ESC**：只把 `0x1B` 写给 shell/全屏程序（vim/less 退插入模式、fzf 退出），
  **不会关闭终端页**。部分 ROM（vivo OriginOS 智能键盘的「ESC 一键返回」）在系统层把实体
  ESC 报成 `BACK`；App 按「来自实体键盘设备」识别这类 BACK 并同样当 ESC 处理。
  退出页面用顶栏 ← 或导航栏/手势返回（它们是系统注入的 BACK，行为不变）。
- **软键盘**：键盘打开时，系统仍会先用返回键收起键盘（与系统终端一致），第二次才由 App 处理。
- **输入**：IME 走 `commitText`；硬件键盘与 `adb shell input text` 走 `KeyEvent`，
  可打印字符取自 `event.unicodeChar` 与 `ACTION_MULTIPLE` 的 `characters`，直接写 PTY。

### 环境：与 AI 完全一致

会话默认使用 `pkg install zsh` 装好的 `$PREFIX/bin/zsh`；没有 zsh 时用引擎自带的
`$PREFIX/bin/bash -i`。环境变量直接来自 `EngineConfig.buildEnv()` —— 也就是说
PATH / LD_LIBRARY_PATH / PREFIX / `GIT_EXEC_PATH` / `PYTHONHOME` 等**与 AI 的 shell
工具同源**。这样不会出现「AI 能跑的 git，终端里报错」的分裂；反过来，用户在终端里
复现 AI 的命令就是逐字级复现。

引擎运行时尚未安装时自动回落到 `/system/bin/sh`（toybox），至少可用，并在标题里标注
`Android (toybox)`。

## 二、运行时：两层结构

| 层 | 内容 | 来源 |
|---|---|---|
| Termux 基础环境 | bash / apt / dpkg / pkg / coreutils / sed / tar … | `assets/bootstrap-aarch64.zip` 解到 `<files>/usr`，`SYMLINKS.txt` 重建符号链接 |
| dsh 引擎 | node + `lib/node_modules/@deepseek-ai/dsh` 适配版闭包 + ripgrep + bash | `assets/engine-dsh-aarch64.zip`（随 APK 打包） |

- `$PREFIX` 就是 `/data/data/com.termux/files/usr`（applicationId = `com.termux`）。
- 引擎层的 `bin/node`、`bin/rg`、`bin/bash` 是 App 管理的 wrapper，真实二进制与依赖库在
  `$PREFIX/lib/dsh-engine/`；被外部覆盖时自愈逻辑会恢复 wrapper。
- **不能用 npm 安装 `@deepseek-ai/dsh`**：上游包在 Android/Termux 上装不起来，本项目
  存在的意义就是这份适配运行时；npm 还会把更新的嵌套依赖铺进来，覆盖适配层。
- **不要用 `pkg` 装/升级 `nodejs`、`ripgrep`**：会换掉上面那些 wrapper。

### 启动顺序

- **同步**：解引擎层（一次性，约 30 s），随后立刻起引擎，UI 马上可用。
- **后台**：解 Termux bootstrap（apt/dpkg/pkg/coreutils），解完把 apt 源写成国内镜像。

首次启动后、bootstrap 解压完成前，`pkg` / `apt` 尚不可用（可用 `$PREFIX/bin/apt`
是否存在判断）；引擎本身不依赖它。

### apt 源

`BootstrapInstaller` 在 `$PREFIX/etc/apt/sources.list` 写入清华 TUNA 的 Termux 主仓库
（仅在缺失或仍是旧默认源时重写），之后用户可以自行修改。

## 三、包管理：apt / dpkg / pkg

Termux 基础环境是官方 bootstrap，包管理器可以真装、真卸载、真解析依赖，无需 root：

```
pkg update
pkg install -y python git clang make openssh vim ffmpeg
pkg search <关键词>
pkg list-installed
apt install -y <包名>      # apt / dpkg 也可直接用
```

- 普通包随意装，`pkg upgrade` 对普通包也可用；别删 `bash`、`termux-tools`、
  `libandroid-support`（shell 与 Termux 脚本依赖它们）。
- **root 模式下 `pkg`/`apt` 拒绝运行**，且 root 拥有的文件会破坏 App 后续使用：
  需要装包时先用 Normal/Shizuku 模式装完再切回。
- **不能与官方 Termux 共存**：同包名不同签名。安装本 APK 前需卸载 Termux；
  从旧包名（`app.dsh.mobile`）升级时，`LegacyDataMigrator` 会把 dsh-home 文本数据里的
  旧路径改写成本包名，并按 `workspace.json` 重建工作区目录（幂等）。

## 四、引擎热更新：`dsh-update`

运行时是两层，**热更新只换引擎层**：

```
<files>/usr/lib/node_modules           ← 换
<files>/usr/bin/node, bin/rg            ← 换
<files>/usr/.dsh-engine-version         ← 换
（apt/dpkg/bash/coreutils 等 bootstrap 一个都不碰）
```

### 命令

```
dsh-update status                        # 本地 dsh/node/引擎版本、暂存与回滚状态
dsh-update check [--manifest URL]        # 本地版本 vs GitHub 上的上游与适配包（不查 npm）
dsh-update pull [版本] [--apply]         # 从 feed 下载引擎 tar.gz，校验 sha256 后暂存
dsh-update stage <url|path> [sha256]     # 暂存指定包（离线/内测）
dsh-update apply                         # 备份 → 换入 → 重启 → 健康检查（失败自动回滚）
dsh-update rollback                      # 回到上一份引擎
dsh-update restart                       # 只重启引擎
dsh-update howto                         # 打印「自己编译上游 dsh」的完整步骤
```

### 自己编译上游 dsh

完整步骤见 ENGINE-BUILD.md §1；手机端见 §1.7。使用上游 `pack.ts --family dsh`
的本地 tarball，以 `file:` 依赖装出 consumer，再运行 `bash scripts/build-engine-closure.sh`。
不要直接复制 monorepo 的 `node_modules`。Android 上设置 `TMPDIR="$PREFIX/tmp"`，
显式通过 Node 运行独立 npm / pnpm CLI，并按所用 pnpm 版本关闭自动切换。

若需重收 Termux 运行时，先准备 consumer，再设置 `DSH_SOURCE_DIR=<consumer/node_modules>`
运行 `bash scripts/collect-termux-runtime.sh`，最后用 `bash scripts/build-engine-layer.sh` 组装。
构建脚本不再从 npm registry 自动安装 dsh。耗时、包数、镜像速度随环境变化。

引擎 tar 必须包含 `lib/node_modules/@deepseek-ai/dsh/lib/bin.js` 与 `.dsh-engine-version`。
核对 SHA-256 后 `dsh-update stage <path> <sha256>`，再手动 `dsh-update apply`；
失败可用 `dsh-update rollback` 恢复。不要把 runtime.zip 当成引擎热更新 tar。

### feed 与手动发布

- 默认来源：`hazukieq/DSH-Mobile-with-Termux` 的 `dsh-engine-latest/engine-manifest.json`。
  这是发布约定，不保证已经有热更新包；v3.0 的 APK 溯源清单不能作为引擎 feed。
- 清单必须包含 `dsh_version`、`engine_version`、`assets.<arch>.{url,sha256}`；
  `check` 验证结构与当前 ABI，没有有效包就报告 `feed: unavailable` / `update: unknown`。
  上游版本只供参考，不等于 Android 适配包可下载。
- `--manifest <URL或路径>` 优先于 `DSH_ENGINE_MANIFEST` 环境变量；显式来源失败时不回落其他来源。
- `bash scripts/build-engine-closure.sh --download-base <资产目录URL> ...` 可生成 tar 与
  `<out>.manifest.json`；全量入口 `bash scripts/build-engine-layer.sh ...` 也生成 feed。
  这些命令仅构建，需手动上传 tar 和清单后才可供 `pull` 使用。完整流程见 ENGINE-BUILD.md。


## 五、WebUI 侧边栏终端（node-pty 桥）

dsh WebUI（App 内 WebView，`127.0.0.1:3080`）侧边栏的终端需要两样东西：
node-pty 的 Android 实现，以及认 android 的进程检查器。做法是把真 PTY 留在 App 进程：

```
引擎(node)                     App 进程
node-pty shim  ──HTTP──▶ AgentBridge /pty/{open,write,resize,kill,close,read}
                                └─▶ libdshpty.so（fork/exec + /dev/ptmx）
```

- **shim**：`assets/runtime-overlay/lib/node_modules/node-pty/`，由
  `AndroidOverlay.applyRuntimeOverlays()` 每次引擎启动时覆盖进引擎树（幂等；只在目标不是
  原生 node-pty 时覆盖）。`spawn()` 保持**同步**语义：用子 node 进程做一次 HTTP open，
  父进程 `execFileSync` 等它（引擎在 spawn 返回后立刻读取 `terminal.pid`）。
- **桥**：每会话一个 reader 线程 + 每会话 512 KB 环形缓冲（绝对序号 `seq`），
  `GET /pty/read?id&seq&timeout` 长轮询取增量（base64）；进程结束后返回 `exit_code/signal`。
- **进程检查器**：`AndroidOverlay.patchEngineForAndroid()` 在引擎启动时按**内容锚点**扫描
  `@deepseek-ai/dsh-subprocess-local/lib/*.js`（文件名带内容哈希，不能写死），把
  `if (platform === "linux")` 改成 `linux || android`。Android 有 `/proc`，检查器可用；
  幂等，运行时升级后自动按新文件重打。
- **默认 shell**：`buildEnv()` 注入 `SHELL=$PREFIX/bin/bash`，侧边栏拿到的是引擎自带
  bash（App 的 PS1、rc、补全）。

### 实现约束（C 层）

| 约束 | 原因 |
|---|---|
| 所有 fork 放在常驻 `pty-spawner` 线程上执行 | `PR_SET_PDEATHSIG` 绑的是**线程**，不是进程 |
| 子进程在 exec 前不 `malloc` / `opendir` | 多线程 ART 下会崩在 libsigchain；`close_inherited_fds` 用 `close(3..1023)` 循环 |
| 子进程只复位「普通信号」白名单 | 崩溃类信号交给 execve 自动复位 |
| `cwd` 不可用时回落到 dsh-home 并记日志 | 否则子进程 `_exit(125)`，终端一开就退 |

## 六、边界与已知限制

- 回滚不重排：`resize` 保留内容、裁剪/补空行，不做 reflow（与多数移动端终端一致）。
- 终端只能跑 bionic 二进制；glibc 程序与 `.deb` 里的 glibc 工具不可直接用。
- `pkg` / `apt` 依赖 bootstrap 解压完成；首启后台进行，期间 shell 可用、包管理暂不可用。
- 引擎热更新只换引擎层，不改 APK、`dsh-home`、`workspaces` 和已有会话；回滚点只保留
  一次 `apply` 的机会，之后 `.engine-prev` 被清掉。
- 与官方 Termux 同包名、不同签名，不能共存。

## 七、排错

| 现象 | 处理 |
|---|---|
| 终端里 `bash: not found` | 引擎运行时没装好；标题会显示 `Android (toybox)` 回落 |
| 终端显示乱码 | 确认 `TERM=xterm-256color`（App 内固定注入） |
| `pkg` / `apt`: not found | bootstrap 尚未解压完成，稍后重试；检查 `$PREFIX/bin/apt` |
| WebUI 侧边栏报 `terminal inspection is unsupported on platform android` | 引擎补丁未生效：重启引擎，确认运行时版本 |
| WebUI 侧边栏报 `node-pty unavailable in this Android build` | 适配器未部署；重启后检查 runtime overlay 日志 |
| `dsh-update check` 显示 `feed: unavailable` | 本仓库还没有该 dsh 版本的适配引擎包；等待适配包发布，或用含新引擎的 APK 升级 |

### dsh-update 现在同时换「JS 闭包」与「原生库」（v2.5.62 起）

引擎层其实有两块可换：

| 层 | 路径 | 什么时候变 |
|---|---|---|
| JS 闭包 | `$PREFIX/lib/node_modules` | 每次升级 dsh 都要换 |
| 原生库 | `$PREFIX/lib/dsh-engine/lib` | 换 node、加系统库（如 libvips、ICU）时要换 |

`dsh-update apply` 会同时替换这两块：旧的 `lib/dsh-engine/lib` 整个 `mv` 到 `.engine-prev/engine-lib`，
新的从 staged 目录 `mv` 进来，回执里会打出 `apply: native libs: N files`。
`dsh-update rollback` 两块一起退回。

这样做的好处：`sharp` 这类原生模块依赖的 `libvips` 闭包（69 个 `.so`，约 39 MB）可以随引擎层下发，
设备上不必 `pkg install libvips`，也不必重装 APK —— 升级完就是原生。

注意两点：

1. **空间**：staged 目录要额外放一份完整闭包（约 1.2 GB）+ 原生库；设备剩余空间 < 3 GB 时
   `stage` 可能失败（`ENOSPC`）。脚本会先打 `apply: native libs` 再重启，失败会自动回滚。
2. **版本号相同不产生回滚点**：`apply` 只在新旧 `engine` 版本不同时才留 `rollback`，
   同版本重复 apply 视为原地重刷。

最小 tar 布局（`dsh-update stage` 认这个）：

```
.dsh-engine-version            # 0.2.2-alpha.2+xxx
lib/node_modules/**            # JS 闭包
lib/dsh-engine/lib/*.so*       # 原生库（可选，有就一起换）
```

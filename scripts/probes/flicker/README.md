# flicker —— 真机悬浮窗闪烁 / 输入可达性取证工具链

配套文档：`docs/qa/flicker-forensics.md`（判据与实测事实都在那里，先读它）。

SF 采样命令需要 Root；它们是专项取证工具，不属于 Normal 模式发布验收。
Normal 模式使用下文的 `bridge.sh` 及仓库 `scripts/smoke-overlay.sh`，不要为验收切换权限模式。

## 一条命令

```bash
cd scripts/probes/flicker
./capture.sh 15            # 15s：logcat + layers + frames + window + input，自动出 report.md
./capture.sh 15 --light    # 只跑 layers+frames（最轻，装机复验时用）
./capture.sh 15 --record   # 额外 screenrecord，给视觉真值
```

产物在 `/tmp/flicker-evidence/run-<时间戳>/`：四路 CSV + `logcat.txt` + `report.md`。

**窗口类型两种都认**：无障碍服务已连接时优先 `TYPE_ACCESSIBILITY_OVERLAY`(2032)，
否则在具备 `SYSTEM_ALERT_WINDOW` 权限时使用 `TYPE_APPLICATION_OVERLAY`(2038)。识别判据是「`package=com.termux` 且 `type ∈ {2032,2038}`」，
不看窗口名（2038 的窗口名是 `Sys2038:com.termux/app.dsh.mobile.MainActivity`，2032 是裸包名）。

**判定里最容易搞错的一条**：`(a) GONE` 只认 **WMS 窗口块消失**（`window.found=0`）。
View.INVISIBLE 时 layer 会退出 `--list`、`has_surface=false`，但窗口块还在 → 那是 **(b) NO_CONTENT**。
若四路数据里窗口一直没被识别到（比如判据不匹配），`analyze.py` 会直接输出「⛔ 判据不匹配，本次结论不可用」，
不会给你一张全 GONE 的假表。

## 免 root：bridge.sh（2.9.89 / 660 起）

`layers/frames/capture` 依赖 root + SurfaceFlinger；**没有 root 的设备（vivo / OriginOS）只能用这一条**：

```bash
./bridge.sh token            # 自动取 bridge token（provider → /sdcard 兜底）
./bridge.sh ping             # /diag → HTTP 200
./bridge.sh state            # 版本 / pid / a11y / engine / 悬浮窗 debugState
./bridge.sh overlay          # 自家悬浮窗窗口块（不依赖 root）
./bridge.sh shot /tmp/x.png  # 截图（免闪 composite）落地
./bridge.sh tap 540 1200     # 注入点击（走手势层避让，不会让悬浮窗闪）
./bridge.sh get  /ocr        # 任意 GET
./bridge.sh post /act '{"steps":[{"op":"skip"}]}'
```

token 来源优先级：`$DSH_TOKEN` → `content://com.termux.adb/token`（App 自带 provider，
需要 2.9.89+，并受 `settings global dsh_adb_bridge` 开关控制）→ `/sdcard/dsh-token.txt`（老版本兜底）。
取不到会打印可照做的手工步骤，不会静默走空值。

`SERIAL` 未指定时自动取唯一在线的设备（多设备必须显式给）。

## 单独用

```bash
./layers.sh 10   # 层对象存在性（最高频 17~23Hz）→ (a)/(b)
./frames.sh 10   # 完整 SurfaceFlinger（12Hz）→ (b)/(c)/(d)
./window.sh 10   # dumpsys window windows（14Hz）→ View 可见性 / frame
./input.sh  10   # dumpsys input → 可达性（touchableRegion / NOT_TOUCHABLE / 点上窗口栈）
./logcat.sh dump 10
./record.sh 10 "959,425,1058,524"
```

## 不需要设备也能验证解析器

```bash
./selftest.sh    # 62 个断言，跑 testdata/ 里的合成 fixture
```

## 目录

```
lib.sh                 公共层（adb/root/push/discover/采样封装 + bridge token/forward/api）
bridge.sh              免 root：bridge token / 请求 / 截图 / 注入
layers.sh frames.sh window.sh input.sh logcat.sh record.sh capture.sh
analyze.py             四路 CSV + logcat + 逐帧统计 → report.md
selftest.sh            离线自测
device/sampler.sh      设备侧采样循环（root 跑，采集+解析同管道，只回 CSV）
device/parse_*.awk     5 个流式解析器（libc/toybox awk 兼容，无 gawk 扩展）
testdata/              合成 fixture（无设备信息）
```

## 铁律

- 只读：不注入输入、不装 APK、不 force-stop、不改设置。`logcat.sh clear` 会动系统状态，需显式 `--yes`。
- 采样必须 root；`dumpsys SurfaceFlinger` 非 root 会裁掉 Output Layer / buffer 句柄 / reuse 计数。
  无 root 设备改用 `bridge.sh`（bridge 通道本身只要 adb）+ `window.sh`（`dumpsys window` 不需要 root）。
- 目标 layer id 每次装机都会变，脚本每次都重新 `discover`，不要写死。

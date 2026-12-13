# 3.2 发布验证（2026-12-13）

对应 `RELEASE_NOTES_v3.2.md`。本版核心是**内置引擎升级到上游 `dsh-v0.3.0-rc.1`**，并修正
「APK 升级换引擎」的判据；附带终端 ESC/缩放修复与仓库清理。全程 ADB + 应用 UID，不调用
Root / Shizuku。

## 环境

| 项 | 值 |
| --- | --- |
| 设备 | vivo PA2353（OriginOS HD / Android 14 / API 34，2800×1840） |
| 应用 | `com.termux` 3.2（versionCode 691），`lastUpdateTime=2026-12-13 20:47:56` |
| 内置引擎 | `0.3.0-rc.1+sharp1`（上一版 `0.2.2-rc.1+sharp1`） |
| 签名 | `178dc39bdcf51b0e679ae1b1d52db0b5be7c538d5a688be20325414790d06401`（与仓库 keystore 一致） |
| APK | 357,600,226 B，`sha256=85bfa53188ae76c4ca47e4dbf2530720606039b86b6bdaf7424419705ecaac14` |

## 引擎构建（PC，Node v24.22.3 / pnpm 11.28.5）

1. 取上游 tag：本地 `deepseek-harness` 仓库 `git fetch --depth=1 origin refs/tags/dsh-v0.3.0-rc.1`，
   `git archive` 解到 `/tmp/dsh-rc1`（包版本 `0.3.0-rc.1`）。
2. `pnpm install --frozen-lockfile --ignore-scripts`（registry 走本机 npmmirror，39.5 s，
   含 supply-chain policy 校验 1865 条）。
3. `pnpm build:official`：门禁 10 项全过（167.58 s），457 个 client artifact，docs 已 staging。
4. `pnpm exec tsx scripts/release/pack.ts --family dsh` → 445 个 tarball。
5. `prepare-engine-consumer.py` + `npm install --ignore-scripts --omit=optional` → 1056 包。
6. `build-engine-closure.sh --engine <旧 zip> --closure <consumer/node_modules>
   --version 0.3.0-rc.1+sharp1 --keep-tree` → 补丁 + 审计 + 自检通过：
   - 引擎 tar：205,331,346 B，`sha256=748a888d4ef3fc527069d57cd3758b1b34a31e846200983eacf76d74de857e10`；
   - APK 用 zip：253,086,824 B（含 bin/etc/usr/lib；热更新 tar 只含 lib + 版本标记）。

### 0.3.0 适配改动

- `patch-engine-closure.sh`：`createIfAbsent` 原子发布从 `dsh-fs-local` 移到
  `dsh-util-file-operations`，补丁改打新锚点（Android 分支：lstat 预检 + rename，保留
  `FS_NOT_OBSERVED` / `FS_NOT_REGULAR_FILE` 语义）；旧包缺失时按 note 跳过。
- `patch-apiproxy.py`：0.3.0 已无 `dsh-host-apiproxy`，`openPath` 由 `canOpenNativePath()`
  在 Android 返回 false；脚本识别新布局后跳过，App 侧 `native-command` 注入继续工作。
- `check-engine-deps.allow`：新增飞书/企微/腾讯会议三个桌面 CLI 的缺失豁免（与 codex 同类）。
- `AndroidOverlay.patchFrontendSpaFallback`：0.3.0 的 `frontend-static` 改成 Fetch `Response`
  （不再用 `res.writeHead`），锚点与替换体同步重写；真机日志 `SPA fallback enabled`。
- `BootstrapInstaller`：新增 `$PREFIX/.dsh-engine-bundled`，只有「APK 内置引擎版本变化」才
  重新解包；`.dsh-engine-version` 仍以 zip 内版本为准（常量只作兜底）。

## 真机结果

- 覆盖安装后首启日志：
  `BootstrapInstaller: extracting bundled dsh engine (0.3.0-rc.1+sharp1)` → 18,132 ms 完成；
  `EngineSupervisor: engine healthy on :3080`（总 25.5 s 冷启）；`plugin health: ok=true`。
- 再次启动不再解包（`engine healthy` 6.2 s），说明 bundled 标记生效、热更新不会被覆盖。
- WebUI 正常渲染 0.3.0 界面并恢复既有会话；`engine patch: SPA fallback enabled in frontend-static`、
  `android open-in-app enabled (native-command)`。
- 终端修复回归（同日上一轮已在同一设备验证，本版代码未变）：实体 ESC 向 PTY 写入 `0x1B`
  且页面不退出（`cat -v` 可见 `^[`）；系统/手势 BACK 仍退出；双指缩放 8–26 sp 并持久化。

## 门禁

```text
gradle testDebugUnitTest        → 55 项通过（0 失败）
gradle assembleRelease          → BUILD SUCCESSFUL（arm64-v8a）
scripts/acceptance.sh --static  → 9 项 OK
scripts/acceptance.sh --skip-build → 22 项 OK（含 APK 断言：无 android-stub、无下线资产）
```

## 范围与限制

- 未发布 `dsh-engine-latest` 在线 feed；`dsh-update check` 仍显示 unavailable，本地 tar 可
  `stage/apply`（tar 与 sha256 见上）。
- `read_image`（sharp wasm）与 SPA 深链回退只验证到「补丁注入 + 进程健康」，未做端到端点击；
  0.3.0 新增的企业集成（飞书/企微/腾讯会议）在 Android 上按设计不可用。
- 未评测长会话、大工具链、多插件市场安装下的稳定性；Redmi 设备本轮未参与。

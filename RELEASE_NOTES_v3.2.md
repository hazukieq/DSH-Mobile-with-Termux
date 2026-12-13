# DSH Mobile 3.2

本版把内置引擎升到上游最新 `dsh-v0.3.0-rc.1`，并补齐「APK 自带新引擎时自动换装」的升级路径；
同时收尾终端 ESC/缩放手势，清理仓库里的上游仓库残留与孤儿代码。

## 安装与升级

- APK：`dsh-mobile-3.2-arm64-v8a.apk`；应用版本 `3.2`，versionCode `691`。
- 沿用原发布签名（证书 SHA-256 `178dc39b…06401`），包名 `com.termux`；同签名旧版（含 3.1、
  3.1-fix-1/2）可直接覆盖升级并保留数据。
- **内置引擎 `0.3.0-rc.1+sharp1`**（上一版为 `0.2.2-rc.1+sharp1`）。APK 覆盖安装后首次启动会
  解包新的内置引擎（约 18 s），不需要手动 `dsh-update`。
- `SHA256SUMS` 校验附件；`engine-manifest.json` 记录 APK 与内置载荷溯源，**不是引擎热更新 feed**。

## 引擎

- 重新从上游 `dsh-v0.3.0-rc.1` 源码构建：`pnpm install` → `pnpm build:official`（含 167 s 构建门禁）
  → 上游 `pack.ts --family dsh`（445 个 tarball）→ 发布形态 consumer（1056 个包）。
- 重新跑 Android/bionic 补丁：flock 兼容层、attachment-local、sandbox-local、会话 jsonl、
  ripgrep 平台包、sharp wasm 回退（4 处落位）等；上游 0.3.0 把 `createIfAbsent` 原子发布从
  `dsh-fs-local` 移到 `dsh-util-file-operations`，补丁改打新目标（SELinux 禁硬链接 → lstat + rename）。
- `openPath` 在 0.3.0 改由 `canOpenNativePath()` 判定，Android 上返回 false，旧的 apiproxy
  补丁自动退役；App 侧的 `native-command` 注入继续接管「在 App 内打开」。
- 依赖审计新增 3 个桌面 CLI 豁免（飞书/企微/腾讯会议，闭包按 `--omit=optional` 不带）。
- **升级判据修正**：新增 `$PREFIX/.dsh-engine-bundled` 标记，只在「APK 内置引擎版本变化」时
  重新解包并覆盖；内置版本没变就保留用户的 `dsh-update` 热更新，不会每启重装或回退热更新。

## 终端

- **实体 ESC 不再退出终端页**：vivo 智能键盘等 ROM 会把实体 ESC 当 BACK 派发；现在按「实体
  键盘来源」识别并写成 `0x1B` 给 PTY，`onKeyPreIme` 也覆盖（IME 显形时先于 IME 处理）。
  导航栏/手势返回仍正常退出页面。
- **双指缩放字号**：8–26 sp，手势结束后一次性 resize PTY 并持久化；单指滚动与长按菜单不冲突。
- 字体方案维持系统等宽（3.1-fix-2 之后的霞鹜文楷方案已按需求撤回）。

## 清理

- 去掉内置文档/README/About/CREDITS 里的上游仓库地址与作者署名；插件中心（PluginCenter）、
  设备端 Android 编译工具链（`android.jar`、aapt 文档）删除。
- 删除无引用代码（`CodeToast`、`/agent/prompt` handler、`CredentialProbe`、未调用的工具函数与
  常量等），并加门禁防止 `android-stub` 重回 APK。

## 验证与范围

- `gradle testDebugUnitTest assembleRelease` 通过；`bash scripts/acceptance.sh --static` 9 项、
  `--skip-build` 22 项（含 APK 断言）全过。
- vivo PA2353 / Android 14（API 34）覆盖安装：首启解包 `0.3.0-rc.1+sharp1`（18.1 s），引擎
  `:3080` healthy，插件健康 `ok=true`，WebUI 正常渲染；SPA fallback 补丁对 0.3.0 生效。
- **限制**：`dsh-update` 在线 feed 未发布该引擎包（仍可手动 stage/apply 本地 tar）；
  0.3.0 的 `read_image`（sharp wasm）与深链 SPA 回退未做端到端真机点击验收；
  未评测长会话/大工具链下的稳定性。
- 详细证据见 `docs/qa/release-3.2-verification.md`。

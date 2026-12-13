# 问卷执行修复的虚拟机回归（2026-11-25）

使用已有 `dsh36` AVD，实际系统为 Android 14 / API 34，分辨率 1080×2400。
名称不代表 API 版本。宿主为 x86_64，使用 KVM；测试应用与测试 APK 均为同源码、同签名的
`-Pabi=x86_64` Release 构建，版本仍为 3.1-fix-2/690。

ADB shell UID 为 2000，被测应用 UID 为 10194，权限模式为 `normal`。
未执行 `adb root` 或使用 Root/Shizuku。无障碍及悬浮窗权限通过模拟器的 shell 调试接口配置；
这不是应用自行授权，也没有访问真实考试、账号或调用模型。

## 结果

| 回归 | 结果与判据 |
| --- | --- |
| 四次连续点击，重复 5 轮 | 每轮 `/act` 四步均为 `gestureCompletion:completed`；测试 WebView 每次点击替换表单 DOM。最终四个真实 input 的 `checked` 均为 true，点击数为 4，含初始渲染共 5 次渲染 |
| 未配置 expect | 动作可成功，四步均为 `verified:false`、`verificationPerformed:false`、`verifyHow:none` |
| 配置 expect | 完成点击后读到 `Selected 1`，返回实际验证成功 |
| expect 失败并 stop | 只执行第一步，第二个复选框保持未选，批次失败，`failedAt:0` |
| expect 失败并 continue | 第二步执行，但批次仍为失败；实际 DOM 仅前两项被选中 |
| 真实系统手势取消 | 先等待 WebView 收到 DOWN，再并发派发另一手势。原 `/act` 返回 `cancelled`、批次失败且只有一步；即使 `onFail:continue`，后续复选框未被点击 |
| 滑动方向与实际位移 | 手指向上，DOM `scrollY` 从 0 增至约 286.48 CSS px；回执 `gesture.from/to` 与下发坐标一致 |
| scroll-node 原语 | 通过 `/act` 执行 forward，DOM `scrollY` 增至约 542.86 CSS px。前后文本字段仍只是观测，不充当像素位移断言 |
| 无障碍关闭 | `/act` 返回 503 / `a11y_off` / `retryable:false`，DOM 未变；独立 `/status` 仍可调用 |
| 悬浮窗生命周期 | 现有 instrumentation 通过建窗、展开、末帧更新、重叠避让、回调清理、内容恢复、预览、关闭及退出/恢复检查 |
| 悬浮窗真实输入 | 窗外一次、重叠两次，共三次 4000 ms 长按均送达独立靶场；窗外 `hideRefs=0`，重叠长按中途仍避让，完成后恢复 `hideRefs=0`、展开级别 1 |

桥回归共 **12 项通过**，真实长按 **3 项通过**，悬浮窗生命周期套件通过。
原始材料：[桥回执及 DOM 状态](artifacts/emulator-wjx-2026-11-25/act-results.json)、
[桥测试日志](artifacts/emulator-wjx-2026-11-25/act.txt)、
[窗口 instrumentation](artifacts/emulator-wjx-2026-11-25/overlay-instrumentation.txt)、
[真实长按](artifacts/emulator-wjx-2026-11-25/overlay-touch.txt)。
坐标来自当前 DOM 到 WebView 屏幕位置的映射，或已查看的 Android CLI 编号截图；没有按预览图比例估算。

新增测试靶场位于 `androidTest`，不进入用户 APK。其 loopback 端点只用于观察测试页面状态和复位，
实际输入经过生产 HTTP 桥、ActionHandler、无障碍注入及系统完成/取消回调。

## 环境限制与未通过项

1. 直接安装 ARM64 Release APK 虽被该镜像接受，启动时发生 native SIGSEGV，
   [原始 crash buffer](artifacts/emulator-wjx-2026-11-25/arm64-startup-crash.txt) 已保留。
   回溯仅指向匿名映射，未确定具体库或根因，不能将其外推为 vivo 上的崩溃。
2. 切换为 x86_64 原生应用后，原生桥、WebView 和悬浮窗可测试；随包 bootstrap/引擎仍为 ARM64。
   应用环境 exec 在转译 runner 处报告 `libz.so.1.3.2 is for EM_AARCH64 (183) instead of EM_X86_64 (62)`。
   因此没有通过完整引擎启动、引擎内纪律插件或模型执行的虚拟机端到端验收。
3. 没有模拟原考试全部页面、不同 ROM、布局重排或用户连续接管；取消用例通过真实并发手势触发。
   回调超时/中断仍由 JVM 测试覆盖，未在虚拟机中伪造系统丢失回调。

本次新增的是可复跑的测试与记录，没有修改生产代码来迁就模拟器架构。
测试结束后将默认 Release 和对应测试 APK 构建恢复为 ARM64，避免误装 x86_64 产物。
完整 `bash scripts/acceptance.sh` 再次通过 22 项（含 44 项 JVM、15 项提醒测试、构建和 APK 断言）。

## 复跑

```sh
android emulator start --headless dsh36
flock /tmp/dsh-gradle.lock /home/hazukie/Projects/common/dsh-android-build/gradle-8.9/bin/gradle assembleRelease assembleReleaseAndroidTest -Pabi=x86_64 -PtestBuildType=release --no-daemon
android run --device emulator-5554 --activity app.dsh.mobile.MainActivity --use-delta-install=false app/build/outputs/apk/release/app-release.apk
android install --device emulator-5554 app/build/outputs/apk/androidTest/release/app-release-androidTest.apk
python3 scripts/test-act-emulator.py --device emulator-5554 --output /tmp/dsh-act-results.json
bash scripts/smoke-overlay.sh emulator-5554
```

首次安装需在应用引导中选 Normal 并完成权限对话框；窗口套件需要悬浮窗权限。
桥测试脚本仅允许 emulator 序列号、拒绝 root shell/app UID，并在结束时恢复原无障碍配置。
窗口套件会重启应用进程；随后要重开应用、重新切换无障碍连接，才可继续桥/真实输入测试。
真实长按使用 `scripts/test-overlay-device.py`，每次先重新截图确认窗外和重叠点，不能照抄本次坐标。

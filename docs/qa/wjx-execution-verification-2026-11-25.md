# 问卷执行 issue 核验（2026-11-25）

基线 `257d46c`（3.1-fix-2），修复在 `dev` 工作区，连同前两轮废弃工具清理尚未提交。
输入为用户提供的 `wjx-exam-execution-issue.md`。报告中的建议按待核验方案处理，
未执行其考试链接、填表或提交操作，也未将题目、答案及个人信息复制到仓库。
用户表示无需补充原始材料，本次未再索取或查找设备上的 exam 目录。

## 代码确认的问题

| 问题 | 核验与处理 |
| --- | --- |
| 失败提醒漏掉实际工具消息 | 随包引擎 `createToolResultMessage` 返回 `role:tool`、`source.kind:tool`，原插件只检查 `role:user`。现识别实际工具角色、`isError`、嵌套 JSON 失败和非零退出码；无障碍不可用追加能力提醒，重复回执有界去重，用户引用的错误示例不作为工具失败 |
| `/act` 连续手势可能互相取消 | 原循环只检查异步 `dispatchGesture` 的受理结果，没有等待完成。现在在 `/act` 的普通动作和原语范围内等待回调；取消、拒绝、超时或中断停止剩余批次，即使 `onFail:continue`。Android 官方接口明确下一次派发会取消进行中的手势，见下方来源 |
| 未验证却回报验证成功 | 原 `/act` 没有 `expect` 时默认 `verified:true`。现返回 `verified:false`、`verificationPerformed:false`、`verifyHow:none`；完成回调另用 `gestureCompletion` 表达。截图及原语失败也正确影响批次总结果 |
| 滚动前后观测顺序错误 | `scroll-node` 曾在发出滚动后才采集 `first_before`，现移到动作前；该字段仍只是文本观测，不是页面位移断言 |
| CDP 帮助模板解析失败 | 已在本轮 issue 之前的废弃工具清理中修正 Shell 展开转义，不能写成此次新发现或再次修复；语法门禁和实际运行帮助均通过 |
| 随包规则相互矛盾 | AGENTS、DSH-MOBILE 和中英文 ACCESSIBILITY 的旧规则将 `changed:false`、所有 `verified:false` 一律判失败。现与实际验证状态一致，并同步产物文档副本 |

Android 接口依据：
[AccessibilityService.dispatchGesture](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#dispatchGesture(android.accessibilityservice.GestureDescription,android.accessibilityservice.AccessibilityService.GestureResultCallback,android.os.Handler))。
这确认原实现存在覆盖风险，不证明报告中的“四次只生效最后一次”全由该机制引起。

## 执行纪律与范围

- 动态表单先单步核对方向及状态；使用真实题块边界，重绘后重新定位，避免整批重放复选框，分段复核。
- 长任务保留进度、事实与方案的区别、时间和证据引用；新鲜回执可推翻旧摘要决策。
- 跨 App 操作需要无障碍而服务不可用时，说明阻塞并请求用户开启；CDP 只覆盖 App 自己的 WebView。
- 未把 `PROGRESS.md`、网页或工具回执原文提升为注入指令，失败提醒使用固定文本，原消息身份与顺序保留。
- 未加入某台设备的固定 y 阈值、全局禁止反向滚动，未新增浏览器或 `/ui/*` API。

`/act` 等待的是输入完成，不等待网页重绘，也不能证明选中态正确。独立 `/gesture` 保持异步语义。
不同请求并发注入仍可能取消彼此；本次会在 `/act` 回报取消并停止，而非实现全局输入队列。
原生节点动作按自身返回值处理，未伪造手势完成回调。
未修改引擎压缩算法或实现“保护最近十条回执”；大上下文是否导致退化仍是报告的推测，
技能提醒的实际遵循程度也未通过模型任务评测。

## 验证

- `node --test scripts/tests/test-discipline.mjs`：15 项通过，包括实际工具角色、能力失败、嵌套结果、负退出码、旧回执去重及新轮次。
- JVM：44 项，0 失败、错误、跳过；新增 4 项覆盖等待回调、取消/拒绝、超时后迟到回调、中断保留。
- `bash scripts/acceptance.sh`：22 项通过，包含 JVM、Release 构建、静态边界和 APK 断言。
- 真机纪律回归脚本修正为临时目录内显式选择 `every`，避免把默认 `trigger` 当旧的六步定时模式；另增实际工具消息的 `trigger` 路径，保留 Normal/非 root UID 检查。
- 在主机执行该设备脚本的完整 JS 测试体：从随包引擎 ZIP 提取未修改的消息工厂及三个依赖，入口仅重导出这两个真实工厂；`every/trigger`、冻结回执身份、无障碍针对提醒和去重通过。这不是完整引擎入口、模型或真机验收。
- APK 中纪律插件、提醒、两项技能、随包 AGENTS/DSH-MOBILE 及两篇 ACCESSIBILITY 文档与当前源码逐字节一致。
- `git diff --check` 通过。

首次核验时没有连接设备，未装机、未做真实问卷复现、未调用模型、未使用 Root/Shizuku。
报告中的分数、返工次数、网页重绘导致的选中异常和摘要细节没有独立复核。
版本号维持 3.1-fix-2/690，未发布新版本。

用户随后要求虚拟机回归，结果及架构限制见
[虚拟机回归记录](wjx-emulator-regression-2026-11-25.md)。

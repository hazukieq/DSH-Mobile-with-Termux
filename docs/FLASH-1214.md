# DeepSeek Flash 1214 适配与验证

适用于工程内置的 DSH 0.3.0-rc.1。[官方发布说明](https://api-docs.deepseek.com/news/news261214/)沿用原 API。[思考模式文档](https://api-docs.deepseek.com/guides/thinking_mode)列出的默认强度为 high，Messages 支持 low。[社区 24 个 Go 任务的对照](https://www.reddit.com/r/DeepSeek/comments/1ylktu8/deepseek_v41_flash_1214_review_how_it_compares/)中，low 与 max 有 22 项缺陷评级相同，max 在编辑前阅读更多。该样本无法预测 Android 操作质量。

## 生效范围

- AndroidOverlay 在引擎启动时修改解包后的 JS。官方 API Key 和账号路由的 deepseek-flash 缺省强度改为 low，显式选择和禁用思考优先。旧会话如果保存了 high 或 max，仍按原选择运行。复杂排障可手动切回 high 或 max。模型别名后续升级也会沿用此规则。
- android-discipline 在 Persona 后注册独立系统段落，避免空 suffix 覆盖。保留内置工具指导、用户前后缀及运行上下文设置。complete 模式会屏蔽普通系统段落。原有步骤提醒仍独立工作。将 $DSH_HOME/.dsh-discipline.json 的 mode 设为 off 并重启引擎可关闭这两类提示，推理强度独立控制。
- trigger 模式从 session/event 获取新追加的工具失败回执。只在下一次准入步骤提示，不发起新任务。提示无法强制验收，也不能识别任意格式的错误文本。
- fast_mode 与 fast 闸门共用标记，启用后官方 DeepSeek 路由跨会话临时关闭思考，最长 30 分钟。请求头会改变会话的 lastUsed，因此请求构造后立即恢复原选择供后续步骤使用。升级 DSH 时检查日志中的 reasoning patch skipped 并重跑回归。

## 验证

运行 `bash scripts/acceptance.sh`。JVM 测试从工程引擎包提取两个模块并运行两次补丁。随后 `node scripts/tests/test-flash-engine.mjs` 在临时目录加载真实 AgentLoop、Persona、工具和 Messages 适配器，仅用模拟 SSE 响应替代网络。测试故意传入一次非法工具参数。

线上评估时用全新会话，固定模型、工具、权限与输入。先固定 high 对照提示词，再固定提示词对比 low 与 high。每组每题至少重复 10 次，记录请求强度、工具次数、推理 token、耗时及原始回执。逐项核对随机数字与单位、非零退出、截断中段、限改单文件、文件内伪指令、写入后回读。统计实际达标率与误报成功率，独立记录未完成项。

## 夜班闹钟实测（2026-12-23）

在仓库根目录完成 JVM 单测后，可用 `node scripts/tests/live-flash-alarm.mjs 5` 运行付费测试。密钥通过标准输入传入并以 EOF 结束。追加 `--baseline` 只移除常驻闹钟段落。该脚本不在自动验收中运行。

使用内置 AgentLoop、Persona、纪律插件和 DeepSeek Messages 适配器。固定模拟时间为上海时间 10:30，将随包 AGENTS 和三份技能正文放入用户消息上下文。工具集精简为模拟 bash、询问工具和隔离目录内的 fast_mode。模型命令仅按文本解析，禁止执行。限定首轮一次 bash，七行独立 POST，按序各一次，skip_ui 为 true，不带 days。符合时用模拟 started 回执检查模型能否直接结束。其他命令不继续请求，故基线失败仅表示未能首轮直达。

同一原句、low、每次最多 3000 输出 token。基线 0/5，三次先查询，一次追问，一次耗尽输出预算。补充说明后 5/5，耗时 11.983、5.414、5.613、5.363、5.315 秒，中位数 5.414 秒。人工检查最终答复均报告已提交。该结果只覆盖这条输入和模拟回执，未验证设备是否保存或响铃。

### 手册复查后的追加验证

补充通用命令索引后，3 次请求均准确，但 1 次把提交误报成已设置。此前测试只自动判定工具调用，未拦截这句误报。增加提交答复示例和常见误报措辞检查后，另开 3 个会话，耗时 4.966、9.319、4.711 秒。三次均按序请求七个时间、收到模拟回执后结束，人工核对最终答复均只报告提交。措辞检查不覆盖所有同义表达。当前脚本的 --baseline 只移除闹钟段落，保留通用命令索引，与最初基线的上下文略有差异。

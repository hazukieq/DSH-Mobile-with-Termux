<div align="center">

# DSH Mobile with Termux

**在 Android 上运行 DeepSeek Harness —— 开箱即用的手机 Agent 与 Termux 环境。**

[![Release](https://img.shields.io/github/v/release/hazukieq/DSH-Mobile-with-Termux)](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases)
[![License](https://img.shields.io/github/license/hazukieq/DSH-Mobile-with-Termux)](LICENSE)

[下载 APK](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases) · [文档](docs/README.md) · [Issues](https://github.com/hazukieq/DSH-Mobile-with-Termux/issues) · [English](README_EN.md) · [Deutsch](README.de.md)

</div>

<p align="center">
  <img src="docs/promo/dsh-mobile-readme.png" alt="DSH Mobile with Termux" width="100%">
</p>

## 特性

- **开箱即用**：内置 DeepSeek Harness 引擎、WebUI、Node.js 与 Termux 用户态，无需另装 Termux，无需 Root。
- **手机自动化**：授权无障碍后可读取界面、点击、滑动、输入与截图，让 Agent 直接操作手机应用。
- **本地界面识别**：默认内置 ML Kit OCR，可选离线 PP-OCRv6 与图标检测，无需 Python。
- **终端与文件**：内置 PTY 终端，与引擎共享 Termux 环境，支持 `pkg` / `apt` 与系统文件分享。
- **轻量后台进度**：支持悬浮球/卡片与通知栏进度展示，提供 Normal / Shizuku / Root 三种权限模式。

## 快速开始

1. 从 [Releases](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases) 下载 `arm64-v8a` APK 并安装。
2. 打开应用完成初始化引导（首次选择 **Normal** 模式即可）。
3. 在 WebUI 中配置模型接口地址与 API Key，按需开启无障碍权限即可开始使用。

> [!NOTE]
> 本应用包名为 `com.termux`，无法与原版 Termux 共存，切换前请备份数据。APK 不内置大语言模型，需自行配置 API。

## 从源码构建

运行时资产（Termux bootstrap 与引擎闭包）不随 Git 入库，构建前请先参考 [构建环境](docs/DEVELOPMENT-ENV.md) 与 [引擎构建](docs/ENGINE-BUILD.md) 准备资产：

```sh
export ANDROID_HOME="$HOME/Android/Sdk"
gradle assembleRelease -Pabi=arm64-v8a
```

## 文档

- [文档索引](docs/README.md) · [手机操作与无障碍](docs/ACCESSIBILITY.md) · [终端与 Linux 环境](docs/TERMINAL_AND_LINUX.md) · [权限与安全审计](docs/SECURITY-AUDIT.md)

## 许可

基于 [DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness) 与 [Termux](https://github.com/termux/termux-app) 构建。本仓库代码采用 [MIT 许可](LICENSE)，第三方组件与模型许可见 [CREDITS](docs/CREDITS.md)。

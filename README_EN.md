<div align="center">

# DSH Mobile with Termux

**Run DeepSeek Harness on Android — a self-contained mobile agent with a bundled Termux environment.**

[![Release](https://img.shields.io/github/v/release/hazukieq/DSH-Mobile-with-Termux)](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases)
[![License](https://img.shields.io/github/license/hazukieq/DSH-Mobile-with-Termux)](LICENSE)

[Download APK](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases) · [Docs](docs/README.md) · [Issues](https://github.com/hazukieq/DSH-Mobile-with-Termux/issues) · [中文](README.md) · [Deutsch](README.de.md)

</div>

<p align="center">
  <img src="docs/promo/dsh-mobile-readme.png" alt="DSH Mobile with Termux" width="100%">
</p>

## Features

- **All-in-one APK**: Bundles DeepSeek Harness, WebUI, Node.js, and Termux userland — no separate Termux or Root required.
- **Phone automation**: Read UI, tap, swipe, type, and capture screenshots via Android Accessibility.
- **On-device UI recognition**: Built-in ML Kit OCR with optional in-process PP-OCRv6 and icon detection (no Python needed).
- **Terminal & files**: Built-in PTY terminal sharing the engine's Termux environment, with `pkg`/`apt` and Android share support.
- **Background progress**: Floating ball/card or notification progress display, with Normal / Shizuku / Root modes.

## Quick Start

1. Download the `arm64-v8a` APK from [Releases](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases) and install it.
2. Launch the app and complete onboarding (**Normal** mode is recommended).
3. Configure your model endpoint and API key in the WebUI; grant Accessibility when phone control is needed.

> [!NOTE]
> Uses package name `com.termux` and cannot coexist with stock Termux — back up existing Termux data first. No LLM is bundled; bring your own API key.

## Build from Source

Large runtime assets (Termux bootstrap and engine payload) are excluded from Git. Prepare them via [Development Env](docs/DEVELOPMENT-ENV.md) and [Engine Build](docs/ENGINE-BUILD.md), then run:

```sh
export ANDROID_HOME="$HOME/Android/Sdk"
gradle assembleRelease -Pabi=arm64-v8a
```

## Documentation

- [Docs Index](docs/README.md) · [Accessibility & Control](docs/ACCESSIBILITY.en.md) · [Terminal & Linux](docs/TERMINAL_AND_LINUX.en.md) · [Security Audit](docs/SECURITY-AUDIT.md)

## License

Built on [DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness) and [Termux](https://github.com/termux/termux-app). Licensed under [MIT](LICENSE); third-party licenses are listed in [CREDITS](docs/CREDITS.md).

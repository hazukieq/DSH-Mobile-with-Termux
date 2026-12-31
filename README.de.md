<div align="center">

# DSH Mobile with Termux

**DeepSeek Harness auf Android — ein eigenständiger Smartphone-Agent mit integrierter Termux-Umgebung.**

[![Release](https://img.shields.io/github/v/release/hazukieq/DSH-Mobile-with-Termux)](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases)
[![License](https://img.shields.io/github/license/hazukieq/DSH-Mobile-with-Termux)](LICENSE)

[APK herunterladen](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases) · [Doku](docs/README.md) · [Issues](https://github.com/hazukieq/DSH-Mobile-with-Termux/issues) · [中文](README.md) · [English](README_EN.md)

</div>

<p align="center">
  <img src="docs/promo/dsh-mobile-readme.png" alt="DSH Mobile with Termux" width="100%">
</p>

## Funktionen

- **Alles in einer APK**: Enthält DeepSeek Harness, WebUI, Node.js und Termux — kein separates Termux und kein Root erforderlich.
- **Smartphone-Automatisierung**: Oberfläche lesen, tippen, wischen, eingeben und Screenshots über Android-Bedienungshilfen.
- **Lokale UI-Erkennung**: Integriertes ML Kit OCR sowie optionales PP-OCRv6 und Symbolerkennung ohne Python.
- **Terminal & Dateien**: Eingebautes PTY-Terminal in derselben Termux-Umgebung mit `pkg`/`apt` und Android-Teilen.
- **Hintergrundfortschritt**: Schwebende Kugel/Karte oder Benachrichtigung; unterstützt die Modi Normal, Shizuku und Root.

## Schnellstart

1. `arm64-v8a`-APK von [Releases](https://github.com/hazukieq/DSH-Mobile-with-Termux/releases) herunterladen und installieren.
2. App starten und Einrichtung abschließen (empfohlen: **Normal**).
3. Modell-Endpunkt und API-Schlüssel in der WebUI eintragen; Bedienungshilfen bei Bedarf freigeben.

> [!NOTE]
> Verwendet den Paketnamen `com.termux` und kann nicht neben dem regulären Termux installiert sein. Vorher Daten sichern. Die APK enthält kein eigenes LLM.

## Aus dem Quellcode bauen

Laufzeitdateien (Termux-Bootstrap und Engine-Paket) liegen nicht in Git. Zunächst gemäß [Build-Umgebung](docs/DEVELOPMENT-ENV.md) und [Engine-Anleitung](docs/ENGINE-BUILD.md) vorbereiten, dann ausführen:

```sh
export ANDROID_HOME="$HOME/Android/Sdk"
gradle assembleRelease -Pabi=arm64-v8a
```

## Dokumentation

- [Index](docs/README.md) · [Smartphone-Steuerung](docs/ACCESSIBILITY.en.md) · [Terminal & Linux](docs/TERMINAL_AND_LINUX.en.md) · [Sicherheitsaudit](docs/SECURITY-AUDIT.md)

## Lizenz

Basiert auf [DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness) und [Termux](https://github.com/termux/termux-app). Steht unter der [MIT-Lizenz](LICENSE); Drittanbieterlizenzen siehe [CREDITS](docs/CREDITS.md).

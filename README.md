<div align="center">

# Pocket AGY

**Standalone Native Agent Hub on Android & Samsung DeX — 100% Bare-Metal, Zero Ubuntu, Zero PC.**

[![Download v2.3.0](https://img.shields.io/badge/Download-v2.3.0%20APK-8B5CF6?style=for-the-badge)](https://github.com/sombra335/pocket-agy/releases/latest)
[![Website](https://img.shields.io/badge/Website-Live%20Site-06B6D4?style=for-the-badge)](https://sombra335.github.io/pocket-agy/)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20ARM64-10B981?style=for-the-badge&logo=android&logoColor=white)](https://github.com/sombra335/pocket-agy)
[![License](https://img.shields.io/badge/GPLv3-Open%20Source-334155?style=for-the-badge)](LICENSE)

<br />

<img src="docs/screenshots/dex-01-workspace.png" alt="Pocket AGY v2.0 running full Local Desktop Hub on Samsung DeX" width="100%" />

*Full Local Desktop Hub (`127.0.0.1:4400`), live `5h / 7d` quota pill, smart `Ctrl+V` screenshot paste, and zero-clutter top bar on Samsung DeX.*

</div>

---

## Phone & Samsung DeX Gallery

| Live Hub on Phone | Glowing Control Overlay | Built-in ARM64 Command Runner |
| :---: | :---: | :---: |
| <img src="docs/screenshots/00-phone-workspace.png" alt="Pocket AGY Live Desktop Hub on Android Phone" width="240" /> | <img src="docs/screenshots/06-overlay-frame.png" alt="Pocket AGY Per-Display Glowing Control Border and Stop Pill" width="240" /> | <img src="docs/screenshots/04-terminal.png" alt="Pocket AGY Built-in Command Runner" width="240" /> |

| DeX Command Runner | DeX Overlay & Settings |
| :---: | :---: |
| <img src="docs/screenshots/dex-02-terminal.png" alt="Pocket AGY Command Runner on Samsung DeX" width="420" /> | <img src="docs/screenshots/dex-03-settings.png" alt="Pocket AGY Settings and Overlay on Samsung DeX" width="420" /> |

---

## Why Pocket AGY v2.3?

- **100% Bare-Metal Native Android ARM64** — Runs the native Android Bionic `agy` binary + native `adb` directly via `/system/bin/linker64` with a built-in `bash` shim and optional headless dev tools (`$HOME/.pocket-dev/bin`). **No Ubuntu, no `proot`, no Termux.**
- **MCP-Style Phone Control Guard (`Ask First` / `Full Access` / `Blocked`)** — Floating matte-obsidian confirmation card with **Allow Once**, **Allow 5 min**, and **Deny** before any tap, swipe, typing, screenshot, or app launch, plus a polished per-display glowing control border & Stop pill.
- **Matte-Obsidian UI + PC Composer Ergonomics** — Sleek dark design (`#0B0B0D` canvas, original Pocket AGY obsidian shield icon), **`Enter` to send / `Shift+Enter` for new line** on both DeX & phone keyboards, live **`5h · 7d` quota pill**, **`Ctrl+V` & Android keyboard image/screenshot paste**, and **in-app GitHub Auto-Updater**.
- **Zero-PC Phone & DeX Control** — Inline notification Wireless ADB pairing, DPI-calibrated glowing control border that auto-suspends before screenshots/UI dumps, safe-corner Stop pill, and App Access Control allowlist.
- **20 Languages + Quality-of-Life Polish** — Native localization for the 20 most popular languages (auto-detecting system language + in-app selector), double-tap Back exit protection, long-press hard reload, haptic feedback, keep-screen-awake toggle, and automatic custom skill import from `/sdcard/PocketAGY/skills/`.
- **6 Built-in Android Skills + Safe `GEMINI.md`** — Pre-installs 6 Android/DeX/Swarm skills and auto-teaches the agent its full capabilities while preserving your own custom `GEMINI.md` rules.

---

## 60-Second Quickstart

1. **Install** [`pocket-agy-v2.3.0-arm64.apk`](https://github.com/sombra335/pocket-agy/releases/latest) (or visit [**sombra335.github.io/pocket-agy**](https://sombra335.github.io/pocket-agy/)).
2. **Tap `Install Engine`** — downloads & SHA-512 verifies native Android `agy` + native `adb` + 6 Android Skills (~15s).
3. **Tap `Sign in`** — opens your browser automatically and launches the Local Desktop Hub.

---

<details>
<summary><strong>Keyboard Shortcuts, Clipboard Paste & Phone/DeX Controls</strong></summary>

<br />

| Action | Phone | Samsung DeX |
| :--- | :--- | :--- |
| **Send / New Line (PC Mode)** | `Enter` sends · `Shift+Enter` inserts new line | `Enter` sends · `Shift+Enter` inserts new line |
| **Smart Paste (Screenshot / Image / Text)** | Tap `📋` (long-press = latest screenshot) or tap image in Samsung/Gboard tray | `Ctrl+V` (auto-pastes new screenshots!) · `Ctrl+Shift+V` (force screenshot) · `📋 Paste` |
| **Shared Files (`/sdcard/PocketAGY`)** | Tap `📁` on top bar | Tap `📁 Files` on top bar |
| **5h / 7d Quota Breakdown** | Tap `5h · 7d` pill | Tap `5h · 7d` pill |
| **Built-in Terminal (`>_`)** | Bottom bar `>_ Terminal` | `Ctrl+T` or `>_` on top bar |
| **Slash Commands & Swarms** | Bottom bar `⌘ Commands` | `Ctrl+K` (Cmds) · `Ctrl+M` (Swarms) |
| **Reload / Settings** | Bottom bar `↻ Reload` / top `⚙` | `Ctrl+R` / `Ctrl+,` / `Esc` |

</details>

<details>
<summary><strong>Architecture & Auto-Heal Daemon</strong></summary>

<br />

```mermaid
flowchart LR
    UI["Clean Top Bar + Phone Bottom Bar<br/>(5h/7d Quota · Smart Ctrl+V · Keyboard Image Paste)"]
    WV["PocketWebView<br/>(Local Hub :4400 or Cloud + Auto-Open OAuth)"]
    SV["DaemonService + Auto-Heal Watchdog<br/>(Foreground Host · HTTP Bridge :18765)"]
    BIN["Bare-Metal Android ARM64 Runtime<br/>(Official Bionic agy · Native adb v34 · xdg-open)"]
    OV["ControlOverlayManager<br/>(Per-Display DPI Border · Auto-Suspend Capture)"]

    UI --> WV
    UI --> SV
    SV --> BIN
    BIN -->|"agy --hub :4400"| WV
    BIN -->|"Wrapped adb + 6 Skills"| OV
```

</details>

<details>
<summary><strong>6 Pre-Installed Android Skills & Guide</strong></summary>

<br />

Auto-synced to `$HOME/.gemini/config/skills/` — see the full [**Android Skills Guide**](docs/ANDROID_SKILLS_GUIDE.md) and [**Creator & Launch Kit**](docs/LAUNCH_CONTENT_KIT.md):

| Skill | Purpose |
| :--- | :--- |
| [`android-phone-control`](skills/android-phone-control/SKILL.md) | `pocket-tap-text`, `pocket-type`, clean `screencap`, notifications, Samsung `--user 0` |
| [`android-media-and-system`](skills/android-media-and-system/SKILL.md) | Media playback, volume, brightness, Do Not Disturb, radios, battery/thermals |
| [`android-apps-and-files`](skills/android-apps-and-files/SKILL.md) | Alarms, timers, maps, intents, zero-copy `/sdcard/PocketAGY` shared vault |
| [`android-dex-workspace`](skills/android-dex-workspace/SKILL.md) | Samsung DeX display discovery, multi-display launches & input routing |
| [`android-command-runner`](skills/android-command-runner/SKILL.md) | Native bare-metal Android ARM64 shell & self-ADB pipelines |
| [`android-agent-swarms`](skills/android-agent-swarms/SKILL.md) | `/teamwork` parallel subagent swarms with single-UI-operator safety |

</details>

<details>
<summary><strong>Optional: Zero-PC Phone Control (Wireless ADB & Mobile Data)</strong></summary>

<br />

1. Open **Settings → ADB & Files** → tap **Start Wireless Pairing**.
2. Enable **Wireless debugging** → tap **Pair device with pairing code**.
3. Pull down your notifications, type the **6-digit code** inline, and tap **Send**.
4. Tap **Enable Mobile-Data Control** to persist self-ADB on `127.0.0.1:5555` and disable Android's Phantom Process Killer until reboot.

</details>

<details>
<summary><strong>Build from Source (Termux / Linux / Windows)</strong></summary>

<br />

Zero Gradle — builds directly with `aapt2`, `javac`, `d8`, and `apksigner` in ~12 seconds:

```bash
# Linux / macOS / On-Device Termux
chmod +x build.sh && ./build.sh

# Windows (PowerShell)
.\build.ps1

# Install on Samsung / Android (use --user 0 to prevent Dual Messenger duplication)
adb install --user 0 -r ./dist/pocket-agy-v2.3.0-arm64.apk
```

</details>

---

> **Unofficial / Trademark Disclaimer:** Pocket AGY is an independent open-source Android host wrapper licensed under [GPLv3](LICENSE) and is **not** affiliated with, endorsed by, or sponsored by Google LLC. "Google" and "Antigravity" are trademarks of Google LLC. This repository contains no proprietary Google binaries or source code; official CLI binaries are downloaded directly from Google's servers subject to Google's Terms of Service. See [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

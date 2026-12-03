# Musify

**A fast, native-feeling music player and library suite** — audiophile playback, seamless phone-to-desktop sync, and comprehensive audio management from one lightweight app.

Built on **XIME** (Xoeris Interactive Modular Ecosystem). Runs on **Windows, Linux and macOS**.

> Status: `1.01.01` — active development. Open source (BSD 3-Clause), 100% local & offline (no account or login required).

---

## Screenshots

### Desktop

| | |
|---|---|
| ![Musify Desktop 1](screenshots/screenshot01.png) | ![Musify Desktop 2](screenshots/screenshot02.png) |
| ![Musify Desktop 3](screenshots/screenshot03.png) | ![Musify Desktop 4](screenshots/screenshot04.png) |
| ![Musify Desktop 5](screenshots/screenshot05.png) | ![Musify Desktop 6](screenshots/screenshot06.png) |

![Musify Desktop 7](screenshots/screenshot07.png)

### Android

| | | | | |
|---|---|---|---|---|
| ![Musify Android 1](screenshots/screenshot08.jpg) | ![Musify Android 2](screenshots/screenshot09.jpg) | ![Musify Android 3](screenshots/screenshot10.jpg) | ![Musify Android 4](screenshots/screenshot11.jpg) | ![Musify Android 5](screenshots/screenshot12.jpg) |
| ![Musify Android 6](screenshots/screenshot13.jpg) | ![Musify Android 7](screenshots/screenshot14.jpg) | ![Musify Android 8](screenshots/screenshot15.jpg) | ![Musify Android 9](screenshots/screenshot16.jpg) | ![Musify Android 10](screenshots/screenshot17.jpg) |

---

## Table of contents

1. [Screenshots](#screenshots)
2. [Features](#features)
3. [Command-Line Interface (CLI)](#command-line-interface-cli)
4. [Repository layout](#repository-layout)
5. [How it works](#how-it-works)
6. [Getting started & building from source](#getting-started)
7. [Platform support](#platform-support)
8. [Configuration and data](#configuration-and-data)
9. [Feedback](#feedback)
10. [Acknowledgements and license](#acknowledgements)

---

## Features

Musify is a **desktop music player and audio workstation** with a companion **Android app** (Xoeris Musify for Android).

### Desktop app — pages and panels

| Page / Component | What it does |
|---|---|
| **Home (Overview)** | Recently played tracks, library stats, and instant resume. |
| **Search** | Instant multi-field library search across titles, artists, albums, and folder paths. |
| **Library** | Track collection browser with fast sorting and grouping by Title, Artist, Album, Genre, and Year. |
| **Playlists** | Custom playlist manager: create, reorder, and import/export `.xmpx` playlists compatible with the Android app. |
| **Download** | Built-in track/playlist downloader with configurable output format and quality settings. |
| **Languages** | Multi-language UI localization switcher. |
| **Now Playing** | Full-screen player with album artwork gradient, word-synced lyrics, real-time FFT spectrum visualizer, waveform progress seeker, and queue drawer. |
| **Settings** | Audio tuning (crossfade, volume boost), watched folders, system tray behaviors, and theme preferences. |

---

### Audio engine
- **High-Fidelity Playback:** Powered by XIME's native C++ audio engine (`XIME.Media`) for low-latency, bit-perfect audio rendering with minimal footprint.
- **Crossfade & Gapless:** Customizable track crossfading (`CrossfadeLane`) with configurable duration (1–10 seconds) for seamless transitions.
- **Volume Normalization & Boost:** Smart gain normalization with volume expansion up to 200%, matching the mobile audio experience.
- **Context-Aware Playback Modes:** Independent shuffle and repeat memory preserved per playlist or global library.

### Library & `.xmpx` playlist sync
- **Cross-Platform Playlist Format (`.xmpx`):** Native JSON-based playlist structure with schema parity between desktop and Android, allowing zero-friction playlist migration.
- **Fast Metadata Scanner:** Scans local directories, extracts ID3/Vorbis/FLAC metadata tags, and caches album artwork.
- **Local SQLite Store:** Managed library persistence with thread-safe queries, fast warm-up, and stable track identifiers.
- **Format Support:** MP3, FLAC, AAC, M4A, OGG, Opus, WAV, ALAC, AIFF, and WMA.

### System integration
- **Native Media Session Controls:**
  - **Windows:** System Media Transport Controls (SMTC) integration with taskbar controls, volume overlay, and hardware multimedia keys.
  - **Linux:** MPRIS v2 D-Bus interface for desktop environment shell integration (GNOME, KDE, etc.).
  - **macOS:** Now Playing transport controls integration.
- **System Tray Operations:** Minimize or close to system tray with persistent background playback, tray tooltips, and playback hotkeys.
- **Single Instance Guard:** Named system mutex preventing duplicate instances, passing folder imports to the running instance.

### Android companion app (Xoeris Musify for Android)
Android companion app · minSdk 24 · targetSdk 36 · ABIs `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`.
- On-device music library browser, background audio playback service, and notification controls.
- Volume boost up to 200% with normalization.
- Interchangeable `.xmpx` playlist import and export.
- Offline playback and lightweight storage footprint.

---

## Command-Line Interface (CLI)

Musify ships with a cross-platform terminal CLI (`cli/Musify.Cli.csproj`) for Linux, macOS, and Windows. It controls a running desktop instance or starts the XIME audio engine headlessly when no display is available.

```bash
musify play "artist,title"
musify play playlist "Road trip"
musify pause | resume | next | previous | stop
musify status
musify seek 1:24
musify volume 65
musify search "terms"
musify playlist export "/path/to/playlists.xmpx"
```

See [CLI.md](CLI.md) for the complete command reference, installation, and headless daemon usage.

---

## Repository layout

| Directory / File | Description |
|---|---|
| `desktop/` | Cross-platform desktop app (.NET 8 + Avalonia UI + `XIME.Media`) |
| `android/` | Native Android app (Gradle, minSdk 24, targetSdk 36) |
| `cli/` | Cross-platform terminal CLI (`musify` command) |
| `installer/` | Cross-platform GUI installer wizard |
| `uninstaller/` | Cross-platform GUI uninstaller wizard |
| `linux/`, `windows/`, `macos/` | Platform build output directories |
| `screenshots/` | Desktop and Android preview screenshots |
| `CLI.md` | Full CLI documentation |
| `LICENSE` | BSD 3-Clause License |

---

## How it works

Musify pairs a responsive **XIME** desktop frontend with a dedicated audio streaming pipeline:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                          Desktop UI Layer (XIME)                            │
│   Fluent Theme (Gold #FFC94A) · Responsive Panels · Vector Waveform Seeker  │
│   Home · Library Grid · Playlist Manager · Now Playing Bar · Settings       │
├──────────────────────────────────────┬──────────────────────────────────────┤
│         System Integrations          │           Managed Services           │
│        (OS Media Transports)         │        (CommunityToolkit.Mvvm)       │
├──────────────────────────────────────┼──────────────────────────────────────┤
│  Windows SMTC / Linux MPRIS / macOS  │  Library Scanner (Background Tasks)  │
│  System Tray Service & Autostart     │  SQLite / EF Core (Library Store)    │
│  Single-Instance IPC Mutex           │  PlaybackSession & CrossfadeLane     │
├──────────────────────────────────────┴──────────────────────────────────────┤
│                        XIME.Media (Native C++ Core)                         │
│       Audio Decoders · WASAPI / PulseAudio / PipeWire / CoreAudio           │
└─────────────────────────────────────────────────────────────────────────────┘
```

```
 User Play Action / Multimedia Key
        │
        ▼
 Desktop UI Shell ──▶ Playback Controller (MVVM)
        │
 ┌──────┴──────────────────────────┬─────────────────────────────┐
 │                                 │                             │
 ▼                                 ▼                             ▼
OS Transport Session (SMTC/MPRIS)  XIME.Media Audio Core     Library Store (SQLite)
 ├─ Metadata & Track Info          ├─ Native Audio Pipeline   ├─ Fast Indexed Query
 ├─ Play / Pause / Seek / Skip     ├─ Crossfade & Gain Normal ├─ Track Metadata Cache
 └─ Hardware Media Key Listener    └─ Hardware Audio Output   └─ .xmpx Playlist Sync
```

- **Native C++ Audio Pipeline:** Powered directly by `XIME.Media` with no heavy video/disc player runtime, keeping startup instant and memory footprint low.
- **Dual-Lane Crossfade:** Crossfading runs two concurrent audio lanes modulated by a smooth volume ramp to prevent silence gaps or audio pops between tracks.
- **Thread-Safe Data Access:** Single DbContext gated through an asynchronous semaphore prevents database lockups during concurrent background scanning and UI reads.

---

## Getting started

### Install

Download the installer for your platform from the [Releases](https://github.com/Xoeris/Musify/releases) page and run it. The installer offers a per-user install (no elevation) or an all-users install, and can create desktop and Start menu shortcuts.

| Platform | Artifact |
|---|---|
| Windows | `Musify-Installer-win-x64.exe`, `Musify-Installer-win-arm64.exe` |
| Linux | `Musify-Installer-linux-<arch>`, or the `musify` `.deb`, `.tar.gz` and AppImage packages |
| macOS | `Musify-Installer-osx-<arch>`, or the `Musify.app` zip / `.dmg` |

| Install type | Location (Windows) |
|---|---|
| Just for me | `%LOCALAPPDATA%\Musify` |
| All users | `C:\Program Files\Musify` |

> **macOS:** builds are not notarized, so Gatekeeper will warn on first launch (right-click -> Open).

### Building from source

- **Desktop (.NET 8 SDK):**
  ```bash
  dotnet build desktop/Musify.csproj
  dotnet publish desktop/Musify.csproj -c Release -r linux-x64 --self-contained false -o linux
  ```
- **CLI (.NET 8 SDK):**
  ```bash
  dotnet run --project cli/Musify.Cli.csproj -- status
  ```
- **Android (JDK 17 + Android SDK):**
  ```bash
  cd android
  ./gradlew :app:assembleRelease
  ```

### First run

1. Launch Musify.
2. Open **Settings -> Watched Folders** and choose your music directories (or let Musify scan your system Music folder automatically).
3. The library will populate in the background. Double-click any track to begin playback.

---

## Platform support

| Capability | Windows | Linux | macOS |
|---|---|---|---|
| **Desktop UI & Themes** | ✅ Fluent theme, custom decorations | ✅ Fluent theme, X11/Wayland | ✅ Fluent theme, macOS menu bar |
| **Audio Core (`XIME.Media`)** | ✅ Native WASAPI | ✅ Native PulseAudio / PipeWire | ✅ Native CoreAudio |
| **System Media Controls** | ✅ SMTC (WinRT) | ✅ MPRIS (D-Bus) | ✅ Now Playing |
| **Crossfade & Normalization** | ✅ | ✅ | ✅ |
| **System Tray & Autostart** | ✅ | ✅ | ✅ |
| **`.xmpx` Playlist Import/Export** | ✅ | ✅ | ✅ |

---

## Configuration and data

| What | Where (Windows) |
|---|---|
| Settings & preferences | `%LOCALAPPDATA%\Musify\settings.json` |
| Music library database | `%LOCALAPPDATA%\Musify\musify.db` |
| Playlist archives | User-chosen or exported as `.xmpx` |
| Startup and playback logs | `%LOCALAPPDATA%\Musify\logs\` |

---

## Feedback

Musify is open-source software by Xoeris. Bug reports, feature requests, and pull requests are welcome in [Issues](https://github.com/Xoeris/Musify/issues) and [Pull Requests](https://github.com/Xoeris/Musify/pulls).

---

## Acknowledgements

Musify builds on outstanding open-source work:
- [Avalonia UI](https://avaloniaui.net/)
- [Microsoft Entity Framework Core (SQLite)](https://github.com/dotnet/efcore)
- [CommunityToolkit.Mvvm](https://github.com/CommunityToolkit/dotnet)
- [Tmds.DBus.Protocol](https://github.com/tmds/Tmds.DBus)
- [Inter](https://rsms.me/inter/) typeface

---

## License

Musify is open-source software licensed under the [BSD 3-Clause License](LICENSE). Third-party components keep their own licenses.

© 2018 - 2026 Xoeris.

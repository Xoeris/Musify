# Musify

A local music player for Windows, Linux, macOS and Android, built on
[XIME](../../../libraries/open-source/XIME). Version 1.01.01, BSD 3-Clause.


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


## What it does

Musify plays your local music. The desktop app runs on Windows, Linux and macOS, and there is an Android app too.
Everything stays on your machine: there is no account and nothing is uploaded.

- **Library.** Pick your music folders in Settings and Musify scans them in the background, reads tags and album art,
  and keeps the library in a SQLite database. Browse by title, artist, album, genre or year, or search across all of
  them including folder paths.
- **Playback.** Audio goes through XIME's own player (C++, FFmpeg for decoding, miniaudio for output), not VLC.
  Crossfade is adjustable (3 seconds by default), and with normalisation on the volume can go up to 200%. Shuffle
  and repeat are remembered.
- **Now Playing.** A full-screen view with a background coloured from the album art, synced lyrics (word by word when
  the lyrics have word timings), a spectrum visualiser, a seek bar and the queue.
- **Playlists.** Create and reorder them, and import or export `.xmpx` files. Android uses the same format, so a
  playlist can be moved between phone and PC.
- **Downloads.** The Download page fetches tracks and playlists with yt-dlp and aria2c, in the format and quality you
  choose. Both tools need to be installed.
- **Desktop integration.** Media keys and system media controls (SMTC on Windows, MPRIS on Linux, Now Playing on
  macOS), a tray icon with close/minimise to tray, run at startup, and a single running instance: opening Musify again
  passes folders to the window that is already open.
- **Languages.** The interface is translated into 26 languages.

The Android app (min SDK 24, target SDK 36) plays the on-device library with a background service and notification
controls, supports the same 200% boost, and imports and exports `.xmpx` playlists.

## Command line

`musify` controls a running Musify, or plays without a window when there is no display:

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

All commands are listed in [CLI.md](CLI.md).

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

The desktop app needs the .NET 8 SDK, a C++ compiler and the FFmpeg development files, because the build compiles
XIME's native player. XIME is referenced by relative path, so keep the Programmings folder layout.

- **Desktop:**
  ```bash
  dotnet build Desktop/Musify.csproj
  dotnet publish Desktop/Musify.csproj -c Release -r linux-x64 --self-contained false -o linux
  ```
- **CLI:**
  ```bash
  dotnet run --project Cli/Musify.Cli.csproj -- status
  ```
- **Android (JDK 17 + Android SDK):**
  ```bash
  cd android
  ./gradlew :app:assembleRelease
  ```

### First run

1. Launch Musify.
2. Open **Settings** and add your music folders.
3. The library fills in as the scan runs. Double-click a track to play it.


## Configuration and data

On Linux the same files are under `~/.local/share/Musify/`.

| What | Where (Windows) |
|---|---|
| Settings & preferences | `%LOCALAPPDATA%\Musify\settings.json` |
| Music library database | `%LOCALAPPDATA%\Musify\musify.db` |
| Playlist archives | User-chosen or exported as `.xmpx` |


## Feedback

Bug reports and pull requests are welcome in [Issues](https://github.com/Xoeris/Musify/issues) and
[Pull Requests](https://github.com/Xoeris/Musify/pulls).


## Acknowledgements

Musify uses:
- [Avalonia UI](https://avaloniaui.net/)
- [Microsoft Entity Framework Core (SQLite)](https://github.com/dotnet/efcore)
- [CommunityToolkit.Mvvm](https://github.com/CommunityToolkit/dotnet)
- [Tmds.DBus.Protocol](https://github.com/tmds/Tmds.DBus)
- [Inter](https://rsms.me/inter/) typeface
- [FFmpeg](https://ffmpeg.org/) and [miniaudio](https://miniaud.io/), through XIME


## License

[BSD 3-Clause](LICENSE). Third-party components keep their own licenses.

© 2018 - 2026 Xoeris.

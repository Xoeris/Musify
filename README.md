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


## Architecture and flows

The diagrams follow `Desktop/Core`, `Desktop/ViewModels`, `Cli` and the Android `musify` package. Playback itself is XIME's engine; Musify drives it through `IMediaManager`.

### Architecture

```mermaid
flowchart TD
    UI["Avalonia views: Home, Library, Search, Playlists, Download, Settings, Now Playing"] --> VM["View models: Player, Library, Playlists, Download, Settings"]
    VM --> Lib["LibraryService"]
    VM --> Media["IMediaManager, XIME player"]
    VM --> Dl["MusicDownloadService"]
    Lib --> Scan["XIME LibraryScanner and MetadataService"]
    Lib --> Db[("musify.db, SQLite via EF Core")]
    Media --> Native["XIME native player: FFmpeg decode, miniaudio output"]
    UI --> Sess["MediaSessionService: SMTC, MPRIS, macOS Now Playing"]
    Cmd["CliCommandService"] --> VM
    Pipe["SingleInstance named pipe"] --> Cmd
    CLI["musify CLI"] --> Pipe
    CLI -.->|"no display"| Head["HeadlessMusifyServer plays without a window"]
    Set[("settings.json, playback.json")] --- VM
```

### Library scan

```mermaid
flowchart TD
    A["InitializeAndSyncAsync at start, or scan from Settings or CLI"] --> B["LibraryScanner reads every music folder: tags, art, duration"]
    B --> C["Index scanned tracks by path"]
    C --> D["Load existing tracks from the database"]
    D --> E{"Same path but different size, duration, title or artist?"}
    E -->|yes| F["Copy the new metadata onto the stored track"]
    E -->|no| G
    F --> G["New paths: give each a stable id derived from the path, add them"]
    G --> H["Reconcile: a missing file is re-matched to a live track by title and artist"]
    H --> I["Move likes, play count, last played and playlist links to the match"]
    I --> J["Prune missing tracks that no playlist references"]
    J --> K["SaveChanges, raise LibraryChanged, views reload"]
```

`RefreshAllAsync` goes further: it re-reads every file as if it had been replaced, keeps likes, play counts and dates, and only counts songs whose file is gone.

### Playing a track

```mermaid
sequenceDiagram
    participant U as User
    participant P as PlayerViewModel
    participant L as LibraryService
    participant M as IMediaManager
    participant S as MediaSession and tray
    U->>P: double-click a track
    P->>P: file missing?
    alt target or a queue item is missing on disk
        P->>L: GetAllTracksAsync
        P->>P: FindBestReplacement by title and artist
        opt no replacement
            P-->>U: nothing plays
        end
    end
    P->>P: load shuffle and repeat for this play context
    P->>M: Play(track, queue)
    M-->>P: track changed
    P->>L: RecordPlayAsync, play count and last played
    P->>S: update now playing metadata
    loop every 5 s
        P->>P: SaveSession, queue, current path, position
    end
```

On the next start `RestoreSessionAsync` reads `playback.json` and puts the queue and position back once the library is ready.

### Download flow

The Download page uses `MusicDownloadService`.

```mermaid
flowchart TD
    A["User types a query or pastes a link"] --> B{"What is it?"}
    B -->|"Spotify link"| C["SpotifyYouTubeMatcher resolves it to YouTube tracks"]
    B -->|"YouTube playlist link"| D["InnerTube playlist listing"]
    B -->|"other http link"| E["Resolve the direct URL"]
    B -->|"search text"| F["Search Deezer and iTunes in parallel, merge, drop duplicates"]
    C --> R["List of OnlineTrackResult"]
    D --> R
    E --> R
    F --> R
    R --> G["User picks tracks, format and quality"]
    G --> H["DownloadTrackAsync"]
    H --> L["Start lyrics fetch and artwork fetch in the background"]
    H --> I{"yt-dlp installed?"}
    I -->|yes| Y["yt-dlp downloads the raw audio to a temp folder"]
    I -->|no| Pi["Try Piped instances for a direct stream"]
    Pi -->|found| W
    Pi -->|none| Inst["Install yt-dlp into Musify's tools folder, then run it"]
    Inst --> Y
    Y --> W["Wait for lyrics and artwork"]
    L --> W
    W --> FF{"ffmpeg installed?"}
    FF -->|yes| Enc["Encode to the chosen format, embed art and lyrics"]
    FF -->|no| Mv["Move the raw file as it is"]
    Enc --> Side["Optional cover .jpg and .lrc sidecar"]
    Mv --> Side
    Side --> Done["Completed, the library picks the file up on the next scan"]
```

Lyrics come from lrclib, with a NetEase fallback. A second class, `AudioDownloadEngine`, is a queue with retries, history, templates, aria2c and a concurrency limit of three. It is registered in the service container, and `MusifyWebDashboard` (an HTTP listener with an owner token, default port 8475) wraps it together with `PlaylistSyncEngine`, but nothing in the desktop code starts the dashboard or the queue UI.

### Download queue engine

```mermaid
stateDiagram-v2
    [*] --> Queued: Enqueue
    Queued --> Running: a slot is free, 3 by default
    Running --> Completed: yt-dlp exit ok, optional m3u8 written
    Running --> Running: next yt-dlp client set, then retry after min(15, 2 x attempt) s
    Running --> Failed: attempts used up
    Running --> Canceled: Cancel kills the process tree
    Failed --> Queued: RetryAllFailedOrCanceled
    Canceled --> Queued: RetryAllFailedOrCanceled
    Completed --> [*]
```

### Command line and single instance

```mermaid
sequenceDiagram
    participant C as musify CLI
    participant Pi as Named pipe
    participant A as Running Musify
    participant H as HeadlessMusifyServer
    C->>Pi: connect, 1.5 s timeout
    alt a Musify instance owns the pipe
        C->>Pi: JSON CommandRequest(arguments)
        Pi->>A: CliCommandService.ExecuteAsync
        A-->>C: JSON CommandResponse(success, message)
    else nothing answers and a display is available
        C->>A: start the desktop app, then retry the command for up to 15 s
        opt on Linux the desktop app exits at once
            C->>H: start the headless server instead
        end
    else no display on Linux
        C->>H: start the headless server, MUSIFY_HEADLESS=1
    end
    H-->>C: response
    Note over A: launching Musify a second time sends 1 on the pipe, the first window is shown and folders are passed to it
```

### Android

```mermaid
flowchart TD
    Main["MainActivity with Home, Library, Playlist, Download, Settings fragments"] --> Svc["Playback service and notification controls, XIME MusicEngine"]
    Main --> Room[("Room database")]
    Main --> Dl["MusicDownloader and SpotifyYouTubeMatcher"]
    Main --> Xmpx["Playlist import and export, .xmpx"]
    Main -.->|"only when signed in"| Cloud["cloud: MusifySyncClient and PlaylistCloudSync"]
```

The `cloud` package posts playback state and playlist backups to a Xoeris account backend, and only runs when the user is signed in. The desktop app has no equivalent.

### User flows

```mermaid
flowchart LR
    subgraph F1["First run"]
        a1["Launch"] --> a2["Settings, add music folders"] --> a3["Library fills as the scan runs"] --> a4["Double-click a track"]
    end
    subgraph F2["Make a playlist"]
        b1["Playlists page"] --> b2["Create, add tracks, reorder"] --> b3["Export .xmpx"] --> b4["Import it on the phone"]
    end
    subgraph F3["Get a song"]
        c1["Download page"] --> c2["Search or paste a link"] --> c3["Choose format and quality"] --> c4["File lands in the download folder"]
    end
    subgraph F4["Control from a shell"]
        d1["musify play artist,title"] --> d2["musify next"] --> d3["musify status"]
    end
```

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

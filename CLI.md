# Musify terminal commands

Musify includes a cross-platform CLI for Linux, macOS, and Windows. It requires the .NET 8 runtime to run a published install, or the .NET 8 SDK to run from source.

## Install a `musify` command

From this directory, install the command on your PATH:

| Platform | Install |
|---|---|
| Linux / macOS | `./Install-CLI.sh` |
| Windows PowerShell | `./Install-CLI.ps1` |

Open a new terminal after installation. The command can then be run from any directory. To run directly from this source tree, use `./musify` (Linux/macOS), `musify.cmd` (Command Prompt), or `./musify.ps1` (PowerShell). The existing `run-musify` scripts remain GUI launchers.

## Playback

```text
musify play "artist,title"
musify play "title"
musify play "/path/to/audio-file.mp3"
musify play playlist "Playlist name"
musify.installer run install
musify.uninstaller run uninstall
musify pause
musify resume
musify next
musify previous
musify stop
musify status
musify seek 1:24
musify volume 65
musify shuffle on
musify repeat one
musify like
musify queue
musify queue add "artist,title"
```

Quote multiword queries and paths containing spaces. `artist,title` matches the artist and title from the local library; use `musify search "terms"` to find tracks first. Playback commands connect to an existing Musify instance. If it is not open, Musify starts the desktop app when a display is available; otherwise it starts the XIME player headlessly, so audio and playback controls work without X11 or Wayland. Use `musify daemon stop` to stop the background player.

## Library and playlists

```text
musify search "terms"
musify scan
musify refresh
musify folders
musify folder add "/music/another-folder"
musify folder remove "/music/another-folder"
musify playlist list
musify playlist create "Road trip"
musify playlist play "Road trip"
musify playlist add "Road trip" "artist,title"
musify playlist rename "Road trip" "Driving"
musify playlist delete "Driving"
musify playlist import "/path/to/playlists.xmpx"
musify playlist export "/path/to/playlists.xmpx"
```

Run `musify help` for a concise command list. Run `musify gui` to open or show the desktop app.

The dotted installer commands open the existing cross-platform installer/uninstaller wizard. The installer is produced by Builder's `Musify-installer-linux`, `Musify-installer-windows`, or `Musify-installer-macos` task. The uninstaller command opens the copy shipped inside the current Musify install. Add `--dry-run` to print the executable path without opening a window. You can also use `musify installer run install` and `musify uninstaller run uninstall` through the main command.

## Run from source without installing

From any directory, call the platform launcher by its full path. For example:

```bash
/path/to/applications/Musify/musify play "artist,title"
```

On Windows, call `musify.cmd` or `musify.ps1` by full path. Alternatively, use `dotnet run --project /path/to/applications/Musify/Cli/Musify.Cli.csproj -- play "artist,title"`.

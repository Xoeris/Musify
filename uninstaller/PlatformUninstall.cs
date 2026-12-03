using System.Diagnostics;

namespace Musify.Uninstaller;

/// <summary>Mirrors <c>PlatformInstall</c> in the installer: finds and removes what an install created (shortcuts, then the
/// install folder itself), and where the user's own Musify data (library database, playlists, album-art cache, settings) lives.</summary>
internal static class PlatformUninstall
{
    public static bool IsWindows => OperatingSystem.IsWindows();
    public static bool IsMac => OperatingSystem.IsMacOS();
    public static bool IsElevated => Environment.IsPrivilegedProcess;

    public static string ExeName => IsWindows ? "Musify.exe" : "Musify";

    private static string Home => Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);

    /// <summary>Where Musify keeps its library database, playlists, album-art cache and settings (the app uses .NET's
    /// LocalApplicationData: %LOCALAPPDATA%, ~/.local/share, ~/Library/Application Support). Separate from the install
    /// folder, so it survives a plain uninstall unless the user asks to remove it too.</summary>
    public static string UserDataDir => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Musify");

    public static string RelaunchElevatedNote =>
        IsWindows ? "This copy of Musify was installed for all users. Run the uninstaller as Administrator to remove it."
        : "This copy of Musify was installed for all users. Run the uninstaller with sudo to remove it.";

    /// <summary>True when the install folder needs elevation to delete (a Program Files / /opt / root-owned Applications install)
    /// and this process does not have it.</summary>
    public static bool NeedsElevationFor(string installDir)
    {
        if (IsElevated) return false;
        try
        {
            string probe = Path.Combine(installDir, ".uninstall_write_test");
            File.WriteAllText(probe, "");
            File.Delete(probe);
            return false;
        }
        catch { return true; }
    }

    public static bool RelaunchElevated()
    {
        try
        {
            Process.Start(new ProcessStartInfo(Environment.ProcessPath!) { UseShellExecute = true, Verb = "runas" });
            return true;
        }
        catch { return false; }
    }

    /// <summary>Windows only: removes the "Apps &amp; features" / Control Panel entry the installer registered, checking both the
    /// per-user (HKCU) and all-users (HKLM) locations since either could hold it.</summary>
    public static void RemoveFromAddRemovePrograms()
    {
        if (!IsWindows) return;
        foreach (var key in new[] { "Musify", "Musify" })   // current name, and the one older installers used
        {
            try { Microsoft.Win32.Registry.CurrentUser.DeleteSubKeyTree(@"Software\Microsoft\Windows\CurrentVersion\Uninstall\" + key, throwOnMissingSubKey: false); } catch { }
            try { Microsoft.Win32.Registry.LocalMachine.DeleteSubKeyTree(@"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\" + key, throwOnMissingSubKey: false); } catch { }
        }
    }

    /// <summary>Removes every shortcut this build of the installer knows how to create, wherever it points at <paramref name="installDir"/>.</summary>
    public static void RemoveShortcuts(string installDir)
    {
        try
        {
            if (IsWindows) RemoveWindowsShortcuts(installDir);
            else if (IsMac) RemoveMacShortcuts(installDir);
            else RemoveLinuxShortcuts(installDir);
        }
        catch { /* shortcuts are a convenience; never fail the uninstall over them */ }
    }

    private static void RemoveWindowsShortcuts(string installDir)
    {
        string exe = Path.Combine(installDir, ExeName);
        bool PointsHere(string lnk)
        {
            try
            {
                var t = Type.GetTypeFromProgID("WScript.Shell");
                if (t == null) return false;
                dynamic shell = Activator.CreateInstance(t)!;
                dynamic s = shell.CreateShortcut(lnk);
                return string.Equals((string)s.TargetPath, exe, StringComparison.OrdinalIgnoreCase);
            }
            catch { return false; }
        }

        foreach (var name in new[] { "Musify.lnk", "Musify.lnk" })   // current name, and the one older installers used
        {
            string desktopLnk = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), name);
            if (File.Exists(desktopLnk) && PointsHere(desktopLnk)) File.Delete(desktopLnk);
        }

        string startMenuDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.StartMenu), "Programs", "Musify");
        foreach (var name in new[] { "Musify.lnk", "Musify.lnk" })
        {
            string startMenuLnk = Path.Combine(startMenuDir, name);
            if (File.Exists(startMenuLnk) && PointsHere(startMenuLnk)) File.Delete(startMenuLnk);
        }
        try { if (Directory.Exists(startMenuDir) && !Directory.EnumerateFileSystemEntries(startMenuDir).Any()) Directory.Delete(startMenuDir); } catch { }
    }

    private static void RemoveLinuxShortcuts(string installDir)
    {
        string exe = Path.Combine(installDir, ExeName);
        bool PointsHere(string file) => File.Exists(file) && File.ReadAllText(file).Contains(exe, StringComparison.Ordinal);

        foreach (var dir in new[] { "/usr/share/applications", Path.Combine(Home, ".local", "share", "applications"), Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory) })
        {
            if (string.IsNullOrEmpty(dir)) continue;
            string file = Path.Combine(dir, "musify.desktop");
            if (PointsHere(file)) { try { File.Delete(file); } catch { } }
        }
    }

    private static void RemoveMacShortcuts(string installDir)
    {
        // installDir/<name>.app is a Contents/MacOS wrapper the installer wrote; /Applications and Desktop hold a symlink to it.
        foreach (var appName in new[] { "Musify.app", "Musify.app" })   // current name, and the one older installers used
        foreach (var dir in new[] { "/Applications", Path.Combine(Home, "Applications"), Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory) })
        {
            if (string.IsNullOrEmpty(dir)) continue;
            string app = Path.Combine(installDir, appName);
            string link = Path.Combine(dir, appName);
            try
            {
                var info = new FileInfo(link);
                if (info.Exists && info.LinkTarget != null && Path.GetFullPath(info.LinkTarget) == Path.GetFullPath(app))
                    File.Delete(link);
            }
            catch { }
        }
    }

    /// <summary>
    /// Deletes the install folder (which contains this running executable) after the process exits, by handing the job to a
    /// short-lived helper the OS starts detached. Windows cannot delete a running .exe's folder directly; Linux and macOS can,
    /// but a short delay keeps the removal from racing this process's own exit.
    /// </summary>
    public static void ScheduleSelfDelete(string installDir)
    {
        try
        {
            if (IsWindows)
            {
                var psi = new ProcessStartInfo
                {
                    FileName = "cmd.exe",
                    Arguments = $"/c ping 127.0.0.1 -n 3 >nul & rmdir /s /q \"{installDir}\"",
                    UseShellExecute = false,
                    CreateNoWindow = true,
                    WindowStyle = ProcessWindowStyle.Hidden,
                };
                Process.Start(psi);
            }
            else
            {
                var psi = new ProcessStartInfo
                {
                    FileName = "/bin/sh",
                    ArgumentList = { "-c", $"sleep 1; rm -rf '{installDir.Replace("'", "'\\''")}'" },
                    UseShellExecute = false,
                    CreateNoWindow = true,
                };
                Process.Start(psi);
            }
        }
        catch { /* the folder is left behind rather than the uninstall failing outright */ }
    }
}

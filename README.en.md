<p align="center"><img src="artwork/levia.png" width="88" alt="Levia"></p>
<h1 align="center">Levia</h1>
<p align="center"><a href="README.md">简体中文</a> · <a href="README.en.md">English</a></p>

<p align="center"><b>Save videos, audio and looping GIFs on Android and Windows</b><br>
Local processing · No ads · No telemetry · No account required</p>

<p align="center">
  <a href="https://github.com/HTTm1saka/Levia/releases/tag/v1.1.6"><img src="https://img.shields.io/github/v/release/HTTm1saka/Levia?label=Release&color=3b82f6" alt="Release"></a>
  <img src="https://img.shields.io/badge/Platform-Android%2012%2B%20%7C%20Windows%20x64-10b981" alt="Platform">
  <img src="https://img.shields.io/badge/Core-Kotlin%20%2B%20yt--dlp%20%2B%20FFmpeg-7c3aed" alt="Kotlin, yt-dlp, FFmpeg">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/HTTm1saka/Levia?color=f59e0b" alt="License"></a>
  <a href="https://github.com/HTTm1saka/Levia/stargazers"><img src="https://img.shields.io/github/stars/HTTm1saka/Levia?style=social" alt="Stars"></a>
</p>

## Download Levia 1.1.6

**If you have the official Android 1.1.5 release, install 1.1.6 directly over it.** Levia has used the same release certificate since 1.0.0. Builds from 0.2.8 or earlier use an incompatible debug signature and cannot; back up important files and settings outside the app, then uninstall and reinstall. Uninstalling clears private app data, including login sessions.

| System | Installer | Signing |
| --- | --- | --- |
| Android 12+ · ARM64 | [Download APK](https://github.com/HTTm1saka/Levia/releases/download/v1.1.6/Levia-1.1.6-arm64.apk) | Release certificate, version code 30 |
| Windows 10 22H2+ · x64 | [Download MSI](https://github.com/HTTm1saka/Levia/releases/download/v1.1.6/Levia-1.1.6-windows-x64.msi) | Unsigned. Windows may display a security warning. |

[SHA-256 checksums](https://github.com/HTTm1saka/Levia/releases/download/v1.1.6/SHA256SUMS.txt) · [Release notes and source](https://github.com/HTTm1saka/Levia/releases/tag/v1.1.6)

**What's new:** On Android, returning to Home slides the recent downloads panel out from the bottom edge, with the bottom bar floating above the panel. Settings moves to the fourth item in the bottom bar. When space is limited, only the selected item shows its label. Holding a button slightly shrinks its icon and shows a rounded highlight. The Home info button still notifies of new versions. Android continues to shrink code, resources and the bundled download engine. The ARM64 APK in this release is exactly 20,153,604 bytes. Windows updates its version number with no feature changes.

**Upgrade steps:** Stable releases from 1.0.0 onward can install over an existing version. Android users on 0.2.8 or earlier must back up important files and settings first, then uninstall and reinstall; uninstalling clears private data, including login sessions. On Windows, exit the old version from the tray before installing the new MSI. Preview 2 can coexist with the stable release, and data does not migrate automatically. Verify the installers against SHA256SUMS.txt before installing.

While running, Android and Windows check daily for stable Levia releases and automatically update yt-dlp (including EJS). On Android, open About & updates from the info button at the top right of Home; on Windows, use Settings → About Levia to disable either check, run it manually or restore the bundled engine. Open the update notice to download the installer in your browser and confirm installation. A browser link to the latest stable release is also available when a check is rate limited or fails. Python, the JS runtime and FFmpeg / FFprobe ship with Levia.

## Douyin browser fallback

When the standard lookup finds no watermark-free version, Levia can open the public Douyin share page in a built-in browser and check the stream the player uses. If the page plays a watermarked version, Levia also tries the public playback stream for the same video when the video ID matches and the parameters can be verified.

1. **Create a task** Paste the Douyin share message or short link. Use the default web parser with anonymous access. Existing tasks keep their selected streams.
2. **Select automatically** Enable the preference for watermark-free streams and choose the highest quality. If another rendition in the same playback group has compatible AAC audio at a higher bitrate, Levia offers to download both versions and combine them locally into one file.
3. **Check the source before saving** “Browser playback · watermark unverified” means the player used this stream and a watermark may still be visible. If the browser times out or finds no suitable stream, the original options remain available and automatic selection may choose a watermarked version. Marks embedded by the creator remain visible.

Turn off the watermark-free preference to disable automatic browser fallback for new tasks. Galleries and lookups using imported cookies skip the browser. Android uses an isolated system WebView. Windows requires the [WebView2 Runtime](https://developer.microsoft.com/microsoft-edge/webview2/). Loading the page and media directly from Douyin can take extra time and data. When you download a browser stream, Levia reopens the page to obtain a fresh address. See [browser implementation and privacy](docs/adr/0010-douyin-browser.md).

## Save X animations as looping GIFs

<p align="center">
  <img src="artwork/sunset.gif" width="640" alt="Pixel-art sailboat at sunset">
  <br><sub>Original sample made with Levia’s GIF encoding settings · 4 s · 15 fps · 139 KiB</sub>
</p>

X (Twitter) often delivers animations as MP4 files. Share a post to Levia on Android or paste its link on Windows. For posts X identifies as animations, Levia generates a palette locally and exports an infinitely looping GIF by default. Reduce the width or frame rate to meet a chat upload limit. Select “Keep source file” to save the original video too.

Ordinary silent videos stay in video format. X videos and animations use the task creation time as the filename, with a sequence number for files saved in the same minute.

## Download options

| Task | Options |
| --- | --- |
| Link detection | Bilibili share text, `b23.tv` and `bili2233.cn` links, individual Douyin videos and galleries, X, YouTube (experimental) and other sites supported by yt-dlp |
| Selection | Select individual parts, collection entries or gallery images. Save presets by site for best quality, 1080p, 720p, 480p or audio only. Choose streams manually and adjust fragment concurrency and speed limits. |
| Video quality | Copy the selected stream without re-encoding. Automatic mode prefers MP4 and uses MKV when needed. |
| Audio only | Prefer a separate audio stream and ask before downloading a full video for extraction. Supports MP3, FLAC, Opus and AAC (M4A). |
| Subtitles | Optionally save one subtitle track as a separate file. Off by default. |
| System integration | Android supports the share menu, dynamic colors, a background service and a cover drawer. Windows supports the system tray, taskbar progress and completion notifications. Both platforms support Chinese and English. |

### Bilibili account quality

On Android, go to Settings → Site presets → BILIBILI, select web sign-in and save after signing in on the official page. You can also sign in from a video’s download settings and save for the current lookup. The page opens in System WebView. Levia verifies the session over HTTPS before saving and keeps the previous credential if verification fails.

On either platform, paste a `SESSDATA` value or a Cookie header containing it under Advanced options → Cookie, or import `cookies.txt`. Only `SESSDATA` is stored, encrypted on this device. Keep it private. Anonymous access is the default. Switch to “Cookie · Best quality” as needed. For quick downloads, enable the default Bilibili Cookie in site presets and select best quality. Available streams depend on the video and your account permissions.

## Android preview

<p align="center">
  <img width="29%" src="artwork/home.png" alt="Home and recent downloads">
  <img width="29%" src="artwork/settings.png" alt="Settings and site presets">
</p>

The left screenshot shows Home and recent downloads. The right shows Settings and site presets. Drag the recent downloads panel at least 20% of its travel and release to expand or collapse it. An open keyboard is dismissed first.

## Build from source

On Windows x64, install PowerShell 7.4+, a full JDK 17, Android SDK Platform 37.0 and Build Tools 36.0.0. Set `JAVA_HOME` and `ANDROID_HOME`. Both platforms share one Gradle project. The first build needs internet access and enough disk space. Building the Windows distribution package also requires x64 MinGW-w64 GCC (`gcc.exe`) available on PATH to compile the quick input control; ordinary users do not need to install it.

Read the [native build guide](docs/NATIVE_BUILD.md) and [third-party notices](THIRD_PARTY_NOTICES.md), prepare the pinned components, then verify and restore dependencies from the project root. Older build helpers apply only to historical releases.

```powershell
python scripts/restore-native.py
```

Windows run and packaging tasks call `scripts/Prepare-Playback.ps1` automatically. It uses the x64 C# compiler from .NET Framework 4.x to build the browser helper. The first run downloads and verifies the WebView2 SDK. Run the script in advance for offline builds.

<details>
<summary>Show Android and Windows build, test and packaging commands</summary>

### Android ARM64

```powershell
./gradlew.bat :androidApp:assembleDebug
```

Compact builds enable R8 code and resource shrinking and disable app debugging by default. They write to `androidApp/build/outputs/apk/debug/androidApp-debug.apk`. Add `-Pcompact=false` when you need a debugger attached. ARM64 is the default ABI. Add `-PemulatorTest` for an API 31 x86_64 emulator build. Both use the same filename, so check the ABI before installing.

The following device tests use a separate application ID and original test media. They check duplicate filenames and clean up test files. Run on a dedicated emulator and rebuild the ARM64 package afterward.

```powershell
./gradlew.bat :androidApp:connectedDebugAndroidTest -PemulatorTest -PdeviceSuite
```

### Windows and cross-platform tests

The preparation script downloads dependencies and verifies their hashes.

```powershell
./scripts/Prepare-Windows.ps1
./gradlew.bat :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test
./.raven-dev/python/python.exe -B fixtures/test_engine.py -v
./gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug :windowsApp:createDistributable :windowsApp:packageMsi
./scripts/Test-Windows.ps1
```

Run `./gradlew.bat :windowsApp:run` to start the desktop app. After the startup check, make sure `7z.exe` is on PATH and run `./scripts/Compress-Windows.ps1` to create a portable archive. Extract the entire archive and run `Levia.exe`. The `.raven-dev` directory and build outputs are excluded from version control.

Use `./gradlew.bat :windowsApp:authorizedSmoke` only for authorized content. Supply one link on standard input. Test media in the isolated temporary directory is cleaned up afterward. Default CI uses only original test media.

</details>

## Data and limitations

- Link resolution and media processing run locally. Levia does not monitor the clipboard. Douyin and Bilibili support optional local credentials and default to anonymous access. Only download and process content you have permission to use.
- Media is saved under `Raven` in Downloads by default. Removing a history entry keeps the media. On Windows, look under `LOCALAPPDATA` for the `Raven` folder that stores app state. Android uses private app storage.
- For upgrade and data compatibility, Levia retains the Android application ID `org.ravenmedia.android`, desktop shortcut entry point, key aliases, Windows preference nodes and storage directories.
- Site restrictions, region and network conditions can affect downloads. YouTube end-to-end validation, network speed comparisons and backups remain incomplete. See the [testing record](docs/TESTING.md).

## Feedback

Include your OS version, app version and steps to reproduce in [Issues](https://github.com/HTTm1saka/Levia/issues). Remove IP addresses, private links and credentials before posting. Keep raw diagnostic logs private.

## License

Levia source code is licensed under [GPL-3.0-only](LICENSE). The Gradle Wrapper uses [Apache-2.0](gradle/wrapper/LICENSE). See the [third-party notices](THIRD_PARTY_NOTICES.md).

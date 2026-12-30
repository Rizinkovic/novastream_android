# NovaStream for Android  ·  By SONG RICHARD

Android (Kotlin + Jetpack Compose) version of the NovaStream desktop downloader.
Same themes (Blue / Green / Pink / Orange × Dark / Light), same logo, same download engine idea (yt-dlp + FFmpeg).

## Get the APK from GitHub (no Android Studio needed)

1. Create an empty GitHub repository and push this folder to it:
   ```bash
   cd novastream-android
   git init && git add . && git commit -m "NovaStream Android"
   git branch -M main
   git remote add origin https://github.com/<you>/novastream-android.git
   git push -u origin main
   ```
2. Open the repo → **Actions** → **Build Android APK** (it starts by itself on push; or press *Run workflow*).
3. When it turns green (≈10–15 min the first time), open the run → **Artifacts** → download **NovaStream-apks**.
4. Install the APK on your phone (allow "install unknown apps"). Pick `NovaStream-arm64-v8a-release.apk` for almost every phone made after 2017; `NovaStream-universal-release.apk` works everywhere but is bigger.

Tag a release to publish APKs on the Releases page: `git tag v1.0.0 && git push --tags`.

**Optional – own signing key** (so updates install over each other): add repository secrets
`NOVA_KEYSTORE_B64` (base64 of your .jks), `NOVA_KEYSTORE_PASSWORD`, `NOVA_KEY_ALIAS`, `NOVA_KEY_PASSWORD`.
Without them the APK is signed with the debug key, which is fine for personal sideloading.

**If the build fails**, open the failed step's log and send it to me: this project was written without access to the Android SDK, so the first CI run is its first real compile.

## Local build
JDK 17 + Android SDK 35: `./gradlew :app:assembleRelease` → `app/build/outputs/apk/release/`.

## What it does
| Requirement | How |
|---|---|
| Splash | System splash (navy + logo) → 4 s animated loading bar, "By SONG RICHARD" beneath it (`ui/screens/SplashScreen.kt`, `SPLASH_MS`) |
| TikTok, Snapchat, Facebook, Instagram, YouTube, X | yt-dlp engine (`engine/DownloadManager.kt`) + 1000+ other sites |
| YouTube not blocked by captcha/bot checks | Retry ladder ported from desktop: `android_vr` → `default,tv` → `web_embedded,mweb` → `ios,tv_simply` → (your cookies, if imported) → plain. Engine self-updates every 12 h (Settings → Advanced). See *Honest limits*. |
| Default resolution, changeable | Settings → default video resolution (default 720p); per-download override on Home |
| MP3 + video | Video/MP3 switch on Home; MP3 (default) or M4A; MP3 bitrate 96–320 kbps; optional cover art + tags |
| No login | None. First launch shows the **responsibility form** (read, tick, type name, sign with finger). Stored on-device only; re-readable in Settings → About |
| Themes + FR/EN | 4 palettes × Dark/Light/System; French default, instant language switch |
| Clipboard auto-detect | On every app focus, known-platform links are offered (or auto-started if enabled). Also **Share → NovaStream** from any app |
| Progress notifications + funky in-app animation | Per-download notification (progress bar, `▰▰▰▱▱`, Pause/Cancel) + live wave canvas, shimmer bars, confetti on completion, equalizer on MP3 |
| Light + large files | ABI splits, R8, only FR/EN resources, no DI/Room/network libs. Foreground service + wake/Wi-Fi lock, parallel fragments, chunked HTTP, resumable `.part` files, 512 KB streamed copy, free-space check |
| Extras | Pause/resume/retry, Wi-Fi-only, 1–3 parallel jobs, playlists, subtitles (.srt), cookies.txt import, battery-optimisation shortcut, Android 15 FGS-timeout handling, files saved to Movies/NovaStream & Music/NovaStream (no storage permission on Android 10+) |

## Honest limits
* **Nobody can guarantee YouTube.** Google changes defences constantly. The ladder + auto-update is what the desktop app does and is the best available, but a given network (VPN, datacenter, mobile CGNAT) can still be challenged. When that happens the app says so and you can import a `cookies.txt`.
* **Size**: the Python + FFmpeg engine dominates. Expect roughly 30–45 MB per-ABI APK (estimate, not measured here).
* Instagram/Facebook private posts need sign-in → cookies.txt (Settings → Advanced).
* Use only for content you have the right to download (the app makes the user sign that).

## Layout
`core/` pure Kotlin (URL rules, format selection, retry ladder, progress parser, i18n) – unit-tested in `app/src/test` · `engine/` yt-dlp wrapper, queue, service, notifications, MediaStore saver · `data/` settings + persistence · `ui/` Compose screens/theme/effects.

## v1.1 changes (QA fixes)
* **Tags & cover on every audio download** (title, artist, album, genre, year, square cover; MP3 *and* M4A, all sites) via `engine/TagWriter.kt` (pure Kotlin, unit-tested) + MediaStore columns. Lyrics no longer block the download.
* **Fast audio**: *M4A* format (no conversion) next to MP3 (LAME fast preset). Subtitles/extra passes skipped for audio; waits for engine self-update instead of racing it.
* **Player**: tap any finished download to open it; background music (Media3 MediaSessionService, notification + lock screen controls), queue with next/previous/shuffle/repeat, mini player, "Open with NovaStream" for external audio/video files.
* **Crash hardening**: foreground-service start failures, unique yt-dlp process ids (pause→resume), unique list keys.

## v1.2 changes
* **Silent videos**: per-site format selection (TikTok reports `h264`, not `avc1`, and its HEVC variants are often silent). Every video is checked for a sound track; a silent one is fetched again another way, and marked "no sound at source" only if every way is silent.
* **MP3 is really MP3**: default format again; the old fallback that kept M4A / video is gone. Anything that is not MP3 is converted on the phone, or the download fails with an error.
* **Tags and cover**: read from yt-dlp's `info.json` and saved thumbnail; fragmented M4A is remuxed first; file names are limited in bytes (long non-Latin titles used to lose their tags).
* **Speed**: audio/video streams are merged by copy (re-encoding only when the sound is not AAC); routine engine updates wait until no download is running.
* **Library**: separate Videos and Music tabs, tap to open, rename, delete per file, Play all / Shuffle.
* **Background music**: the media session is now registered, so the notification appears and playback survives leaving the app.

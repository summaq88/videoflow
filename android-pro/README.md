# VideoFlow Pro (Android)

Native Android video downloader: Kotlin, Jetpack Compose, Material 3. Everything runs on the phone:
yt-dlp + Python + FFmpeg (youtubedl-android) and QuickJS for YouTube. No server and no PC are needed.

## Features
- Paste a link or **Share → VideoFlow** from YouTube, Instagram, TikTok, Facebook, X, Vimeo, Pinterest, direct video links and many more.
- Platform detection, link clean-up, real qualities (144p … 4K/8K), MP4 / WebM / MP3 / M4A, subtitles.
- Background downloads (WorkManager + foreground notification): minimise, screen off, swipe away, reboot.
  Pause / resume (continues the partial file), cancel, automatic retry, duplicate detection, queue limit, speed limit.
- Connection rules: **Wi-Fi only** (default) · **Mobile data only** · **Wi-Fi and mobile data**, roaming switch.
  Every yt-dlp request goes through a local proxy that opens sockets only on the allowed network.
- Optional sign-in on the site's own page (Instagram, Facebook, X, TikTok, Vimeo) for videos your account may watch.
  Sessions are encrypted with an Android Keystore key; passwords are never seen. No DRM / paywall bypass.
- English and Arabic (RTL), light / dark / system, accent colours, phone and tablet layouts.
- Files are saved to Download/VideoFlow (or Movies/VideoFlow or a folder you choose).

## Build
1. Open this folder in Android Studio (Ladybug or newer) – JDK 17, Android SDK 35.
2. Optional, for YouTube's slower "full" extraction method: build QuickJS once with the NDK
   `ANDROID_NDK_HOME=... ci/build-quickjs.sh` (the fast method works without it).
3. `./gradlew assembleDebug` or Run ▶.
4. Release signing: set `VF_PRO_KEYSTORE`, `VF_PRO_KEYSTORE_PASSWORD` (and optionally `VF_PRO_KEY_ALIAS`, default `videoflowpro`)
   then `./gradlew assembleRelease`. No key is stored in the project.

## Tests
- `./gradlew testDebugUnitTest` – link validation, platform detection, format selection, progress parsing, error messages.
- On a device/emulator: `ci/run-emulator-tests.sh phone` (real downloads, pause/resume, network modes, Doze, reboot, UI in EN/AR).
- `ci/github-workflow.yml` runs all of it on GitHub Actions (phone + tablet emulators).

## Project layout
`core/` links, formats, progress, errors · `engine/` yt-dlp engine and accounts · `net/` network policy and local proxy ·
`work/` repository, worker, notifications · `files/` saving to MediaStore/SAF · `ui/` Compose screens.

# VideoFlow Pro 1.0.0 – test report

Tested on GitHub Actions (run 49308705488, commit 3dc8a4d, 14 Dec 2026) using Android 14 (API 34) x86_64 emulators:
a Pixel 6 phone (1080×2400) and a Pixel Tablet (2560×1600). They were on a data-centre network, which some sites
treat differently from a home connection. The engine was yt-dlp 2026.12.12 with QuickJS. Every download listed
as passed was real: the file was fetched from the site, saved to MediaStore and checked for size and duration.

## Passed
| Area | Result |
|---|---|
| Build | Kotlin / Compose / Material 3 project builds with Gradle 8.11.1, AGP 8.7.3, SDK 35 |
| Unit tests | 15/15 (link validation and SSRF rules, platform detection, format selection, progress parsing, error messages, info parsing) |
| Install and launch | Debug build on phone and tablet. Signed release APK: verified by Google `apksigner` (v2, certificate SHA-256 88:75:2A:…:46:2E), installed and launched on Android 14 |
| YouTube | Rick Astley video: 8 qualities found (144p–4K), 360p MP4 saved (9.2 MB) |
| YouTube Shorts link | /shorts/ URL normalised and downloaded (240p) |
| YouTube → MP3 | 6.7 MB MP3 |
| YouTube → WebM + subtitles | WebM 9.4 MB plus 1 subtitle file |
| YouTube → M4A | 3.4 MB |
| Instagram (public Reel) | 840p MP4 |
| TikTok | 1024p MP4 (watermark-free source file) |
| X / Twitter | 360p MP4 |
| Facebook (public video) | 720p MP4, 5.4 MB |
| Pinterest | 424p MP4 |
| Direct video URL | MP4 downloaded and played |
| Unsupported / unsafe links | Private-network address refused; example.com reported as "not supported" |
| Background, screen off, Doze | Home pressed, screen off, Doze forced: download completed |
| Force-stop | No transfer after force-stop (Android rule); resumed from the partial file when the app was reopened |
| Reboot | Download resumed from the partial file and finished after the reboot, without opening the app |
| Pause / resume | Paused at 1.4 MB, no bytes while paused, resumed at 22.8% (not from zero), final file correct |
| Connection lost mid-download | Download waited, then resumed and completed when the connection returned |
| Wi-Fi only | Wi-Fi turned off mid-download: transfer stopped, 0 bytes over mobile data, finished when Wi-Fi returned |
| Mobile data only | With Wi-Fi connected: 1.17 MB over mobile data, 0 bytes over Wi-Fi; mobile data off → nothing allowed |
| Wi-Fi and mobile data | Used Wi-Fi, then mobile data after Wi-Fi was turned off; both downloads completed |
| Speed limit | 256 KB/s limit measured at ~231 KB/s |
| Maximum simultaneous downloads | With the limit at 1, the second download waited in the queue |
| Duplicate detection | Same link, format and quality reported as already downloaded |
| Rename / delete | Renamed in MediaStore; delete removed the file and the entry |
| Save locations | Download/VideoFlow and Movies/VideoFlow |
| Clear history | Entries removed, files kept |
| Accounts storage | Session encrypted with AES-GCM using an Android Keystore key, WebView copy wiped, cookies used only for that site, sign-out deletes them |
| Share → VideoFlow | ACTION_SEND text containing a link started and finished a download (phone and tablet) |
| Persistent notification | Shows title, progress bar and percent/speed/time left, with Pause and Cancel buttons |
| UI flow ×8 | Home → quality sheet → download → Downloads tabs → player → Settings → Accounts, in English and Arabic, light and dark, on phone and tablet |
| Arabic / RTL | Full RTL layout; switching language inside the app works |
| Playback | Completed files play in the built-in player (Media3) |

## Failed
| Area | Result |
|---|---|
| Vimeo | "The web client only works when logged-in." From a data-centre IP, Vimeo requires a login. The app shows this message and offers to sign in to Vimeo. |

## Not tested
- **Downloads with the signed ARM release APK:** the release APK contains ARM code only. The x86 test emulator's ARM translation cannot run its bundled Python engine (`CANNOT LINK EXECUTABLE … EM_AARCH64`), so this build was only checked for install, launch and the start of analysis. All download tests above ran on the same code built for x86_64.
- **Real phones:** only emulators were used. Real Wi-Fi ↔ mobile handover, battery behaviour and maker-specific background limits (Samsung, Xiaomi…) were not tested.
- **Android 10–13:** tests ran on Android 14 only.
- **Swipe from recents:** the scripted swipe did not remove the task on the emulator. The download still finished in the background with the screen off.
- **Roaming:** the emulator could not put its mobile network into a roaming state that Android recognises.
- **Private or authenticated videos with a real account:** sign-in pages were not used with real credentials. Only the encrypted storage was tested.
- **Instagram Stories and private posts:** these need a signed-in account.
- **"Choose a folder…" download location:** it needs the system folder picker.
- **Snapchat, Reddit, Dailymotion:** not tested in this run. Your earlier platform test showed Snapchat and Reddit failing from data-centre IPs.

**VideoFlow Pro 1.0.6** – no more long wait at "reading video info".

**Root cause:** a YouTube link started without saved video info (the quick path) made the download job try YouTube's methods one after another, inside the download itself. Each try started the engine again, waited for its own timeout and then backed off. On a network YouTube is blocking ("confirm you're not a bot"), every method failed slowly, so the card sat at "0% · reading video info" for minutes before failing.

**Fixes:**
- Downloads read the video info first using the parallel method race: methods run two at a time and the first answer wins. A blocked or broken link now ends quickly with a clear reason. Reading video info is capped at 150 s.
- The card shows the real step: connecting, reading video info, selecting format, preparing download, downloading (percentage, downloaded size of the total, speed, time left), merging audio and video, saving file.
- Free-space check before starting and during the download. Partial files are removed when the phone is full.
- **Settings → Diagnostic log:** steps, methods, network changes and errors, with passwords, cookies and tokens removed. Copy and Clear buttons.
- **Use mobile data** (from 1.0.5) when YouTube blocks your Wi-Fi.

**VideoFlow Pro 1.0.5** – downloads keep working when YouTube blocks your Wi-Fi.

- When YouTube answers "confirm you're not a bot", the block is on your connection's address. A failed download now has a **Use mobile data** button. It downloads that video over mobile data while Wi-Fi stays connected, and the app stays in Wi-Fi only mode.
- In "Wi-Fi and mobile data" mode this happens automatically.
- Clearer error messages (English and Arabic).

**VideoFlow Pro 1.0.4** – faster "reading video info" on real networks.

- Connections now race IPv4 and IPv6 like a web browser does (Happy Eyeballs, RFC 8305), and remember which one works for each site. On networks where one of them is slow or broken, each request used to wait up to 15 seconds per address before switching. Now it switches after a quarter of a second.
- Download logs (the Log button) show the time of every step.

**VideoFlow Pro 1.0.3** – downloads never sit at 0%.

- If YouTube refuses a file (HTTP 403), or a download makes no progress for 90 seconds, VideoFlow stops it and tries the next method straight away, instead of retrying silently.
- While a download is at 0%, the card shows what it is doing (connecting, reading video info, trying another method).
- Each active or failed download has a **Log** button with copyable details.
- Tested: YouTube at "Best" (4K, 232 MB) through the app's own screens, and 1080p, on phone and tablet.

**VideoFlow Pro 1.0.2** – video details open almost instantly.

- The quality sheet opens right away with the title and thumbnail (from the site's quick preview). The quality list fills in a moment later while you can already choose a format.
- YouTube methods run in parallel, so a slow or blocked method no longer holds things up.
- The engine starts up when the app opens and updates itself only in the background.
- "Paste from clipboard" starts right away. A link you checked recently opens instantly.
- With "Ask before downloading" off, the download starts immediately.

**VideoFlow Pro 1.0.1** – fixes YouTube "Sign in to confirm you're not a bot".

- YouTube now uses clients that need no JavaScript (android_sdkless → android → yt-dlp defaults). The old android_vr method gets HTTP 403 from YouTube since mid-December, and the JavaScript-based methods were too slow on phones.
- YouTube connections prefer IPv4, then retry over IPv6. Bot checks mostly target IPv6 ranges.
- After a bot check the engine updates itself and tries again. Error cards now have Retry and Details.
- A download that stops making progress is stopped and retried with the next method, instead of hanging.
- Updates in place over 1.0.0 (same signing key).

---
VideoFlow Pro – native Android video downloader (Kotlin, Jetpack Compose, Material 3).
Everything runs on the phone: no server and no PC needed.

- Paste a link or use **Share → VideoFlow**. Supports YouTube and Shorts, Instagram, TikTok, Facebook, X, Pinterest, direct video links and many more sites.
- Real qualities up to 4K/8K. MP4, WebM, MP3 and M4A. Subtitles.
- Background downloads with a progress notification. Pause and resume, automatic retry, and downloads that survive a reboot.
- **Wi-Fi only** (default), **Mobile data only**, or **Wi-Fi and mobile data**, plus a roaming switch.
- Optional sign-in on the site's own page for videos your account may watch. The session is encrypted with an Android Keystore key.
- English and Arabic (RTL), light and dark themes, phone and tablet layouts. No ads, no tracking.

Android 10+ · ARM phones (arm64-v8a, armeabi-v7a) · Signing certificate SHA-256:
`88:75:2A:E9:EB:90:B4:41:31:A6:44:69:FE:0E:E5:8B:67:34:E4:D2:86:65:DC:87:47:DF:AA:43:C5:1F:46:2E`

Installs alongside the old VideoFlow app (new package `com.videoflow.pro`). Test results: TESTING.md in the source zip.

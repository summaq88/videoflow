# Arabic Universal TV

One entertainment hub for Arabic and international TV on **Android phones/tablets** and **Android TV / Google TV**.
Free and licensed streams play in-app; subscription services (beIN SPORTS/TOD, OSN+, Netflix, Shahid…) open in their
official apps, where users sign in with their own accounts. The app never bypasses DRM, paywalls or access controls.

## What's in the box

| Area | Implementation |
|---|---|
| Platforms | `:mobile` (Material 3 Compose, phone + tablet) and `:tv` (Compose for TV, D-pad first). Shared `:core`. |
| Languages | Arabic & English, full RTL, in-app language switch (per-app locales, Android 13 system picker supported). |
| Catalog | Offline-first JSON catalog (`core/src/main/assets/catalog.json`) + optional remote catalog with 6 h cache. |
| Player | Media3 ExoPlayer: HLS, DASH, MP4, adaptive bitrate, tuned buffers for fast start, Arabic-first audio/subtitle preference, quality/audio/subtitle picker, auto-recovery (back-off retries, live-edge rejoin, reconnect on network return), optional Widevine/PlayReady for streams **you** license. |
| Mobile extras | Picture-in-picture (auto-enter on Android 12+), Chromecast (Default Media Receiver), immersive full-screen. |
| TV extras | Leanback launcher + banner, side rail, EPG grid, ▲▼/CH± channel zapping, MENU for tracks, info banner. |
| Discovery | Arabic-aware search (ignores tashkeel, normalises أ/إ/آ/ة/ى), filters by category, country, language, provider, free/subscription, Arabic voice search. |
| Personal | Favorites, recently watched, on-device recommendations (category/country/language affinity × recency). |
| Sports | Match schedule with "Watch on…" and 10-minute reminders (notifications). |
| EPG | XMLTV feed (plain or `.gz`), with a built-in demo guide until you configure one. |
| Quality | Clean Architecture + MVVM, Room, coroutines/Flow, crash capture, unit tests, Compose UI test, CI workflow. |

```
core/    domain (models, search, recommender) · data (catalog, Room, XMLTV) · player · reminders · ViewModels
mobile/  Compose Material 3 UI · PlayerActivity (PiP, Cast)
tv/      Compose for TV UI · TvPlayerActivity (remote control)
```

## Build & install

**Requirements:** Android Studio Ladybug (2024.2) or newer, JDK 17 (bundled with Studio), Android SDK 35.

1. Open the `ArabicUniversalTV` folder in Android Studio and let Gradle sync.
2. Pick a run configuration: **mobile** (phone/tablet/emulator) or **tv** (Android TV emulator: *Device Manager → Television → 1080p*).
3. Run ▶.

Command line:

```bash
./gradlew :core:testDebugUnitTest          # unit tests
./gradlew :mobile:assembleDebug            # mobile/build/outputs/apk/debug/mobile-debug.apk
./gradlew :tv:assembleDebug                # tv/build/outputs/apk/debug/tv-debug.apk
./gradlew :mobile:connectedDebugAndroidTest   # Compose UI test (device/emulator attached)

adb install -r mobile/build/outputs/apk/debug/mobile-debug.apk
adb connect <tv-ip>:5555 && adb install -r tv/build/outputs/apk/debug/tv-debug.apk
```

No Android Studio? Push the project to GitHub — `.github/workflows/android.yml` runs the tests and uploads both
debug and release APKs as a build artifact.

### Release signing

Create `keystore.properties` in the project root (git-ignored):

```properties
storeFile=release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Without it, release builds are signed with the debug key so they still install for testing.
Use `./gradlew :mobile:bundleRelease :tv:bundleRelease` for Play Store AABs (publish the TV app as a separate
listing or as a TV form factor of the same listing).

## Configuration

All in `gradle.properties`:

| Property | Purpose |
|---|---|
| `aut.catalogUrl` | HTTPS URL of your channel catalog JSON. Empty = bundled catalog only. |
| `aut.epgUrl` | HTTPS URL of an XMLTV guide (`.xml` or `.xml.gz`). Empty = demo guide. |

### Channel catalog format

```json
{
  "version": 1,
  "providers": [
    { "id": "shahid", "name": "Shahid", "nameAr": "شاهد", "webUrl": "https://shahid.mbc.net",
      "androidPackage": "net.mbc.shahid", "tvPackage": null, "access": "subscription" }
  ],
  "channels": [
    { "id": "my-channel", "name": "My Channel", "nameAr": "قناتي",
      "categories": ["arabic", "news"], "country": "AE", "language": "ar",
      "access": "free", "type": "hls", "url": "https://cdn.example.com/live/master.m3u8",
      "logo": "https://cdn.example.com/logos/my-channel.png", "epgId": "mychannel.ae", "featured": true },

    { "id": "partner", "name": "Partner Sports", "categories": ["sports"],
      "provider": "shahid", "access": "subscription", "type": "external" }
  ],
  "events": [
    { "id": "m1", "title": "Team A vs Team B", "titleAr": "الفريق أ ضد الفريق ب",
      "competition": "League", "start": "2026-11-20T20:00:00+03:00", "channel": "my-channel" }
  ]
}
```

- `type`: `hls` · `dash` · `mp4` play in-app; `external` opens `externalUrl` or the provider's official app.
- `categories`: `arabic, international, sports, news, movies, series, kids, documentary`.
- `drm` (optional): `{ "scheme": "widevine", "licenseUrl": "https://license.example.com" }` — only for content you are licensed to distribute with your own licence server.
- Invalid entries are skipped; a broken remote file never replaces the last good catalog.

### Adding channels legally

Only add stream URLs you have the right to redistribute: your own channels, broadcasters' publicly offered free
streams whose terms allow embedding, or streams licensed to you. Everything else should be `"type": "external"`
pointing at the official site or app. The bundled catalog contains open-licensed demo streams
(Blender Foundation films, Apple/Akamai/Google public test streams) plus official free web streams of Arabic news
channels. Sample sports fixtures use fictional team names — replace them with your schedule feed.

**Partner integrations.** beIN SPORTS/TOD, OSN+, Netflix and Shahid are deep-link integrations: the app launches the
installed official app (or its website / Play Store page). In-app playback of their catalogs requires a commercial
agreement giving you their content APIs and DRM licence endpoints; once you have that, set `type`, `url` and `drm`
in the catalog and the player handles it. Set confirmed package names for OSN+ and TOD in the catalog's `providers`
and add them to `<queries>` in `core/src/main/AndroidManifest.xml`.

## Crash reporting

`LocalCrashReporter` keeps the last 10 crash logs in the app's `files/crashes/`. To use Firebase Crashlytics:
add the `com.google.gms.google-services` and `com.google.firebase.crashlytics` plugins, put `google-services.json`
in `mobile/` and `tv/`, and implement `CrashReporter` with `FirebaseCrashlytics.getInstance()` in `AppContainer`.

## Performance notes

- Lazy dependency graph (`AppContainer`): cold start touches only the catalog and Room.
- Catalog is read from local cache/assets before any network call, so the home screen renders offline.
- Player starts after 1 s of buffer (2.5 s after a rebuffer), caps buffer at 50 s, uses decoder fallback for TV SoCs.
- `profileinstaller` is included; generate a Baseline Profile with the *Baseline Profile Generator* module template
  (*File → New → New Module → Baseline Profile Generator*) for ~20–30 % faster first launch.
- HTTP responses (logos, catalog, EPG) share a 30 MB OkHttp disk cache.

## Testing

- `core` unit tests: catalog validation (also checks the bundled catalog never plays subscription content in-app
  without DRM), Arabic search normalisation, filters, recommender, XMLTV parsing, demo EPG continuity.
- `mobile` instrumented Compose test for channel cards.
- Manual TV checklist: launcher banner appears; D-pad reaches every rail item and card; ▲▼ zaps; MENU opens tracks;
  BACK hides controls then exits; Retry is focusable after pulling the network cable.

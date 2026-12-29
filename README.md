# LiveFin for Android & Android TV

LiveFin for Android is a native **Kotlin + Jetpack Compose + Media3 (ExoPlayer)** port of [LiveFin](https://github.com/LiveFin/LiveFin) (v2.5) — a Live TV and DVR-focused client for streaming channels, browsing your EPG, managing recordings, and watching your Jellyfin library across **Android phones, tablets, foldables, and Android TV / Google TV** from a single APK.

> **NOTE:** LiveFin is an independent project, is not affiliated with the Jellyfin Project, and does not host any media or TV servers.

---

## Features

### Live TV & EPG
- **3-Stage Live TV Stream Resolution:** Concurrent `/LiveStreams/Open` warmup + `/Items/{id}/PlaybackInfo` with automatic Direct Play, HLS transcoding, forced H.264/TS fallback, and `/Videos/{id}/live.m3u8` recovery.
- **Jellyfin v12 Authentication:** Modern `Authorization: MediaBrowser ...` headers, Public User picker, Manual sign-in, **Quick Connect** (3s polling), and Android Keystore AES-256-GCM device-isolated credential storage.
- **4-Quadrant Synchronized 2D EPG Guide:** 7-day selector, sticky channel column, synced 30-minute timeline, color-coded genre blocks, live `Now` line, recording indicators, and background EPG disk caching via WorkManager.
- **Dragonet Live TV Player:** Media3 ExoPlayer with PiP (Picture-in-Picture), Audio & Captions track selection, swipe-up / D-pad Mini-EPG Quick Switch channel drawer, and live Jellyfin session progress reporting.
- **Dragonet MultiView:** Watch up to **6 simultaneous live channels** with adaptive grid + TV presets (`Grid`, `Side Rail`, `Cinema Dock`, `PiP Stack`), single active audio focus, live sports score badges, and seamless single-channel exit handoff.
- **Live SportsEngine:** Automatic matchup detection across NFL, NCAAF, NBA, NCAAM, MLB, NHL, MLS, and Premier League with live ESPN scoreboards, box scores, odds, and a slide-out Live Gamecast sidebar.

### DVR, Reminders & Library
- **Full DVR Management:** Schedule single or series recordings with pre/post padding, `Record New Only`, `Any Time`, `Any Channel`, edit or cancel active/upcoming timers, and stream or delete completed recordings.
- **Program Reminders:** Schedule local notifications (single or series, repeating intervals, and recording-finished alerts) backed by Android WorkManager.
- **Plankton VOD Player & Library:** Browse Movies, TV Shows, Seasons, Episodes, Cast & Crew, More Like This, and Upcoming on Live TV cross-references. Includes **Skip Intro** (Jellyfin MediaSegments & IntroSkipper), **Auto-Play Next Episode** countdown, and episode drawer.
- **Offline Downloads:** Download movies or episodes in Original / 1080p / 720p / 480p for offline playback with automatic playstate sync when reconnected.
- **On the Go Failover:** Configure a secondary remote Jellyfin URL (e.g., Tailscale or reverse proxy) with automatic 10-second reachability failover.
- **Alternate App Icons & Demo Mode:** Switch between 10 LiveFin launcher icons (`Default`, `Aura`, `Broken`, `Burple`, `Jelly`, `Noir`, `Real`, `Rojo`, `Slime`, `Yolo`) or type `demo` at the server prompt to explore Demo Mode.

### Android TV / Google TV Support
- Built-in 10-foot D-pad UI activated automatically on Android TV (`LEANBACK_LAUNCHER` + TV banner included).
- Top focusable 5-tab bar (`Home`, `Channels`, `Guide`, `Library`, `Profile`), cold-start auto-launch of your last watched channel, floating in-app mini-player when minimizing Live TV, live-updating Focused-Program Guide hero banner, and Quick Connect sign-in.

---

## Requirements & Building

- **Android Studio Ladybug+** (or JDK 17/21 + Android SDK 35)
- **Min SDK:** Android 8.0 (API 26)
- **Target / Compile SDK:** Android 15 (API 35)

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build debug APK (installable on Phones, Tablets, and Android TV)
./gradlew assembleDebug
```

The built APK is output to:
`app/build/outputs/apk/debug/app-debug.apk`

---

## License

Licensed under the same license as [LiveFin/LiveFin](https://github.com/LiveFin/LiveFin) — see [LICENSE](LICENSE).

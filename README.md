# Prime Tube

A privacy-respecting YouTube and YouTube Music client for Android, with a recommendation engine that runs on your phone.

Prime Tube is built with Jetpack Compose and Material 3. It is a fork of [Flow](https://github.com/Flow-Tube/Flow) by A-EDev and is released under the GNU GPL v3.

| | |
| :--- | :--- |
| Package (`applicationId`) | `app.primetube` |
| Version | 3.0.0 (`versionCode` 19) |
| Android | 8.0+ |
| License | GPL-3.0 (see [`License`](License)) |

---

## Features

### Video
- Playback with ExoPlayer (Media3) and resolution switching
- SponsorBlock, DeArrow and Return YouTube Dislike
- Background playback and Picture-in-Picture
- Casting to smart TVs and streaming devices
- Playback speed, chapters, subtitles and gesture controls
- Downloads with VP9, AV1 and standard formats, with Pause, Resume and Retry
- Resume playback where you left off

### Music
- Dedicated music mode with queue, shuffle, repeat and a persistent mini player
- Synchronized lyrics
- Tracks from YouTube Music

### Recommendations (FlowNeuro)
- Runs entirely on your device: no server, no account
- Learns from what you watch, skip, like, search for and how long you watch
- A transparency dashboard shows what it knows and why it recommended something
- Export or import your profile as a file

### Library
- Local watch history, favorites and playlists
- Shorts feed, continue-watching shelf and cached subscription feeds
- Import subscriptions and history from NewPipe

---

## Privacy

- No ads, no analytics, no tracking SDKs. Data is stored on your device, and you can export or delete it at any time.
- Core features need no account.
- The app talks to YouTube, and to SponsorBlock, DeArrow, Return YouTube Dislike and lyrics sources when you use those features. See [`privacy.md`](privacy.md) for permissions and network endpoints.
- The **Prime Tube Admin bridge** is optional, and **off by default**:
  - It exists only in the **GitHub** build, and only when the maintainers enable it at build time for a release build. Debug builds and the **FOSS** build never include it, and FOSS has no Firebase or Google Services libraries at all.
  - Nothing is sent to the Prime Tube server until you sign in and opt in. Diagnostics and push notifications are two separate consents in Settings → Diagnostics, and you can revoke either at any time.
  - Network access is limited to one pinned host: `primetubedash.netlify.app`.
  - Details: [`docs/PHASE-4-ANDROID-ADMIN-BRIDGE.md`](docs/PHASE-4-ANDROID-ADMIN-BRIDGE.md).

---

## Download

Get APKs from this repository's **Releases** page. Each release is built from a `v<version>` tag by GitHub Actions and is signed.

### Which build?

| | GitHub build | FOSS build |
| :--- | :--- | :--- |
| In-app updater | Yes | No |
| Discord Rich Presence | Yes | No |
| Optional Admin bridge (Firebase) | Only if enabled for that release, opt-in | Never included |
| Firebase / Google Services libraries | Yes (used by the bridge only) | None |

### Which file?

Files are named `prime-tube-<version>-<build>-<abi>.apk`, where `<build>` is `github` or `foss`:

- `arm64-v8a`: most phones and tablets
- `armeabi-v7a`: older 32-bit phones
- `x86`, `x86_64`: emulators and some Chromebooks or TV boxes
- `universal`: works everywhere, larger download

### Verify before installing

Every release includes `SHA256SUMS.txt` (hash of each APK) and `CERT_SHA256.txt` (SHA-256 of the signing certificate).

```
sha256sum -c SHA256SUMS.txt --ignore-missing
apksigner verify --print-certs prime-tube-<version>-<build>-<abi>.apk
```

The certificate digest printed by `apksigner` must match `CERT_SHA256.txt`. Tools such as [AppVerifier](https://github.com/soupslurpr/AppVerifier) can check it on the phone.

---

## Build from source

JDK 21 and the Android SDK are required (the project compiles to Java 17 bytecode). Always use the flavor-prefixed tasks (`github` or `foss`):

```
./gradlew :app:assembleGithubDebug
./gradlew :app:assembleFossDebug
./gradlew :app:testGithubReleaseUnitTest :app:testFossReleaseUnitTest
node scripts/android-release-gate.mjs
```

Never commit keystores, passwords, API keys or `google-services.json`; the build reads signing values from the environment or Gradle properties. Release builds are produced by [`.github/workflows/release.yml`](.github/workflows/release.yml), which fails if the signing secrets (`RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) are missing. Code and UI standards are in [`AGENTS.md`](AGENTS.md); see also [`CONTRIBUTING.md`](CONTRIBUTING.md) and [`SECURITY.md`](SECURITY.md).

---

## Acknowledgments

Prime Tube stands on the work of others. Thanks to:

- **[Flow](https://github.com/Flow-Tube/Flow)** by A-EDev, the project this is forked from
- **[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)** and **[NewPipe](https://github.com/TeamNewPipe/NewPipe)**: YouTube data extraction
- **[PipePipe](https://codeberg.org/NullPointerException/PipePipe)**: SABR and InnerTube playback implementation
- **[Metrolist](https://github.com/MetrolistGroup/Metrolist)**: hybrid music fetching, lyrics handling and some icon references
- **[LibreTube](https://github.com/LibreTube/LibreTube)**: SponsorBlock and DeArrow handling and some icon references
- **[ExoPlayer](https://github.com/google/ExoPlayer)**, **[Jetpack Compose](https://developer.android.com/jetpack/compose)** and **[Material Design 3](https://m3.material.io/)**

---

## License

Prime Tube is Free Software under the **GNU General Public License v3 (GPL-3.0)**; see [`License`](License).

Based on Flow, Copyright © 2025-2026 A-EDev. Any project that uses this source code, including the FlowNeuro engine, must also be released as open source under GPL-3.0.

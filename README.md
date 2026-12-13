# FlashLink

FlashLink is a native Android app for private, instant communication between paired friends on the same Wi-Fi network or over the internet through an optional encrypted relay. It has no account, analytics, or advertising, and the relay never receives a message key.

## Download

- [`app-release.apk`](https://github.com/deepanjan/FlashLink/releases/download/v1.0.0/app-release.apk) - about 2.8 MB, the minified build, install this one.
- [`app-debug.apk`](https://github.com/deepanjan/FlashLink/releases/download/v1.0.0/app-debug.apk) - about 15 MB, the unminified build, only needed if the small one misbehaves on a specific phone.

Both are signed with the same key, so the small build installs over an existing installation without losing your paired friends or messages.

## Features

- Pair friends with a QR code, a shared pairing code, a copied `FL1…` code, or a QR image already saved in the phone's photo library.
- Discover other FlashLink devices broadcasting on the current Wi-Fi.
- Send text, voice notes, and photos.
- Receive messages in real time over encrypted local TCP sockets, or over an internet relay when the phones are on mobile data or different networks.
- Persist chat history and media locally in the app's private storage.
- Show delivery state (sending, sent, delivered, or failed) in the app, notification shade, and lock screen.
- Run a persistent foreground service so the app can keep receiving messages.
- Use a home-screen widget that shows the most recent sender-labelled messages, including photo thumbnails and voice-note playback.
- Send text, record voice notes, or select a photo from the home-screen widget without navigating into the main app.
- Choose seven-day automatic deletion or keep-until-manual storage, and manually wipe all text and media.
- Rename this device and see nearby paired/unpaired devices.

## Technology

- Kotlin 2.0
- Jetpack Compose + Material 3
- Kotlin Coroutines and StateFlow
- Kotlin Serialization
- CameraX + ZXing for live QR scanning and gallery-image QR scanning
- ZXing for QR generation
- Coil for local image rendering
- AndroidX Media3 (ExoPlayer) for voice-note playback in the app and the widget
- OkHttp WebSockets for the optional internet relay
- Raw TCP/UDP sockets with AES-256-GCM payload encryption

## Project layout

```text
app/src/main/java/com/flashlink/app/
├── data/       Local identity, peer profiles, message/media storage
├── network/    Pairing codec, AES-GCM, discovery, wire protocol, transports
├── service/    Foreground connectivity service and message notifications
├── ui/         Compose screens, theme, QR and voice helpers
└── widget/     Message list, widget composers, recording, and playback

relay/
├── src/main/java/com/flashlink/relay/   Dependency-free Java 17 WebSocket relay
├── src/test/java/com/flashlink/relay/   Standalone relay integration test
└── Dockerfile                           Container image for the relay

relay-worker/
├── src/index.ts                         Cloudflare Worker entry point
├── src/relay.ts                         Relay logic in one Durable Object
├── src/protocol.ts                      Binary wire protocol
└── test/relay.test.mjs                  Protocol test suite
```

## Build prerequisites

The project targets Android 15 (API 35), requires Android 8.0+ (API 26), and builds with JDK 17.

1. Install Android Studio (Ladybug or newer) and its Android SDK.
2. Make sure SDK Platform 35 and Build Tools are installed.
3. Open this directory in Android Studio, or set `JAVA_HOME` and `ANDROID_HOME` and run:

```powershell
.\gradlew.bat assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### Small release build

The release build runs R8 code shrinking and resource shrinking, which removes the
unused Compose code, the unused material icons and every other unreferenced class
and resource:

```powershell
.\gradlew.bat assembleRelease
```

The output is `app/build/outputs/apk/release/app-release.apk` and it is about **2.8 MB**,
compared with roughly 14 MB for the unminified debug build. It is signed with the
local debug key so it can be installed over an existing debug build while testing;
replace `signingConfig` in `app/build.gradle.kts` with a real release key before
publishing to anyone else.

Both APKs are attached to the GitHub release: `app-release.apk` is the small one to
install, and `app-debug.apk` is kept as a fallback in case the minified build has a
problem on a specific phone.

### Keeping the APK small

- QR scanning uses ZXing, which is already required for QR generation, so no bundled
  barcode model or native scanner library is shipped.
- There are no barcode or scanner native libraries in the app, so one universal APK
  works on every phone.
- The Material icons the app needs are declared locally as vector paths in
  `FlashLinkIcons.kt`, so the `material-icons-extended` artifact (more than eleven
  thousand icon classes) is not needed.
- The AppCompat / Material Components view library is not used; the XML theme is
  based on the platform theme instead.
- The release build strips unused code and resources with R8.
- Compose tooling (`ui-tooling`) is not bundled because the project has no
  `@Preview` composables.
- Only the dependencies that are actually used are kept in `app/build.gradle.kts`.
- The OkHttp public suffix list is excluded from the package because FlashLink
  never parses cookies.
- `app/proguard-rules.pro` keeps the `com.flashlink.app.data` models as they are
  written. kotlinx.serialization resolves the generated `Companion` and
  `$$serializer` objects by name, and enum values are stored under their constant
  names, so shrinking or renaming them would break already stored messages.

### Keeping memory use low

- The chat creates an ExoPlayer only when a voice note is tapped, and releases it
  again as soon as playback ends or the bubble leaves the screen, so a long chat
  does not hold one audio decoder per message.
- The widget playback service keeps a single player and releases it on completion,
  error or teardown.
- Camera analysis runs at 1280x960 and only keeps the newest frame, and the QR decoder
  reuses one luminance buffer per thread instead of allocating a new one for every
  frame.
- Gallery QR decoding converts the photo to one byte per pixel, row by row, so a
  large photo does not need a full-size `int` array in memory.
- The widget thumbnail cache is capped at 4 MB and is cleared when the widget
  service is destroyed.

## First-time pairing

1. Put both phones on the same Wi-Fi network, or configure an internet relay (see below).
2. Open FlashLink on both phones and give each device a recognizable name.
3. On device A, open **Pair friend** and share or scan device B's code (the direction can be reversed).
4. On device B, scan device A's QR code, choose **Gallery** and scan a saved QR image, or paste the code.
5. Both apps now list each other as a friend.

Each pairing code contains a random 256-bit device secret. After the authenticated local handshake, both devices derive a separate 256-bit key for that friendship. Device and pair secrets are stored only in the apps' private storage, and message payloads are encrypted with AES-256-GCM before they cross the network.

## How the local network works

- Each app listens on TCP port `8765`.
- Devices broadcast a small discovery heartbeat on UDP port `8766` every four seconds.
- A paired peer authenticates with the shared secret before exchanging messages.
- If a phone's local IP changes, discovery updates the paired peer's current address.

## Internet / mobile-data support (optional relay)

Cellular networks normally hide each phone behind carrier NAT, so two phones cannot open a direct TCP connection to each other. FlashLink therefore supports an optional WebSocket relay:

- The relay routes **already encrypted** bytes only. It never receives the device secret or the per-friend message key, and it keeps no message history. Each phone registers with a random relay token that is unrelated to its messaging keys.
- Open **Settings → Internet relay** and enter the relay address on both phones, for example `wss://relay.example.com`. A plain host name such as `relay.example.com` is accepted and converted to `wss://`.
- Save the relay **before** sharing the pairing code. The QR/manual pairing code then carries the relay address automatically, so the same pairing method works over mobile data.
- If a phone that scans the code has no relay configured yet, it adopts the relay address from the code.
- Messages use the relay when no local socket is already established, and fall back to the local network otherwise.

A deployable relay is included in [`relay/`](relay/README.md). It is a dependency-free Java 17 WebSocket server with a `/health` endpoint, bounded in-memory offline queue, and a `Dockerfile`. A minimal deployment looks like this:

```bash
docker build -t flashlink-relay ./relay
docker run -d --name flashlink-relay -p 8080:8080 flashlink-relay
```

Terminate TLS in front of it (for example with Caddy) and point both phones at `wss://your-relay-host`:

```caddyfile
relay.example.com {
    reverse_proxy 127.0.0.1:8080
}
```

### Free permanent relay (recommended, already set up)

The app ships with a relay that runs on Cloudflare's free plan:

```text
wss://relay-address-kept-private
```

It costs nothing, it does not expire, and **it needs no setup** — the address is
already filled in, it is included in every pairing code, and every install can
reach friends over mobile data or a different Wi-Fi network straight away.

The free plan allows 100,000 requests a day and 32 MiB WebSocket messages, which
is far more than 50 people need. An idle phone costs nothing because the relay
uses Cloudflare's hibernation API and leaves memory between messages.

The source for that relay is [`relay-worker/`](relay-worker/README.md). It is the
same protocol as the Java relay, so the app cannot tell the two apart, and you
can deploy your own copy with:

```bash
cd relay-worker
npm install
npx wrangler login
npx wrangler deploy
```

To use a different relay, change **Settings → Internet relay**. Clearing that
field switches the app back to the local network only.

## Permissions

- **Camera:** scan a friend's pairing QR code.
- **Microphone:** record voice messages.
- **Notifications:** show incoming messages, delivery status, and the foreground connectivity notification.
- **Internet/network state:** communicate with nearby devices and with the optional relay.

No contacts, location, phone identity, or cloud-storage permission is requested.

## Widget behavior

The widget uses Android's native `RemoteViews` collection API to show the most recent
messages. Every row identifies its sender and time; photo messages render a local
thumbnail, and voice notes have a playback button that starts audio without opening
the app. The newest message is placed first, because the widget is usually too short
to show more than a handful of rows, and the list is refreshed whenever a message
arrives.

Android does not allow a click handler on a row of a widget list, so a voice-note
tap is routed through a pending intent template on the list, with each row adding
its own data as a fill-in intent. That is the mechanism the platform supports for
collection widgets.

**Voice** starts or stops a widget-owned foreground recording service, and **Photo** opens Android's system photo picker. Android does not support editable `EditText` views inside standard home-screen widgets, so **Type** opens a compact floating composer over the home screen and returns immediately after sending. None of these widget actions navigates to the main activity.

## Voice notes

Voice notes are recorded as AAC in an MPEG-4 container and played back with AndroidX Media3 (ExoPlayer):

- In the chat screen, the play/pause button prepares the file asynchronously and shows a clear error if the file is missing, empty, corrupt, or in an unsupported format.
- In the widget, playback runs inside a foreground media-playback service so it keeps working when the app is not in the foreground.

## Retention

The **Settings** screen offers two policies:

- **Delete after 7 days:** text messages and their photo or voice-note files are removed automatically.
- **Keep until manually wiped:** messages and media remain until **Wipe now** is confirmed.

The same manual wipe also removes orphaned media files. Paired friends and their copies of received messages are not affected.

## Current boundaries

- Local Wi-Fi/Ethernet and the internet relay are both supported. The app ships with a free relay address, so nothing has to be hosted to talk over mobile data; [`relay-worker/`](relay-worker/README.md) holds its source and can be redeployed anywhere.
- The relay still sees connection metadata (IP address, timing, and inbox identifiers), even though it cannot read message contents.
- Pairing trusts the first code shared by a friend. There is no contact-key verification screen yet.
- Background behavior is tuned for modern Android foreground-service rules and may still require the user to keep the app installed and notifications enabled.
- Media is stored unencrypted at rest in Android's app-private directory; in-transit payloads are encrypted.

## Tests

```powershell
.\gradlew.bat testDebugUnitTest
```

The local unit tests cover pairing-code round trips (including relay fields and legacy codes), malformed codes, authenticated encryption, relay endpoint validation, relay inbox derivation, seven-day retention behavior, the size of the generated pairing QR code, and the decoding of camera frames with the real row and pixel strides of a YUV image.

The relay has its own standalone integration test:

```powershell
.\gradlew.bat relayTest
```

It starts the relay, checks `/health`, queues a route for an offline inbox, and verifies online and offline delivery.

The Cloudflare Worker relay has a protocol test suite that speaks the same
binary protocol against a local Worker:

```bash
cd relay-worker
npm run dev    # in one terminal
npm test       # in another
```

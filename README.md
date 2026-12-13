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
- Group chat for up to seven people, with every message still encrypted separately for each member.
- Receive messages in real time over encrypted local TCP sockets, or over an internet relay when the phones are on mobile data or different networks.
- Persist chat history and media locally in the app's private storage.
- Show delivery state (sending, sent, delivered, or failed) in the app, notification shade, and lock screen.
- Run a persistent foreground service so the app can keep receiving messages.
- Use a home-screen widget that shows the most recent sender-labelled messages, including photo thumbnails and voice-note playback.
- Send text, record voice notes, or select a photo from the home-screen widget without navigating into the main app.
- A ninja-inspired look, with a scroll-paper light theme and a night-sky dark theme that the app and the widget both follow.
- Artwork of the village behind the screens, so the free space around the cards is part of the theme.
- A visible recording light in the app and in the widget, with a hard two-minute limit on every voice note.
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
- OkHttp WebSockets for the built-in internet relay
- Raw TCP/UDP sockets with AES-256-GCM payload encryption

## Project layout

```text
app/src/main/java/com/flashlink/app/
├── data/       Local identity, peer profiles, message/media storage
├── network/    Pairing codec, AES-GCM, discovery, wire protocol, transports
├── service/    Foreground connectivity service and message notifications
├── ui/         Compose screens, theme, QR and voice helpers
└── widget/     Message list, widget composers, recording, and playback
```

The relay that carries messages between different networks is not part of this
repository. It is kept in a private repository, so the address and the server
source stay out of the hands of anyone who looks at the app.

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

The output is `app/build/outputs/apk/release/app-release.apk` and it is about **2.9 MB**,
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

1. Put both phones on the same Wi-Fi network. Talking over mobile data or the internet works as well, with no extra setup.
2. Open FlashLink on both phones and give each device a recognizable name.
3. On device A, open **Pair friend** and share or scan device B's code (the direction can be reversed).
4. On device B, scan device A's QR code, choose **Gallery** and scan a saved QR image, or paste the code.
5. Both apps now list each other as a friend.

Each pairing code contains a random 256-bit device secret. After the authenticated local handshake, both devices derive a separate 256-bit key for that friendship. Device and pair secrets are stored only in the apps' private storage, and message payloads are encrypted with AES-256-GCM before they cross the network.

## Group chats

A team holds up to **seven people** — the leader plus six friends. The leader picks
the members on the **New group** screen, names the team, and each member is invited
with the same encrypted channel that already exists between the two of them.

A group has **no shared key of its own**. Every group message is encrypted once per
member, with the secret this phone already shares with that member, and the encrypted
copy is wrapped in a small envelope that names the team and its members. A group
therefore never weakens the one-to-one encryption, and a member who is removed can
never read what was said before they joined.

One-to-one messages are still sent as plain content inside the ordinary encrypted
payload, so a phone running an older build keeps working with a newer one. Only group
traffic uses the envelope, and it is recognised by its magic bytes, so ordinary text
is never mistaken for a group.

## Appearance

The app and the home-screen widget share one look, built around a ninja palette:
Konoha orange, a ninja navy, the cream of a scroll, leaf green and Akatsuki red.

**Settings → Appearance** offers three choices:

- **Follow the phone** — use whatever the phone is set to.
- **Always light** — the scroll-paper colours.
- **Always dark** — the night-sky colours.

The choice is remembered by both the app and the widget, so the widget follows the
app even when the phone itself is in the other mode. The widget is drawn by the
launcher, which does not always follow the phone's night mode, so the widget provider
picks its own background, text and accent colours rather than relying on the phone's
resource qualifiers.

### The artwork behind the screens

The theme is a place, not only a set of colours. The free space around the cards is
filled with a drawing of the village:

- **In the light scheme**, a sheet of scroll paper with the rooftops of the village
  along the bottom edge, a low sun, drifting wind strokes and a few leaf emblems.
- **In the dark scheme**, the same village at night: a deep sky, a faint moon, orange
  embers, wind streaks and the roofs with their windows lit.
- **In the widget**, a narrow strip of the same drawing runs along the bottom of the
  panel.

The drawing is a **VectorDrawable** rather than a picture, so it stays sharp on every
screen and costs almost nothing in memory. The artwork was authored as SVG, which uses
the same path syntax as an Android VectorDrawable, and was converted with a small
script (`tools/`) that bakes the transparency into the colours.

The app's own icon is untouched by any of this: it is still the original lightning
bolt. Changing a theme changes the artwork and the colours, never the logo.

## How the local network works

- Each app listens on TCP port `8765`.
- Devices broadcast a small discovery heartbeat on UDP port `8766` every four seconds.
- A paired peer authenticates with the shared secret before exchanging messages.
- If a phone's local IP changes, discovery updates the paired peer's current address.

## Internet / mobile-data support

Cellular networks normally hide each phone behind carrier NAT, so two phones cannot open a direct TCP connection to each other. FlashLink therefore includes a WebSocket relay:

- The relay routes **already encrypted** bytes only. It never receives the device secret or the per-friend message key, and it keeps no message history. Each phone registers with a random relay token that is unrelated to its messaging keys.
- The relay is **built into the app**. There is nothing to configure, and the same pairing code works over mobile data as it does over Wi-Fi. The address is kept out of the interface and out of the pairing codes, so it is not handed to everyone a code is shared with.
- Messages use the relay when no local socket is already established, and fall back to the local network otherwise.
- The relay runs on Cloudflare's free plan. It costs nothing, it does not expire, and it needs no card. The free plan allows 100,000 requests a day and 32 MiB WebSocket messages, which is far more than 50 people need. An idle phone costs nothing because the relay hibernates between messages.

The relay itself is not open source in this repository. It is kept private, together with its address, in a separate repository so that nobody can find the server and use it without permission.

## Permissions

- **Camera:** scan a friend's pairing QR code.
- **Microphone:** record voice messages.
- **Notifications:** show incoming messages, delivery status, and the foreground connectivity notification.
- **Internet/network state:** communicate with nearby devices and with the internet relay.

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

The widget follows the same theme choice as the app, and its quick actions work on a
team as well as on a friend: the text composer and the photo sheet list both, and a
message that belongs to a team is labelled with the team name and the person who sent
it.

## Voice notes

Voice notes are recorded as AAC in an MPEG-4 container and played back with AndroidX Media3 (ExoPlayer):

- In the chat screen, the play/pause button prepares the file asynchronously and shows a clear error if the file is missing, empty, corrupt, or in an unsupported format.
- In the widget, playback runs inside a foreground media-playback service so it keeps working when the app is not in the foreground.

A voice note stops on its own after **two minutes**, in the app and in the widget alike.
The limit lives in one place, `NetworkConstants.MaxVoiceNoteMs`, so both paths stop at
exactly the same point. While a note is running, a red light shows that the microphone
is live: in the app it is a pulsing dot with moving bars and a running timer, and in
the widget it is a red bar with a dot and an elapsed time. The widget is refreshed every
second while it records, so the timer on the home screen is live.

## Retention

The **Settings** screen offers two policies:

- **Delete after 7 days:** text messages and their photo or voice-note files are removed automatically.
- **Keep until manually wiped:** messages and media remain until **Wipe now** is confirmed.

The same manual wipe also removes orphaned media files. Paired friends and their copies of received messages are not affected.

## Current boundaries

- Local Wi-Fi/Ethernet and the internet relay are both supported. The relay is included with the app, so nothing has to be hosted to talk over mobile data.
- The relay still sees connection metadata (IP address, timing, and inbox identifiers), even though it cannot read message contents.
- Pairing trusts the first code shared by a friend. There is no contact-key verification screen yet.
- Background behavior is tuned for modern Android foreground-service rules and may still require the user to keep the app installed and notifications enabled.
- Media is stored unencrypted at rest in Android's app-private directory; in-transit payloads are encrypted.

## Tests

```powershell
.\gradlew.bat testDebugUnitTest
```

The local unit tests cover pairing-code round trips (including legacy codes and codes without a relay address), malformed codes, authenticated encryption, relay endpoint validation, relay inbox derivation, seven-day retention behavior, the size of the generated pairing QR code, and the decoding of camera frames with the real row and pixel strides of a YUV image.

They also cover the group envelope: a group message survives the round trip with its team, its members and its bytes intact, a photo keeps every byte, an invitation carries the whole member list, an ordinary one-to-one message is never mistaken for a group message, and a group holds seven people at most. The two-minute voice-note limit has its own test.

## Releases

The releases are numbered from the first build that friends received:

- **v0.0.0** — version 0, the first build.
- **v1.0.0** — version 1, the first update: teams, the ninja look, dark mode, and the recording light.


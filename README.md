# FlashLink

FlashLink is a native Android app for private, instant communication between paired friends on the same Wi-Fi network or over the internet through an optional encrypted relay. It has no account, analytics, or advertising, and the relay never receives a message key.

## Getting the app

There are two builds, and they differ in one thing only: whether the relay is inside them.

- **The build that reaches friends** is handed out directly. It works over the
  local Wi-Fi network **and** over mobile data, with nothing to set up: the app
  always tries the local network first and falls back to the relay by itself.
  It carries the key of the relay, which is why it is not downloadable by
  everybody.
- **The build in the public release** is the same app with the same
  encryption and the same pairing, but it talks over the **local network
  only**. It carries neither the address nor the key of the relay, so it is
  safe to download and to look at.

Both are signed with the same private key, so one can replace the other.
The first installation of a new version has to remove the old one first,
which clears the pairing; pair the two phones again with a QR code. Later
updates work as usual.

- The release build (`app-release.apk`) is about 3 MB.
- The debug build (`app-debug.apk`, about 15 MB) is only needed if the small
  one misbehaves on a specific phone.

## Features

- Pair friends with a QR code, a shared pairing code, a copied `FL1…` code, or a QR image already saved in the phone's photo library.
- Discover other FlashLink devices broadcasting on the current Wi-Fi.
- Send text, voice notes, and photos.
- Group chat for up to seven people, with every message still encrypted separately for each member.
- Receive messages in real time over encrypted local TCP sockets, or over an internet relay when the phones are on mobile data or different networks.
- Keep the chat history, the photos and the voice notes on the phone encrypted, with a key that lives in the phone's own secure hardware.
- Show delivery state (sending, sent, delivered, or failed) in the app, notification shade, and lock screen.
- Run a persistent foreground service so the app can keep receiving messages.
- Use a home-screen widget that shows the most recent sender-labelled messages, including photo thumbnails and voice-note playback.
- Send text, record voice notes, or select a photo from the home-screen widget without navigating into the main app.
- A ninja-inspired look, with a scroll-paper light theme and a night-sky dark theme that the app and the widget both follow.
- Artwork of the village behind the screens, so the free space around the cards is part of the theme.
- A visible recording light in the app and in the widget, with a hard two-minute limit on every voice note.
- Choose seven-day automatic deletion or keep-until-manual storage, and manually wipe all text and media.
- Rename this device and see nearby paired/unpaired devices.
- Optionally hide the app from screenshots and screen recorders.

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
repository. It is kept in a private repository, so the address, the key and
the server source stay out of the hands of anyone who looks at the app.

## Build prerequisites

The project targets Android 15 (API 35), requires Android 8.0+ (API 26), and builds with JDK 17.

1. Install Android Studio (Ladybug or newer) and your Android SDK.
2. Make sure SDK Platform 35 and Build Tools are installed.
3. Open this directory in Android Studio, or set `JAVA_HOME` and `ANDROID_HOME` and run:

```powershell
.\gradlew.bat assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### The relay is a build input, not part of the source

A build reads the address of the relay and the key that opens it from the
build machine, so a copy of this source never names the server and never
carries the key. The values can come from a Gradle property, an environment
variable, or the untracked `local.properties`:

```properties
flashlink.relay.host=relay.example.com
flashlink.relay.key=<the key of the relay>
```

A build without them talks over the local network only, which is the safe
answer for anybody who builds this source themselves. The key is only sent to
the relay it belongs to; a relay that the user points the app at never sees
it.

The release build is signed in the same way. Put the private key on the build
machine and name it in `local.properties`:

```properties
flashlink.signing.storeFile=/path/to/flashlink-release.jks
flashlink.signing.storePassword=<password>
flashlink.signing.keyAlias=flashlink
flashlink.signing.keyPassword=<password>
```

Without those values the release build falls back to the debug key, so the
source stays buildable for anybody who downloads it.

### Small release build

The release build runs R8 code shrinking and resource shrinking, which removes the
unused Compose code, the unused material icons and every other unreferenced class
and resource:

```powershell
.\gradlew.bat assembleRelease
```

The output is `app/build/outputs/apk/release/app-release.apk` and it is about **3 MB**,
compared with roughly 14 MB for the unminified debug build.

Both APKs are kept as a fallback in case the minified build has a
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
- The relay is opened by a key that only the author's build carries. A client without that key cannot register a new inbox, so the relay cannot be used by strangers even if they learn its address. A phone that was already known before the key existed may keep using the relay with its own token, so old installations are not cut off.
- One connection may send a limited number of routes per second, and only a limited number of clients may be connected at once.
- The app always tries the local network first and uses the relay only when there is no local path, so two phones next to each other never touch the internet.

The relay itself is not open source in this repository. It is kept private, together with its address and its key, so that nobody can find the server and use it without permission.

## Security

- **On the wire.** Every message is encrypted on the sending phone with AES-256-GCM, using a key that the two phones derive from their pairing code. The relay and the local network only ever see bytes they cannot read.
- **On the phone.** The device key, the keys of the friends, the chat history, the photos and the voice notes are all encrypted with a key that lives in the Android Keystore. On a phone with a secure element the key never leaves the chip. A copy of the app's files is worth nothing without the phone.
- **No backup.** The app does not back its data up to the cloud, so a restored copy could not be opened anyway.
- **No plain web traffic.** The app is not allowed to make an unencrypted web request.
- **No tracking.** No account, no analytics, no advertising, no contacts, no location, no cloud storage.
- **Screenshots.** The chats can be hidden from screenshots and screen recorders with a switch in the settings.

See `SECURITY.md` for the details and for how to report a problem.

## Licence

FlashLink is published under the licence in `LICENSE`. It may be studied, run
and changed for free, and used by friends for free. It may **not** be sold,
redistributed, or turned into a product that people pay for, and the name and
the logo of the app may not be used for anything else. The libraries that come
with it keep their own licences; see `THIRD_PARTY_LICENSES.md` and `NOTICE`.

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
- The address of the relay is in the app, so it can be found by somebody who looks hard enough at the package. It is protected by the key that opens it, and the relay cannot read a message.
- The key of the relay is in the app as well, so it can be recovered by somebody who has the package. It can be changed at any time, and the relay itself only ever carries bytes it cannot read.
- A voice note is recorded into the cache for as long as the recorder needs it, and is sealed into the vault as soon as it is finished.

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
- **v1.1.0** — version 2, the Black Spider theme. Withdrawn, because its widget did not lay out correctly.
- **v1.2.0** — version 3, the Naruto theme with a working camera scanner and messages that arrive.
- **v1.3.0** — version 4, everything on the phone is encrypted, the relay is protected by a key, and the build is signed with a private key.



# FlashLink

FlashLink is a native Android app for private, instant communication between paired friends on the same local network. It has no account, cloud backend, analytics, or advertising.

## MVP features

- Pair friends with a QR code, a shared pairing code, or a copied `FL1…` code.
- Discover other FlashLink devices broadcasting on the current Wi-Fi.
- Send text, voice notes, and photos.
- Receive messages in real time over encrypted local TCP sockets.
- Persist chat history and media locally in the app's private storage.
- Show delivery state (sending, sent, delivered, or failed) in the app, notification shade, and lock screen.
- Run a persistent foreground service so the app can keep receiving messages.
- Use a home-screen widget that shows a scrollable sequence of sender-labelled messages, including photo thumbnails and voice-note playback.
- Send text, record voice notes, or select a photo from the home-screen widget without navigating into the main app.
- Choose seven-day automatic deletion or keep-until-manual storage, and manually wipe all text and media.
- Rename this device and see nearby paired/unpaired devices.

## Technology

- Kotlin 2.0
- Jetpack Compose + Material 3
- Kotlin Coroutines and StateFlow
- Kotlin Serialization
- CameraX + ML Kit for QR scanning
- ZXing for QR generation
- Coil for local image rendering
- Raw TCP/UDP sockets with AES-256-GCM payload encryption

## Project layout

```text
app/src/main/java/com/flashlink/app/
├── data/       Local identity, peer profiles, message/media storage
├── network/    Pairing codec, AES-GCM, discovery, wire protocol, transport
├── service/    Foreground connectivity service and message notifications
├── ui/         Compose screens, theme, QR and voice helpers
└── widget/     Message list, widget composers, recording, and playback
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

## First-time pairing

1. Put both phones on the same Wi-Fi network.
2. Open FlashLink on both phones and give each device a recognizable name.
3. On device A, open **Pair friend** and share or scan device B's code (the direction can be reversed).
4. On device B, scan device A's QR code or paste the code.
5. Both apps now list each other as a friend.

Each pairing code contains a random 256-bit device secret. After the authenticated local handshake, both devices derive a separate 256-bit key for that friendship. Device and pair secrets are stored only in the apps' private storage, and message payloads are encrypted with AES-256-GCM before they cross the network.

## How the local network works

- Each app listens on TCP port `8765`.
- Devices broadcast a small discovery heartbeat on UDP port `8766` every four seconds.
- A paired peer authenticates with the shared secret before exchanging messages.
- If a phone's local IP changes, discovery updates the paired peer's current address.

## Permissions

- **Camera:** scan a friend's pairing QR code.
- **Microphone:** record voice messages.
- **Notifications:** show incoming messages, delivery status, and the foreground connectivity notification.
- **Internet/network state:** communicate with nearby devices.

No contacts, location, phone identity, or cloud-storage permission is requested.

## Widget behavior

The widget uses Android's native `RemoteViews` collection API to show an ordered, scrollable sequence of recent messages. Every row identifies its sender and time; photo messages render a local thumbnail, and voice notes have a playback button that starts audio without opening the app. The number of visible rows naturally follows the widget's current height.

**Voice** starts or stops a widget-owned foreground recording service, and **Photo** opens Android's system photo picker. Android does not support editable `EditText` views inside standard home-screen widgets, so **Type** opens a compact floating composer over the home screen and returns immediately after sending. None of these widget actions navigates to the main activity.

## Retention

The **Privacy & storage** screen offers two policies:

- **Delete after 7 days:** text messages and their photo or voice-note files are removed automatically.
- **Keep until manually wiped:** messages and media remain until **Wipe now** is confirmed.

The same manual wipe also removes orphaned media files. Paired friends and their copies of received messages are not affected.

## Current MVP boundaries

- Both devices need access to the same non-isolated Wi-Fi or Ethernet network. Guest Wi-Fi and networks that block peer traffic may not work.
- There is no internet relay, so communication stops when the local network is unavailable.
- Pairing trusts the first code shared by a friend. There is no contact-key verification screen yet.
- Background behavior is tuned for modern Android foreground-service rules and may still require the user to keep the app installed and notifications enabled.
- Media is stored unencrypted at rest in Android's app-private directory; in-transit payloads are encrypted.

## Tests

```powershell
.\gradlew.bat testDebugUnitTest
```

The local unit tests cover pairing-code round trips, malformed codes, authenticated encryption, and seven-day retention behavior.

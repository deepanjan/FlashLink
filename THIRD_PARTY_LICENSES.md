# Third-party licences

The libraries below are used as binary libraries. Their own terms apply to
them, and nothing in the licence of this project changes them.

| Component | Licence | Used for |
| --- | --- | --- |
| AndroidX Core, Activity, Lifecycle, Navigation | Apache-2.0 | the app shell, the screens, the foreground service |
| Jetpack Compose and Material 3 | Apache-2.0 | every screen and the theme |
| CameraX | Apache-2.0 | the camera preview and the QR analysis |
| AndroidX Media3 (ExoPlayer) | Apache-2.0 | playing voice notes |
| Kotlin standard library | Apache-2.0 | the language the app is written in |
| kotlinx.coroutines | Apache-2.0 | the background work and the flows |
| kotlinx.serialization | Apache-2.0 | the JSON that is stored and sent |
| OkHttp | Apache-2.0 | the WebSocket connection to the relay |
| ZXing core | Apache-2.0 | reading and writing QR codes |
| Coil | Apache-2.0 | showing photos |
| JUnit 4 | EPL-1.0 | the unit tests (test only, never shipped) |
| AndroidX Test, Espresso, Compose UI test | Apache-2.0 | the instrumented tests (test only) |

All of the libraries that end up in the shipped APK are under the Apache
License 2.0, which allows commercial use of those libraries themselves.
That permission does not extend to the FlashLink code, the artwork or the
ideas in this repository, which are covered by the licence in `LICENSE`.

The notices required by the Apache License are kept in `NOTICE` and are
carried in the packaged application.

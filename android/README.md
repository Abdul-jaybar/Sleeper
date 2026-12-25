# Sleeper for Android

Film your night, wake to a sunrise, share the hours. Native Kotlin and Jetpack Compose, because filming with the screen off, ringing through deep sleep and proper haptics all need Android's own tools.

| Folder | What's in it |
|---|---|
| `app/src/main/java/app/sleeper/core` | Nights, scores, streaks. Plain Kotlin, with tests |
| `…/design` | Colours, type, the dial, the closed-eye mark, share stickers |
| `…/screens` | Every screen. Pure Compose: no Android code, so they can be drawn on a computer |
| `…/night` | The overnight service: camera, night brightening, film writer, snore listening |
| `…/wake` | The alarm and the sunrise. Works with the app closed and before the first unlock |
| `…/share` | Films and pictures, drawn by the same code as the editor preview |
| `tools/preview` | Draws every screen to a PNG without a phone or the Android SDK |
| `tools/emulator` | Spends a night on an emulator: films, wakes, kills the app, checks the alarm |
| `tools/sounds` | Makes every sound from scratch |

## Build

    cd android && ./gradlew assembleRelease

GitHub Actions builds an **unsigned** APK on every push and sleeps a night on it. The signing key is not in this repository and must never be. To make an installable APK:

    zipalign -p -f 4 app-release-unsigned.apk aligned.apk
    apksigner sign --ks sleeper-release.jks --out Sleeper.apk aligned.apk

Updates only install over the old version when they are signed with the same key and have a higher `versionCode` (Actions uses its run number).

## See the screens quickly

    cd android/tools/preview && gradle run --args="out"

## How the night works

- **Film.** One frame every few seconds, spaced so any night becomes about 30 seconds. In a dark room several exposures are added together before brightening. Frames are compressed twenty at a time and appended to a file, so a crash keeps the film up to that point.
- **Heat and battery.** On battery, or when warm, the camera closes between frames. Filming stops at 12% battery, at 44 °C, or when storage is nearly full. The alarm and the hours carry on.
- **Sound.** Loudness is measured against the room's own quiet. Only then does YAMNet, on the phone, say whether it was snoring. Audio is discarded, apart from up to 12 short clips if you leave that on.
- **Alarm.** Set with `setAlarmClock`, which Android itself fires on time in deep sleep, with the app closed, and after a restart.

Nothing is uploaded. There is no account and no analytics, and the app doesn't even hold Android's internet permission.

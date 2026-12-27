# Sleeper ☾

**Sleep is the new flex.** Sleeper is a sleep app for the phone on your nightstand. It films your night and turns it into a short timelapse, then wakes you with a sunrise on the screen. In the morning you see how long you slept and whether you snored, and you can share the film or just your hours.

There are two versions, and neither is in an app store yet:

- **iPhone:** the one on this page.
- **Android:** newer, with its own design, on the [`android` branch](https://github.com/Abdul-jaybar/Sleeper/tree/android/android).

## What the iPhone app does

- **Timelapse nights.** One frame every 15 seconds, with a clock badge burned in. A full night becomes about a minute of video.
- **Anonymous mode.** No camera. Just your time, score and snoring.
- **Bedside clock.** Pure black screen, optional red clock, burn-in protection, swipe to dim, hold the sun to end the night.
- **Sunrise alarm.** The screen glows from deep red to warm white over 10 to 45 minutes before your alarm, then a soft wake sound swells in. Smart wake rings early if you're already stirring. A backup system alarm (AlarmKit) rings if the app was closed.
- **Sleep tracking.** Snoring detected on-device with Apple's sound recognition. Movement from the camera or from the phone on your mattress. A score out of 100, a chart of the night and estimated still, light and restless time.
- **Friends.** Swap friend codes, then a feed with 💤 reactions and comments, a weekly leaderboard, nudges and who's asleep right now. Report, block and remove built in. Needs a free server you own: see [supabase/README.md](supabase/README.md).
- **Charging ritual.** A custom haptic and animation when you plug in, and a reminder when you haven't.

See [docs/PLAN.md](docs/PLAN.md) for the product plan and [docs/APP_STORE.md](docs/APP_STORE.md) for the release kit.

## Run it on your iPhone

You need a Mac with **Xcode 26 or newer** and an iPhone on **iOS 26 or newer**.

1. Install XcodeGen once: `brew install xcodegen` (get Homebrew from brew.sh if you don't have it).
2. Clone this repo and run `xcodegen generate` in the folder. This creates `Sleeper.xcodeproj`.
3. Open `Sleeper.xcodeproj` in Xcode.
4. Click the **Sleeper** target → **Signing & Capabilities** → pick your **Team** (your Apple ID works for testing on your own phone). If Xcode says the bundle ID is taken, change `app.sleeper.ios` to something unique like `com.yourname.sleeper`.
5. Plug in your iPhone, choose it at the top of Xcode, press **Run** (⌘R).
6. On the iPhone the first time: Settings → General → VPN & Device Management → trust your developer certificate. Also turn on Developer Mode if iOS asks.

A free Apple ID lets you run it on your own phone for 7 days at a time. The App Store needs the paid Apple Developer Program.

> Camera, microphone, haptics and the alarm only work on a real iPhone, not the Simulator.

## How the project is built

- **SwiftUI + SwiftData**, native iOS 26 (Liquid Glass tab bar, SF Symbols animations, Core Haptics).
- `project.yml` is the source of truth for the Xcode project (XcodeGen), so there is no merge-conflict-prone `.xcodeproj` in git.
- Every push is compiled and tested on a macOS build server by GitHub Actions (`.github/workflows/build.yml`).
- No third-party code in the app.

```
Sleeper/
  App/          app entry, tabs
  Design/       colours, fonts, haptics, shared components
  Models/       SleepSession (SwiftData), settings keys
  Services/     NightController (runs the night), TimelapseRecorder, SoundMonitor,
                MotionMonitor, ToneEngine (synthesised sounds), BackupAlarm, SleepScorer,
                SocialService and Backend (friends), battery and screen
  Features/     Onboarding, Tonight, Night (clock + sunrise), Summary, Feed, Profile, Settings
SleeperTests/   unit tests for the score, streaks and friends (against a pretend server)
supabase/       the friends database, its rules and their tests
```

## Web demo

`web/` is a phone-sized web preview of the app (plain HTML, CSS and JavaScript, no build step). It mirrors the iPhone app's screens: the night timelapse, the bedside clock with red mode and dimming, the sunrise alarm, the morning score and a sample friends feed. "Try a 90-second demo night" runs a whole night with a sunrise in about a minute and a half.

Browsers can't do everything the iPhone app does: they can't change screen brightness, run with the phone locked, set a backup system alarm, play haptics on iPhone, see the charger or block apps. The demo says so in its "About this demo" sheet. Everything it records stays in the browser.

To run it locally, serve the folder with any static server, for example `npx serve web`.

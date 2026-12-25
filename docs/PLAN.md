# Sleeper: product plan and design direction

## The idea in one line
Latent made studying something you show off. Strava did it for runs. Sleeper does it for sleep: film your night, wake up to a score, and flex (or confess) to your friends. For people who find filming themselves weird, the phone is still the best sunrise alarm clock they've ever owned.

## What we learned from the apps that inspired it
**Latent: Focus Timelapse** (iOS, launched Oct 2026, 4.9★ from about 5.5K ratings, 250K+ downloads, top 10 Productivity in the US):
- Camera-first: press record and it films a battery-friendly timelapse while the app is open; it pauses if you leave.
- Every session ends with a duration and a short clip you keep. Camera-off mode turns it into a plain timer.
- Stopwatch, goal timer and Pomodoro. Screen dims during a session; distracting apps are blocked.
- Streaks, bar charts, a heatmap, a profile with totals and longest session.
- Private by default. Export the clip or a sticker. Friends, a feed, kudos, comments, nudges, "study group" showing who's working now. An editor for trimming, speed and stickers.

**Strava**: activity feed, kudos and comments, weekly totals, leaderboards and segments, clubs and monthly challenges, personal records, yearly recap, share cards for Instagram stories.

**Why they spread:** the output is the ad. A timelapse or a share card is native content for TikTok, Reels and Stories, and every post carries the app's name. Streaks and friends bring people back.

Sleeper borrows these *mechanics*. Its name, look, words and artwork are its own.

## Two pillars (in priority order)
1. **The sleep timelapse flex.** The share moment: "8h 42m" over a minute of you snoring like a starfish.
2. **The bedside sunrise clock.** The reason to use it every night even without filming: a better sunrise alarm than a $150 lamp, on the phone that's already charging next to you.

## MVP (built in this branch)
| Area | What's in |
|---|---|
| Night mode | Black screen, thin clock, red-light mode, burn-in shift, swipe to dim, tap to show controls, auto-hide after 8s, hold the sun 1.2s to end. Screen stays on; clock redraws once a minute when idle. |
| Timelapse | Front or back camera, 10/15/30s interval, slowest camera frame rate, low-light boost, "night boost" brightening, clock + time-asleep badge burned into each frame, fragmented .mov so a cut-short night is still playable. Framing preview. |
| Anonymous | Camera off. Everything else works. Feed posts can hide the video even on timelapse nights. |
| Sunrise alarm | 0/10/20/30/45 min dawn. Colour follows a real dawn: red → amber → warm white, brightness on a slow curve. Wake sound swells over 40s. Slide to wake (can't stop it half-asleep). Snooze 9 min re-runs part of the sunrise. Smart wake window rings early when you're already stirring. |
| Backup alarm | AlarmKit system alarm 2 min after wake time, cancelled when you get up. Breaks through Silent and Focus. |
| Sounds | All synthesised on device (no licensing): Dawn Chorus, Warm Chords, Ocean Swell, Glass Chimes to wake; brown noise, rain, ocean to fall asleep, with fade-out timer. |
| Tracking | Snoring via Apple's built-in sound classifier (on device). Loudness and sudden noises. Movement from camera frame differences and the phone's motion sensor. Per-minute timeline. |
| Morning report | Big duration and verdict, score ring with breakdown (length, calm, quiet, routine), night chart with snore dots, still/light/restless split, mood check-in, timelapse player with ½× to 4×. |
| Sharing | Story card image (works for anonymous nights), video export, post to friends feed with caption and numbers-only option. |
| Friends | Feed with 💤 reactions and comments, "asleep right now", weekly leaderboard with nudges, friend codes and requests, report, block and remove. Runs on your own Supabase project (`supabase/README.md`); without one, debug builds show sample friends and App Store builds hide the tab. |
| You | Streak, last-7-days chart vs goal, totals, 12-week sleep map, list of nights, delete a night. |
| Charging | Custom Core Haptics "dock" pattern and bolt animation when a charger is plugged in while the app is open; reminder when not charging. |
| Privacy | Everything stays on the phone unless you turn on Friends, and then only what the join screen lists. No analytics or ads. Delete all in Settings. |

## What iOS does and doesn't allow (honest list)
- **Keeping the app open all night:** yes. We disable auto-lock and keep a black screen. If the person locks the phone, filming pauses (iOS stops the camera in the background), but snore listening and the alarm sound keep going because of the audio background mode.
- **Blocking other apps like Latent:** possible with Apple's Screen Time API (Family Controls). It needs a special entitlement Apple must approve for App Store release, so it's in phase 2. We'll request it when you have the developer account.
- **A custom haptic when the charger is plugged in:** yes, while Sleeper is open (we watch the battery state). iOS doesn't let apps react to plugging in while they're closed. A Shortcuts automation ("When iPhone is connected to power → open Sleeper") can do it; we can add a one-tap guide later.
- **StandBy / MagSafe nightstand style:** inside our own app, yes. Apps can't replace StandBy itself, but a Live Activity / widget in StandBy is a phase 2 option.
- **Battery:** OLED black pixels are off, brightness near 0, the clock redraws once a minute, the camera runs at its lowest frame rate and processes one frame a second. Filming all night still uses real battery, so Sleeper nudges you to plug in.
- **Volume:** apps can't change the system volume. The in-app wake sound follows your volume (we warn if it's low). The backup system alarm ignores Silent mode.
- **Sleep stages:** phones can't measure REM. We show *estimated* still, light and restless time from movement and sound, and say so. Not a medical device.
- **Filming in the dark:** the camera can't see in total darkness. Night boost and a little light help; the clock badge and the counter still make the clip shareable.

## Phase 2
1. **Friends, next steps**: Sign in with Apple so an account survives a new iPhone (needs the paid developer account), push notifications for 💤, requests and nudges, timelapse video for friends (needs storage and moderation).
2. **Screen Time blocking** during the night (Family Controls entitlement).
3. **Snore clips**: optionally save 10-second snippets to play back in the morning (opt-in, on device).
4. **Editor**: trim, speed, stickers for the timelapse like Latent's.
5. **Apple Health**: write sleep time to Health; read Apple Watch sleep stages when available.
6. **Widgets, Live Activity and StandBy**: bedtime countdown, last night's score.
7. **Challenges and monthly recap** (Strava-style), clubs/groups, "Sleeper Wrapped" at year end.
8. **Monetisation**: Sleeper+ subscription (more wake sounds, longer history, editor, challenges), keeping the core free.

## Design direction
- **Mood:** a night sky that warms into dawn. Deep ink and indigo, lavender "dusk", amber "dawn", mint for good nights, ember red for the night clock.
- **Type:** SF Pro Rounded everywhere; thin rounded numerals for clocks, bold rounded for the brag numbers.
- **Motion:** spring physics on every press, staggered rise-in for content, numeric text transitions, twinkling starfield, animated score ring, matched-geometry chips, SF Symbol effects (breathe, pulse, bounce, replace).
- **Haptics:** a fading "goodnight" exhale, a "docking" pattern for the charger, ticking that builds as you hold to end the night, a heartbeat while the alarm rings, selection ticks on every picker and the wake slider.
- **Tone:** playful, a bit self-roasting ("Survival mode", "Was that a nap?"), never preachy.

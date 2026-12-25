# Sleeper: App Store release kit

Everything needed to get Sleeper from this repo onto the App Store. Every field App Store Connect asks for is drafted below, ready to paste.

Three steps belong to you alone, because they are legal agreements or your own submission:

1. **Enrol** in the Apple Developer Program (US$99 a year, or the local price) at developer.apple.com, and accept Apple's agreements there.
2. **Accept** the Paid Apps agreement in App Store Connect only if you later charge money. A free app doesn't need it.
3. **Press Submit for Review** in App Store Connect.

Everything else is prepared here.

---

## 1. Decisions to make before you submit

| Decision | Why it matters | Suggestion |
|---|---|---|
| **Store name** | Decided: **Sleeper: Sleep Timelapse**. The plain name "Sleeper" is used by a large fantasy sports app. | A quick trademark search before you submit is still wise. The home-screen name under the icon stays "Sleeper". |
| **Friends tab** | Real friends need the server in `supabase/README.md`. Without it there are only sample people, and Apple rejects placeholder content. | Ship version 1 without the server: App Store builds hide the tab by themselves (`Sleeper/App/FeatureFlags.swift`). Turn friends on in an update, using the checklist at the end of section 4. Sharing to Instagram, Messages and so on still works through the story card and video. |
| **Price** | Free is simplest and needs no tax or banking forms. | Free for version 1. Sleeper+ can come later as a subscription. |
| **Support email** | Shown publicly on the support page. | Make a fresh address for the app instead of a personal one. |

---

## 2. Step by step

### Your Mac, once

1. Install **Xcode 26** or newer from the Mac App Store.
2. `brew install xcodegen`, then from the repo folder run `xcodegen generate` and open `Sleeper.xcodeproj`.
3. In Xcode, open Settings → Accounts and sign in with the Apple ID that's enrolled in the Developer Program.
4. Select the Sleeper target → Signing & Capabilities → choose your **Team**. Leave "Automatically manage signing" on.

### Apple Developer website

5. Under Certificates, Identifiers & Profiles → Identifiers, Xcode usually creates the App ID for you on first build. If it doesn't, add one with bundle ID **app.sleeper.ios** (or your own, then change `PRODUCT_BUNDLE_IDENTIFIER` in `project.yml`).
6. No special capabilities are needed for version 1. AlarmKit and background audio need no entitlement request.

### App Store Connect (appstoreconnect.apple.com)

7. My Apps → **+** → New App. Platform iOS, name from section 3, primary language English (Canada or U.S.), bundle ID from step 5, SKU `sleeper-ios-001`, User Access Full Access.
8. Fill in the fields from sections 3 to 7 below.

### Build and upload

9. In Xcode, pick **Any iOS Device (arm64)** as the destination, then **Product → Archive**.
10. In the Organizer window that opens, choose **Distribute App → App Store Connect → Upload**. Keep the defaults.
11. Wait for the build to finish processing (an email arrives, usually within 30 minutes).
12. **TestFlight first:** add yourself as an internal tester and sleep with it for two or three nights. Check the alarm, the sunrise, the timelapse and the morning summary on a real phone.
13. On the version page, under Build, pick the uploaded build.
14. Press **Add for Review**, then **Submit for Review**. This step is yours.

Review usually takes one to three days. If Apple asks a question, the answer will almost always be in the review notes in section 6.

---

## 3. Store listing (paste into App Store Connect)

**Name** (30 max): `Sleeper: Sleep Timelapse` (24)

**Subtitle** (30 max): `Sunrise alarm & night replay` (28)

**Promotional text** (170 max, editable any time without review):
```
Film your night. Wake to a sunrise. Share how long you actually slept.
```

**Description** (4,000 max):
```
Sleeper turns your iPhone into the bedside clock you'd actually want, and turns your night into something worth sharing.

FILM YOUR NIGHT
Prop your phone up, press Start, and Sleeper films a timelapse of your whole night. In the morning, watch eight hours of tossing, turning and starfish poses in a few seconds. A clock in the corner of every frame proves you really slept nine hours.

WAKE UP TO A SUNRISE
Like a dawn simulator lamp, without buying a lamp. Thirty minutes before your alarm, the screen slowly glows from deep red to warm gold, so you wake up gently instead of in a panic. A soft sound fades in after the light. Smart wake can get you up a little early if you're already stirring.

A CALM BEDSIDE CLOCK
A big, dim clock stays on all night while your phone charges. Switch to red light so it doesn't wreck your night vision. Swipe to dim it further. The clock drifts slowly to protect your screen.

KNOW HOW YOU SLEPT
Sleeper listens for snoring and noisy moments, and can use motion when your phone is on the mattress. Every morning you get a sleep score, a chart of your night, and your snore minutes. All of it is worked out on your iPhone.

SHARE THE FLEX
Make a story card with your hours and score, or share the timelapse itself. Want to keep the video private? Numbers-only mode shares just how long you slept.

BUILD THE HABIT
Streaks, a 12-week heatmap and a weekly chart against your sleep goal keep you honest.

PRIVATE BY DESIGN
No account. No ads. No tracking. Your video and sound analysis stay on your iPhone unless you choose to share them. Delete everything in one tap.

Sleeper is for fun and better habits. It is not a medical device and doesn't diagnose sleep conditions. If you're worried about your sleep or snoring, talk to a doctor.
```

**Keywords** (100 max, no spaces, words already in the name are skipped):
```
sunrise,alarm,clock,snore,snoring,tracker,bedside,nightstand,wake,light,streak,bedtime,dawn,rest,nap
```

**Primary category:** Health & Fitness
**Secondary category:** Lifestyle

**Support URL:** required. Host the page in section 5 (see the note there).
**Marketing URL:** optional, leave blank for now.
**Copyright:** `2026 Noaman Khan` (or your company name, such as 360 Technologies Inc.)
**Version:** 0.1.0 is set in `project.yml`. Change `MARKETING_VERSION` to `1.0` before the first upload if you'd like the store to show 1.0.

**What's New** (only after the first release): leave blank for version 1.

---

## 4. App Privacy ("nutrition label")

App Store Connect → App Privacy → Get Started.

- **Do you or your third-party partners collect data from this app?** → **No, we do not collect data from this app.**

That gives the label **"Data Not Collected"**. This is accurate because:

- There is no account, no server, no analytics SDK and no ads.
- The camera video is saved only in the app's own storage on the phone.
- Sound is analysed live on the phone, and no audio is recorded or saved.
- Sharing only happens when the user taps a share button and picks where it goes, which Apple doesn't count as collection.

The privacy manifest (`Sleeper/Resources/PrivacyInfo.xcprivacy`) already matches this: no tracking, no collected data, and the two required-reason APIs it uses (UserDefaults, file timestamps).

### When friends are on

A build with `BACKEND_HOST` set sends data to your server, so change these before it goes to review:

1. **Privacy label:** Yes, we collect data. Declare **Name**, **User ID**, **Health** (sleep times and score) and **Other User Content** (captions and comments). All of it linked to the user, used for App Functionality, none for tracking.
2. **Privacy manifest:** add the same four to `NSPrivacyCollectedDataTypes`: `NSPrivacyCollectedDataTypeName`, `NSPrivacyCollectedDataTypeUserID`, `NSPrivacyCollectedDataTypeHealth`, `NSPrivacyCollectedDataTypeOtherUserContent`, each linked, not tracking, purpose `NSPrivacyCollectedDataTypePurposeAppFunctionality`.
3. **Privacy policy:** replace "What we collect: Nothing" with what the join screen lists, say that Supabase hosts it, and that Settings → Delete my friends account removes it.
4. **Store description:** take out "No account" and "stay on your iPhone unless you choose to share them", or say they describe the app with Friends off.
5. **Age rating:** user-generated content **Yes**. The app already has reporting, blocking, removing and account deletion, which Apple requires. Apple also asks for a way to filter objectionable words and for terms that users agree to, so add those before you submit.
6. **Review notes:** say that Friends is optional, needs no login, and give the reviewer a friend code from a second device so they can see a real feed.
7. **Reports:** check the `reports` table daily.

**Permission prompts** the app shows (already in `project.yml`):

| Permission | When it's asked | Text |
|---|---|---|
| Camera | First time you frame a timelapse | Sleeper films an optional timelapse of your night so you can watch it back and share it if you want. The video stays on your iPhone unless you choose to share it. |
| Microphone | First night with snore detection on | Sleeper listens for snoring and noise while you sleep to score your night. Sound is analysed on your iPhone and never recorded or uploaded. |
| Motion | First night | If your iPhone is on your mattress, Sleeper uses motion to tell restless sleep from still sleep. |
| Alarms | First alarm set | Sleeper sets a backup alarm so you still wake up on time if the app is closed overnight. |
| Photos (add only) | First "save video" | Save your sleep timelapse to your Photos. |

---

## 5. Privacy policy and support page

Apple requires a public **Privacy Policy URL** and **Support URL**. The text below works for both. Host it anywhere public: a simple page on a domain you own, Notion, Google Sites, or GitHub Pages from this repo (Settings → Pages, which you'd switch on yourself).

```
Sleeper Privacy Policy
Last updated: [date]

Sleeper is made by [your name or company]. This policy explains what happens to your information when you use the Sleeper app.

What we collect
Nothing. Sleeper has no accounts, no servers, no analytics and no advertising. We never receive your data.

What stays on your iPhone
- Sleep timelapse videos, if you turn on filming. They're stored only inside the app on your iPhone.
- Sleep sessions: start and end times, movement and noise levels per minute, snore minutes, your score and mood.
- Your settings, such as alarm time and name.

Camera and microphone
The camera is used only while a night is running with filming turned on. The microphone is used only during a night to measure loudness and detect snoring. Sound is analysed live on your iPhone by Apple's built-in sound analysis. Audio is never recorded, saved or uploaded.

Sharing
Sleeper only shares something when you tap a share button and choose where it goes, such as Messages or Instagram. What you share is then handled by that app's privacy policy.

Deleting your data
Settings → Delete all data removes every night and video. Deleting the app also removes everything.

Children
Sleeper is not directed at children under 13.

Not medical advice
Sleeper is for wellness and fun. It is not a medical device and doesn't diagnose or treat any condition.

Contact
[support email]
```

For the **Support URL**, the same page with a line at the top is enough: "Questions or problems? Email [support email]. We reply within two business days."

---

## 6. App Review information

**Sign-in required:** No (no accounts).

**Contact:** your name, phone and email. Apple only uses these if they have questions.

**Notes for the reviewer** (paste as is):
```
Thanks for reviewing Sleeper.

Sleeper is a bedside sleep clock. The user starts a "night" before bed and leaves the app open on the nightstand while the phone charges. The app then:
- shows a dim clock (red mode optional),
- films an optional timelapse with the camera,
- listens for snoring with the microphone,
- brightens the screen like a sunrise before the alarm, then plays a wake sound.

Background audio (UIBackgroundModes: audio): used to keep the sleep sound playing, keep listening for snoring through the night, and play the wake-up sound, including if the screen locks. This is the app's core audible function.

Camera and microphone: all processing is on the device. Video is saved only in the app's container. Audio is analysed live with Apple's SoundAnalysis framework and is never recorded or stored. No data leaves the device unless the user shares it with the system share sheet.

AlarmKit: we schedule one backup alarm two minutes after the user's wake time, in case the app was closed overnight. It is cancelled automatically when the user wakes up in the app.

How to test quickly:
1. Finish the short intro.
2. On Tonight, turn on the alarm and set it 2 minutes ahead, set "Dawn" to 0 and "Smart wake" to 0.
3. Tap Start night. The bedside clock appears. Tap the screen to show controls.
4. When the alarm time arrives, the wake sound plays. Slide to wake to see the morning summary.
For the sunrise effect, set the alarm 12 minutes ahead and Dawn to 10 minutes.

Sleeper is not a medical device and says so in the app and the description. Sleep "stages" are labelled as estimates.
```

**Attachment:** optional. A 30-second screen recording of the test steps above helps if Apple asks.

---

## 7. Age rating questionnaire

Answer **None / No** to every content question (violence, sexual content, profanity, drugs, gambling, horror, medical information, and so on).

- **Unrestricted web access:** No
- **User-generated content / messaging:** No, for version 1 (the Friends feed is hidden in App Store builds). Change to Yes when friends are on (see the end of section 4).
- **Age assurance / parental controls:** No
- **Health or wellness topics:** answer Yes if asked about wellness content; the app gives general wellbeing information, not medical treatment.

Expected rating: **4+** (or 9+ under the newer bands, depending on how the wellness question is scored).

**Content rights:** "Does your app contain, show, or access third-party content?" → **No.** All sounds are made by the app's own synthesiser, and all art and icons are original or Apple SF Symbols.

**Export compliance:** already answered in the app (`ITSAppUsesNonExemptEncryption = NO`), so App Store Connect won't ask.

---

## 8. Screenshots

App Store Connect needs at least one set at the **6.9-inch** size (1320 × 2868 portrait, from an iPhone 16/17 Pro Max or the matching Simulator). It scales them down for smaller phones. Up to 10 are allowed; six is a good number.

Take them in the Simulator (`⌘S` saves one) with sample nights, then add a short headline above each in any design tool (Canva works well).

| # | Screen | Headline |
|---|---|---|
| 1 | Morning summary with the timelapse playing | Watch your whole night in 10 seconds |
| 2 | Sunrise screen mid-glow | Wake up to a sunrise, not a siren |
| 3 | Red bedside clock | A calm clock for your nightstand |
| 4 | Story share card | Flex your 9 hours |
| 5 | Night chart with snores marked | See when you snored |
| 6 | You tab with streak and heatmap | Build a sleep streak |

Don't show the Friends tab in screenshots, since App Store builds hide it.

**App preview video** (optional, 15 to 30 seconds, recorded on the Simulator): Start night → clock dims → sunrise → slide to wake → timelapse plays → share card. Strong for this app, because the timelapse is the hook.

---

## 9. Things Apple could push back on, and the answers

| Risk | Guideline | What we did |
|---|---|---|
| Background audio used for something other than sound | 2.5.4 | It plays a sleep sound and the alarm, and records for snore detection; explained in the review notes. |
| Health claims | 1.4.1 | "Not a medical device" in the app, the description and Settings. Stages labelled as estimates. |
| Placeholder content | 2.1 | Friends tab hidden in App Store builds that have no server. |
| Name confusion with another app | 4.1 / 5.2 | Use a distinct store name (section 1). |
| Privacy label doesn't match | 5.1.1 | Nothing collected, and the manifest agrees. |

---

## 10. Later (not needed for version 1)

- **App blocking at night** needs Apple's Family Controls entitlement. Request it with Apple's Family Controls distribution request form on developer.apple.com once the app exists in App Store Connect. Approval can take weeks.
- **Friends** needs your Supabase project (`supabase/README.md`) and the checklist at the end of section 4.
- **Sleeper+ subscription** needs the Paid Apps agreement, tax and banking forms in App Store Connect, and In-App Purchase set up.

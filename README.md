# Spark Key

## Guide Tutorial

[Watch guide tutorial](https://drive.google.com/file/d/1OuVqrdjeXMTiJWxMAAC4yANnt0_oB7P_/view?usp=drivesdk)

## Download

[Download the latest APK](../../releases/latest) — open the latest
release and download the `.apk` file under Assets.


> **Not for commercial launching. Do not upload to the Play Store.**

**Free AI keyboard alternative** — works with your existing keyboard, so
there is no need to switch keyboards.

Spark Key is a system-wide AI writing assistant for Android. Type in any
supported app with any keyboard, end your text with a command like `@fix`
(spaced or joined, e.g. `sorry@fix`), and the text is rewritten in place.
It uses **your own** free Gemini API key (plus an optional
user-configured OpenAI-compatible free-tier provider as fallback), so
there is no subscription and no server: your key stays encrypted on your
phone and is never sent anywhere except to the provider you configured.

Built-in commands:
`@fix @formal @polite @casual @translate @summ @bullet @improve @emoji
@spark @long @short @funny @warm @direct @expand @rephrase`

Custom commands can be created, edited and enabled/disabled in the app.
Mixed English/Hinglish is auto-detected and preserved; `@translate`
converts between languages. A "Spark Working" indicator shows while a
command runs, and your original text is kept if it fails or is cancelled.

## Setup

1. [Download the latest APK](../../releases/latest) and install it
   (or build it yourself below).
2. Get a free Gemini API key from
   [Google AI Studio](https://aistudio.google.com/apikey) — the app has a
   direct link and an in-app guide for this.
3. Open Spark Key, paste your key, and pick a model from the dropdown
   under the Gemini API key section.
4. Enable the Accessibility service: Settings → Accessibility →
   Installed apps → Spark Key → turn ON. For sideloaded apps Android may
   block this as a restricted setting. Note: until you first try to turn
   on Accessibility, the "Allow restricted settings" option does not
   appear. After that first attempt, go to Settings → Apps → Spark Key →
   ⋮ → Allow restricted settings, then turn Accessibility ON.
5. Type in any app: `your text here @fix` — no Run button, commands are
   detected automatically.

## Build

Requirements: JDK 17, Android SDK (platform 34, build-tools 34),
Gradle 8.7. This repo does not include the Gradle wrapper jar, so
generate it once first:

```sh
gradle wrapper
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Privacy

Text is sent only when you end it with a known command, to your
configured provider, using your key. Password, OTP and payment fields
are ignored. No keystroke logging, no stored messages, no analytics,
no ads, HTTPS only, and backups are disabled (`allowBackup=false`).
API keys are stored encrypted with an Android Keystore key in the app's
private on-device database. Anyone with your unlocked phone could still
misuse a saved key, so use a free-tier key you can revoke.

Updates and feedback: https://github.com/V1HN


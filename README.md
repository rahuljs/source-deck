# Source Deck (TV App + Mobile Remote)

Standalone Android TV HDMI/CEC switcher and companion Android phone remote.

## Direct Downloads (Latest Release)

- **Mobile App (Android Phone)**: [source-deck-mobile-release.apk](https://github.com/rahuljs/source-deck/releases/latest/download/source-deck-mobile-release.apk)
- **TV App (Mi TV / Android TV)**: [source-deck-tv-release.apk](https://github.com/rahuljs/source-deck/releases/latest/download/source-deck-tv-release.apk)
- **All Releases**: https://github.com/rahuljs/source-deck/releases/latest

## What's Inside

- **`app/` (`source-deck-tv-release.apk`)** — Android TV app + CleanYourTV module card (`Source Deck`).
  - Live HDMI / AV / tuner input grid with connection badges (`Connected`, `Standby`, `No signal`).
  - Custom port names, icon badges (`HDMI`, `GAME`, `STB`, `PC`, `AV`, `TV`), and hide/show support.
  - **Swap Last 2** quick toggle.
  - HDMI-CEC & Mi TV audio output toggles (requires optional one-time `WRITE_SECURE_SETTINGS` grant).
  - Native DroidLogic / Android TV Picture, Sound, and System Settings shortcuts.
  - **Always-on Remote Server** (`RemoteServerService` foreground service on port `8088`, auto-starts on boot, protected by a 4-digit pairing PIN).
- **`mobile/` (`source-deck-mobile-release.apk`)** — Companion Android phone app.
  - Pair once using the TV's IP and 4-digit PIN displayed inside **Source Deck** on the TV.
  - Switch HDMI inputs, tap **Swap Last 2**, toggle HDMI-CEC, switch audio output, and open TV Settings from your phone even while watching HDMI or another app.

## Build (JDK 17 + Android SDK 34)

```bash
./gradlew --no-daemon testReleaseUnitTest lintRelease assembleRelease
```

APKs are output to:
- `app/build/outputs/apk/release/app-release.apk` (TV)
- `mobile/build/outputs/apk/release/mobile-release.apk` (Phone)

## Optional: Enable HDMI-CEC & Audio Output Writes on TV

HDMI input switching works with no extra permissions. To enable toggling `hdmi_control_*` and
`tv_sound_*` global flags from the TV or phone app, run once over ADB:

```bash
adb shell pm grant io.github.cleanyourtv.sourcedecks android.permission.WRITE_SECURE_SETTINGS
```

## Validation

Targeted for **Xiaomi Mi TV 4A (`magnolia`, Amlogic `txl`, Android 9 / SDK 28)** and Android 8+ phones.

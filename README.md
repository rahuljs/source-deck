# Source Deck

Optional standalone Android TV module card for switching HDMI / AV / tuner inputs, toggling
HDMI-CEC and audio output flags, jumping straight to native DroidLogic picture/sound screens,
and inspecting live `TvInputManager` diagnostics.

## Features

- **Live Input Grid**: discovers HDMI, AV, and tuner inputs from `TvInputManager` with real-time
  connection badges (`Connected`, `Standby`, `No signal`).
- **Custom Port Names, Icon Tags & Hiding**: hold OK or press Menu on any port card to rename it,
  cycle its badge (`HDMI`, `GAME`, `STB`, `PC`, `AV`, `TV`), or hide unused ports.
- **Swap Last 2**: header pill that jumps directly between your two most recently used inputs.
- **HDMI-CEC & Audio Output Toggles**: reads and (with a one-time ADB grant) toggles
  `hdmi_control_enabled`, `hdmi_control_auto_device_off_enabled`,
  `hdmi_control_auto_wakeup_enabled`, `hdmi_system_audio_status_enabled`, and the Mi TV
  `tv_sound_*` output keys.
- **Native TV Mode Shortcuts**: opens DroidLogic / Android TV picture, sound, and system settings.
- **Diagnostics Drawer**: expandable view showing `TvInputInfo` IDs, states, HDMI port numbers, and
  current `Settings.Global` values.

## Build (via `24fps-container` or local JDK 17 + Android SDK 34)

```bash
cd addons/source-deck && ./gradlew testReleaseUnitTest lintRelease assembleRelease
```

To compile remotely on `24fps-container`:
Sync `addons/source-deck` plus `launcher/gradlew`, `launcher/gradlew.bat`, and `launcher/gradle/wrapper`
to `24fps-container`, set `ANDROID_HOME=/opt/android-sdk`, and run:

```bash
./gradlew --no-daemon testReleaseUnitTest lintRelease assembleRelease
```

## Permissions

- **`WRITE_SECURE_SETTINGS`** *(optional, protected)*: never requested at runtime and never required
  for HDMI input switching. To enable writing HDMI-CEC and audio output `Settings.Global` flags,
  grant it once over ADB:

  ```bash
  adb shell pm grant io.github.cleanyourtv.sourcedecks android.permission.WRITE_SECURE_SETTINGS
  ```

- No `INTERNET` permission, no telemetry, no ads, and no background services.

## Validation

Targeted for **Xiaomi Mi TV 4A (`magnolia`, Amlogic `txl`, Android 9 / SDK 28)**.
